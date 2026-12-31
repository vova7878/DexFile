package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchInstruction;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.IRValue;

public sealed interface Binary extends TwoOperand
        permits BinaryOperator, BranchInstruction, Cmp {
    default IRValue left() {
        return operand1();
    }

    /**
     * Fills or clears the left operand slot.
     */
    default void setLeft(IRValue left) {
        setOperand1(left);
    }

    default IRValue right() {
        return operand2();
    }

    /**
     * Fills or clears the right operand slot.
     */
    default void setRight(IRValue right) {
        setOperand2(right);
    }
}
