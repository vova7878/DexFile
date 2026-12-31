package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.Transition.Next;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.List;
import java.util.Objects;

/**
 * An instruction with a single normal-successor slot.
 */
public abstract sealed class PlainInstruction extends IRInstruction implements PlainExecution
        permits BinaryInstruction, DefineLocal, MethodEntry, Nop, PhiCollector, ReturnValue, ReturnVoid, SourcePosition, UnaryInstruction {
    private Transition next;

    private final List<Transition> successors = new LiveAbstractList<>() {
        @Override
        public Transition get(int index) {
            Objects.checkIndex(index, size());
            return next;
        }

        @Override
        public int size() {
            return next == null ? 0 : 1;
        }
    };

    protected PlainInstruction(IRMethod owner) {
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
            var transition = Transition.prepare(Next.INSTANCE, this, to);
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
    public List<Transition> successors() {
        return successors;
    }
}
