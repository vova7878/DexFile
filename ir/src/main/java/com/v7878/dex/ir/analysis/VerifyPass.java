package com.v7878.dex.ir.analysis;

import static com.v7878.dex.ir.TypeKind.D;
import static com.v7878.dex.ir.TypeKind.F;
import static com.v7878.dex.ir.TypeKind.I;
import static com.v7878.dex.ir.TypeKind.J;
import static com.v7878.dex.ir.TypeKind.L;
import static com.v7878.dex.ir.TypeKind.U;
import static com.v7878.dex.ir.TypeKind.V;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.BranchInstruction;
import com.v7878.dex.ir.code.CatchHandlerEntry;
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
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.PlainInstruction;
import com.v7878.dex.ir.code.PlainThrowingInstruction;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.Cnv;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.UnOp;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.code.iface.ArrayElementAccess;
import com.v7878.dex.ir.code.iface.ArrayIndexAccess;
import com.v7878.dex.ir.code.iface.Binary;
import com.v7878.dex.ir.code.iface.FieldAccess;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.code.iface.PutOperation;
import com.v7878.dex.ir.code.iface.ValueOperand;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Structural, phi, operand-type and dominance verification of one method's IR.
 * <p>
 * The pass rejects structural inconsistencies, arity and catch-rule violations, incomplete phi
 * nodes, operand values that do not match their instruction's current expectation, values that
 * are not available at their use, and predecessor edges that enter the graph from outside it.
 * A reachable non-exit instruction without successors is a dead end and is rejected; a cycle
 * without a path to the exit is a legal infinite loop.
 */
public final class VerifyPass implements IRPass {
    public static final VerifyPass INSTANCE = new VerifyPass();

    private VerifyPass() {
    }

    @Override
    public void pass(IRMethod ir) {
        verify(ir);
    }

    /**
     * Checks a complete body, including explicit returns on all normal exits.
     */
    public static void verifyComplete(IRMethod method) {
        verify(method);
        for (var edge : method.exit().predecessors()) {
            if (edge.isNormal() && !(edge.from() instanceof ReturnValue)
                    && !(edge.from() instanceof ReturnVoid)) {
                throw new IRVerificationException("Normal exit without a return");
            }
        }
    }

    /**
     * Checks graph consistency, allowing fallthrough to the exit during construction.
     */
    public static void verify(IRMethod method) {
        Objects.requireNonNull(method);
        var entry = method.entry();
        if (entry.owner() != method) {
            throw new IRVerificationException("The method entry belongs to another method");
        }

        var reachable = identitySet();
        Deque<IRInstruction> work = new ArrayDeque<>();
        reachable.add(entry);
        work.add(entry);
        while (!work.isEmpty()) {
            var instruction = work.poll();
            for (var transition : instruction.successors()) {
                var target = transition.to();
                if (reachable.add(target)) {
                    work.add(target);
                }
            }
        }

        for (var instruction : reachable) {
            for (var transition : instruction.predecessors()) {
                var from = transition.from();
                if (!reachable.contains(from)) {
                    throw new IRVerificationException(
                            "a predecessor is outside the graph: " + name(instruction)
                                    + " has an edge from " + name(from));
                }
            }
        }
        for (var instruction : reachable) {
            checkInstruction(method, instruction);
        }
        var phis = ReachablePhis.of(method);
        for (var nodes : phis.values()) {
            for (var node : nodes) {
                checkPhi(node);
            }
        }

        var dominators = Dominators.compute(entry, reachable);
        for (var instruction : reachable) {
            for (var operand : instruction.operands()) {
                checkAvailable(method, dominators, operand, instruction, null, "an operand");
            }
            for (var requirement : instruction.requirements()) {
                checkAvailable(method, dominators, requirement, instruction, null, "a requirement");
            }
            if (instruction instanceof PhiCollector collector) {
                for (var node : phis.getOrDefault(collector, List.of())) {
                    for (var pair : node.pairs().entrySet()) {
                        checkAvailable(method, dominators, pair.getValue(),
                                pair.getKey().from(), pair.getKey(), "a phi value");
                    }
                }
            }
        }
        checkInitializers(entry, reachable);
        checkConstructorReturns(method);
    }

    private static void checkInstruction(IRMethod method, IRInstruction instruction) {
        checkComplete(instruction);
        var successors = instruction.successors();
        if (successors.isEmpty()) {
            switch (instruction) {
                case MethodExit ignored -> { /* nop */ }
                case IRInstruction ignored -> throw new IRVerificationException(
                        "dead end: the instruction has no successors: " + name(instruction));
            }
        }
        int normal = 0;
        Transition lastCatch = null;
        Set<TypeId> catchTypes = new LinkedHashSet<>();
        Set<Transition> seen = new LinkedHashSet<>();
        for (var transition : successors) {
            if (!seen.add(transition)) {
                throw new IRVerificationException(
                        "duplicate successor edge: " + name(instruction));
            }
            if (transition.from() != instruction) {
                throw new IRVerificationException(
                        "the edge does not start at the instruction: " + name(instruction));
            }
            var target = transition.to();
            if (target instanceof MethodEntry) {
                throw new IRVerificationException(
                        "the method entry cannot be a target: " + name(instruction));
            }
            if (target.owner() != method) {
                throw new IRVerificationException(
                        "the edge leaves the method: " + name(instruction));
            }
            if (!target.predecessors().contains(transition)) {
                throw new IRVerificationException(
                        "the target does not list the edge as a predecessor: " + name(instruction));
            }
            switch (transition.kind()) {
                case Transition.Catch(TypeId type) -> {
                    if (!catchTypes.add(type)) {
                        throw new IRVerificationException(
                                "duplicate catch type " + type
                                        + " on " + name(instruction));
                    }
                    lastCatch = transition;
                }
                case Transition.CatchAll ignored -> lastCatch = transition;
                case Transition.Kind ignored -> normal++;
            }
        }
        for (var transition : instruction.predecessors()) {
            if (transition.to() != instruction) {
                throw new IRVerificationException(
                        "the incoming edge does not end at the instruction: " + name(instruction));
            }
            if (transition.from().owner() != method) {
                throw new IRVerificationException(
                        "the incoming edge comes from another method: " + name(instruction));
            }
            boolean linked = transition.from() instanceof Switch sw
                    ? switch (transition.kind()) {
                case Transition.SwitchCase(int key) -> transition.equals(sw.caseBranch(key));
                case Transition.SwitchDefault ignored -> transition.equals(sw.defaultBranch());
                default -> false;
            } : transition.from().successors().contains(transition);
            if (!linked) {
                throw new IRVerificationException(
                        "The source does not list the edge as a successor: " + name(instruction));
            }
        }
        switch (instruction) {
            case MethodEntry ignored -> {
                if (!instruction.predecessors().isEmpty()) {
                    throw new IRVerificationException(
                            "the method entry has a predecessor: " + name(instruction));
                }
            }
            case CatchHandlerEntry ignored -> {
                for (var transition : instruction.predecessors()) {
                    if (transition.isNormal()) {
                        throw new IRVerificationException(
                                "a catch handler entry has a normal predecessor: " + name(instruction));
                    }
                }
            }
            case MethodExit exit -> {
                if (exit != method.exit()) {
                    throw new IRVerificationException("Noncanonical method exit");
                }
            }
            case IRInstruction ignored -> {
                for (var transition : instruction.predecessors()) {
                    if (transition.isCatch()) {
                        throw new IRVerificationException(
                                "a normal instruction has a catch predecessor: " + name(instruction));
                    }
                }
            }
        }

        int catches = successors.size() - normal;
        checkArity(method, instruction, normal, catches);
        checkCatches(method, instruction, successors, lastCatch);
        checkTypes(method, instruction);
    }

    private static void checkArity(IRMethod method, IRInstruction instruction, int normal, int catches) {
        switch (instruction) {
            case MethodEntry ignored -> expect(instruction, normal, 1, catches);
            case MethodExit ignored -> expect(instruction, normal, 0, catches);
            case CatchHandlerEntry ignored -> {
                expect(instruction, normal, 1, catches);
                if (instruction.predecessors().isEmpty()) {
                    throw new IRVerificationException(
                            "a catch handler entry has no predecessors: " + name(instruction));
                }
            }
            case PhiCollector ignored -> {
                expect(instruction, normal, 1, catches);
                if (instruction.predecessors().isEmpty()) {
                    throw new IRVerificationException(
                            "a phi collector has no predecessors: " + name(instruction));
                }
            }
            case BranchInstruction branch -> {
                if (catches != 0) {
                    throw new IRVerificationException(
                            "a branch has a catch edge: " + name(instruction));
                }
                if (normal < 1 || normal > 2) {
                    throw new IRVerificationException(
                            "a branch has " + normal + " normal successors: " + name(instruction));
                }
                checkBranchTargets(branch);
            }
            case Switch sw -> {
                if (catches != 0) {
                    throw new IRVerificationException(
                            "a switch has a catch edge: " + name(instruction));
                }
                if (sw.defaultTarget() == null) {
                    throw new IRVerificationException(
                            "a switch has no default target: " + name(instruction));
                }
                if (normal < 1) {
                    throw new IRVerificationException(
                            "a switch has no successor: " + name(instruction));
                }
                checkSwitchTargets(sw);
            }
            case ReturnVoid ignored -> {
                expect(instruction, normal, 1, catches);
                if (instruction.successors().getFirst().to() != method.exit()) {
                    throw new IRVerificationException(
                            "a return does not target the method exit: " + name(instruction));
                }
            }
            case ReturnValue ignored -> {
                expect(instruction, normal, 1, catches);
                if (instruction.successors().getFirst().to() != method.exit()) {
                    throw new IRVerificationException(
                            "a return does not target the method exit: " + name(instruction));
                }
            }
            case Throw ignored -> {
                if (normal != 0) {
                    throw new IRVerificationException(
                            "a throw has a normal successor: " + name(instruction));
                }
                if (catches < 1) {
                    throw new IRVerificationException(
                            "a throw has no catch edge: " + name(instruction));
                }
            }
            case PlainExecution ignored -> {
                if (instruction.canThrow()) {
                    if (normal != 1) {
                        throw new IRVerificationException(
                                "expected 1 normal successor, found " + normal
                                        + ": " + name(instruction));
                    }
                    if (catches < 1) {
                        throw new IRVerificationException(
                                "a throwing instruction has no catch edge: " + name(instruction));
                    }
                } else {
                    expect(instruction, normal, 1, catches);
                }
            }
        }
    }

    private static void checkCatches(IRMethod method, IRInstruction instruction,
                                     List<Transition> successors, Transition lastCatch) {
        for (var transition : successors) {
            if (!transition.isCatch()) continue;
            if (!instruction.canThrow()) {
                throw new IRVerificationException(
                        "a non-throwing instruction has a catch edge: " + name(instruction));
            }
            switch (transition.kind()) {
                case Transition.Catch(TypeId type) when !type.isReference() ->
                        throw new IRVerificationException(
                                "a catch type is not a reference: " + type
                                        + " on " + name(instruction));
                case Transition.Kind ignored -> { /* nop */ }
            }
            var target = transition.to();
            switch (target) {
                case CatchHandlerEntry ignored -> { /* nop */ }
                case MethodExit exit -> {
                    if (exit != method.exit()) {
                        throw new IRVerificationException(
                                "a catch edge does not target a catch handler entry: " + name(instruction));
                    }
                    if (transition.kind() != Transition.CatchAll.INSTANCE) {
                        throw new IRVerificationException(
                                "a typed catch edge cannot target the exit: " + name(instruction));
                    }
                }
                case IRInstruction ignored -> throw new IRVerificationException(
                        "a catch edge does not target a catch handler entry: " + name(instruction));
            }
        }
        if (lastCatch != null && lastCatch.kind() != Transition.CatchAll.INSTANCE) {
            throw new IRVerificationException(
                    "the last catch edge must be the catch-all: " + name(instruction));
        }
    }

    private static void checkTypes(IRMethod method, IRInstruction instruction) {
        switch (instruction) {
            case Binary bin -> checkBinaryOperands(bin);
            case Convert convert when convert.op() == Cnv.OBJECT_TO_BOOLEAN ->
                    checkAnyReference(convert, "operand", convert.operand1());
            case Convert convert -> checkOperandType(convert, "operand", convert.op().sourceKind(),
                    convert.operand1());
            case UnaryOperator op -> {
                checkUnaryOperation(op);
                checkOperandType(op, "operand", op.kind(), op.operand1());
            }
            case Switch sw -> checkOperandType(sw, "key operand", I, sw.key());
            case Throw thr -> checkInitializedReference(thr, "exception operand", thr.exception());
            case ReturnValue ret -> checkReturnValue(method, ret);
            case NewInstance ignored -> { /* nop */ }
            case NewArray alloc -> checkOperandType(alloc, "size operand", I, alloc.size());
            case FilledNewArray fill -> checkFillElements(fill);
            case ArrayLength length -> checkArrayOperand(length, length.array());
            case ArrayIndexAccess access -> {
                checkArrayOperand(instruction, access.array());
                checkOperandType(instruction, "index operand", I, access.index());
                if (access instanceof PutOperation put) {
                    checkStoredValueType(instruction, access.componentKind(), put.value());
                }
            }
            case InstancePut put -> {
                checkAnyReference(put, "object operand", put.object());
                checkStoredType(put, "value operand", put.field().getType(), put.value());
            }
            case StaticGet ignored -> { /* nop */ }
            case StaticPut put ->
                    checkStoredType(put, "value operand", put.field().getType(), put.value());
            case ValueOperand value ->
                    checkInitializedReference(instruction, "operand", value.value());
            case Monitor mon -> checkAnyReference(instruction, "object operand", mon.object());
            case InstanceGet get -> checkAnyReference(get, "object operand", get.object());
            case FillArrayData fill -> checkFill(fill, fill.array(), fill.values());
            case Invoke invoke -> checkInvoke(invoke);
            case InvokePolymorphic invoke -> {
                checkInitializedReference(invoke, "receiver", invoke.receiver());
                checkArguments(invoke, invoke.callProto().getParameterTypes(),
                        invoke.arguments());
            }
            case InvokeCustom invoke -> checkArguments(invoke,
                    invoke.callSite().getMethodProto().getParameterTypes(),
                    invoke.arguments());
            case Nop ignored -> { /* nop */ }
            case MethodEntry ignored -> { /* nop */ }
            case ReturnVoid ignored -> {
                if (!method.callProto().getReturnType().equals(TypeId.V)) {
                    throw new IRVerificationException("Void return in a non-void method");
                }
            }
            case PhiCollector ignored -> { /* nop */ }
            case MethodExit ignored -> { /* nop */ }
            case SourcePosition ignored -> { /* nop */ }
            case DefineLocal ignored -> { /* nop */ }
            case LocalPut put -> checkOperandIsLocal(put, put.operand1());
        }
    }

    /**
     * Checks the left and right operand kinds of a binary instruction; a long
     * shift takes an {@code int} distance and an object branch takes references.
     */
    private static void checkBinaryOperands(Binary bin) {
        var instruction = (IRInstruction) bin;
        if (bin instanceof BranchIf i) {
            if (i.condition().isObject()) {
                checkAnyReference(instruction, "left operand", bin.left());
                checkAnyReference(instruction, "right operand", bin.right());
            } else {
                checkOperandType(instruction, "left operand", I, bin.left());
                checkOperandType(instruction, "right operand", I, bin.right());
            }
            return;
        }
        if (bin instanceof Cmp cmp && cmp.op().operandKind() == L) {
            checkAnyReference(instruction, "left operand", bin.left());
            checkAnyReference(instruction, "right operand", bin.right());
            return;
        }
        if (bin instanceof BinaryOperator op) {
            checkBinaryOperation(op);
        }
        var kind = binaryFamilyKind(bin);
        var right = kind;
        if (bin instanceof BinaryOperator op && op.kind() == J) {
            right = switch (op.op()) {
                case SHL, SHR, USHR -> I;
                default -> J;
            };
        }
        checkOperandType(instruction, "left operand", kind, bin.left());
        checkOperandType(instruction, "right operand", right, bin.right());
    }

    private static void checkUnaryOperation(UnaryOperator op) {
        if (op.op() == UnOp.NOT && (op.kind() == F || op.kind() == D)) {
            throw new IRVerificationException("The operation " + op.op()
                    + " is not supported for type " + op.kind() + ": " + name(op));
        }
    }

    private static void checkBinaryOperation(BinaryOperator op) {
        if ((op.kind() == F || op.kind() == D) && switch (op.op()) {
            case ADD, SUB, MUL, DIV, REM -> false;
            default -> true;
        }) {
            throw new IRVerificationException("The operation " + op.op()
                    + " is not supported for type " + op.kind() + ": " + name(op));
        }
    }

    /**
     * The operand kind shared by both sides of a non-branch binary family.
     */
    private static TypeKind binaryFamilyKind(Binary bin) {
        return switch (bin) {
            case BinaryOperator op -> op.kind();
            case Cmp cmp -> cmp.op().operandKind();
            case BranchIf ignored -> throw shouldNotReachHere();
        };
    }

    private static void checkOperandType(IRInstruction instruction, String slot,
                                         TypeKind expected, IRValue operand) {
        var actual = operand.kind();
        if (expected != actual) {
            throw new IRVerificationException("The " + slot + " of " + name(instruction)
                    + " must be " + expected + ": " + actual);
        }
    }

    private static void checkAnyReference(IRInstruction instruction, String slot, IRValue operand) {
        var kind = operand.kind();
        if (kind != L && kind != U) {
            throw new IRVerificationException("The " + slot + " of " + name(instruction)
                    + " must be a reference: " + kind);
        }
    }

    private static void checkInitializedReference(IRInstruction instruction, String slot,
                                                  IRValue operand) {
        checkAnyReference(instruction, slot, operand);
        var kind = operand.kind();
        if (kind == U) {
            throw new IRVerificationException("The " + slot + " of " + name(instruction)
                    + " must be initialized: " + kind);
        }
    }

    private static void checkReturnValue(IRMethod method, ReturnValue ret) {
        var kind = ret.value().kind();
        if (kind == V) {
            throw new IRVerificationException(
                    "The return value of " + name(ret) + " cannot be void");
        }
        var expected = TypeKind.of(method.callProto().getReturnType());
        if (kind != expected) {
            throw new IRVerificationException("The return value of " + name(ret)
                    + " must be " + expected + ": " + kind);
        }
    }

    private static void checkOperandIsLocal(IRInstruction instruction, IRValue operand) {
        if (!(operand instanceof DefineLocal)) {
            throw new IRVerificationException("The local slot of " + name(instruction)
                    + " must be a define-local: " + operand.getClass().getSimpleName());
        }
    }

    private static void checkArrayOperand(IRInstruction instruction, IRValue array) {
        var kind = array.kind();
        if (kind != L) {
            throw new IRVerificationException("The array operand of " + name(instruction)
                    + " must be L: " + kind);
        }
    }

    private static void checkStoredValueType(IRInstruction instruction,
                                             ValueKind expected, IRValue value) {
        var kind = value.kind();
        if (expected.typeKind() != kind) {
            throw new IRVerificationException("The value operand of " + name(instruction)
                    + " does not match the type " + expected + ": " + kind);
        }
    }

    private static void checkStoredType(IRInstruction instruction, String slot,
                                        TypeId expected, IRValue value) {
        var kind = value.kind();
        if (TypeKind.of(expected) != kind) {
            throw new IRVerificationException("The " + slot + " of " + name(instruction)
                    + " does not match the type " + expected + ": " + kind);
        }
    }

    private static void checkFillElements(FilledNewArray fill) {
        var component = fill.arrayType().componentType();
        for (var element : fill.elements()) {
            checkStoredType(fill, "element", component, element);
        }
    }

    private static void checkFill(FillArrayData instruction, IRValue array, List<IRValue> values) {
        var constant = switch (instruction.componentKind()) {
            case Z, B, S, C, I -> IntConstant.class;
            case F -> FloatConstant.class;
            case J -> LongConstant.class;
            case D -> DoubleConstant.class;
            case L -> throw shouldNotReachHere();
        };
        checkArrayOperand(instruction, array);
        for (var value : values) {
            if (value.getClass() != constant) {
                throw new IRVerificationException("The fill values of " + name(instruction)
                        + " must be " + constant.getSimpleName() + ": "
                        + value.getClass().getSimpleName());
            }
        }
    }

    private static void checkInvoke(Invoke invoke) {
        var receiver = invoke.receiver();
        switch (invoke.invokeKind()) {
            case STATIC -> {
                if (receiver != null) {
                    throw new IRVerificationException(
                            "a static invoke has no receiver: " + name(invoke));
                }
            }
            case VIRTUAL, SUPER, INTERFACE ->
                    checkInitializedReference(invoke, "receiver", receiver);
            case DIRECT -> {
                if (invoke.target().isInstanceInitializer()) {
                    checkConstructorReceiver(invoke, receiver);
                } else {
                    checkInitializedReference(invoke, "receiver", receiver);
                }
            }
        }
        checkArguments(invoke, invoke.target().getProto().getParameterTypes(),
                invoke.arguments());
    }

    private static void checkConstructorReceiver(Invoke invoke, IRValue receiver) {
        if (receiver == NullConstant.INSTANCE) {
            throw new IRVerificationException(
                    "a constructor call cannot initialize the null constant: "
                            + name(invoke));
        }
        if (receiver.kind() != U) {
            throw new IRVerificationException("The receiver of " + name(invoke)
                    + " must be uninitialized: " + receiver.kind());
        }
    }

    private static void checkArguments(IRInstruction instruction, List<TypeId> parameters,
                                       List<IRValue> arguments) {
        if (arguments.size() != parameters.size()) {
            throw new IRVerificationException("The call has " + arguments.size()
                    + " arguments for " + parameters.size() + " parameters: "
                    + name(instruction) + " " + parameters + " " + arguments);
        }
        for (int i = 0; i < arguments.size(); i++) {
            var parameter = parameters.get(i);
            var kind = arguments.get(i).kind();
            if (TypeKind.of(parameter) != kind) {
                throw new IRVerificationException("The argument " + i + " of "
                        + name(instruction) + " does not match the parameter "
                        + parameter + ": " + kind);
            }
        }
    }

    private static void checkComplete(IRInstruction instruction) {
        for (var operand : instruction.operands()) {
            if (operand == null) {
                throw new IRVerificationException(
                        "An operand slot is unset: " + name(instruction));
            }
        }
        switch (instruction) {
            case PlainExecution plain when plain.next() == null ->
                    throw new IRVerificationException(
                            "The successor slot is unset: " + name(instruction));
            case BranchInstruction branch when branch.trueTarget() == null ->
                    throw new IRVerificationException(
                            "The true branch slot is unset: " + name(instruction));
            case BranchInstruction branch when branch.falseTarget() == null ->
                    throw new IRVerificationException(
                            "The false branch slot is unset: " + name(instruction));
            case Switch sw when sw.defaultTarget() == null -> throw new IRVerificationException(
                    "The switch default slot is unset: " + name(instruction));
            case BinaryOperator bin when bin.op() == null -> throw new IRVerificationException(
                    "The operation slot is unset: " + name(instruction));
            case BinaryOperator bin when bin.kind() == V -> throw new IRVerificationException(
                    "The type slot is unset: " + name(instruction));
            case BranchIf condition when condition.condition() == null ->
                    throw new IRVerificationException(
                            "The condition slot is unset: " + name(instruction));
            case UnaryOperator un when un.op() == null -> throw new IRVerificationException(
                    "The operation slot is unset: " + name(instruction));
            case UnaryOperator un when un.kind() == V -> throw new IRVerificationException(
                    "The type slot is unset: " + name(instruction));
            case Convert convert when convert.op() == null -> throw new IRVerificationException(
                    "The conversion slot is unset: " + name(instruction));
            case Cmp cmp when cmp.op() == null -> throw new IRVerificationException(
                    "The operation slot is unset: " + name(instruction));
            case NewInstance alloc when alloc.instanceType() == null ->
                    throw new IRVerificationException(
                            "The type slot is unset: " + name(instruction));
            case NewArray alloc when alloc.arrayType() == null -> throw new IRVerificationException(
                    "The array slot is unset: " + name(instruction));
            case FilledNewArray fill when fill.arrayType() == null ->
                    throw new IRVerificationException(
                            "The array slot is unset: " + name(instruction));
            case ArrayElementAccess access when access.componentKind() == null ->
                    throw new IRVerificationException(
                            "The component slot is unset: " + name(instruction));
            case CheckCast cast when cast.targetType() == null -> throw new IRVerificationException(
                    "The type slot is unset: " + name(instruction));
            case InstanceOf test when test.targetType() == null ->
                    throw new IRVerificationException(
                            "The type slot is unset: " + name(instruction));
            case Monitor monitor when monitor.operation() == null ->
                    throw new IRVerificationException(
                            "The operation slot is unset: " + name(instruction));
            case FieldAccess access when access.field() == null ->
                    throw new IRVerificationException(
                            "The field slot is unset: " + name(instruction));
            case Invoke invoke when invoke.invokeKind() == null ->
                    throw new IRVerificationException(
                            "The kind slot is unset: " + name(instruction));
            case Invoke invoke when invoke.target() == null -> throw new IRVerificationException(
                    "The target slot is unset: " + name(instruction));
            case Invoke invoke when invoke.invokeKind() != InvokeKind.STATIC
                    && invoke.receiver() == null -> throw new IRVerificationException(
                    "The receiver slot is unset: " + name(instruction));
            case InvokePolymorphic invoke when invoke.target() == null ->
                    throw new IRVerificationException(
                            "The target slot is unset: " + name(instruction));
            case InvokePolymorphic invoke when invoke.callProto() == null ->
                    throw new IRVerificationException(
                            "The call-proto slot is unset: " + name(instruction));
            case InvokePolymorphic invoke when invoke.receiver() == null ->
                    throw new IRVerificationException(
                            "The receiver slot is unset: " + name(instruction));
            case InvokeCustom invoke when invoke.callSite() == null ->
                    throw new IRVerificationException(
                            "The call-site slot is unset: " + name(instruction));
            case PlainInstruction ignored -> { /* nop */ }
            case PlainThrowingInstruction ignored -> { /* nop */ }
            case BranchInstruction ignored -> { /* nop */ }
            case Switch ignored -> { /* nop */ }
            case Throw ignored -> { /* nop */ }
            case MethodExit ignored -> { /* nop */ }
        }
    }

    private static void checkBranchTargets(BranchInstruction branch) {
        var expected = identitySet();
        expected.add(branch.trueTarget());
        expected.add(branch.falseTarget());
        var actual = identitySet();
        for (var transition : branch.successors()) {
            actual.add(transition.to());
        }
        if (!expected.equals(actual)) {
            throw new IRVerificationException(
                    "the branch successors do not match its targets: " + name(branch));
        }
    }

    private static void checkSwitchTargets(Switch instruction) {
        var expected = identitySet();
        if (instruction.defaultTarget() != null) {
            expected.add(instruction.defaultTarget());
        }
        expected.addAll(instruction.cases().values());
        var actual = identitySet();
        for (var transition : instruction.successors()) {
            actual.add(transition.to());
        }
        if (!expected.equals(actual)) {
            throw new IRVerificationException(
                    "the switch successors do not match its cases: " + name(instruction));
        }
    }

    private static void checkPhi(PhiNode node) {
        var collector = node.collector();
        var predecessors = new LinkedHashSet<>(collector.predecessors());
        if (!node.pairs().keySet().equals(predecessors)) {
            throw new IRVerificationException(
                    "the phi pairs do not match the collector's predecessors: "
                            + name(collector));
        }
        TypeKind kind = null;
        for (var pair : node.pairs().values()) {
            var pairKind = pair.kind();
            if (kind == null) {
                kind = pairKind;
            } else if (kind != pairKind) {
                throw new IRVerificationException(
                        "the phi pairs disagree on kind: " + name(collector));
            }
        }
        if (kind == V) {
            throw new IRVerificationException(
                    "the phi pairs have no value kind: " + name(collector));
        }
        if (kind == U) {
            var first = node.pairs().values().iterator().next();
            var same = true;
            for (var value : node.pairs().values()) {
                if (value != first) {
                    same = false;
                    break;
                }
            }
            if (!same) {
                throw new IRVerificationException(
                        "an uninitialized phi node merges different values: "
                                + name(collector));
            }
        }
    }

    private static void checkAvailable(IRMethod method, Dominators dominators,
                                       IRValue value,
                                       IRInstruction use, Transition edge, String what) {
        if (value instanceof Parameter parameter && (parameter.index() >= method.parameters().size()
                || !parameter.equals(method.parameters().get(parameter.index())))) {
            throw new IRVerificationException("Parameter belongs to another method");
        }
        var definition = value.source();
        if (definition == null) {
            return;
        }
        if (definition.owner() != method) {
            throw new IRVerificationException(
                    what + " is defined by another method's instruction");
        }
        boolean available = edge == null ? dominators.isAvailable(value, use)
                : dominators.isAvailable(value, edge);
        if (!available) {
            throw new IRVerificationException(
                    what + " is not available at the use: " + name(definition)
                            + " at " + name(use));
        }
    }

    private static boolean isInitializer(Invoke invoke) {
        return invoke.invokeKind() == InvokeKind.DIRECT && invoke.target().isInstanceInitializer();
    }

    // Verified uninitialized phis have identical inputs on every edge.
    private static IRValue allocation(IRValue value) {
        while (value instanceof PhiNode phi) value = phi.pairs().values().iterator().next();
        return value;
    }

    private static void checkInitializers(IRInstruction entry, Set<IRInstruction> reachable) {
        int calls = 0;
        for (var node : reachable) {
            if (node instanceof Invoke invoke && isInitializer(invoke)) calls++;
        }
        if (calls == 0) return;
        // A unique call site can only initialize twice if execution can revisit it.
        // Peel the acyclic prefix once, keeping the exact path check for the rest.
        var remaining = new LinkedHashMap<IRInstruction, Integer>();
        var unique = new HashSet<IRValue>();
        var repeated = new HashSet<IRValue>();
        if (calls > 8) {
            for (var node : reachable) {
                if (node instanceof Invoke invoke && isInitializer(invoke)) {
                    var receiver = allocation(invoke.receiver());
                    if (!unique.add(receiver)) repeated.add(receiver);
                }
            }
            var queue = new ArrayDeque<IRInstruction>();
            queue.add(entry);
            while (!queue.isEmpty()) {
                for (var edge : queue.remove().successors()) {
                    var next = edge.to();
                    if (next instanceof MethodExit) continue;
                    int count = remaining.getOrDefault(next, next.predecessors().size()) - 1;
                    remaining.put(next, count);
                    if (count == 0) queue.add(next);
                }
            }
        }
        for (var node : reachable) {
            if (node instanceof Invoke invoke && isInitializer(invoke)
                    && (remaining.getOrDefault(node, -1) != 0 || repeated.contains(allocation(invoke.receiver())))) {
                checkFreshReceiver(invoke);
            }
        }
    }

    private static void checkFreshReceiver(Invoke call) {
        var receiver = allocation(call.receiver());
        var seen = identitySet();
        var work = new ArrayDeque<IRInstruction>();
        work.add(call);
        seen.add(call);
        while (!work.isEmpty()) {
            for (var edge : work.remove().predecessors()) {
                var previous = edge.from();
                // Executing new-instance again creates a fresh object, even in a loop.
                if (previous == receiver && edge.isNormal()) continue;
                if (edge.isNormal() && previous instanceof Invoke invoke && isInitializer(invoke)
                        && receiver.equals(allocation(invoke.receiver()))) {
                    throw new IRVerificationException("Receiver already initialized: " + name(call));
                }
                if (seen.add(previous)) work.add(previous);
            }
        }
    }

    private static void checkConstructorReturns(IRMethod method) {
        if (!method.isConstructor() || !method.hasThis()) {
            return;
        }
        // Follow only paths on which this has not yet been initialized. A failed
        // constructor call leaves its handlers in the incoming state.
        var thiz = method.parameters().getFirst();
        var seen = identitySet();
        var work = new ArrayDeque<IRInstruction>();
        seen.add(method.entry());
        work.add(method.entry());
        while (!work.isEmpty()) {
            var instruction = work.remove();
            if (instruction instanceof ReturnVoid || instruction instanceof ReturnValue) {
                throw new IRVerificationException(
                        "Constructor returns before initialization: " + name(instruction));
            }
            boolean initializes = instruction instanceof Invoke invoke && isInitializer(invoke)
                    && thiz.equals(allocation(invoke.receiver()));
            for (var edge : instruction.successors()) {
                if (initializes && edge.isNormal()) continue;
                if (seen.add(edge.to())) work.add(edge.to());
            }
        }
    }

    private static void expect(IRInstruction instruction, int normal, int expectedNormal,
                               int catches) {
        if (normal != expectedNormal) {
            throw new IRVerificationException(
                    "expected " + expectedNormal + " normal successors, found " + normal
                            + ": " + name(instruction));
        }
        if (catches != 0) {
            throw new IRVerificationException(
                    "expected no catch edges, found " + catches
                            + ": " + name(instruction));
        }
    }

    private static Set<IRInstruction> identitySet() {
        return new LinkedHashSet<>();
    }

    private static String name(IRInstruction instruction) {
        return instruction.getClass().getSimpleName()
                + "@" + Integer.toHexString(System.identityHashCode(instruction));
    }
}
