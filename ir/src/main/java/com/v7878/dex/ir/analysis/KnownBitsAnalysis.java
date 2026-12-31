package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.UnOp;

import java.util.Map;
import java.util.Objects;

/**
 * Snapshot of known zero/one bits for integral SSA values. The referenced graph objects remain
 * mutable; discard this analysis after operand, requirement, phi or control-flow edits.
 */
public final class KnownBitsAnalysis {
    public record KnownBits(int width, long zeros, long ones) {
        public KnownBits {
            if (width != 32 && width != 64)
                throw new IllegalArgumentException("Integral width expected");
            long mask = width == 32 ? 0xffff_ffffL : -1L;
            zeros &= mask;
            ones &= mask;
            if ((zeros & ones) != 0) throw new IllegalArgumentException("Contradictory known bits");
        }

        public static KnownBits none(int width) {
            return new KnownBits(width, 0, 0);
        }

        public boolean isNonNegative() {
            return (zeros & sign()) != 0;
        }

        public boolean isZero() {
            return zeros == mask();
        }

        public long maxUnsigned() {
            return ~zeros & mask();
        }

        private long sign() {
            return 1L << (width - 1);
        }

        private long mask() {
            return width == 32 ? 0xffff_ffffL : -1L;
        }
    }

    private final Map<IRValue, KnownBits> values;

    private KnownBitsAnalysis(Map<IRValue, KnownBits> values) {
        this.values = values;
    }

    /**
     * Returns the known bits of an {@code I} or {@code J} value. Values without computed facts,
     * including foreign or unused values, have no known bits. Other kinds are rejected.
     */
    public KnownBits get(IRValue value) {
        Objects.requireNonNull(value);
        return values.getOrDefault(value, unknown(value.kind()));
    }

    /**
     * Takes a snapshot of the reachable integral definitions and their inputs.
     */
    public static KnownBitsAnalysis analyze(IRMethod method) {
        Objects.requireNonNull(method);
        return new KnownBitsAnalysis(IntegralFacts.compute(method, KnownBitsAnalysis::unknown,
                KnownBitsAnalysis::join, KnownBitsAnalysis::evaluate));
    }

    private static KnownBits unknown(TypeKind kind) {
        return KnownBits.none(IntegralFacts.width(kind));
    }

    private static KnownBits base(IRValue value) {
        return switch (value) {
            case IntConstant c -> new KnownBits(32, ~c.value(), c.value());
            case LongConstant c -> new KnownBits(64, ~c.value(), c.value());
            default -> unknown(value.kind());
        };
    }

    private static KnownBits evaluate(IRValue value, Map<IRValue, KnownBits> facts) {
        return switch (value) {
            case UnaryOperator unary when unary.op() == UnOp.NOT -> {
                var input = facts.get(unary.operand1());
                yield new KnownBits(input.width(), input.ones(), input.zeros());
            }
            case BinaryOperator bin ->
                    binary(bin.op(), facts.get(bin.left()), facts.get(bin.right()));
            default -> base(value);
        };
    }

    private static KnownBits binary(BinOp op, KnownBits left, KnownBits right) {
        int width = left.width();
        return switch (op) {
            case AND ->
                    new KnownBits(width, left.zeros() | right.zeros(), left.ones() & right.ones());
            case OR ->
                    new KnownBits(width, left.zeros() & right.zeros(), left.ones() | right.ones());
            case XOR -> new KnownBits(width,
                    (left.zeros() & right.zeros()) | (left.ones() & right.ones()),
                    (left.zeros() & right.ones()) | (left.ones() & right.zeros()));
            case SHL, SHR, USHR -> shift(op, left, right);
            default -> KnownBits.none(width);
        };
    }

    private static KnownBits shift(BinOp op, KnownBits value, KnownBits count) {
        int width = value.width();
        int distanceMask = width - 1;
        if ((~(count.zeros() | count.ones()) & distanceMask) != 0) return KnownBits.none(width);
        int distance = (int) count.ones() & distanceMask;
        if (distance == 0) return value;
        if (op == BinOp.SHL) {
            long low = (1L << distance) - 1;
            return new KnownBits(width, (value.zeros() << distance) | low, value.ones() << distance);
        }
        long high = -1L << (width - distance);
        long zeros = value.zeros() >>> distance;
        long ones = value.ones() >>> distance;
        if (op == BinOp.USHR || value.isNonNegative()) zeros |= high;
        else if ((value.ones() & value.sign()) != 0) ones |= high;
        return new KnownBits(width, zeros, ones);
    }

    private static KnownBits join(KnownBits a, KnownBits b) {
        return new KnownBits(a.width(), a.zeros() & b.zeros(), a.ones() & b.ones());
    }
}
