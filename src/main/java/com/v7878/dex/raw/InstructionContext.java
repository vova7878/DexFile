package com.v7878.dex.raw;

import com.v7878.dex.Opcodes;
import com.v7878.dex.immutable.CallSiteId;
import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodHandleId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;

/**
 * The pool lookups an instruction writer needs: every writer that emits
 * instructions implements this, so the writing code is shared between the
 * modern and the legacy dex writers.
 */
public interface InstructionContext {

    Opcodes opcodes();

    int getStringIndex(String value);

    int getTypeIndex(TypeId value);

    int getFieldIndex(FieldId value);

    int getMethodIndex(MethodId value);

    int getProtoIndex(ProtoId value);

    int getClassDefIndex(TypeId value);

    int getCallSiteIndex(CallSiteId value);

    int getMethodHandleIndex(MethodHandleId value);
}
