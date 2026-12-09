package com.v7878.dex.immutable.bytecode;

import com.v7878.dex.Opcode;
import com.v7878.dex.immutable.bytecode.iface.InstructionI;

public abstract sealed class Instruction implements InstructionI permits ArrayPayload,
        InstructionN0ci, InstructionN0t, InstructionN0x, InstructionN1c, InstructionN1i,
        InstructionN1l, InstructionN1p, InstructionN1t, InstructionN1x, InstructionN2c,
        InstructionN2i, InstructionN2t, InstructionN2x, InstructionN3x, InstructionNrc,
        InstructionNrcc, InstructionNv4c, InstructionNv5c, InstructionNv5cc, InstructionNv5x,
        InstructionRaw0c, InstructionRaw0tt, InstructionRaw0x, SwitchPayload {
    private final Opcode opcode;

    public Instruction(Opcode opcode) {
        this.opcode = opcode;
    }

    @Override
    public final Opcode getOpcode() {
        return opcode;
    }

    @Override
    public String getName() {
        return opcode.opname();
    }

    @Override
    public abstract String toString();
}
