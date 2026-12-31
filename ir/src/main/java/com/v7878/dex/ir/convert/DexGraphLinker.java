package com.v7878.dex.ir.convert;

import static com.v7878.dex.ir.code.Transition.Catch;

import com.v7878.collections.IntMap;
import com.v7878.dex.immutable.bytecode.InstructionN1c;
import com.v7878.dex.immutable.bytecode.InstructionN1i;
import com.v7878.dex.immutable.bytecode.InstructionN1l;
import com.v7878.dex.immutable.bytecode.InstructionN1x;
import com.v7878.dex.immutable.bytecode.InstructionN2c;
import com.v7878.dex.immutable.bytecode.InstructionN2i;
import com.v7878.dex.immutable.bytecode.InstructionN2x;
import com.v7878.dex.immutable.bytecode.InstructionN3x;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.BranchInstruction;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.SourcePosition;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.Transition.Branch;
import com.v7878.dex.ir.code.Transition.CatchAll;
import com.v7878.dex.ir.code.Transition.Kind;
import com.v7878.dex.ir.code.Transition.Next;
import com.v7878.dex.ir.code.Transition.SwitchCase;
import com.v7878.dex.ir.code.Transition.SwitchDefault;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.code.iface.Throwing;
import com.v7878.dex.ir.convert.DexControlFlow.Position;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;

final class DexGraphLinker {
    private final DexControlFlow graph;
    private final DexLocation location;
    private final IRMethod ir;
    private final int registerCount;

    DexGraphLinker(DexControlFlow graph) {
        this.graph = graph;
        location = graph.location;
        ir = graph.ir;
        registerCount = graph.implementation.getRegisterCount();
    }

    // Each reachable position has an earlier input. A later input may force a
    // new declaration at a join. Propagate that identity through its successors
    // rather than treating every change of inherited identity as a declaration.
    private void resolveIdentities() {
        var pending = new ArrayDeque<Position>();
        var queued = new BitSet();
        for (var pos : graph.reachable) {
            if (!pos.locals.isEmpty()) {
                pending.add(pos);
                queued.set(pos.index);
            }
        }
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            queued.clear(pos.index);
            location.at(pos.address, pos.opcode());
            if (!updateIdentities(pos)) continue;
            for (var edge : pos.out) {
                var next = graph.positionAtIndex(edge.to());
                if (!next.locals.isEmpty() && !queued.get(next.index)) {
                    queued.set(next.index);
                    pending.add(next);
                }
            }
        }
    }

    // Declarations are permanent. Every other slot inherits the identity of
    // its earliest input as long as all resolved inputs agree.
    private boolean updateIdentities(Position current) {
        boolean changed = false;
        for (int i = 0; i < current.locals.size(); i++) {
            int reg = current.locals.keyAt(i);
            if (current.declaredHere.get(reg)) continue;
            var sig = current.locals.valueAt(i);
            DefineLocal identity = null;
            boolean fresh = false;
            for (var edge : current.normalInputs) {
                var parent = graph.positionAtIndex(edge.from());
                if (!sig.equals(parent.locals.get(reg))) {
                    fresh = true;
                    break;
                }
                var carried = parent.identity.get(reg);
                if (carried != null && identity != carried) {
                    if (identity == null) {
                        identity = carried;
                    } else {
                        fresh = true;
                        break;
                    }
                }
            }
            if (!fresh) {
                for (var edge : current.exceptionalInputs) {
                    var parent = graph.positionAtIndex(edge.from());
                    if (!sig.equals(parent.locals.get(reg))) {
                        fresh = true;
                        break;
                    }
                    var carried = parent.identity.get(reg);
                    if (carried != null && identity != carried) {
                        if (identity == null) {
                            identity = carried;
                        } else {
                            fresh = true;
                            break;
                        }
                    }
                }
            }
            if (fresh || identity == null) {
                identity = DefineLocal.of(ir,
                        sig.type(), sig.name(), sig.signature());
                if (current.declaredHere.isEmpty()) {
                    current.declaredHere = new BitSet(registerCount);
                }
                current.declaredHere.set(reg);
            }
            if (current.identity.isEmpty()) {
                current.identity = new IntMap<>(1);
            }
            if (current.identity.put(reg, identity) != identity) changed = true;
        }
        return changed;
    }

    // The debug chain of a position's entry: a source position when the
    // (line, file) state disagrees with any execution predecessor, then
    // the locals starting at the position. Null when the entry carries
    // no debug instruction.
    private List<IRInstruction> entryChain(Position current) {
        List<IRInstruction> chain = null;
        if (current.line != null && disagreesWithPredecessors(current)) {
            var position = SourcePosition.of(ir);
            position.setLine(current.line);
            position.setFile(current.file);
            chain = new ArrayList<>(2);
            chain.add(position);
        }
        for (int i = 0; i < current.identity.size(); i++) {
            if (current.declaredHere.get(current.identity.keyAt(i))) {
                var local = current.identity.valueAt(i);
                if (chain == null) {
                    chain = new ArrayList<>(2);
                }
                chain.add(local);
            }
        }
        return chain;
    }

    // Whether any execution predecessor carries a different line or file:
    // the handler positions over their throwers included, and the first
    // position with a known line over the unknown entry state
    private boolean disagreesWithPredecessors(Position current) {
        for (var edge : current.normalInputs) {
            if (stateDisagrees(graph.positionAtIndex(edge.from()), current)) {
                return true;
            }
        }
        for (var edge : current.exceptionalInputs) {
            if (stateDisagrees(graph.positionAtIndex(edge.from()), current)) {
                return true;
            }
        }
        return false;
    }

    private static boolean stateDisagrees(Position from, Position to) {
        return !Objects.equals(from.line, to.line)
                || !Objects.equals(from.file, to.file);
    }

    // The register the instruction of the position writes; -1 when it
    // writes none. Every writing form keeps its destination in the first
    // register slot, so the instruction format decides the accessor. The
    // store and array-write forms share the writing formats but only
    // read their first register.
    private static int writtenRegister(Position p) {
        var opcode = p.opcode();
        var insn = p.insn();
        return switch (opcode.format()) {
            case Format12x, Format22x, Format32x -> ((InstructionN2x) insn).getRegister1();
            case Format21c, Format31c -> switch (opcode) {
                // the static stores read their register
                case SPUT, SPUT_WIDE, SPUT_OBJECT, SPUT_BOOLEAN,
                     SPUT_BYTE, SPUT_CHAR, SPUT_SHORT -> -1;
                default -> ((InstructionN1c) insn).getRegister1();
            };
            case Format22c -> switch (opcode) {
                // the instance stores read their register
                case IPUT, IPUT_WIDE, IPUT_OBJECT, IPUT_BOOLEAN,
                     IPUT_BYTE, IPUT_CHAR, IPUT_SHORT -> -1;
                default -> ((InstructionN2c) insn).getRegister1();
            };
            case Format23x -> switch (opcode) {
                // the array stores read their register
                case APUT, APUT_WIDE, APUT_OBJECT, APUT_BOOLEAN,
                     APUT_BYTE, APUT_CHAR, APUT_SHORT -> -1;
                default -> ((InstructionN3x) insn).getRegister1();
            };
            case Format22b, Format22s -> ((InstructionN2i) insn).getRegister1();
            case Format11n, Format21s, Format21ih, Format31i ->
                    ((InstructionN1i) insn).getRegister1();
            // the high half and the full wide literal keep the long
            // instruction shape
            case Format21lh, Format51l -> ((InstructionN1l) insn).getRegister1();
            case Format11x -> switch (opcode) {
                case MOVE_RESULT, MOVE_RESULT_WIDE, MOVE_RESULT_OBJECT,
                     MOVE_EXCEPTION -> ((InstructionN1x) insn).getRegister1();
                // the remaining one-register forms only read
                default -> -1;
            };
            // no writing form uses these formats
            default -> -1;
        };
    }

    // A debug descriptor describes how the debugger reads the register.
    // The instruction determines the value written on the normal edge.
    private LocalPut makePut(Position current) {
        int reg = writtenRegister(current);
        if (reg < 0) {
            return null;
        }
        var local = current.identity.get(reg);
        if (local == null) {
            return null;
        }
        int next = 0;
        Position to = null;
        for (var succ : current.out) {
            if (succ.kind() == Next.INSTANCE) {
                next++;
                to = graph.positionAtIndex(succ.to());
            }
        }
        if (next != 1 || to == current) {
            return null;
        }
        var put = new LocalPut(ir);
        put.setOperand1(local);
        return put;
    }

    // A local is required at an instruction when a direct successor
    // does not carry its identity: an outgoing transition to a position
    // of another local, or an edge to the method exit, which carries
    // nothing. That is the whole rule - the closes at identity
    // boundaries and the requirement at the returns and at the throwers
    // with a catch edge to the exit all fall out of it.
    void applyRequirements() {
        for (var current : graph.reachable) {
            location.at(current.address, current.opcode());
            if (current.identity.isEmpty()) {
                continue;
            }
            boolean exit = exitsToEmptyState(current.node);
            for (int i = 0; i < current.identity.size(); i++) {
                int reg = current.identity.keyAt(i);
                var local = current.identity.valueAt(i);
                boolean lost = exit;
                for (var succ : current.out) {
                    if (graph.positionAtIndex(succ.to()).identity.get(reg) != local) {
                        lost = true;
                        break;
                    }
                }
                if (lost) {
                    current.node.require(local);
                }
            }
        }
    }

    private boolean exitsToEmptyState(IRInstruction node) {
        for (var transition : node.successors()) {
            if (transition.to() == ir.exit()) {
                return true;
            }
        }
        return false;
    }

    static Transition edge(Position from, Kind kind) {
        return switch (kind) {
            case Next ignored -> {
                var f = (PlainExecution) from.node;
                // the local write rides the edge: the transition
                // entering the target leaves the write, not the writer
                yield from.put != null ? from.put.next() : f.next();
            }
            case Branch.TRUE -> {
                var f = (BranchInstruction) from.node;
                yield f.trueBranch();
            }
            case Branch.FALSE -> {
                var f = (BranchInstruction) from.node;
                yield f.falseBranch();
            }
            case Catch aCatch -> {
                var f = (Throwing) from.node;
                yield f.catchBranch(aCatch.exception());
            }
            case CatchAll ignored -> {
                var f = (Throwing) from.node;
                yield f.catchAllBranch();
            }
            case SwitchCase switchCase -> {
                var f = (Switch) from.node;
                yield f.caseBranch(switchCase.key());
            }
            case SwitchDefault ignored -> {
                var f = (Switch) from.node;
                yield f.defaultBranch();
            }
        };
    }

    private static void link(Position from, Position to, Kind kind) {
        var target = kind.isCatch() ? to.catchEntry : to.entry;
        switch (kind) {
            case Next ignored -> {
                var f = (PlainExecution) from.node;
                if (from.put != null) {
                    // the local write rides the writer's normal edge
                    from.put.setNext(target);
                    f.setNext(from.put);
                } else {
                    f.setNext(target);
                }
            }
            case Branch.TRUE -> {
                var f = (BranchInstruction) from.node;
                f.setTrueTarget(target);
            }
            case Branch.FALSE -> {
                var f = (BranchInstruction) from.node;
                f.setFalseTarget(target);
            }
            case Catch aCatch -> {
                var f = (Throwing) from.node;
                f.addCatch(aCatch.exception(), target);
            }
            case CatchAll ignored -> {
                var f = (Throwing) from.node;
                f.addCatchAll(target);
            }
            case SwitchCase switchCase -> {
                var f = (Switch) from.node;
                f.putCase(switchCase.key(), target);
            }
            case SwitchDefault ignored -> {
                var f = (Switch) from.node;
                f.setDefault(target);
            }
        }
    }

    // Collectors precede local declarations. Keep the instruction body after them,
    // even for a nop: it can carry the last use of a local defined at this PC.
    void link() {
        resolveIdentities();
        for (var current : graph.reachable) {
            location.at(current.address, current.opcode());
            var body = current.node;
            IRInstruction target = body;
            if (current.hasCollector()) {
                var collector = PhiCollector.of(ir);
                current.collector = collector;
                collector.setNext(target);
                target = collector;
            }
            if (current.isCatchTarget()) {
                var catchEntry = CatchHandlerEntry.of(ir);
                current.catchEntry = catchEntry;
                catchEntry.setNext(target);
            }
            current.entry = target;
            var chain = entryChain(current);
            if (chain != null) {
                // the chain takes over what followed the collector or
                // the catch entry; without either, the position's edges
                // land on the chain head directly
                var head = chain.getFirst();
                var anchor = current.collector != null
                        ? current.collector : current.catchEntry;
                if (anchor != null) {
                    ((PlainExecution) anchor).setNext(head);
                } else {
                    current.entry = head;
                }
                for (int i = 0; i + 1 < chain.size(); i++) {
                    ((PlainExecution) chain.get(i)).setNext(chain.get(i + 1));
                }
                ((PlainExecution) chain.getLast()).setNext(body);
            }
            current.put = makePut(current);
        }

        boolean first = true;
        for (var current : graph.reachable) {
            location.at(current.address, current.opcode());
            if (first) {
                link(graph.entrySlot, current, Next.INSTANCE);
                first = false;
            }
            boolean catchAll = false;
            for (var succ : current.out) {
                if (succ.kind() == CatchAll.INSTANCE) {
                    catchAll = true;
                }
                var target = graph.positionAtIndex(succ.to());
                location.target(target.address, succ.kind());
                link(current, target, succ.kind());
            }
            if (!catchAll && current.opcode().canThrow()) {
                ((Throwing) current.node).addCatchAll(ir.exit());
            }
        }
    }


}
