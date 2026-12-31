package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;

public sealed interface IRValueI permits IRValue, IRInstructionI {
    /**
     * The instruction that defines the value, or {@code null} for constants and parameters.
     */
    IRInstruction source();

    /**
     * The kind of the value; {@code V} for an instruction that produces no value and
     * for a value with no defined kind. This method never throws.
     */
    TypeKind kind();
}
