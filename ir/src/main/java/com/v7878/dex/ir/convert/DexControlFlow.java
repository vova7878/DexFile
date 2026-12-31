package com.v7878.dex.ir.convert;

import static com.v7878.dex.Opcode.INVOKE_STATIC;
import static com.v7878.dex.Opcode.INVOKE_STATIC_RANGE;
import static com.v7878.dex.Opcode.PACKED_SWITCH;
import static com.v7878.dex.Opcode.PACKED_SWITCH_PAYLOAD;
import static com.v7878.dex.Opcode.SPARSE_SWITCH_PAYLOAD;
import static com.v7878.dex.ir.code.Transition.Catch;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.collections.IntMap;
import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.immutable.bytecode.InstructionN0t;
import com.v7878.dex.immutable.bytecode.InstructionN1t;
import com.v7878.dex.immutable.bytecode.InstructionN2t;
import com.v7878.dex.immutable.bytecode.InstructionNrc;
import com.v7878.dex.immutable.bytecode.InstructionNv5c;
import com.v7878.dex.immutable.bytecode.SwitchPayload;
import com.v7878.dex.immutable.bytecode.iface.DualReferenceInstruction;
import com.v7878.dex.immutable.bytecode.iface.PayloadInstruction;
import com.v7878.dex.immutable.bytecode.iface.RegisterRangeInstruction;
import com.v7878.dex.immutable.bytecode.iface.VariableRegisterInstruction;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.LocalPut;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.Transition.Branch;
import com.v7878.dex.ir.code.Transition.CatchAll;
import com.v7878.dex.ir.code.Transition.Kind;
import com.v7878.dex.ir.code.Transition.Next;
import com.v7878.dex.ir.code.Transition.SwitchCase;
import com.v7878.dex.ir.code.Transition.SwitchDefault;
import com.v7878.dex.ir.convert.DexDebugInfo.LocalSig;
import com.v7878.dex.ir.convert.FromDexException.Reason;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

final class DexControlFlow {
    final IRMethod ir;
    final DexLocation location;
    final MethodImplementation implementation;
    final Position entrySlot;
    final IntMap<Position> positions;
    final ArrayList<Position> reachable;
    final int codeSize;

    DexControlFlow(IRMethod ir, MethodImplementation implementation, DexLocation location) {
        this.ir = ir;
        this.implementation = implementation;
        this.location = location;
        entrySlot = new Position(-1, -1, null, location);
        entrySlot.node = ir.entry();
        int offset = 0;
        var instructions = implementation.getInstructions();
        positions = new IntMap<>(instructions.size());
        for (int i = 0; i < instructions.size(); i++) {
            var insn = instructions.get(i);
            var slot = new Position(offset, i, insn, location);
            positions.append(offset, slot);
            offset += insn.getUnitCount();
        }
        codeSize = offset;
        reachable = new ArrayList<>(instructions.size());
    }

    record Edge(int from, int to, Kind kind) {
        Edge {
            Objects.requireNonNull(kind);
        }

        boolean isCatch() {
            return kind().isCatch();
        }

        boolean isFallThrough() {
            return kind() == Next.INSTANCE && from + 1 == to;
        }
    }

    static final class Position {
        final DexLocation location;
        final int address;
        final int index;
        private final Instruction insn;

        ProtoId callProto;
        PayloadInstruction payload;
        Position result;

        // The local signature live on each register of the position
        IntMap<LocalSig> locals = IntMap.empty();
        // The registers whose identity this position builds itself: a
        // built identity never re-validates against the parents
        BitSet declaredHere = new BitSet(0);
        // The local identity the position carries on each register,
        // resolved at link time from the signatures
        IntMap<DefineLocal> identity = IntMap.empty();
        // The winning line event and its file state; null when no event
        // covers the position
        Integer line;
        String file;
        // The single local write of the position's instruction; null when
        // the written register holds no live local
        LocalPut put;
        // Where the position's normal edges land: the collector, the entry
        // chain head or the instruction itself
        IRInstruction entry;

        final List<Edge> normalInputs = new ArrayList<>(1);
        List<Edge> exceptionalInputs = List.of();
        final Set<Edge> out = new LinkedHashSet<>(2);

        CatchHandlerEntry catchEntry;
        PhiCollector collector;
        IRInstruction node;

        // Intermediate line exclusively for phi nodes from catch transitions
        DexRegisterState handlerInput;
        // The line is either phi nodes from previous positions or an exact copy from fallthrough
        DexRegisterState before;
        DexRegisterState after;

        Position(int address, int index, Instruction insn, DexLocation location) {
            this.location = location;
            this.address = address;
            this.index = index;
            this.insn = insn;
        }

        public Opcode opcode() {
            return insn.getOpcode();
        }

        @SuppressWarnings("unchecked")
        public <I extends Instruction> I insn() {
            return (I) insn;
        }

        public boolean isCatchTarget() {
            return !exceptionalInputs.isEmpty();
        }

        public boolean hasCollector() {
            return normalInputs.size() > 1 || (isCatchTarget() && normalInputs.size() == 1);
        }

        public DexRegisterState before() {
            return before != null ? before : handlerInput;
        }
    }

    static String address(int address) {
        return "0x" + Integer.toHexString(address);
    }

    static String describe(Position pos) {
        return pos.index < 0 ? "method entry" : address(pos.address) + ": " + pos.opcode();
    }

    static RuntimeException invalidBranchTarget(Position current) {
        return new IRConversionException(String.format(
                "Invalid use of %s as branch target", describe(current)
        ));
    }

    static RuntimeException unexpectedUninitializedReceiver(
            Position current, FieldId field, int reg) {
        return new IRConversionException(String.format(
                "Register v%s holds an uninitialized value as receiver of field %s; only 'this' is valid in %s",
                reg, field, describe(current)
        ));
    }

    private Position targetAt(int address, Kind kind) {
        location.target(address, kind);
        var out = positions.get(address);
        if (out == null) {
            throw new IRConversionException(
                    "There is no instruction at address 0x" +
                            Integer.toHexString(address));
        }
        if (kind != null && out.opcode().isPayload()) {
            throw new IRConversionException("Branch targets a payload");
        }
        return out;
    }

    Position positionAtIndex(int index) {
        if (index == -1) {
            return entrySlot;
        }
        return positions.valueAt(index);
    }

    private <I extends Instruction> I instruction(Opcode expected, int address) {
        I out = targetAt(address, null).insn();
        var opcode = out.getOpcode();
        if (opcode != expected) {
            throw new IRConversionException(String.format(
                    "Unknown instruction %s at address %s, expected %s",
                    opcode, address(address), expected));
        }
        return out;
    }

    void scan() {
        int count = positions.size();
        for (int i = 0; i < count; i++) {
            scanPosition(positionAtIndex(i));
        }
    }

    private void scanPosition(Position p) {
        location.at(p.address, p.opcode());
        var address = p.address;
        var opcode = p.opcode();
        switch (opcode) {
            case MOVE_EXCEPTION -> {
                if (address == 0) {
                    throw new IRConversionException("Move-exception at method entry");
                }
            }
            case PACKED_SWITCH, SPARSE_SWITCH -> {
                InstructionN1t tmp = p.insn();
                var expected = opcode == PACKED_SWITCH ?
                        PACKED_SWITCH_PAYLOAD : SPARSE_SWITCH_PAYLOAD;
                p.payload = instruction(expected,
                        address + tmp.getBranchOffset());
            }
            case FILL_ARRAY_DATA -> {
                InstructionN1t tmp = p.insn();
                p.payload = instruction(Opcode.ARRAY_PAYLOAD,
                        address + tmp.getBranchOffset());
            }
            case FILLED_NEW_ARRAY -> {
                InstructionNv5c tmp = p.insn();
                p.callProto = ProtoId.of((TypeId) tmp.getReference1());
            }
            case FILLED_NEW_ARRAY_RANGE -> {
                InstructionNrc tmp = p.insn();
                p.callProto = ProtoId.of((TypeId) tmp.getReference1());
            }
            case INVOKE_VIRTUAL, INVOKE_SUPER, INVOKE_DIRECT,
                 INVOKE_STATIC, INVOKE_INTERFACE -> {
                InstructionNv5c tmp = p.insn();
                var ref = (MethodId) tmp.getReference1();

                p.callProto = (opcode == INVOKE_STATIC ?
                        ref.getProto() : ref.instanceProto());
            }
            case INVOKE_VIRTUAL_RANGE, INVOKE_SUPER_RANGE,
                 INVOKE_DIRECT_RANGE, INVOKE_STATIC_RANGE,
                 INVOKE_INTERFACE_RANGE -> {
                InstructionNrc tmp = p.insn();
                var ref = (MethodId) tmp.getReference1();

                p.callProto = (opcode == INVOKE_STATIC_RANGE ?
                        ref.getProto() : ref.instanceProto());
            }
            case INVOKE_POLYMORPHIC, INVOKE_POLYMORPHIC_RANGE -> {
                var invoke = (DualReferenceInstruction) p.insn();
                var target = (MethodId) invoke.getReference1();
                var proto = (ProtoId) invoke.getReference2();
                p.callProto = proto.insertThis(target.getDeclaringClass());
            }
            case INVOKE_CUSTOM -> {
                InstructionNv5c tmp = p.insn();
                var ref = (CallSiteId) tmp.getReference1();

                p.callProto = (ref.getMethodProto());
            }
            case INVOKE_CUSTOM_RANGE -> {
                InstructionNrc tmp = p.insn();
                var ref = (CallSiteId) tmp.getReference1();

                p.callProto = (ref.getMethodProto());
            }
            default -> {
                if (opcode.odexOnly() || opcode.isLegacy() || opcode.isExpanded()
                        || opcode.isRaw() || opcode.isExperimentalLambda()) {
                    location.reason = Reason.UNSUPPORTED;
                    throw new IRConversionException("Non-standard opcode " + opcode.opname()
                            + " at 0x" + Integer.toHexString(p.address));
                }
                // no per-instruction cache
            }
        }
    }

    private static void transition(
            BitSet todo, Position from, Position to, Kind kind) {
        if (kind instanceof Catch(var exception)) {
            for (var old : from.out) {
                if (old.kind() instanceof Catch(var previous)
                        && previous.equals(exception)) return;
            }
        }
        var edge = new Edge(from.index, to.index, kind);
        if (!from.out.add(edge)) return;
        if (kind.isCatch()) {
            if (to.exceptionalInputs.isEmpty()) to.exceptionalInputs = new ArrayList<>(1);
            to.exceptionalInputs.add(edge);
        } else {
            to.normalInputs.add(edge);
        }
        todo.set(to.index);
    }

    private void checkArguments(Position current) {
        var call = (VariableRegisterInstruction) current.insn;
        int expected = current.callProto.countInputRegisters();
        if (call.getRegisterCount() != expected) {
            throw new IRConversionException("Expected " + expected + " argument words, got "
                    + call.getRegisterCount());
        }
        if (call instanceof RegisterRangeInstruction) return;
        int word = 0;
        var registers = call.getRegisters();
        for (var type : current.callProto.getParameterTypes()) {
            if (type.isWidePrimitive() && registers[word + 1] != registers[word] + 1) {
                location.register = registers[word];
                throw new IRConversionException("Noncontiguous wide argument at word " + word
                        + ": v" + registers[word] + ", v" + registers[word + 1]);
            }
            word += type.getRegisterCount();
        }
    }

    private void checkResult(Position current) {
        if (current.normalInputs.size() != 1 || !current.exceptionalInputs.isEmpty()) {
            throw invalidBranchTarget(current);
        }
        var transition = current.normalInputs.getFirst();
        if (!transition.isFallThrough()) {
            throw invalidBranchTarget(current);
        }
        var predecessor = positionAtIndex(transition.from());
        var proto = predecessor.callProto;
        if (proto == null) {
            throw new IRConversionException("Instruction " + describe(predecessor) +
                    " has no result for " + describe(current));
        }
        var result = TypeKind.of(proto.getReturnType());
        var expected = switch (result) {
            case V -> throw new IRConversionException("No result from " + describe(predecessor));
            case L -> Opcode.MOVE_RESULT_OBJECT;
            case J, D -> Opcode.MOVE_RESULT_WIDE;
            default -> Opcode.MOVE_RESULT;
        };
        if (current.opcode() != expected) {
            throw new IRConversionException("Expected " + expected + " after " + describe(predecessor));
        }
        current.result = predecessor;
    }

    private void checkException(Position current) {
        if (!current.normalInputs.isEmpty()) {
            throw new IRConversionException("Can flow through to " + describe(current));
        }
    }

    void buildControlFlow() {
        int count = positions.size();
        BitSet done = new BitSet(count);
        BitSet todo = new BitSet(count);

        transition(todo, entrySlot, positions.valueAt(0), Next.INSTANCE);

        for (int i = 0; i >= 0; i = todo.nextSetBit(0)) {
            todo.clear(i);
            if (done.get(i)) {
                continue;
            }
            done.set(i);
            visitPosition(todo, i);
        }

        for (var current : reachable) {
            location.at(current.address, current.opcode());
            switch (current.opcode()) {
                case MOVE_RESULT, MOVE_RESULT_WIDE,
                     MOVE_RESULT_OBJECT -> checkResult(current);
                case MOVE_EXCEPTION -> checkException(current);
                default -> { /* no resolved type */ }
            }
        }
    }

    // Visit every reachable position once
    private void visitPosition(BitSet todo, int index) {
        var current = positionAtIndex(index);
        location.at(current.address, current.opcode());
        reachable.add(current);
        int address = current.address;
        var insn = current.insn();
        var opcode = insn.getOpcode();
        if (opcode.isPayload()) throw new IRConversionException("Payload reached as code");
        if (current.callProto != null && opcode != Opcode.FILLED_NEW_ARRAY
                && opcode != Opcode.FILLED_NEW_ARRAY_RANGE) {
            checkArguments(current);
        }
        current.node = DexOperations.createNode(ir, opcode);
        switch (opcode) {
            case GOTO, GOTO_16, GOTO_32 -> {
                var tmp = (InstructionN0t) insn;
                var target = targetAt(address + tmp.getBranchOffset(), Next.INSTANCE);

                transition(todo, current, target, Next.INSTANCE);
            }
            case PACKED_SWITCH, SPARSE_SWITCH -> {
                var payload = (SwitchPayload) current.payload;

                for (var entry : payload.getSwitchElements()) {
                    var offset = entry.getOffset();
                    var kind = SwitchCase.of(entry.getKey());
                    transition(todo, current, targetAt(address + offset, kind), kind);
                }
            }
            case IF_EQZ, IF_NEZ, IF_LTZ, IF_GEZ, IF_GTZ, IF_LEZ -> {
                var tmp = (InstructionN1t) insn;

                var target = targetAt(address + tmp.getBranchOffset(), Branch.TRUE);
                transition(todo, current, target, Branch.TRUE);
            }
            case IF_EQ, IF_NE, IF_LT, IF_GE, IF_GT, IF_LE -> {
                var tmp = (InstructionN2t) insn;

                var target = targetAt(address + tmp.getBranchOffset(), Branch.TRUE);
                transition(todo, current, target, Branch.TRUE);
            }
            default -> {
            }
        }
        if (opcode.canContinue()) {
            if (index + 1 >= positions.size()) {
                location.target(codeSize, Next.INSTANCE);
                throw new IRConversionException("Can flow through to end of code area");
            }
            var target = positionAtIndex(index + 1);

            Kind kind = Next.INSTANCE;
            if (opcode.isConditionalBranch()) {
                kind = Branch.FALSE;
            } else if (opcode.isUnconditionalBranch()) {
                throw shouldNotReachHere();
            } else if (opcode.isSwitch()) {
                kind = SwitchDefault.INSTANCE;
            }

            transition(todo, current, target, kind);
        }
        var block = implementation.getTryBlock(address);
        if (block != null) {
            if (opcode.canThrow()) {
                location.tryStart = block.getStartAddress();
                location.tryEnd = block.getEndAddress();
                for (var handler : block.getHandlers()) {
                    var kind = Catch.of(handler.getExceptionType());
                    transition(todo, current, targetAt(handler.getAddress(), kind), kind);
                }
                var catchAllAddress = block.getCatchAllAddress();
                if (catchAllAddress != null) {
                    var target = targetAt(catchAllAddress, CatchAll.INSTANCE);
                    transition(todo, current, target, CatchAll.INSTANCE);
                }
            }
        }
    }

}
