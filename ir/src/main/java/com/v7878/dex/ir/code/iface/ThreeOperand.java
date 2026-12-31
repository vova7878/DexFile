package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.TernaryThrowingInstruction;

public sealed interface ThreeOperand
        extends TwoOperand permits TernaryThrowingInstruction {
    IRValue operand3();

    void setOperand3(IRValue operand);
}
