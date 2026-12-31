package com.v7878.dex.ir.convert;

import static com.v7878.dex.ir.convert.DexControlFlow.describe;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.collections.IntMap;
import com.v7878.collections.LongMap;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.convert.DexControlFlow.Position;

import java.util.BitSet;
import java.util.Objects;

final class DexRegisterState {
    enum SlotInfo {
        IF, JD, LU, ZERO;

        int slot(TypeKind kind) {
            return switch (kind) {
                case V -> -1;
                case I -> (this == IF || this == ZERO) ? 0 : -1;
                case F -> (this == IF || this == ZERO) ? 1 : -1;
                case J -> this == JD ? 0 : -1;
                case D -> this == JD ? 1 : -1;
                case L -> this == LU ? 0 : (this == ZERO ? 2 : -1);
                case U -> this == LU ? 1 : -1;
            };
        }

        static SlotInfo of(Position current, TypeKind kind) {
            return switch (kind) {
                case V -> throw new IRConversionException(String.format(
                        "Cannot store a result in a register: the instruction produces no value (kind V) in %s",
                        describe(current)));
                case I, F -> IF;
                case J, D -> JD;
                case L, U -> LU;
            };
        }
    }

    record Zero(IRValue I, IRValue F, IRValue L) {
        Zero {
            Objects.requireNonNull(I);
            Objects.requireNonNull(F);
            Objects.requireNonNull(L);
        }
    }

    // The exact array depth of an initialized reference: depth -1 is the null
    // constant, which does not change the depth and component on a merge, 0 is
    // a non-array reference and a positive depth is the array nesting with the
    // innermost base kind in component.
    record ArrayDepth(int depth, ValueKind component, IRValue obj) {
        ArrayDepth {
            Objects.requireNonNull(component);
            Objects.requireNonNull(obj);
            assert depth >= -1;
            assert depth >= 1 || (component == ValueKind.L);
        }

        static ArrayDepth of(TypeId type, IRValue obj) {
            int depth = type.getArrayDepth();
            var component = depth == 0 ? ValueKind.L : ValueKind.of(type.baseType());
            return new ArrayDepth(depth, component, obj);
        }

        ArrayDepth withObj(IRValue obj) {
            return new ArrayDepth(depth, component, obj);
        }

        static ArrayDepth merge(ArrayDepth a, ArrayDepth b, IRValue obj) {
            if (a.depth == -1) {
                return b.withObj(obj);
            }
            if (b.depth == -1) {
                return a.withObj(obj);
            }
            int depth = Math.min(a.depth, b.depth);
            var ca = a.kindAt(depth);
            var cb = b.kindAt(depth);
            if (ca != cb) {
                return new ArrayDepth(depth - 1, ValueKind.L, obj);
            }
            return new ArrayDepth(depth, ca, obj);
        }

        private ValueKind kindAt(int level) {
            return level == depth ? component : ValueKind.L;
        }
    }

    // The compression scheme in this class is based on the fact that no value can
    // belong to more than two types at once, with one special case: an untyped
    // zero encoded in the flags
    record IFPair(IntConstant I, FloatConstant F) {
    }

    record JDPair(LongConstant J, DoubleConstant D) {
    }

    private final int rc;
    private final Object[] v1;
    private final IRValue[] v2;
    // Two bits per register
    private final BitSet flags;

    public DexRegisterState(int regs) {
        this.rc = regs;
        this.v1 = new Object[regs];
        this.v2 = new IRValue[regs];
        this.flags = new BitSet(regs * 2);
    }

    public DexRegisterState(DexRegisterState other) {
        this.rc = other.rc;
        this.v1 = other.v1.clone();
        this.v2 = other.v2.clone();
        this.flags = (BitSet) other.flags.clone();
    }

    public void copy(DexRegisterState other) {
        assert rc == other.rc;
        System.arraycopy(other.v1, 0, v1, 0, rc);
        System.arraycopy(other.v2, 0, v2, 0, rc);
        flags.clear();
        flags.or(other.flags);
    }

    private void checkRegister(Position p, String operation, int reg) {
        if (reg < 0 || reg >= rc) {
            p.location.register = reg;
            throw registerOutOfBounds(p, operation, reg);
        }
    }

    private void checkWidePartner(Position p, String operation, int reg) {
        if (reg + 1 >= rc) {
            p.location.register = reg;
            throw registerPairOutOfBounds(p, operation, reg);
        }
    }

    private RuntimeException registerOutOfBounds(
            Position p, String operation, int reg) {
        return new IRConversionException(String.format(
                "Register v%s is out of bounds for %s with %s registers in %s",
                reg, operation, rc, describe(p)));
    }

    private RuntimeException registerPairOutOfBounds(
            Position p, String operation, int reg) {
        return new IRConversionException(String.format(
                "Register pair v%s/v%s is out of bounds for %s with %s registers in %s",
                reg, reg + 1, operation, rc, describe(p)));
    }

    private static String slotSort(SlotInfo info) {
        return switch (info) {
            case ZERO -> "ZERO (zero)";
            case IF -> "IF (int or float)";
            case JD -> "JD (long or double)";
            case LU -> "LU (reference)";
        };
    }

    private static RuntimeException moveUndefined(
            Position p, String operation, int dst, int src) {
        return new IRConversionException(String.format(
                "Cannot perform %s from v%s to v%s: source register v%s is undefined in %s",
                operation, src, dst, src, describe(p)));
    }

    private static RuntimeException moveWrongSort(
            Position p, String operation, int dst, int src,
            String expected, SlotInfo actual) {
        return new IRConversionException(String.format(
                "Wrong register sort for %s from v%s to v%s: source register v%s is %s, expected %s in %s",
                operation, src, dst, src, slotSort(actual), expected, describe(p)));
    }

    public SlotInfo slotInfo(Position p, int reg) {
        checkRegister(p, "slotInfo", reg);
        if (isEmpty(p, reg)) {
            return null;
        }
        var b1 = flags.get(reg * 2);
        var b2 = flags.get(reg * 2 + 1);
        if (b1) {
            return b2 ? SlotInfo.IF : SlotInfo.JD;
        } else {
            return b2 ? SlotInfo.LU : SlotInfo.ZERO;
        }
    }

    private void slotInfo(Position p, int reg, SlotInfo info) {
        checkRegister(p, "slotInfo", reg);
        flags.set(reg * 2, info == SlotInfo.IF || info == SlotInfo.JD);
        flags.set(reg * 2 + 1, info == SlotInfo.IF || info == SlotInfo.LU);
    }

    public boolean isEmpty(Position p, int reg) {
        checkRegister(p, "isEmpty", reg);
        // true for an uninitialized register
        return v1[reg] == null && v2[reg] == null;
    }

    public void clear(Position p, int reg) {
        checkRegister(p, "clear", reg);
        v1[reg] = null;
        v2[reg] = null;
    }

    private void clearIfWide(Position p, int reg) {
        if (reg < 0) {
            return;
        }
        var info = slotInfo(p, reg);
        if (info == SlotInfo.JD) {
            clear(p, reg);
        }
    }

    public IRValue zero(Position p, int reg, int slot) {
        checkRegister(p, "zero", reg);
        var z = ((Zero) v1[reg]);
        return switch (slot) {
            case 0 -> z.I();
            case 1 -> z.F();
            case 2 -> z.L();
            default -> throw shouldNotReachHere();
        };
    }

    public IRValue getOrNull(Position p, TypeKind kind, int reg) {
        checkRegister(p, "getOrNull", reg);
        var info = slotInfo(p, reg);
        if (info == null) {
            return null;
        }
        if (info == SlotInfo.ZERO) {
            // This method is used to read instruction operands.
            // At this point we can guarantee that other values from other branches
            // will not be added to the zero later (because when a new value is added,
            // the instruction operands are reset), so there is no need to
            // return the whole history of zeros as phi nodes.
            return switch (info.slot(kind)) {
                case 0 -> IntConstant.ZERO;
                case 1 -> FloatConstant.ZERO;
                case 2 -> NullConstant.INSTANCE;
                default -> null;
            };
        }
        if (info == SlotInfo.LU) {
            if (kind == TypeKind.U) {
                return v2[reg];
            }
            if (kind == TypeKind.L) {
                var value = (ArrayDepth) v1[reg];
                return value == null ? null : value.obj();
            }
            return null;
        }
        return switch (info.slot(kind)) {
            case 0 -> (IRValue) v1[reg];
            case 1 -> v2[reg];
            default -> null;
        };
    }

    public ArrayDepth getArray(Position p, int reg) {
        var value = getChecked(p, TypeKind.L, reg);
        if (slotInfo(p, reg) == SlotInfo.ZERO) {
            return new ArrayDepth(-1, ValueKind.L, value);
        }
        return (ArrayDepth) v1[reg];
    }

    String describeSlot(Position p, int reg) {
        var info = slotInfo(p, reg);
        if (info == null) {
            return "empty";
        }
        return switch (info) {
            case ZERO -> "ZERO (zero)";
            case IF -> "IF (int or float)";
            case JD -> "JD (long or double)";
            case LU -> {
                if (v1[reg] != null && v2[reg] == null) {
                    yield "LU (initialized reference)";
                }
                if (v2[reg] != null && v1[reg] == null) {
                    yield "LU (uninitialized reference)";
                }
                yield "LU (reference)";
            }
        };
    }

    public IRValue getChecked(Position p, TypeKind kind, int reg) {
        checkRegister(p, "getChecked", reg);
        var value = getOrNull(p, kind, reg);
        if (value == null) {
            p.location.register = reg;
            throw new IRConversionException(String.format(
                    "Register v%s has no value of kind %s (actual: %s) in %s",
                    reg, kind, describeSlot(p, reg), describe(p)));
        }
        return value;
    }

    private static final Zero LITERAL_ZERO = new Zero(IntConstant.ZERO,
            FloatConstant.ZERO, NullConstant.INSTANCE);

    public void putZero(Position p, int reg) {
        putZero(p, reg, LITERAL_ZERO);
    }

    public void putZero(Position p, int reg, Zero z) {
        checkRegister(p, "putZero", reg);
        v1[reg] = Objects.requireNonNull(z);
        v2[reg] = null;
        slotInfo(p, reg, SlotInfo.ZERO);
        clearIfWide(p, reg - 1);
    }

    public void putSingle(Position p, int reg, TypeKind kind, IRValue value) {
        checkRegister(p, "putSingle", reg);
        if (kind == TypeKind.L) {
            throw shouldNotReachHere();
        }
        var info = SlotInfo.of(p, kind);
        if (info == SlotInfo.JD) {
            checkWidePartner(p, "putSingle", reg);
        }
        switch (info.slot(kind)) {
            case 0 -> {
                v1[reg] = value;
                v2[reg] = null;
            }
            case 1 -> {
                v1[reg] = null;
                v2[reg] = value;
            }
            default -> { /* nop */ }
        }
        if (info == SlotInfo.JD) {
            v1[reg + 1] = null;
            v2[reg + 1] = null;
        }
        slotInfo(p, reg, info);
        clearIfWide(p, reg - 1);
    }

    public void putSingle(Position p, int reg, ArrayDepth value) {
        Objects.requireNonNull(value);
        checkRegister(p, "putSingle", reg);
        v1[reg] = value;
        v2[reg] = null;
        slotInfo(p, reg, SlotInfo.LU);
        clearIfWide(p, reg - 1);
    }

    public void replaceUninitialized(Position p, IRValue from, IRValue to) {
        for (int i = 0; i < rc; i++) {
            var info = slotInfo(p, i);
            if (info == SlotInfo.LU) {
                if (v2[i] == from) {
                    v1[i] = new ArrayDepth(0, ValueKind.L, to);
                    v2[i] = null;
                }
            }
        }
    }

    public IRValue raw(int reg, boolean primary) {
        return primary ? (IRValue) v1[reg] : v2[reg];
    }

    public ArrayDepth rawArray(int reg) {
        return (ArrayDepth) v1[reg];
    }

    public IRValue rawUninit(int reg) {
        return v2[reg];
    }

    public void putAlternatives(Position p, int reg, SlotInfo info, IRValue value1, IRValue value2) {
        Objects.requireNonNull(info);
        checkRegister(p, "write alternatives", reg);
        if (info == SlotInfo.JD) {
            checkWidePartner(p, "write alternatives", reg);
        }
        v1[reg] = value1;
        v2[reg] = value2;
        if (info == SlotInfo.JD) {
            v1[reg + 1] = null;
            v2[reg + 1] = null;
        }
        slotInfo(p, reg, info);
        clearIfWide(p, reg - 1);
    }

    public void putIntConst(Position p, IntMap<IFPair> cache, int reg, int value) {
        checkRegister(p, "putIntConst", reg);
        var info = SlotInfo.IF;
        var pair = cache.computeIfAbsent(value, v -> new IFPair(
                IntConstant.of(value), FloatConstant.ofInt(value)));
        v1[reg] = pair.I();
        v2[reg] = pair.F();
        slotInfo(p, reg, info);
        clearIfWide(p, reg - 1);
    }

    public void putLongConst(Position p, LongMap<JDPair> cache, int reg, long value) {
        checkRegister(p, "putLongConst", reg);
        checkWidePartner(p, "putLongConst", reg);
        var info = SlotInfo.JD;
        var pair = cache.computeIfAbsent(value, v -> new JDPair(
                LongConstant.of(value), DoubleConstant.ofLong(value)));
        v1[reg] = pair.J();
        v2[reg] = pair.D();
        v1[reg + 1] = null;
        v2[reg + 1] = null;
        slotInfo(p, reg, info);
        clearIfWide(p, reg - 1);
    }

    public void move(Position p, int dst, int src) {
        checkRegister(p, "move", src);
        checkRegister(p, "move", dst);
        var info = slotInfo(p, src);
        if (info == null) {
            p.location.register = src;
            throw moveUndefined(p, "move", dst, src);
        }
        if (!(info == SlotInfo.IF || info == SlotInfo.ZERO)) {
            p.location.register = src;
            throw moveWrongSort(p, "move", dst, src,
                    "IF (int or float) or ZERO", info);
        }
        v1[dst] = v1[src];
        v2[dst] = v2[src];
        slotInfo(p, dst, info);
        clearIfWide(p, dst - 1);
    }

    public void moveObject(Position p, int dst, int src) {
        checkRegister(p, "move-object", src);
        checkRegister(p, "move-object", dst);
        var info = slotInfo(p, src);
        if (info == null) {
            p.location.register = src;
            throw moveUndefined(p, "move-object", dst, src);
        }
        if (!(info == SlotInfo.LU || info == SlotInfo.ZERO)) {
            p.location.register = src;
            throw moveWrongSort(p, "move-object", dst, src,
                    "LU (reference) or ZERO", info);
        }
        v1[dst] = v1[src];
        v2[dst] = v2[src];
        slotInfo(p, dst, info);
        clearIfWide(p, dst - 1);
    }

    public void moveWide(Position p, int dst, int src) {
        checkRegister(p, "move-wide", src);
        checkRegister(p, "move-wide", dst);
        checkWidePartner(p, "move-wide", dst);
        var info = slotInfo(p, src);
        if (info == null) {
            p.location.register = src;
            throw moveUndefined(p, "move-wide", dst, src);
        }
        if (info != SlotInfo.JD) {
            p.location.register = src;
            throw moveWrongSort(p, "move-wide", dst, src,
                    "JD (long or double)", info);
        }
        v1[dst] = v1[src];
        v2[dst] = v2[src];
        v1[dst + 1] = null;
        v2[dst + 1] = null;
        slotInfo(p, dst, info);
        clearIfWide(p, dst - 1);
    }
}
