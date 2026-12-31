package com.v7878.dex.ir.convert;

import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.CatchHandlerEntry;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DefineLocal;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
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
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.Transition;
import com.v7878.dex.ir.code.UnaryOperator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

final class DexRegisters {
    private static final class Interval {
        int start = Integer.MAX_VALUE;
        // Consecutive inclusive ranges of layout positions. A gap in a
        // trace does not occupy a register in the displaced trace.
        int[] ranges = new int[2];
        int size;
        int width;
        int register = -1;
        int shortUses;
        int rangeHint = -1;
        ArrayList<Interval> hints;

        void prefer(Interval other) {
            if (hints == null) {
                hints = new ArrayList<>();
            }
            hints.add(other);
        }

        boolean overlaps(BitSet live) {
            for (int i = 0; i < size; i += 2) {
                int next = live.nextSetBit(ranges[i]);
                if (next >= 0 && next <= ranges[i + 1]) return true;
            }
            return false;
        }

        void mark(BitSet live) {
            for (int i = 0; i < size; i += 2) live.set(ranges[i], ranges[i + 1] + 1);
        }

        void include(Interval member) {
            if (size + member.size > ranges.length) {
                ranges = Arrays.copyOf(ranges, Math.max(size * 2, size + member.size));
            }
            System.arraycopy(member.ranges, 0, ranges, size, member.size);
            size += member.size;
        }

        void touch(int position, int words) {
            start = Math.min(start, position);
            if (size != 0 && ranges[size - 1] + 1 >= position) {
                ranges[size - 1] = position;
            } else {
                if (size == ranges.length) {
                    ranges = Arrays.copyOf(ranges, size * 2);
                }
                ranges[size++] = position;
                ranges[size++] = position;
            }
            width = Math.max(width, words);
        }
    }

    private final Map<IRValue, Interval> homes = new LinkedHashMap<>();
    final Map<Constant, Integer> literals = new LinkedHashMap<>();
    final int incoming;
    final int count;
    final int staging;
    final DexTransfers transfers;
    final int scratchBase;
    private final Map<PhiNode, Interval> ingress = new LinkedHashMap<>();
    private final Map<Transition, Map<PhiNode, Interval>> alternatives = new LinkedHashMap<>();

    private final DexPlan plan;

    private void touch(IRValue value, int index, int words) {
        if (!(value instanceof Parameter || value instanceof Constant)) {
            homes.computeIfAbsent(value, ignored -> new Interval()).touch(index, words);
        }
    }

    static boolean call(IRInstruction node) {
        return node instanceof Invoke || node instanceof InvokeCustom
                || node instanceof InvokePolymorphic || node instanceof FilledNewArray;
    }

    DexRegisters(DexPlan plan) {
        this.plan = plan;
        incoming = plan.ir.callProto().countInputRegisters();
        if (incoming > 65535) {
            throw new IRConversionException("The method needs " + incoming + " registers; dex allows 65535");
        }
        separateCatchInputs();
        for (var pos : plan.order) {
            var node = pos.node;
            int read = pos.index * 2;
            int write = read + 1;
            for (var input : pos.inputs) {
                touch(input, read, plan.width(input));
            }
            for (var local : pos.locals) {
                int width = local.type() == null ? 1 : local.type().getRegisterCount();
                touch(local, read, width);
                touch(local, write, width);
            }
            if (node instanceof LocalPut put && !plan.release) {
                touch(put.operand1(), write, plan.width(put.operand2()));
            }
            // Results may reuse dying operands. Protect the values needed after
            // success, including every source of a parallel transfer. A cast
            // preloads its home before it can throw: also preserve handler inputs.
            if (node.kind() != TypeKind.V && (!call(node) || pos.resultUsed)) {
                touch(node, write, plan.width(node));
                for (var edge : node.successors()) {
                    if (edge.isNormal() || node instanceof CheckCast) {
                        for (var input : plan.positions.get(edge.to()).inputs) {
                            var value = input instanceof PhiNode phi && phi.collector() == edge.to()
                                    ? phi.get(edge) : input;
                            touch(value, write, plan.width(value));
                        }
                    }
                }
            }
            if (node instanceof CatchHandlerEntry handler && plan.exceptions.contains(handler.exceptionValue())) {
                touch(handler.exceptionValue(), read, 1);
            }
            if (call(node)) {
                int words = 0;
                for (var arg : node.operands()) {
                    words += plan.width(arg);
                }
                if (words > 255) {
                    throw new IRConversionException("The invoke needs " + words
                            + " argument registers; dex allows 255");
                }
            }
            if (node instanceof CatchHandlerEntry) {
                for (var phi : pos.phis) {
                    ingress.computeIfAbsent(phi, ignored -> new Interval())
                            .touch(read, plan.width(phi));
                }
                for (var edge : node.predecessors()) {
                    var slots = alternatives.get(edge);
                    if (slots == null) continue;
                    for (var phi : pos.phis) {
                        slots.computeIfAbsent(phi, ignored -> new Interval()).touch(read, plan.width(phi));
                    }
                }
            }
            for (var edge : node.successors()) {
                for (var phi : plan.positions.get(edge.to()).phis) {
                    // Edge copies run under the source snapshot. A destination
                    // must not overwrite a visible local, even on its last use.
                    if (edge.isCatch()) {
                        var slot = alternatives.getOrDefault(edge, ingress)
                                .computeIfAbsent(phi, ignored -> new Interval());
                        slot.touch(read, plan.width(phi));
                        if (node instanceof CheckCast) slot.touch(write, plan.width(phi));
                        continue;
                    }
                    // Continuing locals already interfere at the collector.
                    if (!plan.positions.get(edge.to()).locals.containsAll(pos.locals)) {
                        touch(phi, write, plan.width(phi));
                    }
                }
            }
        }
        // A single initial assignment can stay in the producing instruction's
        // register. Extending its interval protects the value even after the
        // final non-debug use. Never bind two rows to the same writer.
        var initial = new LinkedHashMap<DefineLocal, IRInstruction>();
        var bound = new LinkedHashMap<IRInstruction, DefineLocal>();
        if (!plan.release) {
            for (var pos : plan.order) {
                if (pos.node instanceof LocalPut put && put.operand1() instanceof DefineLocal local) {
                    if (local.nextTarget() == put && put.operand2() instanceof IRInstruction writer
                            && !plan.positions.get(writer).locals.contains(local)
                            && homes.get(local).width == plan.width(writer) && !bound.containsKey(writer)) {
                        initial.put(local, writer);
                        bound.put(writer, local);
                    } else {
                        initial.remove(local);
                    }
                }
            }
        }
        initial.forEach((local, writer) -> {
            var span = homes.remove(local);
            var value = homes.get(writer);
            // The writer can be live on either side of the local's range.
            value.start = Math.min(value.start, span.start);
            int length = value.size + span.size;
            value.ranges = Arrays.copyOf(value.ranges, length);
            System.arraycopy(span.ranges, 0, value.ranges, value.size, span.size);
            value.size = length;
        });
        plan.parameters.entrySet().removeIf(entry -> {
            var local = entry.getKey();
            var parameter = entry.getValue();
            if (homes.get(local).width > plan.width(parameter)) {
                return true;
            }
            for (var pos : plan.order) {
                if (pos.node instanceof LocalPut put && put.operand1() == local
                        && put.operand2() != parameter && pos.inputs.contains(parameter)) {
                    return true;
                }
            }
            return false;
        });
        plan.parameters.keySet().forEach(homes::remove);
        // A range without an incoming assignment must open on an empty
        // slot, even if control has already passed a dead writer. Keep these
        // homes out of the temporary pool. Rows that are never written may
        // still share a slot when their visibility does not overlap.
        var empty = new LinkedHashMap<DefineLocal, Interval>();
        var written = new LinkedHashMap<DefineLocal, Boolean>();
        if (!plan.release) {
            for (var pos : plan.order) {
                if (pos.node instanceof LocalPut put) {
                    written.put((DefineLocal) put.operand1(), true);
                }
            }
            for (var pos : plan.order) {
                if (pos.node instanceof DefineLocal local && !(local.nextTarget() instanceof LocalPut put
                        && put.operand1() == local)) {
                    var span = homes.get(local);
                    if (written.containsKey(local)) {
                        protectIncoming(pos, span);
                    } else {
                        empty.put(local, homes.remove(local));
                    }
                }
            }
        }
        // A normal edge reads its sources after the instruction and writes
        // the collector inputs together. Prefer equal homes in either layout order.
        for (var pos : plan.order) {
            if (pos.node instanceof CatchHandlerEntry) {
                continue;
            }
            for (var phi : pos.phis) {
                var dest = homes.get(phi);
                for (var source : phi.pairs().values()) {
                    var input = homes.get(source);
                    if (input != null && input != dest) {
                        input.prefer(dest);
                        dest.prefer(input);
                    }
                }
            }
        }
        // Casts and constructors can keep the input register when the old
        // verifier type is no longer needed on either outgoing path.
        for (var pos : plan.order) {
            var node = pos.node;
            IRValue source = switch (node) {
                case CheckCast cast -> cast.value();
                case Invoke call when call.target().isInstanceInitializer() -> call.receiver();
                default -> null;
            };
            if (source == null) continue;
            var result = homes.get(node);
            var input = homes.get(source);
            if (input != null && result != null) {
                input.prefer(result);
                result.prefer(input);
            }
        }
        // A u4 operand in a hot expression saves a staging move at every
        // use. Prefer these over long-lived values used only by u8 opcodes.
        for (var pos : plan.order) {
            var node = pos.node;
            if (!nibble(node) && !call(node)) continue;
            if (call(node) && preferRange(pos)) continue;
            if (nibble(node) && homes.containsKey(node)) homes.get(node).shortUses++;
            for (var arg : node.operands()) {
                var interval = homes.get(arg);
                if (interval != null) interval.shortUses++;
            }
        }
        var intervals = new ArrayList<>(homes.values());
        intervals.addAll(ingress.values());
        for (var slots : alternatives.values()) intervals.addAll(slots.values());
        var byStart = Comparator.comparingInt((Interval i) -> i.start);
        var priority = intervals.size() + incoming > 16
                ? Comparator.comparingInt((Interval i) -> -i.shortUses).thenComparing(byStart) : byStart;
        intervals.sort(Comparator.comparingInt((Interval i) -> i.rangeHint < 0 ? 1 : 0).thenComparing(priority));
        var occupied = new BitSet[2 * plan.order.size()];
        var busy = new BitSet();
        int top = color(intervals, occupied, busy);
        int ordinary = top;
        var occupiedAt = occupied;
        if (!empty.isEmpty()) {
            int offset = top;
            occupied = new BitSet[2 * plan.order.size()];
            for (var interval : empty.values()) {
                int start = allocate(interval, occupied, busy);
                interval.register = offset + start;
                top = Math.max(top, interval.register + interval.width);
                intervals.add(interval);
            }
            homes.putAll(empty);
        }
        int base = top;
        transfers = new DexTransfers(plan, this);
        top += transfers.temporaryWords;
        for (var parameter : plan.ir.parameters()) {
            var interval = new Interval();
            interval.register = top;
            homes.put(parameter, interval);
            intervals.add(interval);
            top += plan.width(parameter);
        }
        // Prefer already aligned arguments. A gap can be filled only when
        // none of its words hold an input, a debug row or a handler input.
        int end = base + transfers.temporaryWords;
        for (var pos : plan.order) {
            if (!call(pos.node)) continue;
            int window = callWindow(pos.node, 0);
            if (window <= 5) continue;
            int start = rangeStart(pos.node, occupiedAt[2 * pos.index], ordinary, base, window);
            pos.rangeStart = start;
            end = Math.max(end, start + window);
        }
        // A mixed run can cross into the original parameter window. Moving
        // the parameters breaks that adjacency, but not parameter-only runs.
        if (end > top - incoming) {
            for (var pos : plan.order) {
                if (!call(pos.node) || pos.rangeStart >= 0) continue;
                var args = pos.node.operands();
                if (args.isEmpty() || args.getFirst() instanceof Parameter
                        || !(args.getLast() instanceof Parameter)) continue;
                int words = 0;
                for (var arg : args) words += plan.width(arg);
                if (words > 5) {
                    pos.rangeStart = base;
                    end = Math.max(end, base + words);
                }
            }
            int extra = end - (top - incoming);
            for (var parameter : plan.ir.parameters()) homes.get(parameter).register += extra;
            top += extra;
        }
        int stagingWords = end - base;
        initial.forEach((local, writer) -> homes.put(local, homes.get(writer)));
        plan.parameters.forEach((local, parameter) -> homes.put(local, homes.get(parameter)));
        // Shifting homes can push other operands out of their encoding window.
        int shift = 0;
        int previous;
        do {
            previous = shift;
            for (var pos : plan.order) {
                int need = scratch(pos.node, previous, plan.release);
                pos.scratchStart = 0;
                if (need > previous && top + previous <= 256) {
                    int limit = nibble(pos.node) || call(pos.node) ? 16 : 256;
                    int start = freeRun(occupiedAt[2 * pos.index], need, Math.min(ordinary, limit - previous));
                    if (start >= 0) {
                        pos.scratchStart = start + previous;
                        continue;
                    }
                }
                shift = Math.max(shift, need);
                if (top + previous > 256) {
                    for (var edge : pos.node.successors()) {
                        for (var phi : plan.positions.get(edge.to()).phis) {
                            if (phi.get(edge) instanceof Constant
                                    && (edge.isCatch() ? ingress(edge, phi) : reg(phi)) + previous > 255) {
                                shift = Math.max(shift, plan.width(phi));
                            }
                        }
                    }
                }
            }
        } while (previous != shift);
        for (var interval : intervals) {
            interval.register += shift;
        }
        for (var pos : plan.order) {
            if (pos.rangeStart >= 0) pos.rangeStart += shift;
        }
        staging = base + shift;
        top += shift;
        if (top > 65535) {
            int excess = top - 65535;
            if (excess > incoming) {
                throw new IRConversionException("Register layout exceeds dex limit");
            }
            // Incoming words always contain a value, even for unused parameters.
            // An uninitialized local cannot share those words.
            int firstIncoming = 65535 - incoming;
            for (var pos : plan.order) {
                if (!plan.release && pos.node instanceof DefineLocal local
                        && !(local.nextTarget() instanceof LocalPut put && put.operand1() == local)
                        && reg(local) + homes.get(local).width > firstIncoming) {
                    throw new IRConversionException("No empty register for a debug local");
                }
            }
            var live = plan.order.getFirst().inputs;
            var reserved = new BitSet();
            for (var parameter : plan.ir.parameters()) {
                var interval = homes.get(parameter);
                interval.register -= excess;
                if (live.contains(parameter)) {
                    reserved.set(interval.register, interval.register + plan.width(parameter));
                }
            }
            // Compacting a mixed call can break adjacency at the boundary
            // between a temporary and the first parameter.
            for (var pos : plan.order) {
                if (call(pos.node) && callWindow(pos.node, 0) > shift
                        && (callWindow(pos.node, 0) <= 5 || pos.rangeStart < 0)) {
                    throw new IRConversionException("No contiguous argument window");
                }
            }
            int conflict = reserved.nextSetBit(shift);
            if (conflict >= 0 && conflict < staging + stagingWords) {
                throw new IRConversionException("Register layout exceeds dex limit");
            }
            // With an incoming-only frame the low window can start after a
            // live parameter. Keep every staging instruction encodable.
            int start = 0;
            if (shift != 0 && reserved.nextSetBit(0) >= 0 && reserved.nextSetBit(0) < shift) {
                if (base != 0 || transfers.temporaryWords != 0) {
                    throw new IRConversionException("Register layout exceeds dex limit");
                }
                int limit = 256;
                for (var pos : plan.order) {
                    if (nibble(pos.node) && scratch(pos.node, 0, plan.release) != 0) {
                        limit = 16;
                    }
                }
                while (true) {
                    start = reserved.nextClearBit(start);
                    if (start + shift > limit) {
                        throw new IRConversionException("No low register window");
                    }
                    int next = reserved.nextSetBit(start);
                    if (next < 0 || next >= start + shift) {
                        break;
                    }
                    start = next + 1;
                }
            }
            scratchBase = start;
            top -= excess;
        } else {
            scratchBase = 0;
        }
        if (top < 16) top = shareLiterals(top);
        count = top;
        if (scratchBase != 0) {
            for (var pos : plan.order) pos.scratchStart = scratchBase;
        }
    }

    // Fill spare compact slots below the incoming parameters. The initial
    // loads dominate every path, including joins with no common predecessor.
    private int shareLiterals(int top) {
        var uses = new LinkedHashMap<Constant, Integer>();
        for (var pos : plan.order) {
            var node = pos.node;
            if (node instanceof LocalPut || node instanceof CheckCast || node instanceof ThrowingIdentity
                    || node instanceof FillArrayData) continue;
            var args = node.operands();
            if (call(node)) {
                int words = 0;
                for (var arg : args) words += plan.width(arg);
                if (words > 5) {
                    // Moving parameters would split this direct range.
                    if (pos.rangeStart < 0 && !(args.getFirst() instanceof Parameter)
                            && args.getLast() instanceof Parameter) return top;
                    continue;
                }
            }
            for (int i = 0; i < args.size(); i++) {
                if (i == 1 && (node instanceof BranchIf b && zeroTest(b)
                        || node instanceof BinaryOperator op && literal(op))) continue;
                if (args.get(i) instanceof Constant c && (c instanceof NullConstant || c.kind() != TypeKind.L)) {
                    uses.merge(c, 1, Integer::sum);
                }
            }
        }
        uses.values().removeIf(n -> n < 3);
        if (uses.isEmpty()) return top;
        var candidates = new ArrayList<>(uses.keySet());
        candidates.sort(Comparator.comparingInt(c -> -uses.get(c)));
        int extra = 0;
        for (var value : candidates) {
            int words = plan.width(value);
            if (top + extra + words > 16) continue;
            literals.put(value, top - incoming + extra);
            extra += words;
        }
        for (var parameter : plan.ir.parameters()) homes.get(parameter).register += extra;
        return top + extra;
    }

    // Reserve the empty initial contents only along paths that can reach
    // the definition. After the last use the register is free again.
    private void protectIncoming(DexPlan.Position definition, Interval span) {
        var seen = new BitSet();
        var pending = new ArrayDeque<DexPlan.Position>();
        pending.add(definition);
        while (!pending.isEmpty()) {
            var current = pending.remove();
            for (var edge : current.node.predecessors()) {
                var parent = plan.positions.get(edge.from());
                if (parent != null && !seen.get(parent.index)) {
                    seen.set(parent.index);
                    pending.add(parent);
                }
            }
        }
        var protectedSlots = new BitSet();
        for (int i = seen.nextSetBit(0); i >= 0; i = seen.nextSetBit(i + 1)) {
            protectedSlots.set(i * 2, i * 2 + 2);
        }
        for (int i = 0; i < span.size; i += 2) {
            protectedSlots.set(span.ranges[i], span.ranges[i + 1] + 1);
        }
        span.size = 0;
        for (int i = protectedSlots.nextSetBit(0); i >= 0; i = protectedSlots.nextSetBit(i + 1)) {
            span.touch(i, span.width);
        }
    }

    private static int color(ArrayList<Interval> intervals, BitSet[] occupied, BitSet busy) {
        int top = 0;
        // Choose one color for a maximal connected set of noninterfering
        // copies. A word free at just the first member may be busy later.
        var group = new ArrayList<Interval>();
        var live = new BitSet();
        for (var seed : intervals) {
            if (seed.register >= 0) continue;
            if (seed.hints == null) {
                seed.register = allocate(seed, occupied, busy);
            } else {
                group.clear();
                live.clear();
                group.add(seed);
                seed.mark(live);
                for (int i = 0; i < group.size(); i++) {
                    var member = group.get(i);
                    for (var hint : member.hints) {
                        if (hint.register != -1 || hint.width != seed.width || hint.overlaps(live))
                            continue;
                        hint.mark(live);
                        group.add(hint);
                        seed.include(hint);
                    }
                }
                int color = allocate(seed, occupied, busy);
                for (var member : group) member.register = color;
            }
            top = Math.max(top, seed.register + seed.width);
        }
        return top;
    }

    private static int allocate(Interval interval, BitSet[] occupied, BitSet busy) {
        busy.clear();
        for (int i = 0; i < interval.size; i += 2) {
            for (int j = interval.ranges[i]; j <= interval.ranges[i + 1]; j++) {
                if (occupied[j] == null) {
                    occupied[j] = new BitSet();
                } else {
                    busy.or(occupied[j]);
                }
            }
        }
        int start = preferredRegister(interval, busy);
        while (interval.width == 2 && busy.get(start + 1)) {
            start = busy.nextClearBit(start + 2);
        }
        for (int i = 0; i < interval.size; i += 2) {
            for (int j = interval.ranges[i]; j <= interval.ranges[i + 1]; j++) {
                occupied[j].set(start, start + interval.width);
            }
        }
        return start;
    }

    // A dense range can double the frame if even one argument is out of
    // order. Give its producers first choice of their final words. Count
    // constants and parameters in the offsets but leave their gaps free.
    private boolean preferRange(DexPlan.Position pos) {
        var args = pos.node.operands();
        if (args.size() < 3) return false;
        int words = 0;
        int produced = 0;
        for (var arg : args) {
            int width = plan.width(arg);
            words += width;
            if (homes.containsKey(arg)) produced += width;
        }
        if (words <= 5) return false;
        if (produced * 2 < words || pos.inputs.size() > args.size()) return true;
        int offset = 0;
        for (var arg : args) {
            var interval = homes.get(arg);
            if (interval != null && interval.rangeHint < 0) interval.rangeHint = offset;
            offset += plan.width(arg);
        }
        return true;
    }

    private static int preferredRegister(Interval interval, BitSet busy) {
        int offset = interval.rangeHint;
        if (offset >= 0 && !busy.get(offset) && (interval.width == 1 || !busy.get(offset + 1))) {
            return offset;
        }
        if (interval.hints != null) {
            for (var hint : interval.hints) {
                int reg = hint.register;
                if (reg >= 0 && !busy.get(reg) && (interval.width == 1 || !busy.get(reg + 1))) {
                    return reg;
                }
            }
        }
        return busy.nextClearBit(0);
    }

    static boolean literal(BinaryOperator binary) {
        if (binary.kind() != TypeKind.I || !(binary.operand2() instanceof IntConstant c)) {
            return false;
        }
        return switch (binary.op()) {
            case ADD, MUL, DIV, REM, AND, OR, XOR -> c.value() == (byte) c.value();
            case SUB -> -c.value() == (byte) -c.value();
            case SHL, SHR, USHR -> true;
            default -> false;
        };
    }

    static boolean zeroTest(BranchIf branch) {
        return branch.operand2() instanceof NullConstant
                || branch.operand2() instanceof IntConstant c && c.value() == 0;
    }

    private static boolean nibble(IRInstruction node) {
        return node instanceof UnaryOperator || node instanceof Convert || node instanceof NewArray
                || node instanceof ArrayLength || node instanceof InstanceOf || node instanceof InstanceGet
                || node instanceof InstancePut || node instanceof BranchIf b && !zeroTest(b);
    }

    private int scratch(IRInstruction node, int shift, boolean release) {
        if (node instanceof FillArrayData fill) {
            return fill.array() instanceof Constant || reg(fill.array()) + shift > 255 ? 1 : 0;
        }
        if (node instanceof LocalPut put) {
            return !release && put.operand2() instanceof Constant && reg(put.operand1()) + shift > 255
                    ? plan.width(put.operand2()) : 0;
        }
        if (node instanceof CatchHandlerEntry h) {
            return homes.containsKey(h.exceptionValue()) && reg(h.exceptionValue()) + shift > 255 ? 1 : 0;
        }
        if (call(node)) {
            int result = homes.containsKey(node) && reg(node) + shift > 255 ? plan.width(node) : 0;
            int window = callWindow(node, shift);
            if (window > 5) {
                int start = plan.positions.get(node).rangeStart + shift;
                if (start + window <= 256) return result;
                // A constant destined for a high word needs a u8 load first.
                for (var arg : node.operands()) {
                    if (arg instanceof Constant) result = Math.max(result, plan.width(arg));
                }
                return result;
            }
            return Math.max(result, window);
        }
        int max = nibble(node) ? 15 : 255;
        int needed = node.kind() != TypeKind.V && reg(node) + shift > max ? plan.width(node) : 0;
        if (node instanceof CheckCast || node instanceof ThrowingIdentity) {
            return needed;
        }
        int offset = 0;
        int index = 0;
        for (var arg : node.operands()) {
            if (index++ == 1 && (node instanceof BranchIf branch && zeroTest(branch)
                    || node instanceof BinaryOperator binary && literal(binary))) {
                break;
            }
            if (arg instanceof Constant || reg(arg) + shift > max) {
                offset += plan.width(arg);
                needed = Math.max(needed, offset);
            }
        }
        return needed;
    }

    // Borrow dead words for one instruction. Stay below dedicated empty
    // debug slots, the parallel-copy scratch area and incoming parameters.
    private static int freeRun(BitSet live, int words, int limit) {
        if (live == null) return words <= limit ? 0 : -1;
        int start = live.nextClearBit(0);
        while (start + words <= limit) {
            int next = live.nextSetBit(start);
            if (next < 0 || next >= start + words) return start;
            start = live.nextClearBit(next + 1);
        }
        return -1;
    }

    private int rangeStart(IRInstruction node, BitSet live, int ordinary, int base, int words) {
        int best = base;
        int saved = 0;
        // Starting at the first unused suffix needs no parallel moves.
        if (ordinary == base) best = live == null ? 0 : live.length();
        int offset = 0;
        for (var arg : node.operands()) {
            int start = arg instanceof Constant || arg instanceof Parameter ? -1 : reg(arg) - offset;
            offset += plan.width(arg);
            if (start < 0 || ordinary != base && start + words > ordinary) continue;
            int cursor = start;
            int matches = 0;
            for (var value : node.operands()) {
                int width = plan.width(value);
                if (!(value instanceof Constant || value instanceof Parameter) && reg(value) == cursor) {
                    matches++;
                } else if (live != null && (live.get(cursor) || width == 2 && live.get(cursor + 1))) {
                    matches = -1;
                    break;
                }
                cursor += width;
            }
            if (matches > saved || matches == saved && start < best) {
                best = start;
                saved = matches;
            }
        }
        return best;
    }

    int callWindow(IRInstruction node, int shift) {
        int words = 0;
        int staged = 0;
        boolean consecutive = true;
        int first = -1;
        for (var arg : node.operands()) {
            if (arg instanceof Constant) {
                staged += plan.width(arg);
                consecutive = false;
            } else {
                int start = reg(arg) + shift;
                if (first < 0) {
                    first = start;
                }
                if (start + plan.width(arg) > 16) {
                    staged += plan.width(arg);
                }
                consecutive &= first + words == start;
            }
            words += plan.width(arg);
        }
        return consecutive ? 0 : words <= 5 ? staged : words;
    }

    // Parallel catches from a single thrower execute their preparations
    // together. Distinct arguments need distinct landing pads and storage.
    private void separateCatchInputs() {
        for (var handler : plan.order) {
            if (!(handler.node instanceof CatchHandlerEntry) || handler.phis.isEmpty()) continue;
            var first = new LinkedHashMap<IRInstruction, Transition>();
            for (var edge : handler.node.predecessors()) {
                if (!plan.positions.containsKey(edge.from())) continue;
                var prior = first.putIfAbsent(edge.from(), edge);
                if (prior == null) continue;
                for (var phi : handler.phis) {
                    if (!phi.get(prior).equals(phi.get(edge))) {
                        alternatives.put(edge, new LinkedHashMap<>());
                        break;
                    }
                }
            }
        }
    }

    boolean separateEntry(Transition edge) {
        return alternatives.containsKey(edge);
    }

    int ingress(Transition edge, PhiNode phi) {
        return alternatives.getOrDefault(edge, ingress).get(phi).register;
    }

    int reg(IRValue value) {
        return homes.get(value).register;
    }
}
