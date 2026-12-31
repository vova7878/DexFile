package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.BinaryInstruction;
import com.v7878.dex.ir.code.BinaryThrowingInstruction;
import com.v7878.dex.ir.code.IRValue;

public sealed interface TwoOperand extends OneOperand permits BinaryInstruction,
        BinaryThrowingInstruction, ArrayIndexAccess, Binary, ThreeOperand {
    IRValue operand2();

    void setOperand2(IRValue operand);
}
