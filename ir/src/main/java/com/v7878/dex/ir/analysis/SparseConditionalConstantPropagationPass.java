package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.ExceptionValue;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.MethodExit;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.iface.PlainExecution;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Propagates constants only along executable exact control-flow edges.
 */
public final class SparseConditionalConstantPropagationPass implements IRPass {
    public static final SparseConditionalConstantPropagationPass INSTANCE =
            new SparseConditionalConstantPropagationPass();

    private SparseConditionalConstantPropagationPass() {
    }

    private enum Bottom implements Lattice {INSTANCE}

    private enum Variable implements Lattice {INSTANCE}

    private record Known(Constant value) implements Lattice {
    }

    private sealed interface Lattice permits Bottom, Variable, Known {
    }

    private static final Lattice BOTTOM = Bottom.INSTANCE;
    private static final Lattice VARIABLE = Variable.INSTANCE;

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        new Analysis(method).run();
    }

    private static final class Analysis {
        final IRMethod method;
        final List<IRInstruction> order;
        final UseIndex index;
        final Map<PhiCollector, List<PhiNode>> phis;
        final Map<IRValue, Lattice> states = new LinkedHashMap<>();
        final Map<IRValue, List<IRInstruction>> users = new LinkedHashMap<>();
        final Map<PhiNode, List<Transition>> phiEdges = new LinkedHashMap<>();
        final Set<Transition> executable;
        final Set<Transition> queuedEdges;
        final Set<IRValue> queuedValues;
        final Set<IRValue> required;
        final Set<IRInstruction> entered;

        {
            executable = new LinkedHashSet<>();
            queuedEdges = new LinkedHashSet<>();
            queuedValues = new LinkedHashSet<>();
            required = new LinkedHashSet<>();
            entered = new LinkedHashSet<>();
        }

        final ArrayDeque<Transition> flow = new ArrayDeque<>();
        final ArrayDeque<IRValue> ssa = new ArrayDeque<>();
        final ArrayDeque<IRValue> bottoms = new ArrayDeque<>();
        final ArrayDeque<PhiNode> phiBottoms = new ArrayDeque<>();
        final Set<IRValue> queuedBottoms = new LinkedHashSet<>();
        final Map<BranchIf, Boolean> decisions = new LinkedHashMap<>();
        final Map<Switch, Transition> switches = new LinkedHashMap<>();

        Analysis(IRMethod method) {
            this.method = method;
            order = IRRewriter.reachableFrom(method.entry());
            index = UseIndex.compute(method);
            for (var node : order) required.addAll(node.requirements());
            phis = new LinkedHashMap<>();
            for (var node : order) {
                if (node instanceof PhiCollector collector)
                    phis.put(collector, index.phis(collector));
                states.put(node, BOTTOM);
            }
            for (var value : index.values()) {
                if (value instanceof Parameter || value instanceof ExceptionValue) {
                    states.put(value, VARIABLE);
                } else {
                    states.putIfAbsent(value, BOTTOM);
                }
                if (!(value instanceof Constant)) {
                    for (var use : index.usesOf(value)) {
                        if (use instanceof UseIndex.Operand operand) {
                            users.computeIfAbsent(value, ignored -> new ArrayList<>()).add(operand.user());
                        }
                    }
                }
            }
            for (var group : phis.values()) {
                for (var phi : group) {
                    phiEdges.put(phi, List.copyOf(phi.pairs().keySet()));
                    queueBottom(phi);
                }
            }
        }

        void run() {
            open(method.entry().next());
            while (true) {
                while (!flow.isEmpty()) enter(flow.removeFirst());
                if (!ssa.isEmpty()) {
                    propagate(ssa.removeFirst());
                    continue;
                }
                if (!flushBottom()) break;
            }
            commit();
        }

        void queueBottom(IRValue value) {
            if (states.get(value) != BOTTOM || !queuedBottoms.add(value)) return;
            if (value instanceof PhiNode phi) phiBottoms.add(phi);
            else bottoms.add(value);
        }

        Lattice get(IRValue value) {
            if (value instanceof Constant constant) return new Known(constant);
            return states.getOrDefault(value, VARIABLE);
        }

        IRValue resolve(IRValue value) {
            return get(value) instanceof Known(Constant known) ? known : value;
        }

        void enter(Transition edge) {
            queuedEdges.remove(edge);
            var target = edge.to();
            if (target instanceof PhiCollector collector) {
                for (var phi : phis.getOrDefault(collector, List.of())) evaluate(phi);
            }
            boolean first = entered.add(target);
            if (first && target.kind() != TypeKind.V) queueBottom(target);
            if (first || target instanceof PhiCollector) visit(target);
        }

        void propagate(IRValue value) {
            queuedValues.remove(value);
            for (var user : users.getOrDefault(value, List.of())) {
                if (entered.contains(user)) visit(user);
            }
            for (var use : index.usesOf(value)) {
                if (use instanceof UseIndex.PhiInput input && executable.contains(input.edge())) {
                    evaluate(input.user());
                }
            }
        }

        void visit(IRInstruction node) {
            if (node instanceof MethodExit) return;
            if (ConstantEvaluator.supported(node)) {
                var result = ConstantEvaluator.evaluate(node, this::resolve);
                if (result instanceof Constant constant) update(node, new Known(constant));
                else if (node.operands().stream().anyMatch(value -> get(value) == VARIABLE)) {
                    update(node, VARIABLE);
                }
            } else if (!(node instanceof PhiCollector) && node.kind() != TypeKind.V) {
                update(node, VARIABLE);
            }
            if (node instanceof BranchIf branch) {
                var decision = decide(branch);
                if (decision != null) {
                    if (!required.contains(branch)) decisions.put(branch, decision);
                    open(decision ? branch.trueBranch() : branch.falseBranch());
                } else {
                    decisions.remove(branch);
                    open(branch.trueBranch());
                    open(branch.falseBranch());
                }
                return;
            }
            if (node instanceof Switch sw) {
                if (get(sw.key()) instanceof Known(
                        Constant constant
                ) && constant instanceof IntConstant key) {
                    var edge = sw.caseBranch(key.value());
                    if (edge == null) edge = sw.defaultBranch();
                    if (!required.contains(sw)) switches.put(sw, edge);
                    open(edge);
                } else {
                    switches.remove(sw);
                    for (var edge : sw.successors()) open(edge);
                }
                return;
            }
            if (node instanceof Throw || node instanceof NewArray alloc
                    && get(alloc.size()) instanceof Known(Constant constant)
                    && constant instanceof IntConstant size && size.value() < 0) {
                for (var edge : node.successors()) if (edge.isCatch()) open(edge);
                return;
            }
            if (AlwaysThrows.isAlwaysThrowing(node)) {
                for (var edge : node.successors()) if (edge.isCatch()) open(edge);
                return;
            }
            if (node instanceof PlainExecution plain) open(plain.next());
            if (node.canThrow()) {
                for (var edge : node.successors()) if (edge.isCatch()) open(edge);
            }
        }

        Boolean decide(BranchIf branch) {
            if (branch.left() == branch.right()) {
                return switch (branch.condition()) {
                    case EQ_INT, EQ_OBJ, GE_INT, LE_INT -> true;
                    case NE_INT, NE_OBJ, LT_INT, GT_INT -> false;
                };
            }
            if (!(get(branch.left()) instanceof Known(Constant a))
                    || !(get(branch.right()) instanceof Known(Constant b))) return null;
            if (branch.condition().isObject()) {
                boolean equal = a.equals(b);
                return switch (branch.condition()) {
                    case EQ_OBJ -> equal;
                    case NE_OBJ -> !equal;
                    default -> null;
                };
            }
            if (!(a instanceof IntConstant x) || !(b instanceof IntConstant y))
                return null;
            return switch (branch.condition()) {
                case EQ_INT -> x.value() == y.value();
                case NE_INT -> x.value() != y.value();
                case LT_INT -> x.value() < y.value();
                case GE_INT -> x.value() >= y.value();
                case GT_INT -> x.value() > y.value();
                case LE_INT -> x.value() <= y.value();
                default -> null;
            };
        }

        void evaluate(PhiNode phi) {
            Lattice result = BOTTOM;
            for (var edge : phiEdges.getOrDefault(phi, List.of())) {
                if (!executable.contains(edge)) continue;
                var input = phi.get(edge);
                if (input == null) continue;
                result = join(result, get(input));
                if (result == VARIABLE) break;
            }
            update(phi, result);
        }

        static Lattice join(Lattice left, Lattice right) {
            if (left == BOTTOM) return right;
            if (right == BOTTOM) return left;
            if (left == VARIABLE || right == VARIABLE) return VARIABLE;
            var a = ((Known) left).value();
            var b = ((Known) right).value();
            return a.equals(b) ? left : VARIABLE;
        }

        void update(IRValue value, Lattice next) {
            if (next == BOTTOM) return;
            var old = states.getOrDefault(value, BOTTOM);
            if (old.equals(next)) return;
            if (old == VARIABLE || !join(old, next).equals(next)) next = VARIABLE;
            states.put(value, next);
            queuedBottoms.remove(value);
            if (queuedValues.add(value)) ssa.add(value);
        }

        void open(Transition edge) {
            if (edge == null || !executable.add(edge)) return;
            if (queuedEdges.add(edge)) flow.add(edge);
        }

        boolean flushBottom() {
            while (true) {
                IRValue value;
                if (!bottoms.isEmpty()) value = bottoms.removeFirst();
                else if (!phiBottoms.isEmpty()) value = phiBottoms.removeFirst();
                else return false;
                if (!queuedBottoms.remove(value) || states.get(value) != BOTTOM) continue;
                update(value, VARIABLE);
                return true;
            }
        }

        void commit() {
            var substitutions = new LinkedHashMap<IRValue, IRValue>();
            for (var value : index.values()) {
                if (value instanceof IRInstruction instruction && !entered.contains(instruction))
                    continue;
                if (get(value) instanceof Known(Constant known) && !(value instanceof Constant)
                        && (known instanceof NullConstant || known instanceof IntConstant
                        || known instanceof LongConstant || known instanceof FloatConstant
                        || known instanceof DoubleConstant)) {
                    substitutions.put(value, known);
                }
            }
            IRRewriter.substitute(method, substitutions);
            IRRewriter.replaceBranches(method, decisions);
            var live = new LinkedHashSet<IRInstruction>();
            live.addAll(IRRewriter.reachableFrom(method.entry()));
            switches.forEach((sw, edge) -> {
                if (live.contains(sw)) {
                    var jump = Nop.of(method);
                    sw.requirements().forEach(jump::require);
                    IRRewriter.replaceSwitchWithJump(sw, jump, edge);
                }
            });
            if (!switches.isEmpty()) RedundantChecks.clearDiscarded(method, order);
        }
    }
}
