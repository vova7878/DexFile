package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.StaticGet;
import com.v7878.dex.ir.code.StaticPut;

public sealed interface StaticFieldAccess
        extends FieldAccess permits StaticGet, StaticPut {
}
