package com.v7878.dex.ir.code;

import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.IRValueI;

/**
 * An instruction result, a phi node, a caught exception, a constant or a parameter.
 */
public abstract sealed class IRValue implements IRValueI
        permits Constant, ExceptionValue, IRInstruction, Parameter, PhiNode {
    @Override
    public abstract IRInstruction source();

    /**
     * The kind of the value; {@code V} when the kind is absent or undefined. This
     * method never throws.
     */
    @Override
    public abstract TypeKind kind();
}
