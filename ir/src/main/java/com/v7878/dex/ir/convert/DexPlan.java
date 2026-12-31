package com.v7878.dex.ir.convert;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.ExceptionValue;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.MethodEntry;
import com.v7878.dex.ir.code.Nop;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ReturnValue;
import com.v7878.dex.ir.code.ReturnVoid;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.Switch;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class DexPlan {
    static final class Position {
        final int index;
        final IRInstruction node;
        final Set<DefineLocal> locals = new LinkedHashSet<>();
        final Set<IRValue> inputs = new LinkedHashSet<>();
        final Set<PhiNode> phis = new LinkedHashSet<>();
        String file;
        Integer line;
        boolean queued;
        boolean resultUsed;
        int rangeStart = -1;
        int scratchStart;

        Position(int index, IRInstruction node) {
            this.index = index;
            this.node = node;
        }
    }

    final Map<DefineLocal, Parameter> parameters = new LinkedHashMap<>();
    final Set<ExceptionValue> exceptions = new LinkedHashSet<>();
    private final Map<PhiNode, TypeKind> kinds = new LinkedHashMap<>();

    // Verified phis agree with every reachable non-phi input. Sharing the
    // result across the walk avoids expanding a cyclic chain at each use.
    TypeKind kind(IRValue value) {
        if (!(value instanceof PhiNode root)) {
            return value.kind();
        }
        var known = kinds.get(root);
        if (known != null) {
            return known;
        }
        var work = new ArrayList<PhiNode>();
        work.add(root);
        kinds.put(root, TypeKind.V);
        for (int i = 0; i < work.size() && known == null; i++) {
            for (var input : work.get(i).pairs().values()) {
                if (!(input instanceof PhiNode phi)) {
                    known = input.kind();
                    break;
                }
                var type = kinds.putIfAbsent(phi, TypeKind.V);
                if (type == null) {
                    work.add(phi);
                } else if (type != TypeKind.V) {
                    known = type;
                    break;
                }
            }
        }
        if (known == null) {
            throw new IRConversionException("The phi has no concrete input");
        }
        for (var phi : work) {
            kinds.put(phi, known);
        }
        return known;
    }

    int width(IRValue value) {
        return switch (kind(value)) {
            case J, D -> 2;
            default -> 1;
        };
    }

    final IRMethod ir;
    final boolean release;
    final List<Position> order = new ArrayList<>();
    final Map<IRInstruction, Position> positions = new LinkedHashMap<>();

    DexPlan(IRMethod ir, boolean release) {
        this.ir = ir;
        this.release = release;
        layout();
        snapshots();
        requirements();
        if (!release) {
            var bound = new LinkedHashSet<Parameter>();
            for (var pos : order) {
                if (pos.node instanceof DefineLocal local && local.nextTarget() instanceof LocalPut put
                        && put.operand1() == local && put.operand2() instanceof Parameter parameter
                        && parameter.type().equals(local.type()) && bound.add(parameter)) {
                    parameters.put(local, parameter);
                } else if (!(pos.node instanceof MethodEntry || pos.node instanceof SourcePosition
                        || pos.node instanceof Nop || pos.node instanceof DefineLocal
                        || pos.node instanceof LocalPut || pos.node instanceof PhiCollector)) {
                    break;
                }
            }
        }
    }

    private void append(IRInstruction node) {
        var position = new Position(order.size(), node);
        order.add(position);
        positions.put(node, position);
    }

    private void layout() {
        var normal = new ArrayDeque<IRInstruction>();
        var handlers = new ArrayDeque<IRInstruction>();
        normal.push(ir.entry());
        while (!normal.isEmpty() || !handlers.isEmpty()) {
            var node = normal.isEmpty() ? handlers.remove() : normal.pop();
            if (positions.containsKey(node)) {
                continue;
            }
            append(node);
            var preferred = switch (node) {
                case BranchIf branch -> branch.falseBranch();
                case Switch table -> table.defaultBranch();
                default -> null;
            };
            for (var edge : node.successors()) {
                if (edge.to() == ir.exit()) {
                    if (edge.isNormal() && !(node instanceof ReturnVoid || node instanceof ReturnValue)) {
                        if (node == ir.entry()) {
                            throw new IRConversionException("The reachable code of the method contracts to "
                                    + "nothing: there is no instruction to emit");
                        }
                        throw new IRConversionException("A normal edge to the method exit from "
                                + node + " cannot be lowered: dex has no branch-to-return form");
                    }
                } else if (edge.isCatch()) {
                    handlers.add(edge.to());
                } else if (edge != preferred) {
                    normal.push(edge.to());
                }
            }
            if (preferred != null) {
                normal.push(preferred.to());
            }
        }
        append(ir.exit());
    }

    private void snapshots() {
        var entry = positions.get(ir.entry());
        entry.file = ir.sourceFile();
        var work = new ArrayDeque<Position>();
        // A displaced continuation inherits the source of its control-flow
        // predecessor, not the last instruction of an unrelated layout trace.
        var reached = new boolean[order.size()];
        reached[entry.index] = true;
        work.add(entry);
        while (!work.isEmpty()) {
            var pos = work.remove();
            if (pos.node instanceof SourcePosition source) {
                if (source.line() != null) pos.line = source.line();
                pos.file = source.file();
            }
            for (var edge : pos.node.successors()) {
                var next = positions.get(edge.to());
                if (!reached[next.index]) {
                    reached[next.index] = true;
                    next.line = pos.line;
                    next.file = pos.file;
                    work.add(next);
                }
            }
        }
        if (release) {
            return;
        }
        for (var pos : order) {
            if (pos.node instanceof DefineLocal local) {
                pos.locals.add(local);
            }
            if (pos.node instanceof LocalPut put) {
                pos.locals.add((DefineLocal) put.operand1());
            }
            for (var value : pos.node.requirements()) {
                if (value instanceof DefineLocal local) {
                    pos.locals.add(local);
                }
            }
            if (!pos.locals.isEmpty()) {
                enqueue(work, pos);
            }
        }
        while (!work.isEmpty()) {
            var pos = work.remove();
            pos.queued = false;
            for (var edge : pos.node.predecessors()) {
                var parent = positions.get(edge.from());
                if (parent == null) {
                    continue;
                }
                for (var local : pos.locals) {
                    if (pos.node != local && parent.locals.add(local)) {
                        enqueue(work, parent);
                    }
                }
            }
        }
    }

    private static void enqueue(ArrayDeque<Position> work, Position pos) {
        if (!pos.queued) {
            pos.queued = true;
            work.add(pos);
        }
    }

    private static boolean use(Position pos, IRValue value) {
        return value != null && !(value instanceof Constant || value instanceof DefineLocal)
                && pos.inputs.add(value);
    }

    // Inputs at a collector still name its phis. Substitute on the incoming
    // edge, never by mutating a partially substituted set of parallel reads.
    private void requirements() {
        var work = new ArrayDeque<Position>();
        for (var pos : order.reversed()) {
            if (!(release && pos.node instanceof LocalPut)) {
                for (var value : pos.node.operands()) {
                    use(pos, value);
                }
            }
            for (var value : pos.node.requirements()) {
                use(pos, value);
            }
            enqueue(work, pos);
        }
        while (!work.isEmpty()) {
            var pos = work.remove();
            pos.queued = false;
            for (var edge : pos.node.predecessors()) {
                var parent = positions.get(edge.from());
                if (parent == null) {
                    continue;
                }
                for (var input : parent == pos ? List.copyOf(pos.inputs) : pos.inputs) {
                    var value = input;
                    if (input instanceof PhiNode phi && phi.collector() == pos.node) {
                        pos.phis.add(phi);
                        value = phi.get(edge);
                    }
                    if (edge.isNormal() && parent.node instanceof CatchHandlerEntry handler
                            && value == handler.exceptionValue()) {
                        exceptions.add(handler.exceptionValue());
                        continue;
                    }
                    if (edge.isNormal() && value == parent.node) {
                        parent.resultUsed = true;
                        continue;
                    }
                    if (use(parent, value)) {
                        enqueue(work, parent);
                    }
                }
            }
        }
    }
}
