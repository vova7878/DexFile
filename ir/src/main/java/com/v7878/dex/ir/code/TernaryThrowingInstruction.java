package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.iface.ThreeOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;

public abstract sealed class TernaryThrowingInstruction extends PlainThrowingInstruction
        implements ThreeOperand permits ArrayPut {
    private IRValue operand1;
    private IRValue operand2;
    private IRValue operand3;

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            return switch (index) {
                case 0 -> operand1;
                case 1 -> operand2;
                case 2 -> operand3;
                default -> throw new IndexOutOfBoundsException("Index " + index);
            };
        }

        @Override
        public int size() {
            return 3;
        }
    };

    protected TernaryThrowingInstruction(IRMethod owner) {
        super(owner);
    }

    @Override
    public final IRValue operand1() {
        return operand1;
    }

    @Override
    public final IRValue operand2() {
        return operand2;
    }

    @Override
    public final IRValue operand3() {
        return operand3;
    }

    @Override
    public final void setOperand1(IRValue operand) {
        this.operand1 = operand;
    }

    @Override
    public final void setOperand2(IRValue operand) {
        this.operand2 = operand;
    }

    @Override
    public final void setOperand3(IRValue operand) {
        this.operand3 = operand;
    }

    @Override
    public final List<IRValue> operands() {
        return operands;
    }
}
