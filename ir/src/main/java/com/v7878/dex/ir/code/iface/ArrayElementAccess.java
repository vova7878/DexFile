package com.v7878.dex.ir.code.iface;

import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.enums.ValueKind;

public sealed interface ArrayElementAccess extends ArrayAccess
        permits FillArrayData, ArrayIndexAccess {
    /**
     * The component kind, or {@code null} when the slot is unset.
     */
    ValueKind componentKind();

    /**
     * Fills or clears the component slot.
     */
    void setComponentKind(ValueKind component);
}
