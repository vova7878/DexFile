package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.SizeOperand;

import java.util.Objects;

/**
 * An array allocation of a fixed element count.
 */
public final class NewArray extends UnaryThrowingInstruction implements SizeOperand {
    private TypeId array;

    public NewArray(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static NewArray of(IRMethod owner) {
        return new NewArray(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static NewArray of(IRMethod owner, TypeId array, IRValue size) {
        var instruction = new NewArray(owner);
        instruction.setArrayType(Objects.requireNonNull(array));
        instruction.setSize(Objects.requireNonNull(size));
        return instruction;
    }

    /**
     * The array type, or {@code null} when the slot is unset.
     */
    public TypeId arrayType() {
        return array;
    }

    /**
     * Fills or clears the array type slot.
     */
    public void setArrayType(TypeId array) {
        if (array != null) {
            checkArrayType(array);
        }
        this.array = array;
    }

    private static void checkArrayType(TypeId array) {
        Objects.requireNonNull(array);
        if (!array.isArray()) {
            throw new IllegalArgumentException("An array type expected: " + array);
        }
    }

    /**
     * The size operand, or {@code null} when the slot is unset.
     */
    public IRValue size() {
        return operand1();
    }

    /**
     * Fills or clears the size operand slot.
     */
    public void setSize(IRValue size) {
        setOperand1(size);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }
}
