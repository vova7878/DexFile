package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.iface.IRInstructionI;

import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A node of one method's instruction graph and the value it defines.
 * <p>
 * An instruction returns itself from {@link #source()}; one that produces no value has type
 * {@code void}. Instructions compare by identity.
 * <p>
 * An instruction can carry survival requirements: a requirement states that its
 * target value must still be available at the instruction even though the instruction
 * does not read it, and verification checks the target's definition dominates the
 * requiring instruction. A requirement is a general dependency mechanism - any value
 * kind can be required, and requirements are gathered, substituted and counted like
 * uses. For example, requiring a {@link DefineLocal} keeps that local live
 * through the requiring instruction. Requirements impose no operand type
 * constraints and do not appear in {@link #operands()}.
 */
public abstract sealed class IRInstruction extends IRValue implements IRInstructionI
        permits BranchInstruction, MethodExit, PlainInstruction,
        PlainThrowingInstruction, Switch, Throw {
    private final IRMethod owner;
    private final Incoming predecessors = new Incoming();
    private final Set<Transition> predecessorsView = Collections.unmodifiableSet(predecessors);
    private final List<IRValue> requirements = new ArrayList<>(0);
    private final List<IRValue> requirementsView = Collections.unmodifiableList(requirements);


    // Keep the same view across changes in degree. Most instructions have
    // only one predecessor; joins and the method exit need indexed lookup.
    private static final class Incoming extends AbstractSet<Transition> {
        private Transition single;
        private LinkedHashSet<Transition> many;

        @Override
        public int size() {
            return many != null ? many.size() : single == null ? 0 : 1;
        }

        @Override
        public boolean contains(Object edge) {
            return many != null ? many.contains(edge) : single != null && single.equals(edge);
        }

        @Override
        public Iterator<Transition> iterator() {
            if (many != null) return many.iterator();
            return single == null ? Collections.emptyIterator() : Collections.singleton(single).iterator();
        }

        boolean link(Transition edge) {
            if (many == null) {
                if (single == null) {
                    single = edge;
                    return true;
                }
                if (single.equals(edge)) return false;
                many = new LinkedHashSet<>(4);
                many.add(single);
                single = null;
            }
            return many.add(edge);
        }

        void unlink(Transition edge) {
            if (many == null) {
                if (edge.equals(single)) single = null;
            } else if (many.remove(edge) && many.size() == 1) {
                single = many.getFirst();
                many = null;
            }
        }
    }

    protected IRInstruction(IRMethod owner) {
        this.owner = Objects.requireNonNull(owner);
    }

    @Override
    public final IRInstruction source() {
        return this;
    }

    /**
     * The method this instruction belongs to.
     */
    public final IRMethod owner() {
        return owner;
    }

    /**
     * Whether the instruction may raise an exception.
     */
    public abstract boolean canThrow();

    /**
     * The ordered successors: normal edges first, catch edges after them in table order.
     */
    public abstract List<Transition> successors();

    /**
     * A live, read-only set of incoming edges in attachment order.
     */
    public final Set<Transition> predecessors() {
        return predecessorsView;
    }

    /**
     * The values the instruction reads, in operand order.
     */
    public List<IRValue> operands() {
        return List.of();
    }

    @Override
    public final List<IRValue> requirements() {
        return requirementsView;
    }

    /**
     * Records that {@code value} must be available at this instruction. The
     * same value may be required more than once.
     *
     * @throws NullPointerException {@code value} is {@code null}
     */
    public final void require(IRValue value) {
        requirements.add(Objects.requireNonNull(value));
    }

    /**
     * Replaces the requirement at {@code index} with {@code value}.
     *
     * @throws NullPointerException      {@code value} is {@code null}
     * @throws IndexOutOfBoundsException the index is not a valid requirement index
     */
    public final void setRequirement(int index, IRValue value) {
        requirements.set(index, Objects.requireNonNull(value));
    }

    /**
     * Removes and returns the requirement at {@code index}, preserving the order
     * of the remaining requirements.
     *
     * @throws IndexOutOfBoundsException if the index is not a valid requirement index
     */
    public final IRValue removeRequirement(int index) {
        return requirements.remove(index);
    }

    final boolean hasPredecessor(Transition transition) {
        return predecessors.contains(transition);
    }

    final void addPredecessor(Transition transition) {
        if (!acceptsEdge(transition.isCatch())) {
            throw new IllegalArgumentException(
                    "The target does not accept the edge");
        }
        if (!predecessors.link(transition)) {
            throw new IllegalArgumentException("Duplicate predecessor");
        }
    }

    final void removePredecessor(Transition transition) {
        predecessors.unlink(transition);
    }

    /**
     * Whether an incoming edge of the given kind is structurally accepted:
     * the method entry accepts none, the method exit accepts both normal and
     * catch edges, a catch handler entry accepts catch edges only and every
     * other instruction accepts normal edges only.
     */
    final boolean acceptsEdge(boolean isCatch) {
        return switch (this) {
            case MethodEntry ignored -> false;
            case MethodExit ignored -> true;
            case CatchHandlerEntry ignored -> isCatch;
            default -> !isCatch;
        };
    }

    @Override
    public final boolean equals(Object obj) {
        return obj == this;
    }

    @Override
    public final int hashCode() {
        return System.identityHashCode(this);
    }
}
