package com.v7878.dex.ir.analysis;

import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.TypeId;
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
import com.v7878.dex.ir.code.IRInstruction;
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
import com.v7878.dex.ir.code.MethodEntry;
import com.v7878.dex.ir.code.MethodExit;
import com.v7878.dex.ir.code.MethodHandleConstant;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.TypeConstant;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.MonitorOp;
import com.v7878.dex.ir.code.enums.UnOp;
import com.v7878.dex.ir.code.enums.ValueKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * An immutable, conservative summary of one instruction's runtime and non-runtime effects.
 * <p>
 * Runtime effects are derived from instruction structure and constant operands. Heap accesses
 * retain their SSA keys, class resolution is distinct from class initialization, and monitor
 * operations retain their synchronization direction. A fresh result is available only after
 * normal completion. No graph or value recursion is performed.
 * <p>
 * Structural presence, debug instructions, and survival requirements are separate from runtime
 * effects. Requirements retain their order and duplicates. An incomplete or unrecognized
 * instruction receives a fail-open summary marked with {@link Flag#UNKNOWN}.
 */
public final class Effects {
    private static final TypeId ARITHMETIC_EXCEPTION =
            TypeId.of("Ljava/lang/ArithmeticException;");
    private static final TypeId NULL_POINTER_EXCEPTION =
            TypeId.of("Ljava/lang/NullPointerException;");
    private static final TypeId NEGATIVE_ARRAY_SIZE_EXCEPTION =
            TypeId.of("Ljava/lang/NegativeArraySizeException;");
    private static final TypeId ARRAY_INDEX_OUT_OF_BOUNDS_EXCEPTION =
            TypeId.of("Ljava/lang/ArrayIndexOutOfBoundsException;");
    private static final TypeId ARRAY_STORE_EXCEPTION =
            TypeId.of("Ljava/lang/ArrayStoreException;");
    private static final TypeId CLASS_CAST_EXCEPTION =
            TypeId.of("Ljava/lang/ClassCastException;");
    private static final TypeId ILLEGAL_MONITOR_STATE_EXCEPTION =
            TypeId.of("Ljava/lang/IllegalMonitorStateException;");

    private static final ThrowInfo NO_THROW = new ThrowInfo(List.of(), false);
    private static final ThrowInfo UNKNOWN_THROW = new ThrowInfo(List.of(), true);

    /**
     * Whether execution can reach the instruction's normal successor.
     */
    public enum NormalCompletion {
        ALWAYS, MAYBE, NEVER
    }

    /**
     * Independent runtime dimensions. Except for fresh identity, a flag denotes a possible
     * effect; fresh identity guarantees a distinct result on normal completion.
     */
    public enum Flag {
        ALLOCATION,
        FRESH_IDENTITY,
        CLASS_RESOLUTION,
        CLASS_INITIALIZATION,
        SYNCHRONIZATION_ACQUIRE,
        SYNCHRONIZATION_RELEASE,
        SYNCHRONIZATION_OPAQUE,
        INVOKE,
        RECEIVER_INITIALIZATION,
        EXPLICIT_CONTROL,
        MAY_NOT_TERMINATE,
        UNKNOWN
    }

    /**
     * Debug instruction roles. Survival requirements and structural presence are exposed
     * separately on {@link Effects}.
     */
    public enum DebugKind {
        NONE, SOURCE_POSITION, LOCAL_DEFINITION, LOCAL_WRITE
    }

    /**
     * A keyed abstract heap location. {@link Unknown#INSTANCE} subsumes every location.
     * SSA operands are retained as graph values; these objects do not themselves prove aliasing.
     */
    public sealed interface Access {
        enum Kind {
            ARRAY_ELEMENT,
            ARRAY_ELEMENTS,
            ARRAY_LENGTH,
            INSTANCE_FIELD,
            STATIC_FIELD,
            CLASS_STATE,
            REFERENCE_CONSTANT,
            MONITOR_STATE,
            UNKNOWN
        }

        Kind kind();

        record ArrayElement(IRValue array, IRValue index,
                            ValueKind component) implements Access {
            public ArrayElement {
                Objects.requireNonNull(array);
                Objects.requireNonNull(index);
                Objects.requireNonNull(component);
            }

            @Override
            public Kind kind() {
                return Kind.ARRAY_ELEMENT;
            }
        }

        record ArrayElements(IRValue array, ValueKind component) implements Access {
            public ArrayElements {
                Objects.requireNonNull(array);
                Objects.requireNonNull(component);
            }

            @Override
            public Kind kind() {
                return Kind.ARRAY_ELEMENTS;
            }
        }

        record ArrayLength(IRValue array) implements Access {
            public ArrayLength {
                Objects.requireNonNull(array);
            }

            @Override
            public Kind kind() {
                return Kind.ARRAY_LENGTH;
            }
        }

        record InstanceField(IRValue object, FieldId field) implements Access {
            public InstanceField {
                Objects.requireNonNull(object);
                Objects.requireNonNull(field);
            }

            @Override
            public Kind kind() {
                return Kind.INSTANCE_FIELD;
            }
        }

        record StaticField(FieldId field) implements Access {
            public StaticField {
                Objects.requireNonNull(field);
            }

            @Override
            public Kind kind() {
                return Kind.STATIC_FIELD;
            }
        }

        record ClassState(TypeId type) implements Access {
            public ClassState {
                Objects.requireNonNull(type);
            }

            @Override
            public Kind kind() {
                return Kind.CLASS_STATE;
            }
        }

        record ReferenceConstant(IRValue constant) implements Access {
            public ReferenceConstant {
                Objects.requireNonNull(constant);
            }

            @Override
            public Kind kind() {
                return Kind.REFERENCE_CONSTANT;
            }
        }

        record MonitorState(IRValue object) implements Access {
            public MonitorState {
                Objects.requireNonNull(object);
            }

            @Override
            public Kind kind() {
                return Kind.MONITOR_STATE;
            }
        }

        enum Unknown implements Access {
            INSTANCE;

            @Override
            public Kind kind() {
                return Kind.UNKNOWN;
            }
        }
    }

    /**
     * Possible thrown upper bounds, plus whether some thrown type is unknown. A descriptor is
     * an upper bound, not an exact runtime exception class.
     */
    public record ThrowInfo(List<TypeId> thrownUpperBounds,
                            boolean unknownThrownType) {
        public ThrowInfo {
            thrownUpperBounds = List.copyOf(thrownUpperBounds);
        }
    }

    private final Set<Flag> flags;
    private final List<Access> reads;
    private final List<Access> writes;
    private final NormalCompletion normalCompletion;
    private final ThrowInfo throwInfo;
    private final IRValue initializedReceiver;
    private final boolean structural;
    private final DebugKind debugKind;
    private final List<IRValue> survivalRequirements;

    private Effects(Builder builder) {
        flags = Collections.unmodifiableSet(builder.flags.clone());
        reads = List.copyOf(builder.reads);
        writes = List.copyOf(builder.writes);
        normalCompletion = builder.normalCompletion;
        throwInfo = builder.throwInfo;
        initializedReceiver = builder.initializedReceiver;
        structural = builder.structural;
        debugKind = builder.debugKind;
        survivalRequirements = List.copyOf(builder.survivalRequirements);
    }

    /**
     * Classifies one instruction without consulting program-point facts.
     */
    public static Effects of(IRInstruction instruction) {
        Objects.requireNonNull(instruction);
        var builder = new Builder(instruction);
        classify(instruction, builder);
        return new Effects(builder);
    }

    public Set<Flag> flags() {
        return flags;
    }

    public boolean has(Flag flag) {
        return flags.contains(Objects.requireNonNull(flag));
    }

    /**
     * Ordered possible abstract heap reads. Unknown memory may coexist with keyed accesses.
     */
    public List<Access> reads() {
        return reads;
    }

    /**
     * Ordered possible abstract heap writes. Monitor state does not replace synchronization flags.
     */
    public List<Access> writes() {
        return writes;
    }

    public boolean mayRead() {
        return !reads.isEmpty();
    }

    public boolean mayWrite() {
        return !writes.isEmpty();
    }

    public NormalCompletion normalCompletion() {
        return normalCompletion;
    }

    public ThrowInfo throwInfo() {
        return throwInfo;
    }

    /**
     * The receiver initialized by a constructor on normal completion, or {@code null} when
     * there is no known receiver. The constructor instruction itself is the initialized SSA result.
     */
    public IRValue initializedReceiver() {
        return initializedReceiver;
    }

    /**
     * Whether this node has non-runtime structural presence that must be considered by removal.
     */
    public boolean structural() {
        return structural;
    }

    public DebugKind debugKind() {
        return debugKind;
    }

    /**
     * Survival uses at this node, separate from operands and all runtime effects.
     */
    public List<IRValue> survivalRequirements() {
        return survivalRequirements;
    }

    private static void classify(IRInstruction instruction, Builder out) {
        if (instruction instanceof MethodExit) {
            out.flag(Flag.EXPLICIT_CONTROL);
            out.normal(NormalCompletion.NEVER);
            return;
        }
        if (instruction instanceof ReturnVoid) {
            out.flag(Flag.EXPLICIT_CONTROL);
            return;
        }
        if (instruction instanceof MethodEntry || instruction instanceof PhiCollector
                || instruction instanceof Nop || instruction instanceof SourcePosition
                || instruction instanceof DefineLocal) {
            return;
        }
        switch (instruction) {
            case BinaryOperator value -> classifyBinary(value, out);
            case UnaryOperator value -> classifyUnary(value, out);
            case Convert value -> classifyConvert(value, out);
            case Cmp value -> classifyCmp(value, out);
            case ArrayLength value -> classifyArrayLength(value, out);
            case ArrayGet value -> classifyArrayGet(value, out);
            case ArrayPut value -> classifyArrayPut(value, out);
            case FillArrayData value -> classifyFillArrayData(value, out);
            case InstanceGet value -> classifyInstanceGet(value, out);
            case InstancePut value -> classifyInstancePut(value, out);
            case StaticGet value -> classifyStaticGet(value, out);
            case StaticPut value -> classifyStaticPut(value, out);
            case NewInstance value -> classifyNewInstance(value, out);
            case NewArray value -> classifyNewArray(value, out);
            case FilledNewArray value -> classifyFilledNewArray(value, out);
            case CheckCast value -> classifyCheckCast(value, out);
            case InstanceOf value -> classifyInstanceOf(value, out);
            case Monitor value -> classifyMonitor(value, out);
            case ThrowingIdentity value -> classifyThrowingIdentity(value, out);
            case Invoke value -> classifyInvoke(value, out);
            case InvokePolymorphic value -> classifyInvokePolymorphic(value, out);
            case InvokeCustom value -> classifyInvokeCustom(value, out);
            case Throw value -> classifyThrow(value, out);
            case BranchIf value -> classifyBranch(value, out);
            case Switch value -> classifySwitch(value, out);
            case ReturnValue value -> classifyReturn(value, out);
            case LocalPut value -> classifyLocalPut(value, out);
            default -> out.unknown();
        }
    }

    private static void classifyBinary(BinaryOperator value, Builder out) {
        if (!validBinary(value)) {
            out.unknown();
            return;
        }
        if (!value.canThrow()) {
            return;
        }
        Boolean zero = switch (value.kind()) {
            case I -> value.right() instanceof IntConstant divisor
                    ? divisor.value() == 0 : null;
            case J -> value.right() instanceof LongConstant divisor
                    ? divisor.value() == 0 : null;
            default -> null;
        };
        if (zero == null) {
            out.normal(NormalCompletion.MAYBE);
            out.thrown(knownThrow(ARITHMETIC_EXCEPTION));
        } else if (zero) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(ARITHMETIC_EXCEPTION));
        }
    }

    private static void classifyUnary(UnaryOperator value, Builder out) {
        var op = value.op();
        var kind = value.kind();
        boolean valid = op != null && value(value.operand1(), kind)
                && switch (kind) {
            case I, J -> true;
            case F, D -> op == UnOp.NEG;
            default -> false;
        };
        if (!valid) {
            out.unknown();
        }
    }

    private static void classifyConvert(Convert value, Builder out) {
        if (value.op() == null
                || !value(value.operand1(), value.op().sourceKind())) {
            out.unknown();
        }
    }

    private static void classifyCmp(Cmp value, Builder out) {
        if (value.op() == null
                || !value(value.left(), value.op().operandKind())
                || !value(value.right(), value.op().operandKind())) {
            out.unknown();
        }
    }

    private static void classifyArrayLength(ArrayLength value, Builder out) {
        if (!value(value.array(), TypeKind.L)) {
            out.unknown();
            return;
        }
        if (isNull(value.array())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        out.read(new Access.ArrayLength(value.array()));
        out.normal(NormalCompletion.MAYBE);
        out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
    }

    private static void classifyArrayGet(ArrayGet value, Builder out) {
        if (!validArrayIndex(value.componentKind(), value.array(), value.index())) {
            out.unknown();
            return;
        }
        if (isNull(value.array())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        out.read(new Access.ArrayElement(value.array(), value.index(),
                value.componentKind()));
        out.normal(NormalCompletion.MAYBE);
        out.thrown(knownThrow(NULL_POINTER_EXCEPTION,
                ARRAY_INDEX_OUT_OF_BOUNDS_EXCEPTION));
    }

    private static void classifyArrayPut(ArrayPut value, Builder out) {
        if (!validArrayIndex(value.componentKind(), value.array(), value.index())
                || !storedValue(value.componentKind(), value.value())) {
            out.unknown();
            return;
        }
        if (isNull(value.array())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        out.write(new Access.ArrayElement(value.array(), value.index(),
                value.componentKind()));
        out.normal(NormalCompletion.MAYBE);
        out.thrown(value.componentKind() == ValueKind.L
                ? knownThrow(NULL_POINTER_EXCEPTION, ARRAY_INDEX_OUT_OF_BOUNDS_EXCEPTION,
                ARRAY_STORE_EXCEPTION)
                : knownThrow(NULL_POINTER_EXCEPTION,
                ARRAY_INDEX_OUT_OF_BOUNDS_EXCEPTION));
    }

    private static void classifyFillArrayData(FillArrayData value, Builder out) {
        if (value.componentKind() == null || value.componentKind() == ValueKind.L
                || !value(value.array(), TypeKind.L)) {
            out.unknown();
            return;
        }
        for (var element : value.values()) {
            boolean valid = switch (value.componentKind()) {
                case Z, B, S, C, I -> element instanceof IntConstant;
                case F -> element instanceof FloatConstant;
                case J -> element instanceof LongConstant;
                case D -> element instanceof DoubleConstant;
                case L -> false;
            };
            if (!valid) {
                out.unknown();
                return;
            }
        }
        if (isNull(value.array())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        out.write(new Access.ArrayElements(value.array(), value.componentKind()));
        out.normal(NormalCompletion.MAYBE);
        out.thrown(knownThrow(NULL_POINTER_EXCEPTION,
                ARRAY_INDEX_OUT_OF_BOUNDS_EXCEPTION));
    }

    private static void classifyInstanceGet(InstanceGet value, Builder out) {
        if (value.field() == null || !value(value.object(), TypeKind.L)) {
            out.unknown();
            return;
        }
        resolve(value.field().getDeclaringClass(), out);
        if (isNull(value.object())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(new ThrowInfo(List.of(NULL_POINTER_EXCEPTION), true));
            return;
        }
        out.flag(Flag.SYNCHRONIZATION_ACQUIRE);
        out.read(new Access.InstanceField(value.object(), value.field()));
        out.normal(NormalCompletion.MAYBE);
        out.thrown(new ThrowInfo(List.of(NULL_POINTER_EXCEPTION), true));
    }

    private static void classifyInstancePut(InstancePut value, Builder out) {
        if (value.field() == null || !value(value.object(), TypeKind.L)
                || !value(value.value(), TypeKind.of(value.field().getType()))) {
            out.unknown();
            return;
        }
        resolve(value.field().getDeclaringClass(), out);
        if (isNull(value.object())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(new ThrowInfo(List.of(NULL_POINTER_EXCEPTION), true));
            return;
        }
        out.flag(Flag.SYNCHRONIZATION_RELEASE);
        out.write(new Access.InstanceField(value.object(), value.field()));
        out.normal(NormalCompletion.MAYBE);
        out.thrown(new ThrowInfo(List.of(NULL_POINTER_EXCEPTION), true));
    }

    private static void classifyStaticGet(StaticGet value, Builder out) {
        if (value.field() == null) {
            out.unknown();
            return;
        }
        var owner = value.field().getDeclaringClass();
        out.flag(Flag.SYNCHRONIZATION_ACQUIRE);
        out.read(new Access.StaticField(value.field()));
        opaqueClassInitialization(owner, out);
    }

    private static void classifyStaticPut(StaticPut value, Builder out) {
        if (value.field() == null
                || !value(value.value(), TypeKind.of(value.field().getType()))) {
            out.unknown();
            return;
        }
        var owner = value.field().getDeclaringClass();
        out.flag(Flag.SYNCHRONIZATION_RELEASE);
        out.write(new Access.StaticField(value.field()));
        opaqueClassInitialization(owner, out);
    }

    private static void classifyNewInstance(NewInstance value, Builder out) {
        var type = value.instanceType();
        if (type == null || !type.isReference() || type.isArray()) {
            out.unknown();
            return;
        }
        out.flags(Flag.ALLOCATION, Flag.FRESH_IDENTITY);
        opaqueClassInitialization(type, out);
    }

    private static void classifyNewArray(NewArray value, Builder out) {
        var type = value.arrayType();
        if (type == null || !type.isArray() || !value(value.size(), TypeKind.I)) {
            out.unknown();
            return;
        }
        resolve(type, out);
        if (value.size() instanceof IntConstant size && size.value() < 0) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NEGATIVE_ARRAY_SIZE_EXCEPTION));
            return;
        }
        out.flags(Flag.ALLOCATION, Flag.FRESH_IDENTITY);
        out.normal(NormalCompletion.MAYBE);
        out.thrown(value.size() instanceof IntConstant
                ? UNKNOWN_THROW
                : new ThrowInfo(List.of(NEGATIVE_ARRAY_SIZE_EXCEPTION), true));
    }

    private static void classifyFilledNewArray(FilledNewArray value, Builder out) {
        var type = value.arrayType();
        if (type == null || !type.isArray()) {
            out.unknown();
            return;
        }
        var component = TypeKind.of(type.componentType());
        for (var element : value.elements()) {
            if (!value(element, component)) {
                out.unknown();
                return;
            }
        }
        resolve(type, out);
        out.flags(Flag.ALLOCATION, Flag.FRESH_IDENTITY);
        out.normal(NormalCompletion.MAYBE);
        out.thrown(UNKNOWN_THROW);
    }

    private static void classifyCheckCast(CheckCast value, Builder out) {
        if (!validTypeCheck(value.targetType(), value.value())) {
            out.unknown();
            return;
        }
        resolve(value.targetType(), out);
        out.normal(NormalCompletion.MAYBE);
        out.thrown(new ThrowInfo(List.of(CLASS_CAST_EXCEPTION), true));
    }

    private static void classifyInstanceOf(InstanceOf value, Builder out) {
        if (!validTypeCheck(value.targetType(), value.value())) {
            out.unknown();
            return;
        }
        resolve(value.targetType(), out);
        out.normal(NormalCompletion.MAYBE);
        out.thrown(UNKNOWN_THROW);
    }

    private static void classifyMonitor(Monitor value, Builder out) {
        if (value.operation() == null || !value(value.object(), TypeKind.L)) {
            out.unknown();
            return;
        }
        if (isNull(value.object())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        out.write(new Access.MonitorState(value.object()));
        if (value.operation() == MonitorOp.ENTER) {
            out.flags(Flag.SYNCHRONIZATION_ACQUIRE, Flag.MAY_NOT_TERMINATE);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
        } else {
            out.flag(Flag.SYNCHRONIZATION_RELEASE);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION,
                    ILLEGAL_MONITOR_STATE_EXCEPTION));
        }
        out.normal(NormalCompletion.MAYBE);
    }

    private static void classifyThrowingIdentity(ThrowingIdentity value, Builder out) {
        if (!value(value.value(), TypeKind.L)) {
            out.unknown();
            return;
        }
        out.flags(Flag.ALLOCATION, Flag.CLASS_RESOLUTION);
        var cache = new Access.ReferenceConstant(value.value());
        out.read(cache);
        out.write(cache);
        switch (value.value()) {
            case TypeConstant constant -> out.read(new Access.ClassState(constant.value()));
            case MethodHandleConstant constant -> out.read(new Access.ClassState(
                    constant.value().getMember().getDeclaringClass()));
            default -> { /* no additional class-state read */ }
        }
        out.normal(NormalCompletion.MAYBE);
        out.thrown(UNKNOWN_THROW);
    }

    private static void classifyInvoke(Invoke value, Builder out) {
        out.flag(Flag.INVOKE);
        if (!validInvoke(value)) {
            out.unknown();
            return;
        }
        if (value.invokeKind() != InvokeKind.STATIC && isNull(value.receiver())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        opaqueCall(value.target().getDeclaringClass(), out);
        if (value.invokeKind() == InvokeKind.DIRECT
                && value.target().isInstanceInitializer()) {
            out.flag(Flag.RECEIVER_INITIALIZATION);
            out.initializedReceiver(value.receiver());
        }
    }

    private static void classifyInvokePolymorphic(InvokePolymorphic value, Builder out) {
        out.flag(Flag.INVOKE);
        if (!validInvoke(value)) {
            out.unknown();
            return;
        }
        if (isNull(value.receiver())) {
            out.normal(NormalCompletion.NEVER);
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        opaqueCall(value.target().getDeclaringClass(), out);
    }

    private static void classifyInvokeCustom(InvokeCustom value, Builder out) {
        out.flag(Flag.INVOKE);
        if (!validInvoke(value)) {
            out.unknown();
            return;
        }
        opaqueCall(null, out);
    }

    private static void classifyThrow(Throw value, Builder out) {
        out.flags(Flag.EXPLICIT_CONTROL);
        out.normal(NormalCompletion.NEVER);
        if (!value(value.exception(), TypeKind.L)) {
            out.unknown();
            return;
        }
        if (isNull(value.exception())) {
            out.thrown(knownThrow(NULL_POINTER_EXCEPTION));
            return;
        }
        var upperBound = staticReferenceType(value.owner(), value.exception());
        out.thrown(upperBound == null ? UNKNOWN_THROW : knownThrow(upperBound));
    }

    private static void classifyBranch(BranchIf value, Builder out) {
        var condition = value.condition();
        if (condition == null) {
            out.unknown();
            return;
        }
        var kind = condition.isObject() ? TypeKind.L : TypeKind.I;
        if (!value(value.left(), kind) || !value(value.right(), kind)) {
            out.unknown();
            return;
        }
        out.flag(Flag.EXPLICIT_CONTROL);
    }

    private static void classifySwitch(Switch value, Builder out) {
        if (!value(value.key(), TypeKind.I)) {
            out.unknown();
            return;
        }
        out.flag(Flag.EXPLICIT_CONTROL);
    }

    private static void classifyReturn(ReturnValue value, Builder out) {
        if (value.value() == null) {
            out.unknown();
            return;
        }
        out.flag(Flag.EXPLICIT_CONTROL);
    }

    private static void classifyLocalPut(LocalPut value, Builder out) {
        if (value.operand1() == null || value.operand2() == null) {
            out.unknown();
        }
    }

    private static boolean validBinary(BinaryOperator value) {
        var op = value.op();
        if (op == null) {
            return false;
        }
        return switch (value.kind()) {
            case I -> value(value.left(), TypeKind.I)
                    && value(value.right(), TypeKind.I);
            case J -> value(value.left(), TypeKind.J)
                    && value(value.right(), isShift(op) ? TypeKind.I : TypeKind.J);
            case F, D -> floatingOperation(op)
                    && value(value.left(), value.kind())
                    && value(value.right(), value.kind());
            default -> false;
        };
    }

    private static boolean floatingOperation(BinOp op) {
        return switch (op) {
            case ADD, SUB, MUL, DIV, REM -> true;
            default -> false;
        };
    }

    private static boolean isShift(BinOp op) {
        return op == BinOp.SHL || op == BinOp.SHR || op == BinOp.USHR;
    }

    private static boolean validArrayIndex(ValueKind component, IRValue array,
                                           IRValue index) {
        return component != null && value(array, TypeKind.L)
                && value(index, TypeKind.I);
    }

    private static boolean storedValue(ValueKind component, IRValue value) {
        return value(value, component.typeKind());
    }

    private static boolean validTypeCheck(TypeId target, IRValue value) {
        return target != null && target.isReference() && value(value, TypeKind.L);
    }

    private static boolean validInvoke(Invoke value) {
        if (value.invokeKind() == null || value.target() == null) {
            return false;
        }
        if (value.invokeKind() == InvokeKind.STATIC) {
            return value.receiver() == null
                    && arguments(value.arguments(), value.target());
        }
        if (value.receiver() == null
                || !arguments(value.arguments(), value.target())) {
            return false;
        }
        boolean constructor = value.invokeKind() == InvokeKind.DIRECT
                && value.target().isInstanceInitializer();
        return value.receiver().kind() == (constructor ? TypeKind.U : TypeKind.L);
    }

    private static boolean validInvoke(InvokePolymorphic value) {
        return value.target() != null && value.callProto() != null
                && value(value.receiver(), TypeKind.L)
                && arguments(value.arguments(), value.callProto().getParameterTypes());
    }

    private static boolean validInvoke(InvokeCustom value) {
        CallSiteId site = value.callSite();
        return site != null && arguments(value.arguments(),
                site.getMethodProto().getParameterTypes());
    }

    private static boolean arguments(List<IRValue> arguments, MethodId target) {
        return arguments(arguments, target.getParameterTypes());
    }

    private static boolean arguments(List<IRValue> arguments, List<TypeId> parameters) {
        if (arguments.size() != parameters.size()) {
            return false;
        }
        for (int i = 0; i < arguments.size(); i++) {
            if (!value(arguments.get(i), TypeKind.of(parameters.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private static TypeId staticReferenceType(IRMethod method, IRValue value) {
        return switch (value) {
            case Parameter parameter -> declaredParameterType(method, parameter);
            case CheckCast cast -> {
                var target = cast.targetType();
                yield target != null && target.isReference() ? target : null;
            }
            default -> null;
        };
    }

    private static TypeId declaredParameterType(IRMethod method, Parameter parameter) {
        int index = parameter.index();
        var parameters = method.parameters();
        if (index < 0 || index >= parameters.size()
                || parameters.get(index) != parameter
                || parameter.kind() != TypeKind.L) {
            return null;
        }
        var declared = method.callProto().getParameterTypes().get(index);
        return declared.isReference() ? declared : null;
    }

    private static void resolve(TypeId type, Builder out) {
        out.flag(Flag.CLASS_RESOLUTION);
        out.read(new Access.ClassState(type));
    }

    private static void opaqueClassInitialization(TypeId type, Builder out) {
        out.flags(Flag.CLASS_RESOLUTION, Flag.CLASS_INITIALIZATION,
                Flag.ALLOCATION, Flag.SYNCHRONIZATION_ACQUIRE,
                Flag.SYNCHRONIZATION_RELEASE, Flag.SYNCHRONIZATION_OPAQUE,
                Flag.MAY_NOT_TERMINATE);
        out.read(new Access.ClassState(type));
        out.write(new Access.ClassState(type));
        out.read(Access.Unknown.INSTANCE);
        out.write(Access.Unknown.INSTANCE);
        out.normal(NormalCompletion.MAYBE);
        out.thrown(UNKNOWN_THROW);
    }

    private static void opaqueCall(TypeId type, Builder out) {
        if (type != null) {
            opaqueClassInitialization(type, out);
        } else {
            out.flags(Flag.CLASS_RESOLUTION, Flag.CLASS_INITIALIZATION,
                    Flag.ALLOCATION, Flag.SYNCHRONIZATION_ACQUIRE,
                    Flag.SYNCHRONIZATION_RELEASE, Flag.SYNCHRONIZATION_OPAQUE,
                    Flag.MAY_NOT_TERMINATE);
            out.read(Access.Unknown.INSTANCE);
            out.write(Access.Unknown.INSTANCE);
            out.normal(NormalCompletion.MAYBE);
            out.thrown(UNKNOWN_THROW);
        }
    }

    private static ThrowInfo knownThrow(TypeId... types) {
        return new ThrowInfo(List.of(types), false);
    }

    private static boolean value(IRValue value, TypeKind kind) {
        return value != null && value.kind() == kind;
    }

    private static boolean isNull(IRValue value) {
        return value instanceof NullConstant;
    }

    private static final class Builder {
        private final EnumSet<Flag> flags = EnumSet.noneOf(Flag.class);
        private final List<Access> reads = new ArrayList<>();
        private final List<Access> writes = new ArrayList<>();
        private final List<IRValue> survivalRequirements;
        private NormalCompletion normalCompletion = NormalCompletion.ALWAYS;
        private ThrowInfo throwInfo = NO_THROW;
        private IRValue initializedReceiver;
        private boolean structural;
        private DebugKind debugKind = DebugKind.NONE;

        private Builder(IRInstruction instruction) {
            survivalRequirements = new ArrayList<>(instruction.requirements());
            if (instruction instanceof SourcePosition) {
                structural = true;
                debugKind = DebugKind.SOURCE_POSITION;
            } else if (instruction instanceof DefineLocal) {
                structural = true;
                debugKind = DebugKind.LOCAL_DEFINITION;
            } else if (instruction instanceof LocalPut) {
                structural = true;
                debugKind = DebugKind.LOCAL_WRITE;
            } else if (instruction instanceof Nop || instruction instanceof PhiCollector
                    || instruction instanceof MethodEntry
                    || instruction instanceof MethodExit) {
                structural = true;
            }
        }

        private void flag(Flag flag) {
            flags.add(flag);
        }

        private void flags(Flag... values) {
            Collections.addAll(flags, values);
        }

        private void read(Access access) {
            reads.add(access);
        }

        private void write(Access access) {
            writes.add(access);
        }

        private void normal(NormalCompletion completion) {
            normalCompletion = completion;
        }

        private void thrown(ThrowInfo info) {
            throwInfo = info;
        }

        private void initializedReceiver(IRValue receiver) {
            initializedReceiver = receiver;
        }

        private void unknown() {
            flags(Flag.UNKNOWN, Flag.ALLOCATION, Flag.CLASS_RESOLUTION,
                    Flag.CLASS_INITIALIZATION, Flag.SYNCHRONIZATION_ACQUIRE,
                    Flag.SYNCHRONIZATION_RELEASE, Flag.SYNCHRONIZATION_OPAQUE,
                    Flag.INVOKE, Flag.RECEIVER_INITIALIZATION,
                    Flag.EXPLICIT_CONTROL, Flag.MAY_NOT_TERMINATE);
            read(Access.Unknown.INSTANCE);
            write(Access.Unknown.INSTANCE);
            normal(NormalCompletion.MAYBE);
            thrown(UNKNOWN_THROW);
        }
    }
}
