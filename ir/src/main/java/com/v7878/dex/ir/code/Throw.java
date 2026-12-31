package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.OneOperand;
import com.v7878.dex.ir.code.iface.Throwing;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

/**
 * A throw: no normal successor, only catch edges.
 */
public final class Throw extends IRInstruction implements Throwing, OneOperand {
    private final CatchList catches = new CatchList();

    private final List<Transition> successors = new LiveAbstractList<>() {
        @Override
        public Transition get(int index) {
            Objects.checkIndex(index, size());
            return catches.get(index);
        }

        @Override
        public int size() {
            return catches.size();
        }
    };

    private IRValue exception;

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            if (index != 0) throw new IndexOutOfBoundsException("Index " + index);
            return exception;
        }

        @Override
        public int size() {
            return 1;
        }
    };

    public Throw(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Throw of(IRMethod owner) {
        return new Throw(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static Throw of(IRMethod owner, IRValue exception) {
        var instruction = new Throw(owner);
        instruction.setException(Objects.requireNonNull(exception));
        return instruction;
    }

    @Override
    public IRValue operand1() {
        return exception;
    }

    @Override
    public void setOperand1(IRValue exception) {
        this.exception = exception;
    }

    public IRValue exception() {
        return operand1();
    }

    /**
     * Fills or clears the exception slot.
     */
    public void setException(IRValue exception) {
        setOperand1(exception);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }

    @Override
    public List<Transition> successors() {
        return successors;
    }

    @Override
    public List<IRValue> operands() {
        return operands;
    }

    @Override
    public Transition addCatch(TypeId exception, IRInstruction handler) {
        return catches.add(this, new Transition.Catch(exception), handler);
    }

    @Override
    public Transition addCatchAll(IRInstruction handler) {
        return catches.add(this, Transition.CatchAll.INSTANCE, handler);
    }

    @Override
    public Transition removeCatch(TypeId exception) {
        return catches.remove(exception);
    }

    @Override
    public Transition removeCatchAll() {
        return catches.removeCatchAll();
    }

    @Override
    public Transition catchBranch(TypeId exception) {
        return catches.getCatch(exception);
    }

    @Override
    public Transition catchAllBranch() {
        return catches.getCatchAll();
    }
}
