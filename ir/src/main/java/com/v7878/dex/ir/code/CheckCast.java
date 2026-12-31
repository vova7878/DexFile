package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.ValueOperand;

import java.util.Objects;

/**
 * A runtime type check; the result is the checked value narrowed to the target type.
 */
public final class CheckCast extends UnaryThrowingInstruction implements ValueOperand {
    private TypeId target;

    public CheckCast(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static CheckCast of(IRMethod owner) {
        return new CheckCast(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static CheckCast of(IRMethod owner, TypeId target, IRValue value) {
        var instruction = new CheckCast(owner);
        instruction.setTargetType(Objects.requireNonNull(target));
        instruction.setValue(Objects.requireNonNull(value));
        return instruction;
    }

    /**
     * The target type, or {@code null} when the slot is unset.
     */
    public TypeId targetType() {
        return target;
    }

    /**
     * Fills or clears the target type slot.
     */
    public void setTargetType(TypeId target) {
        if (target != null) {
            checkTarget(target);
        }
        this.target = target;
    }

    private static void checkTarget(TypeId target) {
        Objects.requireNonNull(target);
        if (!target.isReference()) {
            throw new IllegalArgumentException("A reference type expected: " + target);
        }
    }

    /**
     * The checked value, or {@code null} when the slot is unset.
     */
    @Override
    public IRValue value() {
        return operand1();
    }

    /**
     * Fills or clears the value operand slot.
     */
    @Override
    public void setValue(IRValue value) {
        setOperand1(value);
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
