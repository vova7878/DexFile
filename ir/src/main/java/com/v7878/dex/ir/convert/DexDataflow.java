package com.v7878.dex.ir.convert;

import static com.v7878.dex.Opcode.IF_EQ;
import static com.v7878.dex.Opcode.IF_EQZ;
import static com.v7878.dex.Opcode.RSUB_INT;
import static com.v7878.dex.Opcode.RSUB_INT_LIT8;
import static com.v7878.dex.ir.convert.DexControlFlow.describe;
import static com.v7878.dex.ir.convert.DexControlFlow.unexpectedUninitializedReceiver;
import static com.v7878.dex.ir.convert.DexOperations.binop;
import static com.v7878.dex.ir.convert.DexOperations.binopRightType;
import static com.v7878.dex.ir.convert.DexOperations.binopType;
import static com.v7878.dex.ir.convert.DexOperations.conditionOf;
import static com.v7878.dex.ir.convert.DexOperations.conversion;
import static com.v7878.dex.ir.convert.DexOperations.intCondition;
import static com.v7878.dex.ir.convert.DexOperations.invokeKind;
import static com.v7878.dex.ir.convert.DexOperations.monitorOperation;
import static com.v7878.dex.ir.convert.DexOperations.unop;
import static com.v7878.dex.ir.convert.DexOperations.unopType;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.collections.IntMap;
import com.v7878.collections.LongMap;
import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.ArrayPayload;
import com.v7878.dex.immutable.bytecode.InstructionN1c;
import com.v7878.dex.immutable.bytecode.InstructionN1i;
import com.v7878.dex.immutable.bytecode.InstructionN1l;
import com.v7878.dex.immutable.bytecode.InstructionN1t;
import com.v7878.dex.immutable.bytecode.InstructionN1x;
import com.v7878.dex.immutable.bytecode.InstructionN2c;
import com.v7878.dex.immutable.bytecode.InstructionN2i;
import com.v7878.dex.immutable.bytecode.InstructionN2t;
import com.v7878.dex.immutable.bytecode.InstructionN2x;
import com.v7878.dex.immutable.bytecode.InstructionN3x;
import com.v7878.dex.immutable.bytecode.iface.DualReferenceInstruction;
import com.v7878.dex.immutable.bytecode.iface.SingleReferenceInstruction;
import com.v7878.dex.immutable.bytecode.iface.VariableRegisterInstruction;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.MethodHandleConstant;
import com.v7878.dex.ir.code.MethodTypeConstant;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.StringConstant;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.TypeConstant;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.convert.DexControlFlow.Position;
import com.v7878.dex.ir.convert.DexRegisterState.ArrayDepth;
import com.v7878.dex.ir.convert.DexRegisterState.IFPair;
import com.v7878.dex.ir.convert.DexRegisterState.JDPair;
import com.v7878.dex.ir.convert.DexRegisterState.SlotInfo;
import com.v7878.dex.ir.convert.FromDexException.Stage;

import java.util.BitSet;

final class DexDataflow {
    private final DexControlFlow graph;
    private final DexLocation location;
    private final IRMethod ir;
    private final int registerCount;
    private final DexRegisterMerge joins;

    DexDataflow(DexControlFlow graph) {
        this.graph = graph;
        location = graph.location;
        ir = graph.ir;
        registerCount = graph.implementation.getRegisterCount();
        joins = new DexRegisterMerge(registerCount);
    }

    // Constant interning so reprocessing does not create new values
    private final IntMap<IFPair> ints = new IntMap<>();
    private final LongMap<JDPair> longs = new LongMap<>();

    private DexRegisterState newState() {
        return new DexRegisterState(registerCount);
    }

    private DexRegisterState parameterState(Position pos) {
        var line = newState();
        var proto = ir.callProto();
        var reg = registerCount - proto.countInputRegisters();
        for (var p : ir.parameters()) {
            var type = p.kind();
            // Fill exactly one register, even for wide pairs
            if (type == TypeKind.L) {
                line.putSingle(pos, reg, ArrayDepth.of(p.type(), p));
            } else {
                line.putSingle(pos, reg, type, p);
            }
            reg += (type == TypeKind.J || type == TypeKind.D) ? 2 : 1;
        }
        return line;
    }

    void propagateRegisters() {
        var entry = graph.entrySlot;
        entry.after = entry.before = parameterState(entry);

        int count = graph.positions.size();
        BitSet todo = new BitSet(count);

        location.at(0, graph.positionAtIndex(0).opcode());
        joins.accept(graph.positionAtIndex(0), entry.node.successors().getFirst(), entry.after);
        for (int i = 0; i >= 0; i = todo.nextSetBit(0)) {
            todo.clear(i);
            transferInstruction(todo, i);
        }
    }

    // A range can open after its first assignment. Read the incoming
    // state only after all back edges have contributed to the merge.
    void initializeLocals() {
        for (var current : graph.reachable) {
            location.at(current.address, current.opcode());
            for (int reg = current.declaredHere.nextSetBit(0); reg >= 0;
                 reg = current.declaredHere.nextSetBit(reg + 1)) {
                var local = current.identity.get(reg);
                var state = current.before();
                var value = localValue(current, state, reg, local);
                if (value == null) {
                    value = anyValue(state, current, reg);
                }
                if (value != null) {
                    var put = LocalPut.of(ir, local, value);
                    put.setNext(local.nextTarget());
                    local.setNext(put);
                }
            }
        }
    }

    private DexRegisterState prepareOutput(Position current, DexRegisterState before) {
        var after = current.after;
        if (after == null) {
            // Return before - this saves memory. If the instruction
            // needs a separate copy, it will create it via copyAfter
            return current.after = before;
        }
        if (after == before) {
            // This line already holds the contents of before because it is the same line
            return after;
        }
        // A separate line has already been created, just copy the contents from before
        after.copy(before);
        return after;
    }

    private DexRegisterState copyAfter(Position current, DexRegisterState before) {
        var after = current.after;
        if (after == before) {
            return current.after = new DexRegisterState(after);
        }
        // The contents were already copied during initialization
        return after;
    }

    // Fills the value of the position's linked local write; the
    // instruction produced the value directly
    private void putValue(Position current, IRValue value) {
        if (current.put != null) {
            current.put.setOperand2(value);
        }
    }

    // Fills the value of the position's linked local write from the
    // state: a typed local reads the slot of its sort, a typeless one
    // any value the slot holds. A slot that stays empty leaves the
    // local without a recordable value, which only happens in code the
    // runtime verifier rejects.
    private void putValue(Position current, DexRegisterState state, int reg) {
        var put = current.put;
        if (put == null) return;
        var value = localValue(current, state, reg, (DefineLocal) put.operand1());
        if (value == null) {
            value = anyValue(state, current, reg);
        }
        if (value == null) {
            throw new IRConversionException("The local of register v" + reg
                    + " has no value at " + describe(current));
        }
        put.setOperand2(value);
    }

    // The value the local's slot holds in the state; a local without a
    // type accepts any value in the slot
    private IRValue localValue(Position current, DexRegisterState state, int reg,
                               DefineLocal local) {
        if (local.type() == null) {
            return anyValue(state, current, reg);
        }
        var kind = TypeKind.of(local.type());
        var value = state.getOrNull(current, kind, reg);
        if (value == null && kind == TypeKind.L) {
            value = state.getOrNull(current, TypeKind.U, reg);
        }
        return value;
    }

    // Any value the slot holds, regardless of sort: the narrow half of a
    // raw pair, the array or uninitialized half of a reference, and the
    // zero constant of an empty zero slot
    private static IRValue anyValue(DexRegisterState line, Position p, int reg) {
        var info = line.slotInfo(p, reg);
        if (info == null) {
            return null;
        }
        return switch (info) {
            case ZERO -> IntConstant.ZERO;
            case IF, JD -> {
                var value = line.raw(reg, true);
                yield value != null ? value : line.raw(reg, false);
            }
            case LU -> {
                var array = line.rawArray(reg);
                if (array != null) {
                    yield array.obj();
                }
                yield line.rawUninit(reg);
            }
        };
    }

    private void transferInstruction(BitSet todo, int index) {
        var current = graph.positionAtIndex(index);

        location.at(current.address, current.opcode());
        var before = current.before();
        var after = prepareOutput(current, before);

        var insn = current.insn();
        var opcode = insn.getOpcode();
        switch (opcode) {
            case NOP, GOTO, GOTO_16, GOTO_32 -> { /* nop */ }
            case MOVE, MOVE_FROM16, MOVE_16 -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();

                after.move(current, idst, isrc);
                putValue(current, after, idst);
            }
            case MOVE_WIDE, MOVE_WIDE_FROM16, MOVE_WIDE_16 -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();

                after.moveWide(current, idst, isrc);
                putValue(current, after, idst);
            }
            case MOVE_OBJECT, MOVE_OBJECT_FROM16, MOVE_OBJECT_16 -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();

                after.moveObject(current, idst, isrc);
                putValue(current, after, idst);
            }
            case MOVE_RESULT, MOVE_RESULT_WIDE, MOVE_RESULT_OBJECT -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN1x) insn;
                var idst = tmp.getRegister1();

                var result = current.result;
                var returnType = result.callProto.getReturnType();
                var type = TypeKind.of(returnType);
                if (type == TypeKind.L) {
                    after.putSingle(current, idst, ArrayDepth.of(returnType, result.node));
                } else {
                    after.putSingle(current, idst, type, result.node);
                }
                putValue(current, result.node);
            }
            case MOVE_EXCEPTION -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN1x) insn;
                var idst = tmp.getRegister1();

                var value = current.catchEntry.exceptionValue();
                after.putSingle(current, idst, new ArrayDepth(0, ValueKind.L, value));
                putValue(current, value);
            }
            case RETURN_VOID -> {
                var node = (ReturnVoid) current.node;
                node.setNext(ir.exit());
            }
            case RETURN, RETURN_WIDE, RETURN_OBJECT -> {
                var node = (ReturnValue) current.node;
                var ireg = ((InstructionN1x) insn).getRegister1();

                node.setNext(ir.exit());
                var type = TypeKind.of(ir.callProto().getReturnType());
                node.setValue(before.getChecked(current, type, ireg));
            }
            case CONST_4, CONST_16, CONST, CONST_HIGH16 -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN1i) insn;
                var ireg = tmp.getRegister1();

                var value = tmp.getLiteral();
                if (value == 0) {
                    after.putZero(current, ireg);
                } else {
                    after.putIntConst(current, ints, ireg, value);
                }
                putValue(current, after, ireg);
            }
            case CONST_WIDE_16, CONST_WIDE_32 -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN1i) insn;
                var ireg = tmp.getRegister1();

                after.putLongConst(current, longs, ireg, tmp.getLiteral());
                putValue(current, after, ireg);
            }
            case CONST_WIDE, CONST_WIDE_HIGH16 -> {
                after = copyAfter(current, before);

                var tmp = (InstructionN1l) insn;
                var ireg = tmp.getRegister1();

                after.putLongConst(current, longs, ireg, tmp.getWideLiteral());
                putValue(current, after, ireg);
            }
            case CONST_STRING, CONST_STRING_JUMBO -> {
                var node = (ThrowingIdentity) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ref = (String) tmp.getReference1();
                var ireg = tmp.getRegister1();

                node.setValue(StringConstant.of(ref));
                after.putSingle(current, ireg, new ArrayDepth(0, ValueKind.L, node));
                putValue(current, node);
            }
            case CONST_CLASS -> {
                var node = (ThrowingIdentity) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ref = (TypeId) tmp.getReference1();
                var ireg = tmp.getRegister1();

                node.setValue(TypeConstant.of(ref));
                after.putSingle(current, ireg, new ArrayDepth(0, ValueKind.L, node));
                putValue(current, node);
            }
            case CONST_METHOD_HANDLE -> {
                var node = (ThrowingIdentity) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ref = (MethodHandleId) tmp.getReference1();
                var ireg = tmp.getRegister1();

                node.setValue(MethodHandleConstant.of(ref));
                after.putSingle(current, ireg, new ArrayDepth(0, ValueKind.L, node));
                putValue(current, node);
            }
            case CONST_METHOD_TYPE -> {
                var node = (ThrowingIdentity) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ref = (ProtoId) tmp.getReference1();
                var ireg = tmp.getRegister1();

                node.setValue(MethodTypeConstant.of(ref));
                after.putSingle(current, ireg, new ArrayDepth(0, ValueKind.L, node));
                putValue(current, node);
            }
            case MONITOR_ENTER, MONITOR_EXIT -> {
                var node = (Monitor) current.node;

                var tmp = (InstructionN1x) insn;
                var ireg = tmp.getRegister1();

                var value = before.getOrNull(current, TypeKind.U, ireg);
                if (value == null) value = before
                        .getChecked(current, TypeKind.L, ireg);

                node.setOperation(monitorOperation(opcode));
                node.setObject(value);
            }
            case CHECK_CAST -> {
                var node = (CheckCast) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ireg = tmp.getRegister1();
                var ref = (TypeId) tmp.getReference1();

                node.setTargetType(ref);
                node.setValue(before.getChecked(current, TypeKind.L, ireg));

                after.putSingle(current, ireg, ArrayDepth.of(ref, node));
                putValue(current, node);
            }
            case INSTANCE_OF -> {
                var node = (InstanceOf) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2c) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();
                var ref = (TypeId) tmp.getReference1();

                node.setTargetType(ref);
                node.setValue(before.getChecked(current, TypeKind.L, isrc));

                after.putSingle(current, idst, TypeKind.I, node);
                putValue(current, node);
            }
            case ARRAY_LENGTH -> {
                var node = (ArrayLength) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var idst = tmp.getRegister1();
                var iarr = tmp.getRegister2();

                node.setArray(before.getChecked(current, TypeKind.L, iarr));

                after.putSingle(current, idst, TypeKind.I, node);
                putValue(current, node);
            }
            case NEW_INSTANCE -> {
                var node = (NewInstance) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ireg = tmp.getRegister1();
                var ref = (TypeId) tmp.getReference1();

                node.setInstanceType(ref);

                after.putSingle(current, ireg, TypeKind.U, node);
                putValue(current, node);
            }
            case NEW_ARRAY -> {
                var node = (NewArray) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2c) insn;
                var idst = tmp.getRegister1();
                var isz = tmp.getRegister2();
                var ref = (TypeId) tmp.getReference1();

                node.setArrayType(ref);
                node.setSize(before.getChecked(current, TypeKind.I, isz));

                after.putSingle(current, idst, ArrayDepth.of(ref, node));
                putValue(current, node);
            }
            case FILLED_NEW_ARRAY, FILLED_NEW_ARRAY_RANGE -> {
                var node = (FilledNewArray) current.node;
                node.dropElements();

                var ref = (TypeId) ((SingleReferenceInstruction) insn).getReference1();
                var component = ref.componentType();
                if (component == null) {
                    throw new IRConversionException(String.format(
                            "Array type expected for %s in %s",
                            ref, describe(current)));
                }
                if (component.isWidePrimitive()) {
                    throw new IRConversionException(String.format(
                            "Wide array component %s is not supported for %s in %s",
                            ref, opcode.opname(), describe(current)));
                }
                node.setArrayType(ref);

                var regs = ((VariableRegisterInstruction) insn).getRegisters();
                var type = TypeKind.of(component);
                for (int reg : regs) {
                    node.addElement(before.getChecked(current, type, reg));
                }
            }
            case FILL_ARRAY_DATA -> {
                var node = (FillArrayData) current.node;
                node.dropValues();

                var tmp = (InstructionN1t) insn;
                var ireg = tmp.getRegister1();

                var array = before.getArray(current, ireg);
                var payload = (ArrayPayload) current.payload;
                var component = fillComponent(current, ireg, array, payload);

                node.setComponentKind(component);
                node.setArray(array.obj());
                for (var element : payload.getArrayElements()) {
                    node.addValue(fillValue(component, element));
                }
            }
            case THROW -> {
                var node = (Throw) current.node;

                var tmp = (InstructionN1x) insn;
                var ireg = tmp.getRegister1();

                node.setException(before.getChecked(current, TypeKind.L, ireg));
            }
            case PACKED_SWITCH, SPARSE_SWITCH -> {
                var node = (Switch) current.node;

                var tmp = (InstructionN1t) insn;
                int ireg = tmp.getRegister1();

                node.setKey(before.getChecked(current, TypeKind.I, ireg));
            }
            case CMPL_FLOAT, CMPG_FLOAT, CMPL_DOUBLE,
                 CMPG_DOUBLE, CMP_LONG -> {
                var node = (Cmp) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN3x) insn;
                var idst = tmp.getRegister1();
                var isrc1 = tmp.getRegister2();
                var isrc2 = tmp.getRegister3();

                var op = switch (opcode) {
                    case CMPL_FLOAT -> CmpOp.FCMPL;
                    case CMPG_FLOAT -> CmpOp.FCMPG;
                    case CMPL_DOUBLE -> CmpOp.DCMPL;
                    case CMPG_DOUBLE -> CmpOp.DCMPG;
                    case CMP_LONG -> CmpOp.JCMPS;
                    default -> throw shouldNotReachHere();
                };
                node.setOp(op);
                var kind = op.operandKind();
                node.setLeft(before.getChecked(current, kind, isrc1));
                node.setRight(before.getChecked(current, kind, isrc2));

                after.putSingle(current, idst, TypeKind.I, node);
                putValue(current, node);
            }
            case IF_EQ, IF_NE -> {
                var node = (BranchIf) current.node;

                var tmp = (InstructionN2t) insn;
                var ireg1 = tmp.getRegister1();
                var ireg2 = tmp.getRegister2();

                var info1 = before.slotInfo(current, ireg1);
                var info2 = before.slotInfo(current, ireg2);
                boolean obj = info1 == SlotInfo.LU || info2 == SlotInfo.LU;
                boolean eq = opcode == IF_EQ;

                node.setCondition(conditionOf(obj, eq));
                IRValue value1, value2;
                if (obj) {
                    value1 = before.getOrNull(current, TypeKind.U, ireg1);
                    if (value1 == null) value1 = before
                            .getChecked(current, TypeKind.L, ireg1);
                    value2 = before.getOrNull(current, TypeKind.U, ireg2);
                    if (value2 == null) value2 = before
                            .getChecked(current, TypeKind.L, ireg2);
                } else {
                    value1 = before.getChecked(current, TypeKind.I, ireg1);
                    value2 = before.getChecked(current, TypeKind.I, ireg2);
                }
                node.setOperand1(value1);
                node.setOperand2(value2);
            }
            case IF_LT, IF_GE, IF_GT, IF_LE -> {
                var node = (BranchIf) current.node;

                var tmp = (InstructionN2t) insn;
                var ireg1 = tmp.getRegister1();
                var ireg2 = tmp.getRegister2();

                node.setCondition(intCondition(opcode));
                node.setOperand1(before.getChecked(current, TypeKind.I, ireg1));
                node.setOperand2(before.getChecked(current, TypeKind.I, ireg2));
            }
            case IF_EQZ, IF_NEZ -> {
                var node = (BranchIf) current.node;

                var tmp = (InstructionN1t) insn;
                var ireg = tmp.getRegister1();

                var info = before.slotInfo(current, ireg);
                boolean obj = info == SlotInfo.LU;
                boolean eq = opcode == IF_EQZ;

                node.setCondition(conditionOf(obj, eq));
                IRValue value;
                if (obj) {
                    value = before.getOrNull(current, TypeKind.U, ireg);
                    if (value == null) value = before
                            .getChecked(current, TypeKind.L, ireg);
                } else {
                    value = before.getChecked(current, TypeKind.I, ireg);
                }
                node.setOperand1(value);
                node.setOperand2(obj ? NullConstant.INSTANCE : IntConstant.ZERO);
            }
            case IF_LTZ, IF_GEZ, IF_GTZ, IF_LEZ -> {
                var node = (BranchIf) current.node;

                var tmp = (InstructionN1t) insn;
                var ireg = tmp.getRegister1();

                node.setCondition(intCondition(opcode));
                node.setOperand1(before.getChecked(current, TypeKind.I, ireg));
                node.setOperand2(IntConstant.ZERO);
            }
            case AGET, AGET_WIDE, AGET_OBJECT, AGET_BOOLEAN,
                 AGET_BYTE, AGET_CHAR, AGET_SHORT -> {
                var node = (ArrayGet) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN3x) insn;
                var ival = tmp.getRegister1();
                var iarr = tmp.getRegister2();
                var iidx = tmp.getRegister3();

                var array = before.getArray(current, iarr);
                node.setArray(array.obj());
                node.setIndex(before.getChecked(current, TypeKind.I, iidx));

                if (array.depth() == -1) {
                    ValueKind component = switch (opcode) {
                        case AGET -> ValueKind.I;
                        case AGET_WIDE -> ValueKind.J;
                        case AGET_OBJECT -> ValueKind.L;
                        case AGET_BOOLEAN -> ValueKind.Z;
                        case AGET_BYTE -> ValueKind.B;
                        case AGET_CHAR -> ValueKind.C;
                        case AGET_SHORT -> ValueKind.S;
                        default -> throw shouldNotReachHere();
                    };
                    node.setComponentKind(component);
                    switch (opcode) {
                        case AGET -> after.putAlternatives(current, ival, SlotInfo.IF,
                                IntConstant.ZERO, FloatConstant.ZERO);
                        case AGET_WIDE -> after.putAlternatives(current, ival, SlotInfo.JD,
                                LongConstant.ZERO, DoubleConstant.ZERO);
                        case AGET_OBJECT -> after.putSingle(current, ival,
                                new ArrayDepth(-1, ValueKind.L, NullConstant.INSTANCE));
                        default -> after.putSingle(current, ival,
                                TypeKind.I, IntConstant.ZERO);
                    }
                } else {
                    if (array.depth() == 0) {
                        throw notAnArray(current, iarr, opcode);
                    }
                    var component = array.depth() == 1
                            ? array.component() : ValueKind.L;
                    if (!matchesGet(opcode, component)) {
                        throw arrayKindMismatch(current, iarr, array, opcode);
                    }
                    node.setComponentKind(component);
                    if (opcode == Opcode.AGET_OBJECT) {
                        int depth = array.depth() - 1;
                        var base = depth == 0 ? ValueKind.L : array.component();
                        after.putSingle(current, ival,
                                new ArrayDepth(depth, base, node));
                    } else {
                        after.putSingle(current, ival,
                                component.typeKind(), node);
                    }
                }
                putValue(current, node);
            }
            case APUT, APUT_WIDE, APUT_OBJECT, APUT_BOOLEAN,
                 APUT_BYTE, APUT_CHAR, APUT_SHORT -> {
                var node = (ArrayPut) current.node;

                var tmp = (InstructionN3x) insn;
                var ival = tmp.getRegister1();
                var iarr = tmp.getRegister2();
                var iidx = tmp.getRegister3();

                var array = before.getArray(current, iarr);
                node.setArray(array.obj());
                node.setIndex(before.getChecked(current, TypeKind.I, iidx));

                ValueKind component;
                if (array.depth() == -1) {
                    if (opcode == Opcode.APUT) {
                        component = before.getOrNull(current, TypeKind.F, ival)
                                != null ? ValueKind.F : ValueKind.I;
                    } else if (opcode == Opcode.APUT_WIDE) {
                        component = before.getOrNull(current, TypeKind.D, ival)
                                != null ? ValueKind.D : ValueKind.J;
                    } else {
                        component = switch (opcode) {
                            case APUT_OBJECT -> ValueKind.L;
                            case APUT_BOOLEAN -> ValueKind.Z;
                            case APUT_BYTE -> ValueKind.B;
                            case APUT_CHAR -> ValueKind.C;
                            case APUT_SHORT -> ValueKind.S;
                            default -> throw shouldNotReachHere();
                        };
                    }
                } else {
                    if (array.depth() == 0) {
                        throw notAnArray(current, iarr, opcode);
                    }
                    component = array.depth() == 1
                            ? array.component() : ValueKind.L;
                    if (!matchesPut(opcode, component)) {
                        throw arrayKindMismatch(current, iarr, array, opcode);
                    }
                }
                node.setComponentKind(component);
                IRValue value = opcode == Opcode.APUT_OBJECT
                        ? before.getChecked(current, TypeKind.L, ival)
                        : before.getChecked(current, component.typeKind(), ival);
                node.setValue(value);
            }
            case IGET, IGET_WIDE, IGET_OBJECT, IGET_BOOLEAN,
                 IGET_BYTE, IGET_CHAR, IGET_SHORT -> {
                var node = (InstanceGet) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2c) insn;
                var ival = tmp.getRegister1();
                var iobj = tmp.getRegister2();

                var ref = (FieldId) tmp.getReference1();
                var fieldType = ref.getType();
                var ftype = TypeKind.of(fieldType);

                node.setField(ref);
                node.setObject(before.getChecked(current, TypeKind.L, iobj));

                if (ftype == TypeKind.L) {
                    after.putSingle(current, ival, ArrayDepth.of(fieldType, node));
                } else {
                    after.putSingle(current, ival, ftype, node);
                }
                putValue(current, node);
            }
            case IPUT, IPUT_WIDE, IPUT_OBJECT, IPUT_BOOLEAN,
                 IPUT_BYTE, IPUT_CHAR, IPUT_SHORT -> {
                var node = (InstancePut) current.node;

                var tmp = (InstructionN2c) insn;
                var ival = tmp.getRegister1();
                var iobj = tmp.getRegister2();

                var ref = (FieldId) tmp.getReference1();
                var ftype = TypeKind.of(ref.getType());

                node.setField(ref);
                var obj = before.getOrNull(current, TypeKind.U, iobj);
                if (obj != null) {
                    var thisParameter = ir.hasThis() ? ir.parameters().getFirst() : null;
                    if (!ir.isConstructor() || thisParameter == null
                            || !thisParameter.isThis() || obj != thisParameter) {
                        throw unexpectedUninitializedReceiver(current, ref, iobj);
                    }
                } else {
                    obj = before.getChecked(current, TypeKind.L, iobj);
                }
                node.setObject(obj);
                node.setValue(before.getChecked(current, ftype, ival));
            }
            case SGET, SGET_WIDE, SGET_OBJECT, SGET_BOOLEAN,
                 SGET_BYTE, SGET_CHAR, SGET_SHORT -> {
                var node = (StaticGet) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN1c) insn;
                var ival = tmp.getRegister1();

                var ref = (FieldId) tmp.getReference1();
                var fieldType = ref.getType();
                var ftype = TypeKind.of(fieldType);
                node.setField(ref);

                if (ftype == TypeKind.L) {
                    after.putSingle(current, ival, ArrayDepth.of(fieldType, node));
                } else {
                    after.putSingle(current, ival, ftype, node);
                }
                putValue(current, node);
            }
            case SPUT, SPUT_WIDE, SPUT_OBJECT, SPUT_BOOLEAN,
                 SPUT_BYTE, SPUT_CHAR, SPUT_SHORT -> {
                var node = (StaticPut) current.node;

                var tmp = (InstructionN1c) insn;
                var ival = tmp.getRegister1();

                var ref = (FieldId) tmp.getReference1();
                var ftype = TypeKind.of(ref.getType());

                node.setField(ref);
                node.setValue(before.getChecked(current, ftype, ival));
            }
            case INVOKE_VIRTUAL, INVOKE_SUPER, INVOKE_DIRECT,
                 INVOKE_STATIC, INVOKE_INTERFACE,
                 INVOKE_VIRTUAL_RANGE, INVOKE_SUPER_RANGE, INVOKE_DIRECT_RANGE,
                 INVOKE_STATIC_RANGE, INVOKE_INTERFACE_RANGE -> {
                var node = (Invoke) current.node;
                node.dropArguments();

                var ref = (MethodId) ((SingleReferenceInstruction) insn).getReference1();
                node.setTarget(ref);
                node.setInvokeKind(invokeKind(opcode));

                var isStatic = node.invokeKind() == InvokeKind.STATIC;

                var regs = ((VariableRegisterInstruction) insn).getRegisters();
                var proto = current.callProto;

                int parameterIndex = 0;
                int wordIndex = 0;
                for (var arg : proto.getParameterTypes()) {
                    var isReceiver = !isStatic && parameterIndex == 0;
                    var type = ref.isInstanceInitializer() && isReceiver ?
                            TypeKind.U : TypeKind.of(arg);

                    int reg = regs[wordIndex];
                    var value = before.getChecked(current, type, reg);
                    if (isReceiver) {
                        node.setReceiver(value);
                    } else {
                        node.addArgument(value);
                    }

                    if (type == TypeKind.U) {
                        after = copyAfter(current, before);
                        // Only the normal path sees the initialized aliases.
                        after.replaceUninitialized(current, value, node);
                    }

                    parameterIndex++;
                    wordIndex += arg.getRegisterCount();
                }
            }
            case INVOKE_POLYMORPHIC, INVOKE_POLYMORPHIC_RANGE -> {
                var node = (InvokePolymorphic) current.node;
                node.dropArguments();

                var ref1 = (MethodId) ((SingleReferenceInstruction) insn).getReference1();
                var ref2 = (ProtoId) ((DualReferenceInstruction) insn).getReference2();
                node.setTarget(ref1);
                node.setCallProto(ref2);

                var regs = ((VariableRegisterInstruction) insn).getRegisters();
                var proto = current.callProto;

                int parameterIndex = 0;
                int wordIndex = 0;
                for (var arg : proto.getParameterTypes()) {
                    var isReceiver = parameterIndex == 0;
                    var type = TypeKind.of(arg);

                    int reg = regs[wordIndex];
                    var value = before.getChecked(current, type, reg);
                    if (isReceiver) {
                        node.setReceiver(value);
                    } else {
                        node.addArgument(value);
                    }

                    parameterIndex++;
                    wordIndex += arg.getRegisterCount();
                }
            }
            case INVOKE_CUSTOM, INVOKE_CUSTOM_RANGE -> {
                var node = (InvokeCustom) current.node;
                node.dropArguments();

                var ref = (CallSiteId) ((SingleReferenceInstruction) insn).getReference1();
                node.setCallSite(ref);

                var regs = ((VariableRegisterInstruction) insn).getRegisters();
                var proto = current.callProto;

                int wordIndex = 0;
                for (var arg : proto.getParameterTypes()) {
                    var type = TypeKind.of(arg);

                    int reg = regs[wordIndex];
                    var value = before.getChecked(current, type, reg);
                    node.addArgument(value);

                    wordIndex += arg.getRegisterCount();
                }
            }
            case NEG_INT, NOT_INT, NEG_LONG, NOT_LONG,
                 NEG_FLOAT, NEG_DOUBLE -> {
                var node = (UnaryOperator) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();

                var type = unopType(opcode);
                node.setOp(unop(opcode));
                node.setKind(type);
                node.setOperand1(before.getChecked(current, type, isrc));

                after.putSingle(current, idst, type, node);
                putValue(current, node);
            }
            case INT_TO_LONG, INT_TO_FLOAT, INT_TO_DOUBLE,
                 LONG_TO_INT, LONG_TO_FLOAT, LONG_TO_DOUBLE,
                 FLOAT_TO_INT, FLOAT_TO_LONG, FLOAT_TO_DOUBLE,
                 DOUBLE_TO_INT, DOUBLE_TO_LONG, DOUBLE_TO_FLOAT,
                 INT_TO_BYTE, INT_TO_CHAR, INT_TO_SHORT -> {
                var node = (Convert) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();

                var cnv = conversion(opcode);

                node.setOp(cnv);
                node.setOperand1(before.getChecked(current, cnv.sourceKind(), isrc));

                after.putSingle(current, idst, cnv.resultKind(), node);
                putValue(current, node);
            }
            case ADD_INT, SUB_INT, MUL_INT, DIV_INT,
                 REM_INT, AND_INT, OR_INT, XOR_INT,
                 SHL_INT, SHR_INT, USHR_INT,
                 ADD_LONG, SUB_LONG, MUL_LONG, DIV_LONG,
                 REM_LONG, AND_LONG, OR_LONG, XOR_LONG,
                 SHL_LONG, SHR_LONG, USHR_LONG,
                 ADD_FLOAT, SUB_FLOAT, MUL_FLOAT,
                 DIV_FLOAT, REM_FLOAT,
                 ADD_DOUBLE, SUB_DOUBLE, MUL_DOUBLE,
                 DIV_DOUBLE, REM_DOUBLE -> {
                var node = (BinaryOperator) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN3x) insn;
                var idst = tmp.getRegister1();
                var isrc1 = tmp.getRegister2();
                var isrc2 = tmp.getRegister3();

                var op = binop(opcode);
                var type = binopType(opcode);
                node.setOp(op);
                node.setKind(type);
                node.setLeft(before.getChecked(current, type, isrc1));
                node.setRight(before.getChecked(current,
                        binopRightType(op, type), isrc2));

                after.putSingle(current, idst, type, node);
                putValue(current, node);
            }
            case ADD_INT_2ADDR, SUB_INT_2ADDR, MUL_INT_2ADDR,
                 DIV_INT_2ADDR, REM_INT_2ADDR, AND_INT_2ADDR,
                 OR_INT_2ADDR, XOR_INT_2ADDR, SHL_INT_2ADDR,
                 SHR_INT_2ADDR, USHR_INT_2ADDR,
                 ADD_LONG_2ADDR, SUB_LONG_2ADDR, MUL_LONG_2ADDR,
                 DIV_LONG_2ADDR, REM_LONG_2ADDR, AND_LONG_2ADDR,
                 OR_LONG_2ADDR, XOR_LONG_2ADDR, SHL_LONG_2ADDR,
                 SHR_LONG_2ADDR, USHR_LONG_2ADDR,
                 ADD_FLOAT_2ADDR, SUB_FLOAT_2ADDR, MUL_FLOAT_2ADDR,
                 DIV_FLOAT_2ADDR, REM_FLOAT_2ADDR,
                 ADD_DOUBLE_2ADDR, SUB_DOUBLE_2ADDR, MUL_DOUBLE_2ADDR,
                 DIV_DOUBLE_2ADDR, REM_DOUBLE_2ADDR -> {
                var node = (BinaryOperator) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2x) insn;
                var destination = tmp.getRegister1();
                var isrc2 = tmp.getRegister2();

                var op = binop(opcode);
                var type = binopType(opcode);
                node.setOp(op);
                node.setKind(type);
                node.setLeft(before.getChecked(current, type, destination));
                node.setRight(before.getChecked(current,
                        binopRightType(op, type), isrc2));

                after.putSingle(current, destination, type, node);
                putValue(current, node);
            }
            case ADD_INT_LIT16, RSUB_INT, MUL_INT_LIT16, DIV_INT_LIT16,
                 REM_INT_LIT16, AND_INT_LIT16, OR_INT_LIT16, XOR_INT_LIT16,
                 ADD_INT_LIT8, RSUB_INT_LIT8, MUL_INT_LIT8, DIV_INT_LIT8,
                 REM_INT_LIT8, AND_INT_LIT8, OR_INT_LIT8, XOR_INT_LIT8,
                 SHL_INT_LIT8, SHR_INT_LIT8, USHR_INT_LIT8 -> {
                var node = (BinaryOperator) current.node;
                after = copyAfter(current, before);

                var tmp = (InstructionN2i) insn;
                var idst = tmp.getRegister1();
                var isrc = tmp.getRegister2();
                var lit = tmp.getLiteral();

                node.setOp(binop(opcode));
                node.setKind(TypeKind.I);

                if (opcode == RSUB_INT || opcode == RSUB_INT_LIT8) {
                    node.setRight(before.getChecked(current, TypeKind.I, isrc));
                    node.setLeft(IntConstant.of(lit));
                } else {
                    node.setLeft(before.getChecked(current, TypeKind.I, isrc));
                    node.setRight(IntConstant.of(lit));
                }

                after.putSingle(current, idst, TypeKind.I, node);
                putValue(current, node);
            }
            default -> throw shouldNotReachHere();
        }

        for (var edge : current.out) {
            var target = graph.positionAtIndex(edge.to());
            location.stage = Stage.MERGE;
            location.target(target.address, edge.kind());
            location.register = -1;
            var transition = DexGraphLinker.edge(current, edge.kind());
            // If this is a transition to a catch handler, then
            // the registers in the state before execution of
            // the current instruction are placed there
            var line = edge.isCatch() ? before : after;
            if (joins.accept(target, transition, line)) todo.set(target.index);
            location.stage = Stage.DATAFLOW;
        }
    }

    private static RuntimeException notAnArray(
            Position current, int reg, Opcode opcode) {
        return new IRConversionException(String.format(
                "Register v%s holds a non-array reference as array operand of %s in %s",
                reg, opcode.opname(), describe(current)));
    }

    private static RuntimeException arrayKindMismatch(
            Position current, int reg, ArrayDepth array, Opcode opcode) {
        return new IRConversionException(String.format(
                "Register v%s holds an array of depth %s with component %s incompatible with %s in %s",
                reg, array.depth(), array.component(), opcode.opname(), describe(current)));
    }

    private static boolean matchesGet(Opcode opcode, ValueKind component) {
        return switch (opcode) {
            case AGET -> component == ValueKind.I || component == ValueKind.F;
            case AGET_WIDE -> component == ValueKind.J || component == ValueKind.D;
            case AGET_OBJECT -> component == ValueKind.L;
            case AGET_BOOLEAN -> component == ValueKind.Z;
            case AGET_BYTE -> component == ValueKind.B;
            case AGET_CHAR -> component == ValueKind.C;
            case AGET_SHORT -> component == ValueKind.S;
            default -> false;
        };
    }

    private static boolean matchesPut(Opcode opcode, ValueKind component) {
        return switch (opcode) {
            case APUT -> component == ValueKind.I || component == ValueKind.F;
            case APUT_WIDE -> component == ValueKind.J || component == ValueKind.D;
            case APUT_OBJECT -> component == ValueKind.L;
            case APUT_BOOLEAN -> component == ValueKind.Z;
            case APUT_BYTE -> component == ValueKind.B;
            case APUT_CHAR -> component == ValueKind.C;
            case APUT_SHORT -> component == ValueKind.S;
            default -> false;
        };
    }

    private static ValueKind fillComponent(
            Position current, int reg, ArrayDepth array, ArrayPayload payload) {
        int width = payload.getElementWidth();
        if (array.depth() == -1) {
            return switch (width) {
                case 1 -> ValueKind.B;
                case 2 -> ValueKind.S;
                case 4 -> ValueKind.I;
                case 8 -> ValueKind.J;
                default -> throw shouldNotReachHere();
            };
        }
        if (array.depth() == 0) {
            throw notAnArray(current, reg, Opcode.FILL_ARRAY_DATA);
        }
        var component = array.depth() == 1 ? array.component() : ValueKind.L;
        if (component == ValueKind.L) {
            throw new IRConversionException(String.format(
                    "Register v%s holds an array of references that cannot be filled in %s",
                    reg, describe(current)));
        }
        if (fillWidth(component) != width) {
            throw new IRConversionException(String.format(
                    "Array-data width %s does not match the component %s of register v%s in %s",
                    width, component, reg, describe(current)));
        }
        return component;
    }

    private static int fillWidth(ValueKind component) {
        return switch (component) {
            case Z, B -> 1;
            case S, C -> 2;
            case I, F -> 4;
            case J, D -> 8;
            case L -> throw shouldNotReachHere();
        };
    }

    private static IRValue fillValue(ValueKind component, Number element) {
        return switch (component) {
            case Z, B, S, C, I -> IntConstant.of(element.intValue());
            case F -> FloatConstant.ofInt(element.intValue());
            case J -> LongConstant.of(element.longValue());
            case D -> DoubleConstant.ofLong(element.longValue());
            case L -> throw shouldNotReachHere();
        };
    }

}
