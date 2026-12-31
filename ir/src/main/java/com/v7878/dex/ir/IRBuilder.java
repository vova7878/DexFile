package com.v7878.dex.ir;

import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.analysis.VerifyPass;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.ExceptionValue;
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
import com.v7878.dex.ir.code.MethodTypeConstant;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.StringConstant;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.TypeConstant;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.enums.Cnv;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.MonitorOp;
import com.v7878.dex.ir.code.enums.UnOp;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.code.iface.Throwing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Builds a method in emission order. Instructions are real graph nodes and may be
 * used immediately as operands. Declare label parameters before the first incoming
 * edge. Finish construction before running analyses or changing edges directly.
 * <p>
 * Construction and verification failures do not roll back graph changes. Inserted throwing
 * instructions receive only explicitly requested handlers. The original graph must remain
 * unchanged until insertion finishes, and no builder operation is valid after completion.
 */
public final class IRBuilder {
    private final IRMethod method;
    private final List<Destination> destinations = new ArrayList<>();
    private final List<Label> pending = new ArrayList<>();
    private final List<Throwing> throwing = new ArrayList<>();
    private final List<PlainExecution> terminal = new ArrayList<>();
    private final Set<IRInstruction> emitted = new LinkedHashSet<>();
    private Scope currentScope;
    private final IRInstruction resume;
    private final Transition split;
    private IRInstruction first;
    private Label continuation;
    private PlainExecution tail;
    private boolean finished;

    private IRBuilder(IRMethod method, IRInstruction resume, Transition split) {
        this.method = method;
        this.resume = resume;
        this.split = split;
        if (resume == null) tail = method.entry();
    }

    /**
     * Starts a body on an empty method.
     */
    public static IRBuilder create(IRMethod method) {
        if (method.entry().next() != null && method.entry().nextTarget() != method.exit())
            throw new IllegalArgumentException("Method already has a body");
        return new IRBuilder(method, null, null);
    }

    /**
     * Inserts code on all inputs of an ordinary instruction.
     */
    public static IRBuilder before(IRInstruction node) {
        if (node instanceof PhiCollector || node instanceof MethodExit || node.predecessors().isEmpty()) {
            throw new IllegalArgumentException("Expected an ordinary instruction with predecessors");
        }
        return new IRBuilder(node.owner(), node, null);
    }

    /**
     * Splits one attached normal edge, retaining the destination's phi arguments.
     */
    public static IRBuilder on(Transition edge) {
        if (edge.isCatch() || edge.to() instanceof MethodExit || !edge.to().predecessors().contains(edge)) {
            throw new IllegalArgumentException("Expected an attached normal edge inside the method");
        }
        return new IRBuilder(edge.from().owner(), edge.to(), edge);
    }

    /**
     * Starts a static method with the given call prototype.
     */
    public static IRBuilder createStatic(ProtoId proto) {
        return create(new IRMethod(proto, false, false));
    }

    /**
     * Uses the declared prototype without the receiver. Parameter zero is the receiver.
     */
    public static IRBuilder createInstance(TypeId owner, ProtoId proto) {
        return create(new IRMethod(proto.insertThis(owner), true, false));
    }

    /**
     * Starts a constructor with an uninitialized receiver at parameter zero.
     */
    public static IRBuilder createConstructor(TypeId owner, ProtoId proto) {
        if (proto.getReturnType() != TypeId.V)
            throw new IllegalArgumentException("A constructor must return void");
        return create(new IRMethod(proto.insertThis(owner), true, true));
    }

    public IRMethod method() {
        return method;
    }

    public Parameter parameter(int index) {
        return method.parameters().get(index);
    }

    public IntConstant i(int value) {
        return IntConstant.of(value);
    }

    public LongConstant j(long value) {
        return LongConstant.of(value);
    }

    public FloatConstant f(float value) {
        return FloatConstant.of(value);
    }

    public DoubleConstant d(double value) {
        return DoubleConstant.of(value);
    }

    public NullConstant nullValue() {
        return NullConstant.INSTANCE;
    }

    private void active() {
        if (finished) throw new IllegalStateException("Builder already finished");
    }

    /**
     * Returns the original destination for a branch, switch or jump in inserted code.
     * Each path to this target inherits the original edge's phi arguments.
     * An open final path continues there implicitly.
     *
     * @throws IllegalStateException outside an insertion
     */
    public Target continuation() {
        active();
        if (resume == null) throw new IllegalStateException("No insertion point");
        if (continuation == null) {
            continuation = new Label(true);
        }
        return continuation;
    }

    private boolean atInsertionStart() {
        return resume != null && first == null;
    }

    /**
     * A normal or exceptional entry with one argument per declared phi.
     */
    public abstract sealed class Destination permits Label, Handler {
        private final IRBuilder owner = IRBuilder.this;
        private final List<PhiNode> parameters = new ArrayList<>();

        private record Deferred(IRInstruction source, Function<IRInstruction, Transition> link) {
        }

        private final List<Deferred> incoming = new ArrayList<>();
        private IRInstruction start;
        private boolean bound;
        private boolean used;

        private Destination(IRInstruction start, boolean bound) {
            this.bound = bound;
            this.start = start;
            destinations.add(this);
        }

        /**
         * Declares the next input before binding this destination or supplying arguments.
         */
        public PhiNode phi() {
            active();
            if (bound || used) throw new IllegalStateException("Label parameters already fixed");
            if (start == null) start = PhiCollector.of(method);
            var phi = PhiNode.of((PhiCollector) start);
            parameters.add(phi);
            return phi;
        }

        final void check(IRBuilder builder, List<IRValue> args) {
            if (owner != builder || args.size() != parameters.size()) {
                throw new IllegalArgumentException("Wrong builder or label argument count");
            }
        }

        final void connect(IRInstruction source, Function<IRInstruction, Transition> link, List<IRValue> args) {
            used = true;
            if (start == null) {
                incoming.add(new Deferred(source, link));
                return;
            }
            var edge = link.apply(start);
            for (int i = 0; i < args.size(); i++) parameters.get(i).add(edge, args.get(i));
        }

        final void resolve(IRInstruction node) {
            start = node;
            for (var link : incoming) link.link().apply(node);
            incoming.clear();
        }
    }

    public sealed interface Target permits Label, Arguments {
    }

    private record Arguments(Label label, List<IRValue> values) implements Target {
    }

    public final class Label extends Destination implements Target {
        private Label(boolean bound) {
            super(null, bound);
        }

        /**
         * Captures the arguments of one normal edge in declaration order.
         */
        public Target with(IRValue... values) {
            return new Arguments(this, List.of(values));
        }
    }

    public final class Handler extends Destination {
        private final CatchHandlerEntry entry;

        private Handler(CatchHandlerEntry entry) {
            super(entry, false);
            this.entry = entry;
        }

        public ExceptionValue exception() {
            return entry.exceptionValue();
        }
    }

    public Label label() {
        active();
        return new Label(false);
    }

    public Handler handler() {
        active();
        return new Handler(CatchHandlerEntry.of(method));
    }

    /**
     * An open path falls through only to a label without parameters.
     */
    public void bind(Destination destination) {
        active();
        if (destination.owner != this || destination.bound)
            throw new IllegalArgumentException("Invalid label");
        if ((atInsertionStart() || tail != null || !pending.isEmpty()) && destination.start != null) {
            throw new IllegalStateException("Close the previous path before a handler or parameterized label");
        }
        destination.bound = true;
        if (destination.start == null) pending.add((Label) destination);
        else tail = (PhiCollector) destination.start;
    }

    private Arguments arguments(Target target) {
        var args = target instanceof Arguments a ? a : new Arguments((Label) target, List.of());
        args.label.check(this, args.values);
        return args;
    }

    /**
     * Supplies one argument per phi in declaration order, including on back edges.
     */
    public void jump(Label label, IRValue... values) {
        jump(label.with(values));
    }

    public void jump(Target target) {
        active();
        var args = arguments(target);
        if (atInsertionStart() || !pending.isEmpty()) emit(Nop.of(method));
        if (tail == null) throw new IllegalStateException("No open path");
        args.label.connect((IRInstruction) tail, tail::setNext, args.values);
        tail = null;
    }

    /**
     * Appends a fresh instruction. Returns and throws close the current path.
     */
    public <T extends IRInstruction> T emit(T node) {
        active();
        if (node.owner() != method || node instanceof MethodEntry || node instanceof MethodExit
                || node instanceof CatchHandlerEntry || !node.predecessors().isEmpty()
                || !node.successors().isEmpty() || emitted.contains(node)) {
            throw new IllegalArgumentException("Expected a fresh instruction of this method");
        }
        boolean isTerminal = !(node instanceof PlainExecution) || node instanceof ReturnVoid || node instanceof ReturnValue;
        if (tail != null) tail.setNext(node);
        else if (atInsertionStart()) first = node;
        else if (pending.isEmpty()) throw new IllegalStateException("No open path");
        for (var label : pending) label.resolve(node);
        pending.clear();
        emitted.add(node);
        tail = isTerminal ? null : (PlainExecution) node;
        if (node instanceof ReturnVoid || node instanceof ReturnValue)
            terminal.add((PlainExecution) node);
        if (node instanceof Throwing op && op.canThrow()) {
            throwing.add(op);
            for (var scope = currentScope; scope != null; scope = scope.outer) {
                if (scope.type == null) {
                    attach(op, null, scope.handler, scope.arguments);
                    break;
                }
                if (op.catchBranch(scope.type) == null)
                    attach(op, scope.type, scope.handler, scope.arguments);
            }
        }
        return node;
    }

    public BranchIf branch(Condition condition, IRValue a, IRValue b, Target yes, Target no) {
        active();
        var t = arguments(yes);
        var f = arguments(no);
        var node = emit(BranchIf.of(method, condition, a, b));
        t.label.connect(node, node::setTrueTarget, t.values);
        f.label.connect(node, node::setFalseTarget, f.values);
        return node;
    }

    /**
     * Branches on an integer zero, passing each destination its own phi inputs.
     */
    public BranchIf ifZero(IRValue value, Target zero, Target nonzero) {
        return ifEq(value, IntConstant.ZERO, zero, nonzero);
    }

    public BranchIf ifNull(IRValue value, Target nil, Target nonNull) {
        return ifEqObj(value, nullValue(), nil, nonNull);
    }

    public BranchIf ifNe(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.NE_INT, a, b, yes, no);
    }

    public BranchIf ifGt(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.GT_INT, a, b, yes, no);
    }

    public BranchIf ifGe(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.GE_INT, a, b, yes, no);
    }

    public BranchIf ifLe(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.LE_INT, a, b, yes, no);
    }

    public BranchIf ifEqObj(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.EQ_OBJ, a, b, yes, no);
    }

    public BranchIf ifNeObj(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.NE_OBJ, a, b, yes, no);
    }

    public BranchIf ifLt(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.LT_INT, a, b, yes, no);
    }

    public BranchIf ifEq(IRValue a, IRValue b, Target yes, Target no) {
        return branch(Condition.EQ_INT, a, b, yes, no);
    }

    private final Set<Switch> defaults = new HashSet<>();

    private record CaseKey(Switch node, int key) {
    }

    private final Set<CaseKey> cases = new HashSet<>();

    public Switch switch_(IRValue key) {
        return emit(Switch.of(method, key));
    }

    public void case_(Switch node, int key, Label label, IRValue... args) {
        case_(node, key, label.with(args));
    }

    public void default_(Switch node, Label label, IRValue... args) {
        default_(node, label.with(args));
    }

    public void case_(Switch node, int key, Target target) {
        active();
        var args = arguments(target);
        if (!emitted.contains(node) || !cases.add(new CaseKey(node, key))) {
            throw new IllegalArgumentException("Unknown switch or duplicate key");
        }
        args.label.connect(node, to -> node.putCase(key, to), args.values);
    }

    public void default_(Switch node, Target target) {
        active();
        var args = arguments(target);
        if (!emitted.contains(node) || !defaults.add(node))
            throw new IllegalArgumentException("Invalid default");
        args.label.connect(node, node::setDefault, args.values);
    }

    /**
     * Adds a typed handler with arguments specific to this exceptional edge.
     */
    public void catch_(Throwing node, TypeId type, Handler handler, IRValue... values) {
        attach(node, Objects.requireNonNull(type), handler, List.of(values));
    }

    public void catchAll(Throwing node, Handler handler, IRValue... values) {
        attach(node, null, handler, List.of(values));
    }

    private void attach(Throwing node, TypeId type, Handler handler, List<IRValue> args) {
        active();
        if (type != null && !type.isReference())
            throw new IllegalArgumentException("A catch type must be a reference type");
        handler.check(this, args);
        if (!emitted.contains((IRInstruction) node) || !node.canThrow() || node.catchAllBranch() != null
                || type != null && node.catchBranch(type) != null)
            throw new IllegalArgumentException("Invalid catch");
        handler.connect((IRInstruction) node, to -> type == null ? node.addCatchAll(to) : node.addCatch(type, to), args);
    }

    /**
     * Closes the innermost handler region. Scopes must close in reverse order.
     */
    public final class Scope implements AutoCloseable {
        private final TypeId type;
        private final Scope outer = currentScope;
        private final Handler handler;
        private final List<IRValue> arguments;

        private Scope(TypeId type, Handler handler, List<IRValue> arguments) {
            active();
            handler.check(IRBuilder.this, arguments);
            ((Destination) handler).used = true;
            this.arguments = arguments;
            this.type = type;
            this.handler = handler;
            currentScope = this;
        }

        @Override
        public void close() {
            if (currentScope != this)
                throw new IllegalStateException("Close handlers in nesting order");
            currentScope = outer;
        }
    }

    /**
     * Applies a typed catch to throwing instructions in the scope. Inner scopes take priority.
     */
    public Scope catching(TypeId type, Handler handler, IRValue... args) {
        var catchType = Objects.requireNonNull(type);
        if (!catchType.isReference())
            throw new IllegalArgumentException("A catch type must be a reference type");
        return new Scope(catchType, handler, List.of(args));
    }

    /**
     * Routes remaining exceptions to this handler before consulting any enclosing scope.
     */
    public Scope catchingAll(Handler handler, IRValue... args) {
        return new Scope(null, handler, List.of(args));
    }

    public BinaryOperator binary(BinOp op, TypeKind kind, IRValue a, IRValue b) {
        return emit(BinaryOperator.of(method, op, kind, a, b));
    }

    public Nop nop() {
        return emit(Nop.of(method));
    }

    public UnaryOperator unary(UnOp op, TypeKind kind, IRValue value) {
        return emit(UnaryOperator.of(method, op, kind, value));
    }

    public Cmp cmp(CmpOp op, IRValue a, IRValue b) {
        return emit(Cmp.of(method, op, a, b));
    }

    public UnaryOperator negI(IRValue value) {
        return unary(UnOp.NEG, TypeKind.I, value);
    }

    public UnaryOperator negJ(IRValue value) {
        return unary(UnOp.NEG, TypeKind.J, value);
    }

    public UnaryOperator negF(IRValue value) {
        return unary(UnOp.NEG, TypeKind.F, value);
    }

    public UnaryOperator negD(IRValue value) {
        return unary(UnOp.NEG, TypeKind.D, value);
    }

    public UnaryOperator notI(IRValue value) {
        return unary(UnOp.NOT, TypeKind.I, value);
    }

    public UnaryOperator notJ(IRValue value) {
        return unary(UnOp.NOT, TypeKind.J, value);
    }

    public BinaryOperator addI(IRValue a, IRValue b) {
        return binary(BinOp.ADD, TypeKind.I, a, b);
    }

    public BinaryOperator addJ(IRValue a, IRValue b) {
        return binary(BinOp.ADD, TypeKind.J, a, b);
    }

    public BinaryOperator addF(IRValue a, IRValue b) {
        return binary(BinOp.ADD, TypeKind.F, a, b);
    }

    public BinaryOperator addD(IRValue a, IRValue b) {
        return binary(BinOp.ADD, TypeKind.D, a, b);
    }

    public BinaryOperator subI(IRValue a, IRValue b) {
        return binary(BinOp.SUB, TypeKind.I, a, b);
    }

    public BinaryOperator subJ(IRValue a, IRValue b) {
        return binary(BinOp.SUB, TypeKind.J, a, b);
    }

    public BinaryOperator subF(IRValue a, IRValue b) {
        return binary(BinOp.SUB, TypeKind.F, a, b);
    }

    public BinaryOperator subD(IRValue a, IRValue b) {
        return binary(BinOp.SUB, TypeKind.D, a, b);
    }

    public BinaryOperator mulI(IRValue a, IRValue b) {
        return binary(BinOp.MUL, TypeKind.I, a, b);
    }

    public BinaryOperator mulJ(IRValue a, IRValue b) {
        return binary(BinOp.MUL, TypeKind.J, a, b);
    }

    public BinaryOperator mulF(IRValue a, IRValue b) {
        return binary(BinOp.MUL, TypeKind.F, a, b);
    }

    public BinaryOperator mulD(IRValue a, IRValue b) {
        return binary(BinOp.MUL, TypeKind.D, a, b);
    }

    public BinaryOperator divI(IRValue a, IRValue b) {
        return binary(BinOp.DIV, TypeKind.I, a, b);
    }

    public BinaryOperator divJ(IRValue a, IRValue b) {
        return binary(BinOp.DIV, TypeKind.J, a, b);
    }

    public BinaryOperator divF(IRValue a, IRValue b) {
        return binary(BinOp.DIV, TypeKind.F, a, b);
    }

    public BinaryOperator divD(IRValue a, IRValue b) {
        return binary(BinOp.DIV, TypeKind.D, a, b);
    }

    public BinaryOperator remI(IRValue a, IRValue b) {
        return binary(BinOp.REM, TypeKind.I, a, b);
    }

    public BinaryOperator remJ(IRValue a, IRValue b) {
        return binary(BinOp.REM, TypeKind.J, a, b);
    }

    public BinaryOperator remF(IRValue a, IRValue b) {
        return binary(BinOp.REM, TypeKind.F, a, b);
    }

    public BinaryOperator remD(IRValue a, IRValue b) {
        return binary(BinOp.REM, TypeKind.D, a, b);
    }

    public BinaryOperator udivI(IRValue a, IRValue b) {
        return binary(BinOp.UDIV, TypeKind.I, a, b);
    }

    public BinaryOperator udivJ(IRValue a, IRValue b) {
        return binary(BinOp.UDIV, TypeKind.J, a, b);
    }

    public BinaryOperator uremI(IRValue a, IRValue b) {
        return binary(BinOp.UREM, TypeKind.I, a, b);
    }

    public BinaryOperator uremJ(IRValue a, IRValue b) {
        return binary(BinOp.UREM, TypeKind.J, a, b);
    }

    public BinaryOperator andI(IRValue a, IRValue b) {
        return binary(BinOp.AND, TypeKind.I, a, b);
    }

    public BinaryOperator andJ(IRValue a, IRValue b) {
        return binary(BinOp.AND, TypeKind.J, a, b);
    }

    public BinaryOperator orI(IRValue a, IRValue b) {
        return binary(BinOp.OR, TypeKind.I, a, b);
    }

    public BinaryOperator orJ(IRValue a, IRValue b) {
        return binary(BinOp.OR, TypeKind.J, a, b);
    }

    public BinaryOperator xorI(IRValue a, IRValue b) {
        return binary(BinOp.XOR, TypeKind.I, a, b);
    }

    public BinaryOperator xorJ(IRValue a, IRValue b) {
        return binary(BinOp.XOR, TypeKind.J, a, b);
    }

    /**
     * Shifts take an int distance even when shifting a long.
     */
    public BinaryOperator shlI(IRValue a, IRValue b) {
        return binary(BinOp.SHL, TypeKind.I, a, b);
    }

    public BinaryOperator shlJ(IRValue a, IRValue b) {
        return binary(BinOp.SHL, TypeKind.J, a, b);
    }

    public BinaryOperator shrI(IRValue a, IRValue b) {
        return binary(BinOp.SHR, TypeKind.I, a, b);
    }

    public BinaryOperator shrJ(IRValue a, IRValue b) {
        return binary(BinOp.SHR, TypeKind.J, a, b);
    }

    public BinaryOperator ushrI(IRValue a, IRValue b) {
        return binary(BinOp.USHR, TypeKind.I, a, b);
    }

    public BinaryOperator ushrJ(IRValue a, IRValue b) {
        return binary(BinOp.USHR, TypeKind.J, a, b);
    }

    public ArrayGet arrayGet(ValueKind kind, IRValue array, IRValue index) {
        return emit(ArrayGet.of(method, kind, array, index));
    }

    public ArrayPut arrayPut(ValueKind kind, IRValue array, IRValue index, IRValue value) {
        return emit(ArrayPut.of(method, kind, array, index, value));
    }

    public ArrayGet agetZ(IRValue array, IRValue index) {
        return arrayGet(ValueKind.Z, array, index);
    }

    public ArrayPut aputZ(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.Z, array, index, value);
    }

    public ArrayGet agetB(IRValue array, IRValue index) {
        return arrayGet(ValueKind.B, array, index);
    }

    public ArrayPut aputB(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.B, array, index, value);
    }

    public ArrayGet agetS(IRValue array, IRValue index) {
        return arrayGet(ValueKind.S, array, index);
    }

    public ArrayPut aputS(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.S, array, index, value);
    }

    public ArrayGet agetC(IRValue array, IRValue index) {
        return arrayGet(ValueKind.C, array, index);
    }

    public ArrayPut aputC(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.C, array, index, value);
    }

    public ArrayGet agetI(IRValue array, IRValue index) {
        return arrayGet(ValueKind.I, array, index);
    }

    public ArrayPut aputI(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.I, array, index, value);
    }

    public ArrayGet agetF(IRValue array, IRValue index) {
        return arrayGet(ValueKind.F, array, index);
    }

    public ArrayPut aputF(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.F, array, index, value);
    }

    public ArrayGet agetJ(IRValue array, IRValue index) {
        return arrayGet(ValueKind.J, array, index);
    }

    public ArrayPut aputJ(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.J, array, index, value);
    }

    public ArrayGet agetD(IRValue array, IRValue index) {
        return arrayGet(ValueKind.D, array, index);
    }

    public ArrayPut aputD(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.D, array, index, value);
    }

    public ArrayGet agetL(IRValue array, IRValue index) {
        return arrayGet(ValueKind.L, array, index);
    }

    public ArrayPut aputL(IRValue array, IRValue index, IRValue value) {
        return arrayPut(ValueKind.L, array, index, value);
    }

    public NewArray newArray(TypeId arrayType, IRValue size) {
        return emit(NewArray.of(method, arrayType, size));
    }

    public FilledNewArray filledNewArray(TypeId arrayType, IRValue... elements) {
        return emit(FilledNewArray.of(method, arrayType, elements));
    }

    public FillArrayData fillArrayData(ValueKind kind, IRValue array, IRValue... values) {
        return emit(FillArrayData.of(method, kind, array, values));
    }

    public InstanceOf instanceOf(TypeId target, IRValue value) {
        return emit(InstanceOf.of(method, target, value));
    }

    public InstanceGet instanceGet(FieldId field, IRValue object) {
        return emit(InstanceGet.of(method, field, object));
    }

    public InstancePut instancePut(FieldId field, IRValue object, IRValue value) {
        return emit(InstancePut.of(method, field, object, value));
    }

    public StaticGet staticGet(FieldId field) {
        return emit(StaticGet.of(method, field));
    }

    public StaticPut staticPut(FieldId field, IRValue value) {
        return emit(StaticPut.of(method, field, value));
    }

    public Monitor monitorEnter(IRValue object) {
        return emit(Monitor.of(method, MonitorOp.ENTER, object));
    }

    public Monitor monitorExit(IRValue object) {
        return emit(Monitor.of(method, MonitorOp.EXIT, object));
    }

    public ThrowingIdentity throwingIdentity(IRValue value) {
        return emit(ThrowingIdentity.of(method, value));
    }

    /**
     * Emits a separate throwing instruction at the current position.
     */
    public ThrowingIdentity load(Constant value) {
        return throwingIdentity(value);
    }

    public ThrowingIdentity loadString(String value) {
        return load(StringConstant.of(value));
    }

    public ThrowingIdentity loadClass(TypeId value) {
        return load(TypeConstant.of(value));
    }

    public ThrowingIdentity loadMethodType(ProtoId value) {
        return load(MethodTypeConstant.of(value));
    }

    public ThrowingIdentity loadMethodHandle(MethodHandleId value) {
        return load(MethodHandleConstant.of(value));
    }

    public InvokeCustom invokeCustom(CallSiteId site, IRValue... args) {
        return emit(InvokeCustom.of(method, site, args));
    }

    public Invoke invokeInterface(MethodId id, IRValue receiver, IRValue... args) {
        return emit(Invoke.of(method, InvokeKind.INTERFACE, id, receiver, args));
    }

    public Invoke invokeSuper(MethodId id, IRValue receiver, IRValue... args) {
        return emit(Invoke.of(method, InvokeKind.SUPER, id, receiver, args));
    }

    public Convert convert(Cnv conversion, IRValue value) {
        return emit(Convert.of(method, conversion, value));
    }

    public InvokePolymorphic invokePolymorphic(MethodId target, ProtoId proto, IRValue receiver, IRValue... args) {
        return emit(InvokePolymorphic.of(method, target, proto, receiver, args));
    }

    public ArrayLength arrayLength(IRValue array) {
        return emit(ArrayLength.of(method, array));
    }

    public NewInstance newInstance(TypeId type) {
        return emit(NewInstance.of(method, type));
    }

    public CheckCast checkCast(TypeId type, IRValue value) {
        return emit(CheckCast.of(method, type, value));
    }

    public Invoke invokeStatic(MethodId id, IRValue... args) {
        return emit(Invoke.of(method, InvokeKind.STATIC, id, null, args));
    }

    public Invoke invokeVirtual(MethodId id, IRValue receiver, IRValue... args) {
        return emit(Invoke.of(method, InvokeKind.VIRTUAL, id, receiver, args));
    }

    /**
     * A constructor call returns the initialized receiver for subsequent uses.
     */
    public Invoke invokeDirect(MethodId id, IRValue receiver, IRValue... args) {
        return emit(Invoke.of(method, InvokeKind.DIRECT, id, receiver, args));
    }

    public ReturnValue returnValue(IRValue value) {
        return emit(ReturnValue.of(method, value));
    }

    public ReturnVoid returnVoid() {
        return emit(ReturnVoid.of(method));
    }

    public Throw throw_(IRValue value) {
        return emit(Throw.of(method, value));
    }

    public DefineLocal defineLocal(String name, TypeId type) {
        return defineLocal(name, type, null);
    }

    public DefineLocal defineLocal(String name, TypeId type, String signature) {
        return emit(DefineLocal.of(method, type, name, signature));
    }

    public LocalPut localPut(DefineLocal local, IRValue value) {
        return emit(LocalPut.of(method, local, value));
    }

    public SourcePosition position(String file, Integer line) {
        var node = SourcePosition.of(method);
        node.setFile(file);
        node.setLine(line);
        return emit(node);
    }

    /**
     * Splices inserted code, connects unhandled exceptions to the exit and verifies the method.
     * The builder cannot be reused after verification starts, even if verification fails.
     *
     * @throws IllegalStateException for an unfinished path, label, switch or handler scope
     */
    public IRMethod finish() {
        active();
        if (currentScope != null || !pending.isEmpty() || resume == null && tail != null) {
            throw new IllegalStateException("Unfinished path or handler scope");
        }
        for (int i = 0; i < destinations.size(); i++) {
            var destination = destinations.get(i);
            if (!destination.bound) throw new IllegalStateException("Unbound label " + i);
        }
        for (var node : emitted) {
            if (node instanceof Switch sw && !defaults.contains(sw)) {
                throw new IllegalStateException("Missing switch default");
            }
        }
        if (resume != null && first != null) {
            Destination target = continuation;
            List<Destination.Deferred> links = target == null ? List.of() : target.incoming;
            if (tail == null && links.isEmpty()) {
                throw new IllegalStateException("Inserted code must continue to the original destination");
            }
            if (!defaults.containsAll(emitted.stream().filter(Switch.class::isInstance)
                    .map(Switch.class::cast).toList())) {
                throw new IllegalStateException("Missing switch default");
            }
            if (!links.isEmpty()) {
                var reachable = IRRewriter.reachableFrom(first);
                for (var link : links)
                    if (!reachable.contains(link.source())) {
                        throw new IllegalStateException("Continuation is unreachable from inserted code");
                    }
            }
            for (var node : terminal) node.setNext(method.exit());
            if (split == null) {
                IRRewriter.redirectEdges(resume, first);
            } else {
                if (!resume.predecessors().contains(split)) {
                    throw new IllegalStateException("Insertion edge was detached");
                }
                IRRewriter.redirect(split.from(), split.kind(), first);
            }
            var edges = new ArrayList<Transition>(links.size() + 1);
            for (var link : links) edges.add(link.link().apply(resume));
            if (tail != null) edges.add(tail.setNext(resume));
            if (split != null && resume instanceof PhiCollector)
                IRRewriter.rekeyPhiPairs(split, edges);
        }
        if (resume == null) {
            for (var node : terminal) node.setNext(method.exit());
        }
        for (var op : throwing) {
            if (op.catchAllBranch() == null) op.addCatchAll(method.exit());
        }
        var reachable = IRRewriter.reachableFrom(method.entry());
        for (var node : emitted) if (!reachable.contains(node)) IRRewriter.clearSuccessors(node);
        for (var destination : destinations) {
            if (destination instanceof Handler handler && !reachable.contains(handler.entry)) {
                IRRewriter.clearSuccessors(handler.entry);
            }
        }
        finished = true;
        VerifyPass.verifyComplete(method);
        return method;
    }
}
