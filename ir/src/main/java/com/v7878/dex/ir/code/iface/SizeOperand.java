package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.NewArray;

public sealed interface SizeOperand
        extends IRInstructionI permits NewArray {
    /**
     * The size operand, or {@code null} when the slot is unset.
     */
    IRValue size();

    /**
     * Fills or clears the size operand slot.
     */
    void setSize(IRValue size);
}
