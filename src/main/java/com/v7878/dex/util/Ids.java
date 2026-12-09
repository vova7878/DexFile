package com.v7878.dex.util;

import static com.v7878.dex.immutable.TypeId.OBJECT;

import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.TypeId;

import java.io.Serializable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.util.Objects;

public class Ids {
    public static final TypeId THROWABLE = TypeId.of(Throwable.class);

    public static final TypeId VOID_WRAPPER = TypeId.of(Void.class);
    public static final TypeId BOOLEAN_WRAPPER = TypeId.of(Boolean.class);
    public static final TypeId BYTE_WRAPPER = TypeId.of(Byte.class);
    public static final TypeId SHORT_WRAPPER = TypeId.of(Short.class);
    public static final TypeId CHAR_WRAPPER = TypeId.of(Character.class);
    public static final TypeId INT_WRAPPER = TypeId.of(Integer.class);
    public static final TypeId FLOAT_WRAPPER = TypeId.of(Float.class);
    public static final TypeId LONG_WRAPPER = TypeId.of(Long.class);
    public static final TypeId DOUBLE_WRAPPER = TypeId.of(Double.class);

    public static final TypeId STRING = TypeId.of(String.class);
    public static final TypeId CLASS = TypeId.of(Class.class);
    public static final TypeId METHOD_TYPE = TypeId.of(MethodType.class);
    public static final TypeId METHOD_HANDLE = TypeId.of(MethodHandle.class);

    public static final TypeId OBJECTS = TypeId.of(Objects.class);
    public static final TypeId CLONEABLE = TypeId.of(Cloneable.class);
    public static final TypeId SERIALIZABLE = TypeId.of(Serializable.class);

    public static final FieldId VOID_TYPE = FieldId.of(VOID_WRAPPER, "TYPE", CLASS);
    public static final FieldId BOOLEAN_TYPE = FieldId.of(BOOLEAN_WRAPPER, "TYPE", CLASS);
    public static final FieldId BYTE_TYPE = FieldId.of(BYTE_WRAPPER, "TYPE", CLASS);
    public static final FieldId SHORT_TYPE = FieldId.of(SHORT_WRAPPER, "TYPE", CLASS);
    public static final FieldId CHAR_TYPE = FieldId.of(CHAR_WRAPPER, "TYPE", CLASS);
    public static final FieldId INT_TYPE = FieldId.of(INT_WRAPPER, "TYPE", CLASS);
    public static final FieldId FLOAT_TYPE = FieldId.of(FLOAT_WRAPPER, "TYPE", CLASS);
    public static final FieldId LONG_TYPE = FieldId.of(LONG_WRAPPER, "TYPE", CLASS);
    public static final FieldId DOUBLE_TYPE = FieldId.of(DOUBLE_WRAPPER, "TYPE", CLASS);

    public static final MethodId OBJECT_GET_CLASS = MethodId.of(OBJECT, "getClass", CLASS);

    public static final TypeId FAST_NATIVE = TypeId.ofName(
            "dalvik.annotation.optimization.FastNative");
    public static final TypeId CRITICAL_NATIVE = TypeId.ofName(
            "dalvik.annotation.optimization.CriticalNative");
    public static final TypeId ANNOTATION_DEFAULT = TypeId.ofName(
            "dalvik.annotation.AnnotationDefault");
    public static final TypeId ENCLOSING_CLASS = TypeId.ofName(
            "dalvik.annotation.EnclosingClass");
    public static final TypeId ENCLOSING_METHOD = TypeId.ofName(
            "dalvik.annotation.EnclosingMethod");
    public static final TypeId INNER_CLASS = TypeId.ofName(
            "dalvik.annotation.InnerClass");
    public static final TypeId MEMBER_CLASSES = TypeId.ofName(
            "dalvik.annotation.MemberClasses");
    public static final TypeId METHOD_PARAMETERS = TypeId.ofName(
            "dalvik.annotation.MethodParameters");
    public static final TypeId SIGNATURE = TypeId.ofName(
            "dalvik.annotation.Signature");
    public static final TypeId THROWS = TypeId.ofName(
            "dalvik.annotation.Throws");
}
