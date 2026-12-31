package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NewInstance;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.code.iface.ArrayAccess;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BinaryOperator;

/**
 * A monotone per-edge nullability analysis over SSA values.
 */
public final class NullFactAnalysis {
    public enum Nullability {BOTTOM, NULL, NON_NULL, UNKNOWN}

    /**
     * Snapshot for the analyzed graph. Recompute after changing instructions, operands or edges.
     */
    public static final class Facts {
        private final Map<IRInstruction, List<Transition>> predecessors;
        private final Map<IRValue, Nullability> values;
        private final Map<Transition, Map<IRValue, Nullability>> edges;

        private Facts(Map<IRInstruction, List<Transition>> predecessors,
                      Map<IRValue, Nullability> values,
                      Map<Transition, Map<IRValue, Nullability>> edges) {
            this.predecessors = predecessors;
            this.values = values;
            this.edges = edges;
        }

        /**
         * The best fact independent of a particular incoming path.
         */
        public Nullability get(IRValue value) {
            return values.getOrDefault(value, initial(value));
        }

        /**
         * The fact at the beginning of an instruction.
         */
        public Nullability before(IRInstruction instruction, IRValue value) {
            Nullability result = Nullability.BOTTOM;
            for (var edge : predecessors.getOrDefault(instruction, List.of())) {
                if (edges.containsKey(edge)) result = join(result, on(edge, value));
            }
            return result == Nullability.BOTTOM ? get(value) : result;
        }

        /**
         * The fact on one exact edge, including its successful operation or branch outcome.
         */
        public Nullability on(Transition edge, IRValue value) {
            var facts = edges.get(edge);
            return facts == null ? get(value) : facts.getOrDefault(value, get(value));
        }
    }

    private NullFactAnalysis() {
    }

    private static Map<IRInstruction, List<Transition>> predecessors(IRMethod method) {
        var result = new LinkedHashMap<IRInstruction, List<Transition>>();
        for (var node : IRRewriter.reachableFrom(method.entry())) {
            result.put(node, List.copyOf(node.predecessors()));
        }
        return result;
    }

    public static Facts analyze(IRMethod method) {
        return analyze(method, null);
    }

    static Facts analyze(IRMethod method, Set<IRValue> candidates) {
        Objects.requireNonNull(method);
        var index = UseIndex.compute(method);
        var tracked = candidates == null ? null : close(index, candidates);
        var values = new LinkedHashMap<IRValue, Nullability>();
        var states = propagate(method, NullFactAnalysis::join, (incoming, edge, input, result) -> {
            var node = incoming.to();
            if (node instanceof PhiCollector collector) {
                for (var phi : index.phis(collector)) {
                    if (tracked != null && !tracked.contains(phi)) continue;
                    var argument = phi.get(incoming);
                    var fact = input.getOrDefault(argument, initial(argument));
                    values.merge(phi, fact, NullFactAnalysis::join);
                    result.put(phi, fact);
                }
            } else if (edge.isNormal()) {
                transfer(node, edge, result, tracked);
            }
        });
        return new Facts(predecessors(method), values, states);
    }

    static Set<IRValue> close(UseIndex index, Set<IRValue> candidates) {
        var result = new LinkedHashSet<IRValue>();
        var pending = new ArrayDeque<IRValue>();
        for (var candidate : candidates) {
            var value = candidate;
            if (value instanceof ThrowingIdentity identity) value = identity.value();
            if (value != null && result.add(value)) pending.add(value);
        }
        while (!pending.isEmpty()) {
            for (var use : index.usesOf(pending.removeFirst())) {
                if (!(use instanceof UseIndex.PhiInput input)) continue;
                var phi = input.user();
                if (!result.add(phi)) continue;
                pending.add(phi);
                for (var argument : phi.pairs().values()) {
                    if (result.add(argument)) pending.add(argument);
                }
            }
        }
        return result;
    }

    private static Nullability initial(IRValue value) {
        if (value instanceof NullConstant) return Nullability.NULL;
        if (value instanceof NewInstance || value instanceof NewArray || value instanceof FilledNewArray
                || value instanceof Constant constant && constant.kind() == TypeKind.L
                || value instanceof Parameter parameter && parameter.isThis() && parameter.kind() == TypeKind.L) {
            return Nullability.NON_NULL;
        }
        return Nullability.UNKNOWN;
    }

    interface Transfer<F> {
        void apply(Transition incoming, Transition outgoing, Map<IRValue, F> input, Map<IRValue, F> result);
    }

    // Both analyses carry phi definitions in the flow state. Reading all arguments from the
// incoming edge makes assignments simultaneous, including on a loop back edge.
    static <F> Map<Transition, Map<IRValue, F>> propagate(IRMethod method, BinaryOperator<F> join,
                                                          Transfer<F> transfer) {
        var states = new LinkedHashMap<Transition, Map<IRValue, F>>();
        var flow = new ArrayDeque<Transition>();
        var queued = new LinkedHashSet<Transition>();
        var entry = method.entry().next();
        if (entry != null) {
            states.put(entry, Map.of());
            queued.add(entry);
            flow.add(entry);
        }
        while (!flow.isEmpty()) {
            var incoming = flow.removeFirst();
            queued.remove(incoming);
            var input = states.get(incoming);
            var node = incoming.to();
            for (var edge : node.successors()) {
                var next = new LinkedHashMap<>(input);
                // A new execution of this definition invalidates a previous iteration's checks.
                next.remove(node);
                transfer.apply(incoming, edge, input, next);
                var old = states.get(edge);
                if (old != null) {
                    // Missing overrides denote the unrefined value, in either arrival order.
                    next.keySet().retainAll(old.keySet());
                    next.replaceAll((value, fact) -> join.apply(old.get(value), fact));
                    if (old.equals(next)) continue;
                }
                states.put(edge, next);
                if (queued.add(edge)) flow.add(edge);
            }
        }
        return states;
    }

    static InstanceOf successfulTest(BranchIf branch, Transition edge) {
        var test = branch.left() instanceof InstanceOf left ? left
                : branch.right() instanceof InstanceOf right ? right : null;
        if (test == null) return null;
        var other = branch.left() == test ? branch.right() : branch.left();
        if (!(other instanceof IntConstant literal) || (literal.value() != 0 && literal.value() != 1)) {
            return null;
        }
        boolean truth = edge.kind() == Transition.Branch.TRUE;
        boolean success = switch (branch.condition()) {
            case EQ_INT -> truth == (literal.value() == 1);
            case NE_INT -> truth != (literal.value() == 1);
            default -> false;
        };
        return success ? test : null;
    }

    private static void transfer(IRInstruction node, Transition edge, Map<IRValue, Nullability> result,
                                 Set<IRValue> tracked) {
        if (node instanceof BranchIf branch) {
            boolean truth = edge.kind() == Transition.Branch.TRUE;
            if (branch.condition().isObject()) {
                if (branch.right() instanceof NullConstant) {
                    boolean isNull = (branch.condition() == Condition.EQ_OBJ) == truth;
                    put(result, tracked, branch.left(), isNull ? Nullability.NULL : Nullability.NON_NULL);
                }
                if (branch.left() instanceof NullConstant) {
                    boolean isNull = (branch.condition() == Condition.EQ_OBJ) == truth;
                    put(result, tracked, branch.right(), isNull ? Nullability.NULL : Nullability.NON_NULL);
                }
            } else {
                var test = successfulTest(branch, edge);
                if (test != null) put(result, tracked, test.value(), Nullability.NON_NULL);
            }
            return;
        }
        var nonnull = switch (node) {
            case ArrayAccess access -> access.array();
            case InstanceGet get -> get.object();
            case InstancePut put -> put.object();
            case Monitor monitor -> monitor.object();
            case Invoke invoke -> invoke.receiver();
            case InvokePolymorphic invoke -> invoke.receiver();
            default -> null;
        };
        put(result, tracked, nonnull, Nullability.NON_NULL);
    }

    private static void put(Map<IRValue, Nullability> result, Set<IRValue> tracked,
                            IRValue value, Nullability fact) {
        if (tracked == null || tracked.contains(value)) result.put(value, fact);
    }

    static Nullability join(Nullability a, Nullability b) {
        if (a == Nullability.BOTTOM) return b;
        if (b == Nullability.BOTTOM) return a;
        return a == b ? a : Nullability.UNKNOWN;
    }
}
