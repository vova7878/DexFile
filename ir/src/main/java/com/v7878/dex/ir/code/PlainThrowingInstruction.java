package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.code.iface.Throwing;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

public abstract sealed class PlainThrowingInstruction
        extends IRInstruction implements Throwing, PlainExecution
        permits BinaryThrowingInstruction, FillArrayData, FilledNewArray,
        Invoke, InvokeCustom, InvokePolymorphic, NewInstance, StaticGet,
        TernaryThrowingInstruction, UnaryThrowingInstruction {
    private Transition next;
    protected final CatchList catches = new CatchList();
    private final List<Transition> successors = new LiveAbstractList<>() {
        @Override
        public Transition get(int index) {
            Objects.checkIndex(index, size());
            if (next != null) {
                if (index == 0) return next;
                index--;
            }
            return catches.get(index);
        }

        @Override
        public int size() {
            return (next == null ? 0 : 1) + catches.size();
        }
    };

    protected PlainThrowingInstruction(IRMethod owner) {
        super(owner);
    }

    /**
     * The normal successor edge, or {@code null} when the slot is unset.
     */
    @Override
    public final Transition next() {
        return next;
    }

    /**
     * Fills or clears the normal-successor slot.
     */
    @Override
    public final Transition setNext(IRInstruction to) {
        if (nextTarget() == to) return next;
        if (to != null) {
            Transition.checkNormalTarget(this, to);
            checkNextTarget(to);
        }
        if (next != null) {
            Transition.unlink(next);
            next = null;
        }
        if (to != null) {
            var transition = Transition.prepare(Transition.Next.INSTANCE, this, to);
            Transition.attach(transition);
            return next = transition;
        }
        return null;
    }

    /**
     * Validates a non-null successor beyond the common edge checks.
     */
    protected void checkNextTarget(IRInstruction to) {
    }

    @Override
    public final List<Transition> successors() {
        return successors;
    }

    @Override
    public final Transition addCatch(TypeId exception, IRInstruction handler) {
        return catches.add(this, new Transition.Catch(exception), handler);
    }

    @Override
    public final Transition addCatchAll(IRInstruction handler) {
        return catches.add(this, Transition.CatchAll.INSTANCE, handler);
    }

    @Override
    public final Transition removeCatch(TypeId exception) {
        return catches.remove(exception);
    }

    @Override
    public final Transition removeCatchAll() {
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
