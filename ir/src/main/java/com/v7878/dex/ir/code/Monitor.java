package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.MonitorOp;

import java.util.Objects;

/**
 * A monitor acquisition or release; the operation slot names which.
 */
public final class Monitor extends UnaryThrowingInstruction {
    private MonitorOp operation;

    public Monitor(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Monitor of(IRMethod owner) {
        return new Monitor(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static Monitor of(IRMethod owner, MonitorOp operation, IRValue object) {
        var instruction = new Monitor(owner);
        instruction.setOperation(Objects.requireNonNull(operation));
        instruction.setObject(Objects.requireNonNull(object));
        return instruction;
    }

    /**
     * The monitor operation, or {@code null} when the slot is unset.
     */
    public MonitorOp operation() {
        return operation;
    }

    /**
     * Fills or clears the operation slot.
     */
    public void setOperation(MonitorOp operation) {
        this.operation = operation;
    }

    /**
     * The monitored object, or {@code null} when the slot is unset.
     */
    public IRValue object() {
        return operand1();
    }

    /**
     * Fills or clears the object operand slot.
     */
    public void setObject(IRValue object) {
        setOperand1(object);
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
