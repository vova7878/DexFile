package com.v7878.dex.ir;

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
import com.v7878.dex.ir.code.ExceptionValue;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.MethodEntry;
import com.v7878.dex.ir.code.MethodExit;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.code.iface.Throwing;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Creates detached instruction copies with fresh identity and remapped SSA operands.
 */
public final class IRCloner {
    private final IRMethod target;
    private final Map<IRValue, IRValue> values = new IdentityHashMap<>();
    private final Map<IRInstruction, IRInstruction> instructions = new IdentityHashMap<>();

    public IRCloner(IRMethod target) {
        this.target = Objects.requireNonNull(target);
    }

    public IRCloner map(IRValue original, IRValue replacement) {
        values.put(Objects.requireNonNull(original), Objects.requireNonNull(replacement));
        return this;
    }

    /**
     * Maps an original value; a later mapping replaces an earlier one. Constants are shared unless mapped.
     */
    public IRValue value(IRValue original) {
        if (original == null) return null;
        if (values.containsKey(original)) return values.get(original);
        if (original instanceof Constant) return original;
        if (original instanceof ExceptionValue exception) {
            var copy = instruction(exception.source());
            if (copy instanceof CatchHandlerEntry handler) return handler.exceptionValue();
        }
        return values.getOrDefault(original, original);
    }

    public IRInstruction copy(IRInstruction original) {
        if (original.owner() == null) throw new IllegalArgumentException("Invalid source");
        var existing = instructions.get(original);
        if (existing != null) return existing;
        var result = shell(original);
        instructions.put(original, result);
        values.put(original, result);
        populate(original, result);
        return result;
    }

    private IRInstruction shell(IRInstruction original) {
        return switch (original) {
            case Nop ignored -> Nop.of(target);
            case SourcePosition ignored -> SourcePosition.of(target);
            case DefineLocal local ->
                    DefineLocal.of(target, local.type(), local.name(), local.signature());
            case LocalPut ignored -> LocalPut.of(target);
            case BinaryOperator ignored -> BinaryOperator.of(target);
            case UnaryOperator ignored -> UnaryOperator.of(target);
            case Convert ignored -> Convert.of(target);
            case Cmp ignored -> Cmp.of(target);
            case ArrayLength ignored -> ArrayLength.of(target);
            case ArrayGet ignored -> ArrayGet.of(target);
            case ArrayPut ignored -> ArrayPut.of(target);
            case NewArray ignored -> NewArray.of(target);
            case NewInstance ignored -> NewInstance.of(target);
            case FilledNewArray ignored -> FilledNewArray.of(target);
            case FillArrayData ignored -> FillArrayData.of(target);
            case CheckCast ignored -> CheckCast.of(target);
            case InstanceOf ignored -> InstanceOf.of(target);
            case InstanceGet ignored -> InstanceGet.of(target);
            case InstancePut ignored -> InstancePut.of(target);
            case StaticGet ignored -> StaticGet.of(target);
            case StaticPut ignored -> StaticPut.of(target);
            case Monitor ignored -> Monitor.of(target);
            case ReturnValue ignored -> ReturnValue.of(target);
            case ReturnVoid ignored -> ReturnVoid.of(target);
            case Throw ignored -> Throw.of(target);
            case ThrowingIdentity ignored -> ThrowingIdentity.of(target);
            case Invoke ignored -> Invoke.of(target);
            case InvokePolymorphic ignored -> InvokePolymorphic.of(target);
            case InvokeCustom ignored -> InvokeCustom.of(target);
            case BranchIf ignored -> BranchIf.of(target);
            case Switch ignored -> Switch.of(target);
            case CatchHandlerEntry ignored -> CatchHandlerEntry.of(target);
            case PhiCollector ignored -> PhiCollector.of(target);
            case MethodEntry ignored -> target.entry();
            case MethodExit ignored -> target.exit();
        };
    }

    private void populate(IRInstruction original, IRInstruction result) {
        switch (original) {
            case SourcePosition source -> {
                var position = (SourcePosition) result;
                position.setFile(source.file());
                position.setLine(source.line());
            }
            case LocalPut source -> {
                var put = (LocalPut) result;
                put.setOperand1(value(source.operand1()));
                put.setOperand2(value(source.operand2()));
            }
            case BinaryOperator source -> {
                var op = (BinaryOperator) result;
                op.setOp(source.op());
                op.setKind(source.kind());
                op.setLeft(value(source.left()));
                op.setRight(value(source.right()));
            }
            case UnaryOperator source -> {
                var op = (UnaryOperator) result;
                op.setOp(source.op());
                op.setKind(source.kind());
                op.setOperand1(value(source.operand1()));
            }
            case Convert source -> {
                var op = (Convert) result;
                op.setOp(source.op());
                op.setOperand1(value(source.operand1()));
            }
            case Cmp source -> {
                var op = (Cmp) result;
                op.setOp(source.op());
                op.setLeft(value(source.left()));
                op.setRight(value(source.right()));
            }
            case ArrayLength source -> ((ArrayLength) result).setArray(value(source.array()));
            case ArrayGet source -> {
                var get = (ArrayGet) result;
                get.setComponentKind(source.componentKind());
                get.setArray(value(source.array()));
                get.setIndex(value(source.index()));
            }
            case ArrayPut source -> {
                var put = (ArrayPut) result;
                put.setComponentKind(source.componentKind());
                put.setArray(value(source.array()));
                put.setIndex(value(source.index()));
                put.setValue(value(source.value()));
            }
            case NewArray source -> {
                var alloc = (NewArray) result;
                alloc.setArrayType(source.arrayType());
                alloc.setSize(value(source.size()));
            }
            case NewInstance source ->
                    ((NewInstance) result).setInstanceType(source.instanceType());
            case FilledNewArray source -> {
                var fill = (FilledNewArray) result;
                fill.setArrayType(source.arrayType());
                for (var element : source.elements()) fill.addElement(value(element));
            }
            case FillArrayData source -> {
                var fill = (FillArrayData) result;
                fill.setComponentKind(source.componentKind());
                fill.setArray(value(source.array()));
                for (var element : source.values()) fill.addValue(value(element));
            }
            case CheckCast source -> {
                var cast = (CheckCast) result;
                cast.setTargetType(source.targetType());
                cast.setValue(value(source.value()));
            }
            case InstanceOf source -> {
                var test = (InstanceOf) result;
                test.setTargetType(source.targetType());
                test.setValue(value(source.value()));
            }
            case InstanceGet source -> {
                var get = (InstanceGet) result;
                get.setField(source.field());
                get.setObject(value(source.object()));
            }
            case InstancePut source -> {
                var put = (InstancePut) result;
                put.setField(source.field());
                put.setObject(value(source.object()));
                put.setValue(value(source.value()));
            }
            case StaticGet source -> ((StaticGet) result).setField(source.field());
            case StaticPut source -> {
                var put = (StaticPut) result;
                put.setField(source.field());
                put.setValue(value(source.value()));
            }
            case Monitor source -> {
                var monitor = (Monitor) result;
                monitor.setOperation(source.operation());
                monitor.setObject(value(source.object()));
            }
            case ReturnValue source -> ((ReturnValue) result).setValue(value(source.value()));
            case Throw source -> ((Throw) result).setException(value(source.exception()));
            case ThrowingIdentity source ->
                    ((ThrowingIdentity) result).setValue(value(source.value()));
            case Invoke source -> {
                var call = (Invoke) result;
                call.setInvokeKind(source.invokeKind());
                call.setTarget(source.target());
                call.setReceiver(value(source.receiver()));
                for (var argument : source.arguments()) call.addArgument(value(argument));
            }
            case InvokePolymorphic source -> {
                var call = (InvokePolymorphic) result;
                call.setTarget(source.target());
                call.setCallProto(source.callProto());
                call.setReceiver(value(source.receiver()));
                for (var argument : source.arguments()) call.addArgument(value(argument));
            }
            case InvokeCustom source -> {
                var call = (InvokeCustom) result;
                call.setCallSite(source.callSite());
                for (var argument : source.arguments()) call.addArgument(value(argument));
            }
            case BranchIf source -> {
                var branch = (BranchIf) result;
                branch.setCondition(source.condition());
                branch.setLeft(value(source.left()));
                branch.setRight(value(source.right()));
            }
            case Switch source -> ((Switch) result).setKey(value(source.key()));
            default -> { /* no declarative slots */ }
        }
        for (var requirement : original.requirements()) result.require(value(requirement));
    }

    public IRInstruction instruction(IRInstruction original) {
        return instructions.get(original);
    }

    /**
     * Copies reachable non-exit nodes for inlining. Normal return edges are omitted;
     * uncaught catch-all edges target the target method's exit.
     */
    public Subgraph copySubgraph(IRMethod source) {
        Objects.requireNonNull(source);
        var originals = IRRewriter.reachable(source);
        var subgraph = new Subgraph();
        for (var original : originals) {
            var copy = shell(original);
            instructions.put(original, copy);
            values.put(original, copy);
            subgraph.nodes.add(copy);
        }
        for (var collector : ReachablePhis.of(source).values()) {
            for (var phi : collector) {
                var copy = PhiNode.of((PhiCollector) instruction(phi.collector()));
                values.put(phi, copy);
                subgraph.phis.put(phi, copy);
            }
        }
        for (var original : originals) populate(original, instruction(original));
        for (var original : originals) {
            var copy = instruction(original);
            for (var edge : original.successors()) {
                var destination = instruction(edge.to());
                if (destination == null && edge.to() == source.exit() && edge.isCatch())
                    destination = target.exit();
                if (destination == null || edge.to() == source.exit() && !edge.isCatch()) continue;
                var fresh = switch (edge.kind()) {
                    case Transition.Next ignored -> ((PlainExecution) copy).setNext(destination);
                    case Transition.Branch direction -> direction == Transition.Branch.TRUE
                            ? ((BranchIf) copy).setTrueTarget(destination)
                            : ((BranchIf) copy).setFalseTarget(destination);
                    case Transition.SwitchDefault ignored ->
                            ((Switch) copy).setDefault(destination);
                    case Transition.SwitchCase(int key) ->
                            ((Switch) copy).putCase(key, destination);
                    case Transition.Catch type ->
                            ((Throwing) copy).addCatch(type.exception(), destination);
                    case Transition.CatchAll ignored -> ((Throwing) copy).addCatchAll(destination);
                };
                subgraph.edges.put(edge, fresh);
            }
        }
        for (var entry : subgraph.phis.entrySet()) {
            for (var pair : entry.getKey().pairs().entrySet()) {
                var fresh = subgraph.edges.get(pair.getKey());
                if (fresh != null) entry.getValue().add(fresh, value(pair.getValue()));
            }
        }
        return subgraph;
    }

    public static final class Subgraph {
        private final List<IRInstruction> nodes = new ArrayList<>();
        private final Map<Transition, Transition> edges = new IdentityHashMap<>();
        private final Map<PhiNode, PhiNode> phis = new IdentityHashMap<>();

        private Subgraph() {
        }

        public List<IRInstruction> nodes() {
            return List.copyOf(nodes);
        }

        public Transition edge(Transition original) {
            return edges.get(original);
        }

        public PhiNode phi(PhiNode original) {
            return phis.get(original);
        }
    }
}
