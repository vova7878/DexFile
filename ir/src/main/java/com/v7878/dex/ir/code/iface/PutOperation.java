package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.StaticPut;

public sealed interface PutOperation extends ValueOperand
        permits ArrayPut, InstancePut, StaticPut {
}
