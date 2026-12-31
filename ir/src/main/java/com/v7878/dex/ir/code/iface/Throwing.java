package com.v7878.dex.ir.code.iface;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.PlainThrowingInstruction;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.Transition;

public sealed interface Throwing extends IRInstructionI
        permits PlainThrowingInstruction, Throw {
    boolean canThrow();

    Transition addCatch(TypeId exception, IRInstruction handler);

    Transition addCatchAll(IRInstruction handler);

    Transition removeCatch(TypeId exception);

    Transition removeCatchAll();

    Transition catchBranch(TypeId exception);

    Transition catchAllBranch();
}
