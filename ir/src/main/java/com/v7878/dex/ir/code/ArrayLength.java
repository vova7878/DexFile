package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.ArrayAccess;

import java.util.Objects;

/**
 * The element count of an array operand.
 */
public final class ArrayLength extends UnaryThrowingInstruction implements ArrayAccess {
    public ArrayLength(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static ArrayLength of(IRMethod owner) {
        return new ArrayLength(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static ArrayLength of(IRMethod owner, IRValue array) {
        var instruction = new ArrayLength(owner);
        instruction.setArray(Objects.requireNonNull(array));
        return instruction;
    }

    @Override
    public IRValue array() {
        return operand1();
    }

    @Override
    public void setArray(IRValue array) {
        setOperand1(array);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.I;
    }
}
