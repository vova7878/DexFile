package com.v7878.dex.immutable;

public abstract sealed class MemberId permits MethodId, FieldId {
    static void checkName(String name) {
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Empty member name");
        }
    }

    protected void checkDeclaringClass() {
        var type = getDeclaringClass();
        if (type.isPrimitive()) {
            throw new IllegalArgumentException("Invalid declaring class: " + type);
        }
    }

    public abstract TypeId getDeclaringClass();

    public abstract String getName();
}
