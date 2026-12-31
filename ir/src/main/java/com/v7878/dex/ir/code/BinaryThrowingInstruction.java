package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.iface.TwoOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;

public abstract sealed class BinaryThrowingInstruction extends PlainThrowingInstruction
        implements TwoOperand permits ArrayGet, BinaryOperator, InstancePut {
    private IRValue left;
    private IRValue right;

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            return switch (index) {
                case 0 -> left;
                case 1 -> right;
                default -> throw new IndexOutOfBoundsException("Index " + index);
            };
        }

        @Override
        public int size() {
            return 2;
        }
    };

    protected BinaryThrowingInstruction(IRMethod owner) {
        super(owner);
    }

    @Override
    public final IRValue operand1() {
        return left;
    }

    @Override
    public final IRValue operand2() {
        return right;
    }

    @Override
    public final void setOperand1(IRValue left) {
        this.left = left;
    }

    @Override
    public final void setOperand2(IRValue right) {
        this.right = right;
    }

    @Override
    public final List<IRValue> operands() {
        return operands;
    }
}
