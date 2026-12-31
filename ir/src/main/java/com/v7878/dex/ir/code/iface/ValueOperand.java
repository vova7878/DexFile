package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.ThrowingIdentity;

public sealed interface ValueOperand extends IRInstructionI
        permits CheckCast, InstanceOf, ThrowingIdentity, PutOperation {
    /**
     * The value operand, or {@code null} when the slot is unset.
     */
    IRValue value();

    /**
     * Fills or clears the value operand slot.
     */
    void setValue(IRValue value);
}
