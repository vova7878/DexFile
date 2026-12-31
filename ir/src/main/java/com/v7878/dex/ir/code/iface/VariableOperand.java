package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokeCustom;
import com.v7878.dex.ir.code.InvokePolymorphic;

import java.util.List;

public sealed interface VariableOperand extends IRInstructionI
        permits FillArrayData, FilledNewArray, Invoke, InvokeCustom, InvokePolymorphic {
    List<IRValue> operands();
}
