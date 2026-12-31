package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.IRValue;

public sealed interface ArrayAccess extends IRInstructionI
        permits ArrayLength, ArrayElementAccess {
    /**
     * The array operand, or {@code null} when the slot is unset.
     */
    IRValue array();

    /**
     * Fills or clears the array operand slot.
     */
    void setArray(IRValue array);
}
