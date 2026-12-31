package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.iface.TwoOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;

/**
 * An instruction with two operand slots.
 */
public abstract sealed class BinaryInstruction
        extends PlainInstruction implements TwoOperand permits Cmp, LocalPut {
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

    protected BinaryInstruction(IRMethod owner) {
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
