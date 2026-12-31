package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Switch;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.UnaryInstruction;
import com.v7878.dex.ir.code.UnaryThrowingInstruction;

public sealed interface OneOperand extends IRInstructionI
        permits Switch, Throw, UnaryInstruction, UnaryThrowingInstruction,
        InstanceFieldAccess, TwoOperand {
    IRValue operand1();

    /**
     * Fills or clears the operand slot.
     */
    void setOperand1(IRValue operand);
}
