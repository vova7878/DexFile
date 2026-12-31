package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;

import java.util.Objects;

/**
 * Immutable control-flow edge {@code (kind, from, to)}.
 * <p>
 * The kind names the branch variant the edge represents; the catch kinds are {@code Catch}
 * and {@code CatchAll}. The edge is not comparable: ordering belongs to the source
 * instruction's successor list. Equality covers the three components, so the predecessor
 * set deduplicates equal edges, while variants that differ in kind coexist as parallel
 * edges to one target.
 */
public final class Transition {
    private final Kind kind;
    private final IRInstruction from;
    private final IRInstruction to;

    private Transition(Kind kind, IRInstruction from, IRInstruction to) {
        this.kind = kind;
        this.from = from;
        this.to = to;
    }

    /**
     * Checks that both ends of an edge from {@code from} to {@code to} belong to one method.
     */
    static void checkTarget(IRInstruction from, IRInstruction to) {
        Objects.requireNonNull(from);
        Objects.requireNonNull(to);
        if (from.owner() != to.owner()) {
            throw new IllegalArgumentException("An edge cannot cross methods");
        }
    }

    /**
     * Checks that a normal edge from {@code from} to {@code to} is allowed by the target.
     */
    static void checkNormalTarget(IRInstruction from, IRInstruction to) {
        checkTarget(from, to);
        if (!to.acceptsEdge(false)) {
            throw new IllegalArgumentException(
                    "The target does not accept a normal edge");
        }
    }

    /**
     * Creates an edge after validating it; the edge is not attached yet.
     */
    static Transition prepare(Kind kind, IRInstruction from, IRInstruction to) {
        Objects.requireNonNull(kind);
        checkTarget(from, to);
        if (!to.acceptsEdge(kind.isCatch())) {
            throw new IllegalArgumentException(
                    "The target does not accept the edge");
        }
        var transition = new Transition(kind, from, to);
        if (to.hasPredecessor(transition)) {
            throw new IllegalArgumentException("Duplicate edge");
        }
        return transition;
    }

    static void attach(Transition transition) {
        transition.to.addPredecessor(transition);
    }

    static void unlink(Transition transition) {
        transition.to.removePredecessor(transition);
    }

    /**
     * The branch variant the edge represents.
     */
    public Kind kind() {
        return kind;
    }

    /**
     * The source instruction of the edge.
     */
    public IRInstruction from() {
        return from;
    }

    /**
     * The target instruction of the edge.
     */
    public IRInstruction to() {
        return to;
    }

    public boolean isCatch() {
        return kind.isCatch();
    }

    public boolean isNormal() {
        return !kind.isCatch();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Transition other)) return false;
        return kind.equals(other.kind)
                && from == other.from
                && to == other.to;
    }

    @Override
    public int hashCode() {
        int h = 1;
        h = 31 * h + kind.hashCode();
        h = 31 * h + System.identityHashCode(from);
        h = 31 * h + System.identityHashCode(to);
        return h;
    }

    /**
     * The branch variant a control-flow edge represents.
     * <p>
     * The catch kinds are {@code Catch} and {@code CatchAll}; every other kind names a
     * normal successor slot.
     */
    public sealed interface Kind permits Next, Branch, SwitchDefault, SwitchCase, Catch, CatchAll {

        /**
         * Whether the kind names an exception handler edge.
         */
        boolean isCatch();
    }

    /**
     * The single normal successor of a plain instruction: the {@code next} slot, a return's
     * exit edge, a collector's or a handler's continuation.
     */
    public enum Next implements Kind {
        INSTANCE;

        @Override
        public boolean isCatch() {
            return false;
        }
    }

    /**
     * The two {@code if} slots.
     */
    public enum Branch implements Kind {
        TRUE, FALSE;

        @Override
        public boolean isCatch() {
            return false;
        }
    }

    /**
     * The default slot of a {@code Switch}.
     */
    public enum SwitchDefault implements Kind {
        INSTANCE;

        @Override
        public boolean isCatch() {
            return false;
        }
    }

    /**
     * One case key of a {@code Switch}.
     */
    public record SwitchCase(int key) implements Kind {
        public static SwitchCase of(int key) {
            return new SwitchCase(key);
        }

        @Override
        public boolean isCatch() {
            return false;
        }
    }

    /**
     * A typed handler edge; the caught type is the record's component.
     */
    public record Catch(TypeId exception) implements Kind {
        public Catch {
            Objects.requireNonNull(exception);
        }

        public static Catch of(TypeId exception) {
            return new Catch(exception);
        }

        @Override
        public boolean isCatch() {
            return true;
        }
    }

    /**
     * The final catch edge of a throwing instruction. It directs any remaining
     * exception to a handler or propagates it through the method exit.
     */
    public enum CatchAll implements Kind {
        INSTANCE;

        @Override
        public boolean isCatch() {
            return true;
        }
    }
}
