package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.PlainInstruction;
import com.v7878.dex.ir.code.PlainThrowingInstruction;
import com.v7878.dex.ir.code.Transition;

public sealed interface PlainExecution extends IRInstructionI
        permits PlainInstruction, PlainThrowingInstruction {
    Transition next();

    default IRInstruction nextTarget() {
        var n = next();
        return n == null ? null : n.to();
    }

    Transition setNext(IRInstruction to);
}
