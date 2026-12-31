package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

/**
 * One argument of a method call prototype; equal parameters denote the same argument slot.
 */
public final class Parameter extends IRValue {
    private final IRMethod method;
    private final int index;
    private final TypeId type;
    private final TypeKind kind;
    private final boolean isThis;

    public Parameter(IRMethod method, int index) {
        this.method = method;
        this.index = index;
        this.isThis = method.hasThis() && index == 0;
        this.type = method.callProto().getParameterTypes().get(index);
        this.kind = isThis && method.isConstructor() ?
                TypeKind.U : TypeKind.of(type);
    }

    public int index() {
        return index;
    }

    @Override
    public TypeKind kind() {
        return kind;
    }

    public TypeId type() {
        return type;
    }

    public boolean isThis() {
        return isThis;
    }

    @Override
    public IRInstruction source() {
        return null;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Parameter other
                && other.method == method
                && other.index == index;
    }

    @Override
    public int hashCode() {
        return Objects.hash(method, index);
    }

    @Override
    public String toString() {
        return (isThis ? "this" : "Parameter{" + index + "}") + ":" + kind;
    }
}
