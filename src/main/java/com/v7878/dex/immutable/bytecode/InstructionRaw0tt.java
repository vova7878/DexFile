package com.v7878.dex.immutable.bytecode;

import static com.v7878.dex.Format.FormatRaw10tt;
import static com.v7878.dex.Format.FormatRaw20tt;
import static com.v7878.dex.Format.FormatWrapper50tt;
import static com.v7878.dex.Opcode.choose_raw_opcode;
import static com.v7878.dex.util.Checks.shouldNotReachHere;

import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.bytecode.iface.RawInstruction;
import com.v7878.dex.util.Formatter;
import com.v7878.dex.util.Preconditions;

import java.util.Objects;

public final class InstructionRaw0tt extends Instruction
        implements RawInstruction<InstructionRaw0tt> {
    private final int dst_offset;
    private final int src_offset;

    private InstructionRaw0tt(Opcode opcode, int dst_offset, int src_offset) {
        super(Preconditions.checkFormat(opcode, "Raw0tt",
                FormatRaw10tt, FormatRaw20tt, FormatWrapper50tt));
        switch (opcode.format()) {
            case FormatRaw10tt -> Preconditions.checkShortCodeOffset(dst_offset - src_offset);
            case FormatRaw20tt -> {
                // the two offsets serialize as their difference, so the
                // difference must fit a 32-bit integer
                long diff = (long) dst_offset - src_offset;
                if (diff < Integer.MIN_VALUE || diff > Integer.MAX_VALUE) {
                    throw new IllegalArgumentException(String.format(
                            "Invalid code offset difference: %d. Must fit into a 32-bit integer", diff));
                }
            }
            case FormatWrapper50tt -> { /* nop */ } // TODO?: check overflow
            default -> throw shouldNotReachHere();
        }
        this.dst_offset = dst_offset;
        this.src_offset = src_offset;
    }

    public static InstructionRaw0tt of(Opcode opcode, int dst_offset, int src_offset) {
        return new InstructionRaw0tt(opcode, dst_offset, src_offset);
    }

    public int getDstOffset() {
        return dst_offset;
    }

    public int getSrcOffset() {
        return src_offset;
    }

    @Override
    public int hashCode() {
        int h = 1;
        h = 31 * h + Objects.hashCode(getOpcode());
        h = 31 * h + Integer.hashCode(getDstOffset());
        h = 31 * h + Integer.hashCode(getSrcOffset());
        return h;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj == this) return true;
        return obj instanceof InstructionRaw0tt other
                && Objects.equals(getOpcode(), other.getOpcode())
                && getDstOffset() == other.getDstOffset()
                && getSrcOffset() == other.getSrcOffset();
    }

    @Override
    public String toString() {
        return getName() + " " + Formatter.signedHex(dst_offset)
                + ", " + Formatter.signedHex(src_offset);
    }

    @Override
    public InstructionRaw0tt wrapper() {
        return InstructionRaw0tt.of(choose_raw_opcode(
                getOpcode(), true), dst_offset, src_offset);
    }

    @Override
    public InstructionRaw0tt raw() {
        return InstructionRaw0tt.of(choose_raw_opcode(
                getOpcode(), false), dst_offset, src_offset);
    }
}
