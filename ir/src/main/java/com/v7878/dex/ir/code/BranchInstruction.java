package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.Transition.Branch;
import com.v7878.dex.ir.code.iface.Binary;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

/**
 * An instruction with two branch slots, ordered {@code [true, false]}.
 * <p>
 * Each slot owns its transition, so the slots may name the same target: the successor list
 * then holds two parallel edges differing in kind, and the target's predecessor set holds
 * both.
 */
public abstract sealed class BranchInstruction
        extends IRInstruction implements Binary
        permits BranchIf {
    private Transition trueEdge;
    private Transition falseEdge;

    private final List<Transition> successors = new LiveAbstractList<>() {
        @Override
        public Transition get(int index) {
            Objects.checkIndex(index, size());
            if (trueEdge != null) {
                return index == 0 ? trueEdge : falseEdge;
            }
            return falseEdge;
        }

        @Override
        public int size() {
            return (trueEdge != null ? 1 : 0) + (falseEdge != null ? 1 : 0);
        }
    };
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

    protected BranchInstruction(IRMethod owner) {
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

    public final Transition trueBranch() {
        return trueEdge;
    }

    public final Transition falseBranch() {
        return falseEdge;
    }

    /**
     * The condition-true target, or {@code null} when the slot is unset.
     */
    public final IRInstruction trueTarget() {
        return trueEdge == null ? null : trueEdge.to();
    }

    /**
     * The condition-false target, or {@code null} when the slot is unset.
     */
    public final IRInstruction falseTarget() {
        return falseEdge == null ? null : falseEdge.to();
    }

    /**
     * Fills or clears the condition-true branch slot, relinking only its edge.
     */
    public final Transition setTrueTarget(IRInstruction target) {
        if (trueTarget() == target) return trueEdge;
        if (target != null) {
            Transition.checkNormalTarget(this, target);
        }
        if (trueEdge != null) {
            Transition.unlink(trueEdge);
            trueEdge = null;
        }
        if (target != null) {
            var transition = Transition.prepare(Branch.TRUE, this, target);
            Transition.attach(transition);
            return trueEdge = transition;
        }
        return null;
    }

    /**
     * Fills or clears the condition-false branch slot, relinking only its edge.
     */
    public final Transition setFalseTarget(IRInstruction target) {
        if (falseTarget() == target) return falseEdge;
        if (target != null) {
            Transition.checkNormalTarget(this, target);
        }
        if (falseEdge != null) {
            Transition.unlink(falseEdge);
            falseEdge = null;
        }
        if (target != null) {
            var transition = Transition.prepare(Branch.FALSE, this, target);
            Transition.attach(transition);
            return falseEdge = transition;
        }
        return null;
    }

    @Override
    public final List<Transition> successors() {
        return successors;
    }

    @Override
    public final List<IRValue> operands() {
        return operands;
    }
}
