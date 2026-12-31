package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstancePut;

public sealed interface InstanceFieldAccess
        extends FieldAccess, OneOperand
        permits InstanceGet, InstancePut {
    /**
     * The object operand, or {@code null} when the slot is unset.
     */
    default IRValue object() {
        return operand1();
    }

    /**
     * Fills or clears the object operand slot.
     */
    default void setObject(IRValue object) {
        setOperand1(object);
    }
}
