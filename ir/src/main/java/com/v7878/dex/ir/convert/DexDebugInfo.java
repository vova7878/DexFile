package com.v7878.dex.ir.convert;

import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.collections.IntMap;
import com.v7878.dex.immutable.MethodDef;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.immutable.debug.AdvancePC;
import com.v7878.dex.immutable.debug.EndLocal;
import com.v7878.dex.immutable.debug.LineNumber;
import com.v7878.dex.immutable.debug.RestartLocal;
import com.v7878.dex.immutable.debug.SetEpilogueBegin;
import com.v7878.dex.immutable.debug.SetFile;
import com.v7878.dex.immutable.debug.SetPrologueEnd;
import com.v7878.dex.immutable.debug.StartLocal;
import com.v7878.dex.ir.IRMethod;

import java.util.ArrayList;
import java.util.List;

final class DexDebugInfo {
    private final DexControlFlow graph;
    private final DexLocation location;
    private final IRMethod ir;
    private final int registerCount;

    DexDebugInfo(DexControlFlow graph) {
        this.graph = graph;
        location = graph.location;
        ir = graph.ir;
        registerCount = graph.implementation.getRegisterCount();
    }

    // Select instruction starts in [start, end), including an empty suffix past the code.
    private void emitLocal(int start, int end, int reg, LocalSig sig) {
        if ((start | end) < 0 || end <= start) {
            return;
        }
        var startIndex = lowerBound(start);
        var endIndex = lowerBound(end);
        for (int i = startIndex; i < endIndex; i++) {
            var p = graph.positions.valueAt(i);
            var locals = p.locals;
            if (locals.isEmpty()) {
                p.locals = locals = new IntMap<>(1);
            }
            locals.put(reg, sig);
        }
    }

    // The index of the first position at or after the address
    private int lowerBound(int address) {
        var index = graph.positions.indexOfKey(address);
        return index < 0 ? ~index : index;
    }

    // Release builds usually carry line numbers but no local-variable
    // data: parameter registers are freely reused by the optimizer, so
    // their automatically opened locals would not describe the content.
    // The release mode parses the line events and skips the locals.
    void read(MethodDef def, boolean release, String sourceFile) {
        class Slot {
            LocalSig sig;
            int start = -1;
            boolean live;
        }
        var rc = registerCount;
        var locals = release ? null : new Slot[rc];
        if (locals != null) {
            for (int i = 0; i < locals.length; i++) {
                locals[i] = new Slot();
            }
            var proto = ir.callProto();
            int reg = locals.length - proto.countInputRegisters();
            int index = ir.hasThis() ? 1 : 0;
            for (var p : def.getParameters()) {
                ir.setParameterName(index++, p.getName());
            }
            for (var parameter : ir.parameters()) {
                String name = ir.parameterName(parameter.index());
                if (name != null) {
                    var slot = locals[reg];
                    slot.start = 0;
                    slot.sig = new LocalSig(name, parameter.type(), null);
                    slot.live = true;
                }
                reg += parameter.type().getRegisterCount();
            }
        }
        var events = new ArrayList<LineEvent>();
        int address = 0;
        String file = sourceFile;
        for (var item : graph.implementation.getDebugItems()) {
            location.debugIndex++;
            location.pc = address;
            switch (item) {
                case AdvancePC pc ->
                        address = (int) Math.min(Integer.MAX_VALUE, (long) address + pc.getAddrDiff());
                case SetEpilogueBegin ignored -> { /* nop */ }
                case SetPrologueEnd ignored -> { /* nop */ }
                case SetFile sf -> file = sf.getName();
                case LineNumber ln -> events.add(new LineEvent(address, ln.getLine(), file));
                case StartLocal sl -> {
                    if (locals == null) continue;
                    var reg = sl.getRegister();
                    if (reg < 0 || reg >= rc) continue;
                    var slot = locals[reg];
                    if (slot.live) {
                        emitLocal(slot.start, address, reg, slot.sig);
                    }
                    slot.sig = new LocalSig(sl.getName(),
                            sl.getType(), sl.getSignature());
                    slot.start = address;
                    slot.live = true;
                }
                case RestartLocal rl -> {
                    if (locals == null) continue;
                    var reg = rl.getRegister();
                    if (reg < 0 || reg >= rc) continue;
                    var slot = locals[reg];
                    if (slot.live) continue;
                    // A restart may open a local in a slot that never
                    // held one; it continues the previous signature
                    if (slot.sig == null) {
                        slot.sig = new LocalSig(null, null, null);
                    }
                    slot.start = address;
                    slot.live = true;
                }
                case EndLocal el -> {
                    if (locals == null) continue;
                    var reg = el.getRegister();
                    if (reg < 0 || reg >= rc) continue;
                    var slot = locals[reg];
                    if (!slot.live) continue;
                    emitLocal(slot.start, address, reg, slot.sig);
                    slot.live = false;
                }
                default -> throw shouldNotReachHere();
            }
        }
        if (locals != null) {
            for (int i = 0; i < locals.length; i++) {
                var slot = locals[i];
                if (slot.live) {
                    emitLocal(slot.start, graph.codeSize, i, slot.sig);
                }
            }
        }
        assignWinners(events);
    }

    // One line event with the file state as of the event
    private record LineEvent(int address, int line, String file) {
    }

    // The runtime line lookup: the first event at the exact address of a
    // position wins; without one, the last event before it carries over.
    // Duplicate events at one address distribute: the first lands on the
    // exact position, the last becomes the carry of the positions after
    // it. Events past the code end cover no position.
    private void assignWinners(List<LineEvent> events) {
        int carry = -1;
        int e = 0;
        int count = graph.positions.size();
        for (int i = 0; i < count; i++) {
            var p = graph.positions.valueAt(i);
            while (e < events.size() && events.get(e).address() < p.address) {
                carry = e;
                e++;
            }
            int first = -1;
            while (e < events.size() && events.get(e).address() == p.address) {
                if (first < 0) {
                    first = e;
                }
                carry = e;
                e++;
            }
            if (first >= 0) {
                p.line = events.get(first).line();
                p.file = events.get(first).file();
            } else if (carry >= 0) {
                p.line = events.get(carry).line();
                p.file = events.get(carry).file();
            }
        }
    }

    // The signature a local declares: what a start-local event carries,
    // and what a restart reuses
    record LocalSig(String name, TypeId type, String signature) {
    }

}
