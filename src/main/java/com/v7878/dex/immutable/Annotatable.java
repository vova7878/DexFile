package com.v7878.dex.immutable;

import com.v7878.collections.IndexedSet;
import com.v7878.dex.DexIO.ClassHeader;
import com.v7878.dex.util.MemberUtils;

public sealed interface Annotatable permits ClassHeader, ClassDef, MemberDef, Parameter {
    IndexedSet<Annotation> getAnnotations();

    default Annotation findAnnotation(TypeId type) {
        return MemberUtils.findAnnotation(getAnnotations(), type);
    }
}
