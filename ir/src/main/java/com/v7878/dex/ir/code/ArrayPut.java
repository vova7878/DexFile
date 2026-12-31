package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.code.iface.ArrayIndexAccess;
import com.v7878.dex.ir.code.iface.PutOperation;

import java.util.Objects;

/**
 * An array element write of a declared component type.
 */
public final class ArrayPut extends TernaryThrowingInstruction implements PutOperation, ArrayIndexAccess {
    private ValueKind component;

    public ArrayPut(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static ArrayPut of(IRMethod owner) {
        return new ArrayPut(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static ArrayPut of(IRMethod owner, ValueKind component,
                              IRValue array, IRValue index, IRValue value) {
        var instruction = new ArrayPut(owner);
        instruction.setComponentKind(Objects.requireNonNull(component));
        instruction.setArray(Objects.requireNonNull(array));
        instruction.setIndex(Objects.requireNonNull(index));
        instruction.setValue(Objects.requireNonNull(value));
        return instruction;
    }

    @Override
    public ValueKind componentKind() {
        return component;
    }

    @Override
    public void setComponentKind(ValueKind component) {
        this.component = component;
    }

    @Override
    public IRValue value() {
        return operand3();
    }

    @Override
    public void setValue(IRValue value) {
        setOperand3(value);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }
}
