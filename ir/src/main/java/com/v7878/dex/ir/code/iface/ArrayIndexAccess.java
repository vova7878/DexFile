package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.IRValue;

public sealed interface ArrayIndexAccess
        extends TwoOperand, ArrayElementAccess
        permits ArrayGet, ArrayPut {
    /**
     * The array operand, or {@code null} when the slot is unset.
     */
    @Override
    default IRValue array() {
        return operand1();
    }

    /**
     * Fills or clears the array operand slot.
     */
    @Override
    default void setArray(IRValue array) {
        setOperand1(array);
    }

    /**
     * The index operand, or {@code null} when the slot is unset.
     */
    default IRValue index() {
        return operand2();
    }

    /**
     * Fills or clears the index operand slot.
     */
    default void setIndex(IRValue index) {
        setOperand2(index);
    }
}
