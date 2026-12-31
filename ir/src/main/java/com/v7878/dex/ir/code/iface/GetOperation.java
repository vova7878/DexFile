package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.StaticGet;

public sealed interface GetOperation extends IRInstructionI
        permits ArrayGet, InstanceGet, StaticGet {
}
