package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.iface.OneOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;

/**
 * An instruction with a single operand slot.
 */
public abstract sealed class UnaryThrowingInstruction
        extends PlainThrowingInstruction implements OneOperand
        permits ArrayLength, CheckCast, InstanceGet, InstanceOf,
        Monitor, NewArray, StaticPut, ThrowingIdentity {
    private IRValue operand;

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            if (index != 0) {
                throw new IndexOutOfBoundsException("Index " + index);
            }
            return operand;
        }

        @Override
        public int size() {
            return 1;
        }
    };

    protected UnaryThrowingInstruction(IRMethod owner) {
        super(owner);
    }

    @Override
    public final IRValue operand1() {
        return operand;
    }

    @Override
    public final void setOperand1(IRValue operand) {
        this.operand = operand;
    }

    @Override
    public final List<IRValue> operands() {
        return operands;
    }
}
