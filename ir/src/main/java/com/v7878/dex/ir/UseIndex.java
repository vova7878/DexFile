package com.v7878.dex.ir;

import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.iface.OneOperand;
import com.v7878.dex.ir.code.iface.TwoOperand;
import com.v7878.dex.ir.code.iface.ValueOperand;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * An immutable snapshot of value occurrences in a method graph. Values are
 * looked up using their value equality; instructions and phis retain identity equality. Reachable
 * instructions and method parameters are included even when unused; only phis
 * reached from uses are included. Compute a fresh snapshot after graph edits.
 */
public final class UseIndex {
    private final IRMethod method;
    private final List<IRValue> values;
    private final Map<IRValue, List<Use>> uses;
    private final Map<PhiCollector, List<PhiNode>> phis;

    private UseIndex(IRMethod method, List<IRValue> values,
                     Map<IRValue, List<Use>> uses,
                     Map<PhiCollector, List<PhiNode>> phis) {
        this.method = method;
        this.values = List.copyOf(values);
        this.uses = uses;
        this.phis = phis;
    }

    /**
     * Computes an occurrence snapshot of {@code method}.
     */
    public static UseIndex compute(IRMethod method) {
        return new Builder(Objects.requireNonNull(method)).build();
    }

    /**
     * Returns the indexed method.
     */
    public IRMethod method() {
        return method;
    }

    /**
     * Returns definitions and referenced values in deterministic discovery order.
     */
    public List<IRValue> values() {
        return values;
    }

    /**
     * Returns the original occurrences of {@code value}, retaining repeated
     * slots. An unknown or unused value has no occurrences.
     */
    public List<Use> usesOf(IRValue value) {
        return uses.getOrDefault(Objects.requireNonNull(value), List.of());
    }

    /**
     * Returns whether {@code value} has at least one indexed occurrence.
     */
    public boolean hasUses(IRValue value) {
        return !usesOf(value).isEmpty();
    }

    /**
     * Returns the live phis owned by {@code collector} in discovery order.
     */
    public List<PhiNode> phis(PhiCollector collector) {
        return phis.getOrDefault(Objects.requireNonNull(collector), List.of());
    }

    /**
     * An original occurrence of {@link #value()} in {@link #user()}.
     */
    public sealed interface Use permits Operand, Requirement, PhiInput {
        IRValue value();

        IRValue user();
    }

    /**
     * An instruction operand. {@code operandIndex} is its position in the
     * instruction's flattened operand list when the snapshot was computed.
     */
    public record Operand(IRInstruction user, IRValue value,
                          Slot slot, int operandIndex) implements Use {
    }

    /**
     * A survival requirement at its zero-based requirement-list index.
     */
    public record Requirement(IRInstruction user, IRValue value,
                              int index) implements Use {
    }

    /**
     * A phi input keyed by its exact incoming transition.
     */
    public record PhiInput(PhiNode user, IRValue value,
                           Transition edge) implements Use {
    }

    /**
     * A semantic operand role. The index is zero-based for argument and
     * variable element roles, and {@code -1} for fixed roles.
     */
    public record Slot(Kind kind, int index) {
        public enum Kind {
            RECEIVER, ARGUMENT, ELEMENT, DATA_VALUE,
            OPERAND1, OPERAND2, OPERAND3, VALUE,
            OBJECT, ARRAY, INDEX, SIZE, KEY, LOCAL, EXCEPTION
        }
    }

    private static final class Builder {
        private final IRMethod method;
        private final List<IRValue> values = new ArrayList<>();
        private final Set<IRValue> seen = new LinkedHashSet<>();
        private final Map<IRValue, List<Use>> uses = new LinkedHashMap<>();
        private final Map<PhiCollector, List<PhiNode>> phis = new LinkedHashMap<>();

        Builder(IRMethod method) {
            this.method = method;
        }

        UseIndex build() {
            method.parameters().forEach(this::discover);
            for (var node : IRRewriter.reachableFrom(method.entry())) {
                discover(node);
                if (node instanceof CatchHandlerEntry handler) {
                    discover(handler.exceptionValue());
                }
                addOperands(node);
                addRequirements(node);
            }
            for (var group : ReachablePhis.of(method).entrySet()) {
                var collectorPhis = List.copyOf(group.getValue());
                phis.put(group.getKey(), collectorPhis);
                for (var phi : collectorPhis) {
                    discover(phi);
                    for (var pair : phi.pairs().entrySet()) {
                        add(pair.getValue(), new PhiInput(phi, pair.getValue(), pair.getKey()));
                    }
                }
            }
            uses.replaceAll((value, occurrences) -> List.copyOf(occurrences));
            return new UseIndex(method, values, uses, phis);
        }

        private void discover(IRValue value) {
            if (seen.add(value)) {
                values.add(value);
            }
        }

        private void add(IRValue value, Use use) {
            if (value == null) {
                return;
            }
            discover(value);
            uses.computeIfAbsent(value, ignored -> new ArrayList<>()).add(use);
        }

        private void addOperand(IRInstruction user, IRValue value,
                                Slot.Kind kind, int slotIndex, int operandIndex) {
            add(value, new Operand(user, value, new Slot(kind, slotIndex), operandIndex));
        }

        private void addFixed(IRInstruction user, IRValue value,
                              Slot.Kind kind, int operandIndex) {
            addOperand(user, value, kind, -1, operandIndex);
        }

        private void addOperands(IRInstruction node) {
            switch (node) {
                case Invoke invoke -> addCall(invoke.receiver(), invoke.arguments(), node);
                case InvokePolymorphic invoke ->
                        addCall(invoke.receiver(), invoke.arguments(), node);
                case InvokeCustom invoke -> addEach(
                        node, invoke.arguments(), Slot.Kind.ARGUMENT, 0);
                case FilledNewArray fill -> addEach(
                        node, fill.elements(), Slot.Kind.ELEMENT, 0);
                case FillArrayData fill -> {
                    addFixed(node, fill.array(), Slot.Kind.ARRAY, 0);
                    addEach(node, fill.values(), Slot.Kind.DATA_VALUE, 1);
                }
                case LocalPut put -> {
                    addFixed(node, put.operand1(), Slot.Kind.LOCAL, 0);
                    addFixed(node, put.operand2(), Slot.Kind.VALUE, 1);
                }
                case ArrayPut put -> {
                    addFixed(node, put.array(), Slot.Kind.ARRAY, 0);
                    addFixed(node, put.index(), Slot.Kind.INDEX, 1);
                    addFixed(node, put.value(), Slot.Kind.VALUE, 2);
                }
                case ArrayGet get -> {
                    addFixed(node, get.array(), Slot.Kind.ARRAY, 0);
                    addFixed(node, get.index(), Slot.Kind.INDEX, 1);
                }
                case ArrayLength length -> addFixed(
                        node, length.array(), Slot.Kind.ARRAY, 0);
                case InstancePut put -> {
                    addFixed(node, put.object(), Slot.Kind.OBJECT, 0);
                    addFixed(node, put.value(), Slot.Kind.VALUE, 1);
                }
                case InstanceGet get -> addFixed(
                        node, get.object(), Slot.Kind.OBJECT, 0);
                case StaticPut put -> addFixed(
                        node, put.value(), Slot.Kind.VALUE, 0);
                case NewArray alloc -> addFixed(
                        node, alloc.size(), Slot.Kind.SIZE, 0);
                case Switch sw -> addFixed(node, sw.key(), Slot.Kind.KEY, 0);
                case ReturnValue ret -> addFixed(
                        node, ret.value(), Slot.Kind.VALUE, 0);
                case Throw thr -> addFixed(
                        node, thr.exception(), Slot.Kind.EXCEPTION, 0);
                case Monitor monitor -> addFixed(
                        node, monitor.object(), Slot.Kind.OBJECT, 0);
                case ValueOperand operand -> addFixed(
                        node, operand.value(), Slot.Kind.VALUE, 0);
                case TwoOperand operands -> {
                    addFixed(node, operands.operand1(), Slot.Kind.OPERAND1, 0);
                    addFixed(node, operands.operand2(), Slot.Kind.OPERAND2, 1);
                }
                case OneOperand operand -> addFixed(
                        node, operand.operand1(), Slot.Kind.OPERAND1, 0);
                default -> { /* no value operands */ }
            }
        }

        private void addCall(IRValue receiver, List<IRValue> arguments, IRInstruction user) {
            int operandIndex = 0;
            if (receiver != null) {
                addFixed(user, receiver, Slot.Kind.RECEIVER, operandIndex++);
            }
            addEach(user, arguments, Slot.Kind.ARGUMENT, operandIndex);
        }

        private void addEach(IRInstruction user, List<IRValue> operands,
                             Slot.Kind kind, int firstOperandIndex) {
            for (int i = 0; i < operands.size(); i++) {
                addOperand(user, operands.get(i), kind, i, firstOperandIndex + i);
            }
        }

        private void addRequirements(IRInstruction node) {
            var requirements = node.requirements();
            for (int i = 0; i < requirements.size(); i++) {
                var value = requirements.get(i);
                add(value, new Requirement(node, value, i));
            }
        }
    }
}
