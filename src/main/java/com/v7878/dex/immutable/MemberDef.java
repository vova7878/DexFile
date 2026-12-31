package com.v7878.dex.immutable;

import com.v7878.dex.DexConstants;

public abstract sealed class MemberDef implements Annotatable permits MethodDef, FieldDef {
    public abstract String getName();

    public abstract int getAccessFlags();

    /**
     * Returns the hidden API restriction in bits 0–3, with core-platform and test
     * membership in bits 4 and 5 respectively, independent of the source API level.
     * See {@link DexConstants#HIDDENAPI_LIST_MASK}.
     */
    public abstract int getHiddenApiFlags();
}
