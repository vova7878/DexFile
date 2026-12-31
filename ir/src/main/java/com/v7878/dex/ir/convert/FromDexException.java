package com.v7878.dex.ir.convert;

import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.ir.code.Transition;

import java.util.List;

/**
 * A failed dex-to-IR conversion. Addresses count 16-bit code units from the start of the
 * method. A missing coordinate is null; an invalid branch destination may itself be negative.
 */
public final class FromDexException extends IRConversionException {
    public enum Stage {INPUT, SCAN, CONTROL_FLOW, DEBUG, LINK, DATAFLOW, MERGE, LOCALS}

    public enum Reason {INVALID_INPUT, UNSUPPORTED, INTERNAL}

    /**
     * An incoming register state. A null PC means method entry; a null state means not visited.
     */
    public record Input(Integer pc, Transition.Kind edge, String state) {
    }

    /**
     * The instruction or debug item being processed and the edge or register involved.
     */
    public record Location(MethodId method, Stage stage, Integer pc, Opcode opcode,
                           Integer targetPc, Transition.Kind edge, Integer register,
                           Integer debugIndex, Integer tryStart, Integer tryEnd,
                           List<Input> inputs) {
        public Location {
            inputs = List.copyOf(inputs);
        }
    }

    private final Location location;
    private final Reason reason;

    FromDexException(Location location, Reason reason, Throwable cause) {
        super(format(location, reason) + ": " + cause.getMessage(), cause);
        this.location = location;
        this.reason = reason;
    }

    public Location location() {
        return location;
    }

    public Reason reason() {
        return reason;
    }

    private static String format(Location at, Reason reason) {
        var out = new StringBuilder(at.method().getDescriptor()).append(" [")
                .append(at.stage()).append(' ').append(reason);
        if (at.pc() != null) out.append(" pc=0x").append(Integer.toHexString(at.pc()));
        if (at.opcode() != null) out.append(' ').append(at.opcode());
        if (at.edge() != null) out.append(" edge=").append(at.edge());
        if (at.targetPc() != null)
            out.append(" target=0x").append(Integer.toHexString(at.targetPc()));
        if (at.register() != null) out.append(" v").append(at.register());
        if (at.debugIndex() != null) out.append(" debug[").append(at.debugIndex()).append(']');
        if (at.tryStart() != null) out.append(" try=[").append(at.tryStart()).append(',')
                .append(at.tryEnd()).append(')');
        if (!at.inputs().isEmpty()) out.append(" inputs=").append(at.inputs());
        return out.append(']').toString();
    }
}
