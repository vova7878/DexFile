package com.v7878.dex.ir.code.iface;

import com.v7878.dex.immutable.FieldId;

public sealed interface FieldAccess extends IRInstructionI
        permits InstanceFieldAccess, StaticFieldAccess {
    /**
     * The accessed field, or {@code null} when the slot is unset.
     */
    FieldId field();

    /**
     * Fills or clears the field slot.
     */
    void setField(FieldId field);
}
