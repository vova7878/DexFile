package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

/**
 * A value return; its only normal successor is the method exit.
 */
public final class ReturnValue extends PlainInstruction {
    private IRValue value;

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            if (index != 0) throw new IndexOutOfBoundsException("Index " + index);
            return value;
        }

        @Override
        public int size() {
            return 1;
        }
    };

    public ReturnValue(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static ReturnValue of(IRMethod owner) {
        return new ReturnValue(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static ReturnValue of(IRMethod owner, IRValue value) {
        var instruction = new ReturnValue(owner);
        instruction.setValue(Objects.requireNonNull(value));
        return instruction;
    }

    public IRValue value() {
        return value;
    }

    /**
     * Fills or clears the value slot.
     */
    public void setValue(IRValue value) {
        this.value = value;
    }

    @Override
    protected void checkNextTarget(IRInstruction to) {
        if (to != owner().exit()) {
            throw new IllegalArgumentException("A return must target the method exit");
        }
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }

    @Override
    public List<IRValue> operands() {
        return operands;
    }
}
