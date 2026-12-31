package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

/**
 * An object allocation; the result is an uninitialized reference of the allocated class.
 */
public final class NewInstance extends PlainThrowingInstruction {
    private TypeId type;

    public NewInstance(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static NewInstance of(IRMethod owner) {
        return new NewInstance(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static NewInstance of(IRMethod owner, TypeId type) {
        var instruction = new NewInstance(owner);
        instruction.setInstanceType(Objects.requireNonNull(type));
        return instruction;
    }

    /**
     * The allocated class, or {@code null} when the slot is unset.
     */
    public TypeId instanceType() {
        return type;
    }

    /**
     * Fills or clears the type slot.
     */
    public void setInstanceType(TypeId type) {
        if (type != null) {
            checkType(type);
        }
        this.type = type;
    }

    private static void checkType(TypeId type) {
        Objects.requireNonNull(type);
        if (!type.isReference() || type.isArray()) {
            throw new IllegalArgumentException("A plain reference class expected: " + type);
        }
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.U;
    }
}
