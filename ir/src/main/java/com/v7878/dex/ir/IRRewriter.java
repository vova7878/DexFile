package com.v7878.dex.ir;

import static com.v7878.dex.ir.code.Transition.Branch;
import static com.v7878.dex.ir.code.Transition.Catch;
import static com.v7878.dex.ir.code.Transition.Next;
import static com.v7878.dex.ir.code.Transition.SwitchCase;
import static com.v7878.dex.ir.code.Transition.SwitchDefault;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.BranchInstruction;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.MethodEntry;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.PlainInstruction;
import com.v7878.dex.ir.code.PlainThrowingInstruction;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.StaticPut;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.iface.OneOperand;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.code.iface.Throwing;
import com.v7878.dex.ir.code.iface.TwoOperand;
import com.v7878.dex.ir.util.ReachablePhis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Traversal and structural edits of a method graph. Occurrence queries are provided by
 * {@link UseIndex}; value replacement is
 * separate from edge replacement. Callers maintain dominance, transfer
 * requirements and remove unreachable code before verification.
 */
public final class IRRewriter {
    private IRRewriter() {
    }

    /**
     * Returns a breadth-first snapshot including the root.
     */
    public static List<IRInstruction> reachableFrom(IRInstruction root) {
        return reachableFrom(List.of(root));
    }

    /**
     * Returns each reachable instruction once, in root and successor order.
     */
    public static List<IRInstruction> reachableFrom(Collection<? extends IRInstruction> roots) {
        var seen = new LinkedHashSet<IRInstruction>();
        var order = new ArrayList<IRInstruction>();
        for (var root : roots) {
            if (seen.add(Objects.requireNonNull(root))) {
                order.add(root);
            }
        }
        for (int i = 0; i < order.size(); i++) {
            for (var edge : order.get(i).successors()) {
                if (seen.add(edge.to())) {
                    order.add(edge.to());
                }
            }
        }
        return order;
    }

    /**
     * Returns the breadth-first snapshot without the method entry and exit.
     */
    public static List<IRInstruction> reachable(IRMethod method) {
        var order = reachableFrom(method.entry());
        order.removeIf(node -> node == method.entry() || node == method.exit());
        return order;
    }

    /**
     * Returns the first normal target in successor order.
     *
     * @throws IllegalStateException if no normal edge exists
     */
    public static IRInstruction normalSuccessor(IRInstruction instruction) {
        for (var edge : instruction.successors()) {
            if (edge.isNormal()) {
                return edge.to();
            }
        }
        throw new IllegalStateException("No normal successor of " + instruction);
    }

    private static void checkSource(IRInstruction node) {
        if (node instanceof MethodEntry) {
            throw new IllegalArgumentException("Cannot remove the method entry");
        }
        for (var edge : node.predecessors()) {
            if (edge.isCatch()) {
                throw new IllegalStateException("Cannot redirect an incoming catch edge");
            }
        }
    }

    private static Transition continuation(IRInstruction node) {
        checkSource(node);
        if (!(node instanceof PlainExecution plain) || node instanceof ReturnValue
                || node instanceof ReturnVoid || node instanceof CatchHandlerEntry) {
            throw new IllegalArgumentException("Expected a nonterminal plain instruction");
        }
        if (plain.next() == null) {
            throw new IllegalStateException("Missing continuation");
        }
        return plain.next();
    }

    /**
     * Replaces a plain instruction with one instruction, as in {@link #replaceWithChain}.
     */
    public static void replaceWith(IRInstruction from, PlainExecution replacement) {
        replaceWithChain(from, (IRInstruction) replacement, replacement);
    }

    /**
     * Inserts an internally wired chain in place of a plain instruction.
     * Its last instruction takes the continuation and its phi inputs.
     * The first instruction inherits the requirements. The original retains its catches for a subsequent move.
     */
    public static void replaceWithChain(IRInstruction from, IRInstruction first, PlainExecution last) {
        var old = continuation(from);
        if (first == from || last == from || first.owner() != from.owner()
                || last.owner() != from.owner() || first instanceof MethodEntry
                || first instanceof CatchHandlerEntry || last instanceof MethodEntry) {
            throw new IllegalArgumentException("Invalid replacement chain");
        }
        var fresh = last.setNext(old.to() == from ? first : old.to());
        from.requirements().forEach(first::require);
        redirectEdges(from, first);
        rekeyPhiPairs(old, fresh);
        detach(from);
    }

    /**
     * Redirects normal incoming edges without changing phi inputs.
     */
    public static void redirectEdges(IRInstruction from, IRInstruction to) {
        redirectPredecessors(from, to);
    }

    /**
     * Returns redirected edges in predecessor order. Phi inputs remain the caller's responsibility.
     */
    public static List<Transition> redirectPredecessors(IRInstruction from, IRInstruction to) {
        checkSource(from);
        if (from.owner() != to.owner() || to instanceof MethodEntry || to instanceof CatchHandlerEntry) {
            throw new IllegalArgumentException("Invalid normal target");
        }
        var edges = new ArrayList<>(from.predecessors());
        edges.replaceAll(edge -> redirect(edge.from(), edge.kind(), to));
        return edges;
    }

    /**
     * Redirects normal predecessors to the continuation, replicating its phi
     * inputs. Removes outgoing catches. A self-loop stays in place.
     */
    public static void bypass(IRInstruction instruction) {
        var edge = continuation(instruction);
        if (edge.to() == instruction) {
            return;
        }
        var edits = new Edits(instruction.owner());
        edits.bypass(instruction, edge);
    }

    /**
     * Removes reachable no-ops or empty normal collectors of the requested
     * kind. Keeps requirements, handler entries and a representative of each
     * cycle consisting entirely of removable instructions.
     */
    public static void removeEmpty(IRMethod method, Class<? extends PlainInstruction> kind) {
        if (kind != Nop.class && kind != PhiCollector.class) {
            throw new IllegalArgumentException("Expected Nop or PhiCollector");
        }
        var edits = new Edits(method);
        var order = reachable(method);
        var required = new LinkedHashSet<IRValue>();
        for (var node : order) required.addAll(node.requirements());
        required.addAll(method.exit().requirements());
        for (var node : order.reversed()) {
            if (node.getClass() != kind || required.contains(node) || !node.requirements().isEmpty()) {
                continue;
            }
            var edge = ((PlainInstruction) node).next();
            if (edge.to() != node && !(node instanceof PhiCollector phi && !edits.inputs(phi).isEmpty())) {
                edits.bypass(node, edge);
            }
        }
    }

    /**
     * Removes a batch of dead computations in reverse snapshot order.
     * Callers must prove that their results and exceptional edges are dead.
     * A loop made entirely of dead computations becomes a no-op loop.
     */
    public static void removeDead(IRMethod method, List<IRInstruction> dead) {
        for (var node : dead) {
            if (node.owner() != method || !node.requirements().isEmpty()) {
                throw new IllegalArgumentException("Invalid dead instruction");
            }
            continuation(node);
        }
        var edits = new Edits(method);
        for (var node : dead.reversed()) {
            var edge = continuation(node);
            if (edge.to() == node) {
                replaceWith(node, Nop.of(method));
            } else {
                edits.bypass(node, edge);
            }
            clearSuccessors(node, edits);
        }
    }

    // Removing uses can leave extra entries, but must never introduce new phis.
    private static final class Edits {
        private final IRMethod method;
        private Map<PhiCollector, List<PhiNode>> phis;

        Edits(IRMethod method) {
            this.method = method;
        }

        List<PhiNode> inputs(IRInstruction target) {
            if (!(target instanceof PhiCollector collector)) {
                return List.of();
            }
            if (phis == null) {
                phis = ReachablePhis.of(method);
            }
            return phis.getOrDefault(collector, List.of());
        }

        void bypass(IRInstruction node, Transition edge) {
            var fresh = redirectPredecessors(node, edge.to());
            transfer(edge, fresh, true);
            if (node instanceof Throwing throwing) {
                for (var branch : List.copyOf(node.successors())) {
                    if (branch.isCatch()) {
                        remove(throwing, branch);
                    }
                }
            }
            detach(node);
        }

        void transfer(Transition old, List<Transition> fresh, boolean move) {
            var nodes = inputs(old.to());
            for (var phi : nodes) {
                var value = phi.get(old);
                if (value == null) continue;
                for (var edge : fresh) {
                    if (!old.to().predecessors().contains(edge)
                            || phi.get(edge) != null && phi.get(edge) != value) {
                        throw new IllegalArgumentException("Invalid or conflicting phi input");
                    }
                }
            }
            for (var phi : nodes) {
                var value = move ? phi.remove(old) : phi.get(old);
                if (value != null) {
                    for (var edge : fresh) {
                        phi.add(edge, value);
                    }
                }
            }
        }

        void remove(Throwing source, Transition edge) {
            transfer(edge, List.of(), true);
            if (edge.kind() instanceof Catch(TypeId type)) {
                source.removeCatch(type);
            } else {
                source.removeCatchAll();
            }
        }
    }

    /**
     * Moves reachable phi inputs to another edge of the same collector.
     */
    public static void rekeyPhiPairs(Transition old, Transition fresh) {
        rekeyPhiPairs(old, List.of(fresh));
    }

    /**
     * Moves reachable phi inputs to all listed edges, dropping them for an empty list.
     */
    public static void rekeyPhiPairs(Transition old, List<Transition> fresh) {
        new Edits(old.from().owner()).transfer(old, fresh, true);
    }

    /**
     * Copies reachable phi inputs without removing the original pairs.
     */
    public static void copyPhiPairs(Transition old, Transition fresh) {
        copyPhiPairs(old, List.of(fresh));
    }

    /**
     * Copies reachable phi inputs to all listed predecessors of the same collector.
     */
    public static void copyPhiPairs(Transition old, List<Transition> fresh) {
        new Edits(old.from().owner()).transfer(old, fresh, false);
    }

    /**
     * Appends the source handlers and their phi inputs to the destination, then removes the originals.
     */
    public static void moveCatches(PlainThrowingInstruction from, PlainThrowingInstruction to) {
        transferCatches(from, to, true);
    }

    /**
     * Appends the source handlers and their phi inputs in table order. Conflicting catches are rejected.
     */
    public static void copyCatches(PlainThrowingInstruction from, PlainThrowingInstruction to) {
        transferCatches(from, to, false);
    }

    private static void transferCatches(PlainThrowingInstruction from, PlainThrowingInstruction to,
                                        boolean move) {
        if (from == to || from.owner() != to.owner()) {
            throw new IllegalArgumentException("Expected distinct instructions in the same method");
        }
        var edges = from.successors().stream().filter(Transition::isCatch).toList();
        for (var edge : edges) {
            if (to.catchAllBranch() != null || edge.kind() instanceof Catch(TypeId type)
                    && to.catchBranch(type) != null) {
                throw new IllegalArgumentException("Conflicting handler");
            }
        }
        var edits = new Edits(from.owner());
        var added = new ArrayList<Transition>();
        for (var edge : edges) {
            added.add(edge.kind() instanceof Catch(TypeId type)
                    ? to.addCatch(type, edge.to()) : to.addCatchAll(edge.to()));
        }
        for (int i = 0; i < edges.size(); i++) {
            edits.transfer(edges.get(i), List.of(added.get(i)), false);
        }
        if (move) {
            for (var edge : edges) edits.remove(from, edge);
        }
    }

    /**
     * Sets the plain instruction's continuation to itself, preserving its catches.
     */
    public static void detach(IRInstruction instruction) {
        if (instruction instanceof MethodEntry || !(instruction instanceof PlainExecution plain)) {
            throw new IllegalArgumentException("Expected a plain instruction other than entry");
        }
        plain.setNext(instruction);
    }

    /**
     * Replaces the selected branch with a plain instruction and drops the other edge's phi inputs.
     */
    public static void replaceBranchWithJump(BranchIf branch, PlainExecution replacement, boolean taken) {
        replaceBranch(branch, replacement, taken, new Edits(branch.owner()));
    }

    /**
     * Replaces selected reachable branches with no-ops in breadth-first order.
     * Each decision selects the true or false edge. Clears outgoing edges of
     * discarded regions, including replacements that became unreachable.
     */
    public static void replaceBranches(IRMethod method, Map<BranchIf, Boolean> decisions) {
        if (decisions.isEmpty()) return;
        var order = reachable(method);
        var edits = new Edits(method);
        for (int i = 0; i < order.size(); i++) {
            if (!(order.get(i) instanceof BranchIf branch)) continue;
            var taken = decisions.get(branch);
            if (taken == null) continue;
            var jump = Nop.of(method);
            branch.requirements().forEach(jump::require);
            replaceBranch(branch, jump, taken, edits);
            order.set(i, jump);
        }
        var live = new LinkedHashSet<IRInstruction>();
        live.addAll(reachableFrom(method.entry()));
        for (var node : order) {
            if (!live.contains(node)) clearSuccessors(node, edits);
        }
    }

    private static void replaceBranch(BranchIf branch, PlainExecution replacement,
                                      boolean taken, Edits edits) {
        var kept = taken ? branch.trueBranch() : branch.falseBranch();
        var dropped = taken ? branch.falseBranch() : branch.trueBranch();
        if (kept == null) throw new IllegalStateException("Missing selected edge");
        if (branch.owner() != replacement.owner() || replacement instanceof MethodEntry
                || replacement instanceof CatchHandlerEntry) {
            throw new IllegalArgumentException("Invalid jump replacement");
        }
        var target = (IRInstruction) replacement;
        var fresh = replacement.setNext(kept.to() == branch ? target : kept.to());
        redirectEdges(branch, target);
        edits.transfer(kept, List.of(fresh), true);
        if (dropped != null) edits.transfer(dropped, List.of(), true);
        branch.setTrueTarget(null);
        branch.setFalseTarget(null);
    }

    /**
     * Removes one switch case and its reachable phi inputs.
     */
    public static void removeSwitchCase(Switch sw, int key) {
        var edge = sw.caseBranch(key);
        if (edge != null) {
            new Edits(sw.owner()).transfer(edge, List.of(), true);
            sw.removeCase(key);
        }
    }

    /**
     * Replaces the switch with a jump along one exact edge and discards the others.
     */
    public static void replaceSwitchWithJump(Switch sw, PlainExecution replacement,
                                             Transition selected) {
        if (sw.owner() != replacement.owner() || replacement instanceof MethodEntry
                || replacement instanceof CatchHandlerEntry || selected.from() != sw
                || !sw.successors().contains(selected)) {
            throw new IllegalArgumentException("Invalid switch replacement");
        }
        var edits = new Edits(sw.owner());
        var target = (IRInstruction) replacement;
        var fresh = replacement.setNext(selected.to() == sw ? target : selected.to());
        redirectEdges(sw, target);
        edits.transfer(selected, List.of(fresh), true);
        for (var edge : List.copyOf(sw.successors())) {
            if (edge != selected) edits.transfer(edge, List.of(), true);
        }
        sw.setDefault(null);
        for (int key : List.copyOf(sw.cases().keySet())) sw.removeCase(key);
    }

    /**
     * Replaces a two-way branch with a jump along one exact edge and discards the other.
     */
    public static void replaceBranchWithJump(BranchIf branch, PlainExecution replacement,
                                             Transition selected) {
        if (branch.owner() != replacement.owner() || replacement instanceof MethodEntry
                || replacement instanceof CatchHandlerEntry || selected.from() != branch
                || !branch.successors().contains(selected)) {
            throw new IllegalArgumentException("Invalid branch replacement");
        }
        var edits = new Edits(branch.owner());
        var target = (IRInstruction) replacement;
        var fresh = replacement.setNext(selected.to() == branch ? target : selected.to());
        redirectEdges(branch, target);
        edits.transfer(selected, List.of(fresh), true);
        for (var edge : List.copyOf(branch.successors())) {
            if (edge != selected) edits.transfer(edge, List.of(), true);
        }
        branch.setTrueTarget(null);
        branch.setFalseTarget(null);
    }

    /**
     * Removes a typed catch and its phi inputs, returning the old edge or null.
     */
    public static Transition removeCatchEdge(Throwing throwing, TypeId exception) {
        var edge = throwing.catchBranch(Objects.requireNonNull(exception));
        if (edge != null) new Edits(throwing.owner()).remove(throwing, edge);
        return edge;
    }

    /**
     * Promotes a typed handler to catch-all and discards later handlers. Returns null if absent.
     */
    public static Transition replaceCatchWithCatchAll(Throwing throwing, TypeId exception) {
        var old = throwing.catchBranch(Objects.requireNonNull(exception));
        if (old == null) return null;
        var edges = List.copyOf(throwing.successors());
        var edits = new Edits(throwing.owner());
        edits.inputs(old.to());
        int index = edges.indexOf(old);
        for (int i = edges.size() - 1; i > index; i--) {
            edits.remove(throwing, edges.get(i));
        }
        throwing.removeCatch(exception);
        var fresh = throwing.addCatchAll(old.to());
        edits.transfer(old, List.of(fresh), true);
        return fresh;
    }

    /**
     * Clears all outgoing slots and drops their reachable phi inputs.
     */
    public static void clearSuccessors(IRInstruction instruction) {
        clearSuccessors(instruction, new Edits(instruction.owner()));
    }

    private static void clearSuccessors(IRInstruction instruction, Edits edits) {
        if (instruction instanceof MethodEntry) {
            throw new IllegalArgumentException("Cannot clear method entry");
        }
        for (var edge : List.copyOf(instruction.successors())) {
            if (edge.isCatch()) {
                edits.remove((Throwing) instruction, edge);
            } else {
                edits.transfer(edge, List.of(), true);
                if (edge.kind() instanceof SwitchCase(int key)) {
                    ((Switch) instruction).removeCase(key);
                } else {
                    redirect(instruction, edge.kind(), null);
                }
            }
        }
    }

    /**
     * A single-use substitution batch over an immutable occurrence index.
     * Schedule all changes before application. Slots use the values captured by the index, while
     * occurrence lookup and scheduled changes use value equality. Do not edit the graph between
     * computing the index and applying the batch. Callers preserve availability and local identity.
     */
    public static final class ValueEdits {
        private final UseIndex index;
        private final Map<IRValue, IRValue> changes;
        private boolean applied;

        public ValueEdits(IRMethod method) {
            this(UseIndex.compute(method));
        }

        /**
         * Uses {@code index} without rescanning its method.
         */
        public ValueEdits(UseIndex index) {
            this.index = Objects.requireNonNull(index);
            changes = new LinkedHashMap<>();
        }

        /**
         * Returns original occurrences, including repeated slots, without allocating a copy.
         */
        public List<UseIndex.Use> usesOf(IRValue value) {
            return index.usesOf(value);
        }

        /**
         * Schedules a simultaneous replacement. Conflicting replacements and foreign
         * definitions are rejected before mutation.
         */
        public void replace(IRValue value, IRValue replacement) {
            if (applied) throw new IllegalStateException("Batch already applied");
            Objects.requireNonNull(value);
            Objects.requireNonNull(replacement);
            var source = replacement.source();
            if (source != null && source.owner() != index.method()
                    || replacement instanceof Parameter parameter
                    && !index.method().parameters().contains(parameter)) {
                throw new IllegalArgumentException("Foreign replacement");
            }
            var old = changes.putIfAbsent(value, replacement);
            if (old != null && !old.equals(replacement)) {
                throw new IllegalArgumentException("Conflicting replacement");
            }
        }

        /**
         * Updates original slots once, without recursively substituting replacement values.
         * An exception may leave earlier slots updated; the batch is not transactional.
         */
        public void apply() {
            if (applied) throw new IllegalStateException("Batch already applied");
            applied = true;
            for (var entry : changes.entrySet()) {
                for (var use : index.usesOf(entry.getKey())) {
                    if (use instanceof UseIndex.Operand operand && operand.value().equals(entry.getKey())) {
                        setOperand(operand, entry.getValue());
                    } else if (use instanceof UseIndex.Requirement requirement) {
                        requirement.user().setRequirement(requirement.index(), entry.getValue());
                    } else if (use instanceof UseIndex.PhiInput input) {
                        input.user().put(input.edge(), entry.getValue());
                    }
                }
            }
        }

        private static void setOperand(UseIndex.Operand use, IRValue value) {
            switch (use.user()) {
                case Invoke invoke -> {
                    if (use.slot().kind() == UseIndex.Slot.Kind.RECEIVER) {
                        invoke.setReceiver(value);
                    } else {
                        invoke.setArgument(use.slot().index(), value);
                    }
                }
                case InvokePolymorphic invoke -> {
                    if (use.slot().kind() == UseIndex.Slot.Kind.RECEIVER) {
                        invoke.setReceiver(value);
                    } else {
                        invoke.setArgument(use.slot().index(), value);
                    }
                }
                case InvokeCustom invoke -> invoke.setArgument(use.slot().index(), value);
                case FilledNewArray fill -> fill.setElement(use.slot().index(), value);
                case FillArrayData fill -> {
                    if (use.slot().kind() == UseIndex.Slot.Kind.ARRAY) {
                        fill.setArray(value);
                    } else {
                        fill.setValue(use.slot().index(), value);
                    }
                }
                case Switch sw -> sw.setKey(value);
                case NewArray alloc -> alloc.setSize(value);
                case ArrayPut put -> {
                    switch (use.slot().kind()) {
                        case ARRAY -> put.setArray(value);
                        case INDEX -> put.setIndex(value);
                        default -> put.setValue(value);
                    }
                }
                case InstancePut put -> {
                    if (use.slot().kind() == UseIndex.Slot.Kind.OBJECT) put.setObject(value);
                    else put.setValue(value);
                }
                case StaticPut put -> put.setValue(value);
                case ReturnValue ret -> ret.setValue(value);
                case Throw thr -> thr.setException(value);
                case Monitor mon -> mon.setObject(value);
                case TwoOperand operands -> {
                    if (use.operandIndex() == 0) operands.setOperand1(value);
                    else operands.setOperand2(value);
                }
                case OneOperand operand -> operand.setOperand1(value);
                default -> throw new IllegalStateException("Unsupported operand occurrence");
            }
        }
    }

    /**
     * Applies one simultaneous substitution to operands, requirements and reachable phi inputs.
     */
    public static void substitute(IRMethod method, Map<IRValue, IRValue> substitution) {
        Objects.requireNonNull(method);
        if (substitution.isEmpty()) return;
        for (var node : reachableFrom(method.entry())) {
            substituteOperands(node, substitution);
            var requirements = node.requirements();
            for (int i = 0; i < requirements.size(); i++) {
                var replacement = substitution.get(requirements.get(i));
                if (replacement != null) node.setRequirement(i, replacement);
            }
        }
        for (var group : ReachablePhis.of(method).values()) {
            for (var phi : group) {
                for (var pair : phi.pairs().entrySet()) {
                    var replacement = substitution.get(pair.getValue());
                    if (replacement != null) phi.put(pair.getKey(), replacement);
                }
            }
        }
    }

    /**
     * Returns values used by reachable operands, requirements and phi inputs.
     */
    public static Set<IRValue> usedValues(IRMethod method) {
        var used = new LinkedHashSet<IRValue>();
        for (var node : reachableFrom(method.entry())) {
            used.addAll(node.operands());
            used.addAll(node.requirements());
        }
        used.remove(null);
        for (var group : ReachablePhis.of(method).values()) {
            for (var phi : group) used.addAll(phi.pairs().values());
        }
        return used;
    }

    static Transition redirect(IRInstruction source, Transition.Kind kind,
                               IRInstruction to) {
        return switch (kind) {
            case Next ignored -> ((PlainExecution) source).setNext(to);
            case Branch direction -> redirectBranch(
                    (BranchInstruction) source, direction, to);
            case SwitchDefault ignored -> ((Switch) source).setDefault(to);
            case SwitchCase(int key) -> ((Switch) source).putCase(key, to);
            default -> throw shouldNotReachHere();
        };
    }

    private static Transition redirectBranch(BranchInstruction source,
                                             Branch direction,
                                             IRInstruction to) {
        if (direction == Branch.TRUE) {
            return source.setTrueTarget(to);
        }
        return source.setFalseTarget(to);
    }

    private static void substituteOperands(IRInstruction instruction,
                                           Map<IRValue, IRValue> substitution) {
        switch (instruction) {
            case Invoke invoke -> {
                if (invoke.receiver() != null) {
                    invoke.setReceiver(resolve(invoke.receiver(), substitution));
                }
                substituteEach(invoke.arguments().size(),
                        invoke.arguments()::get, invoke::setArgument, substitution);
            }
            case InvokePolymorphic invoke -> {
                invoke.setReceiver(resolve(invoke.receiver(), substitution));
                substituteEach(invoke.arguments().size(),
                        invoke.arguments()::get, invoke::setArgument, substitution);
            }
            case InvokeCustom invoke -> substituteEach(invoke.arguments().size(),
                    invoke.arguments()::get, invoke::setArgument,
                    substitution);
            case FilledNewArray fill -> substituteEach(fill.elements().size(),
                    fill.elements()::get, fill::setElement, substitution);
            case FillArrayData fill -> {
                fill.setArray(resolve(fill.array(), substitution));
                substituteEach(fill.values().size(),
                        fill.values()::get, fill::setValue, substitution);
            }
            case Switch sw -> sw.setKey(resolve(sw.key(), substitution));
            case NewArray alloc -> alloc.setSize(resolve(alloc.size(), substitution));
            case ArrayPut put -> {
                put.setArray(resolve(put.array(), substitution));
                put.setIndex(resolve(put.index(), substitution));
                put.setValue(resolve(put.value(), substitution));
            }
            case InstancePut put -> {
                put.setObject(resolve(put.object(), substitution));
                put.setValue(resolve(put.value(), substitution));
            }
            case StaticPut put -> put.setValue(resolve(put.value(), substitution));
            case ReturnValue ret -> ret.setValue(resolve(ret.value(), substitution));
            case Throw thr -> thr.setException(resolve(thr.exception(), substitution));
            case Monitor mon -> mon.setObject(resolve(mon.object(), substitution));
            case TwoOperand bin -> {
                bin.setOperand1(resolve(bin.operand1(), substitution));
                bin.setOperand2(resolve(bin.operand2(), substitution));
            }
            case OneOperand un -> un.setOperand1(resolve(un.operand1(), substitution));
            default -> { /* no value operands */ }
        }
    }

    private interface Setter {
        void set(int index, IRValue value);
    }

    private interface Getter {
        IRValue get(int index);
    }

    private static void substituteEach(int size, Getter getter, Setter setter,
                                       Map<IRValue, IRValue> substitution) {
        for (int i = 0; i < size; i++) {
            setter.set(i, resolve(getter.get(i), substitution));
        }
    }

    private static IRValue resolve(IRValue value,
                                   Map<IRValue, IRValue> substitution) {
        var replacement = substitution.get(value);
        return replacement != null ? replacement : value;
    }
}
