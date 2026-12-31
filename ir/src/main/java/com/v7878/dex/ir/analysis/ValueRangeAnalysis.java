package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.enums.BinOp;

import java.util.Map;
import java.util.Objects;

/**
 * Snapshot of conservative inclusive signed ranges with explicit overflow widening. The referenced
 * graph objects remain mutable; discard this analysis after operand, requirement, phi or
 * control-flow edits.
 */
public final class ValueRangeAnalysis {
    public record Range(long min, long max) {
        public Range {
            if (min > max) throw new IllegalArgumentException("Empty range");
        }

        public boolean contains(long value) {
            return min <= value && value <= max;
        }

        public boolean isNonNegative() {
            return min >= 0;
        }
    }

    private final Map<IRValue, Range> values;

    private ValueRangeAnalysis(Map<IRValue, Range> values) {
        this.values = values;
    }

    /**
     * Returns the signed range of an {@code I} or {@code J} value. Values without computed facts,
     * including foreign or unused values, have the full signed range of their kind. Other kinds are
     * rejected.
     */
    public Range get(IRValue value) {
        Objects.requireNonNull(value);
        return values.getOrDefault(value, full(value.kind()));
    }

    /**
     * Takes a snapshot of the reachable integral definitions and their inputs.
     */
    public static ValueRangeAnalysis analyze(IRMethod method) {
        Objects.requireNonNull(method);
        return new ValueRangeAnalysis(IntegralFacts.compute(method, ValueRangeAnalysis::full,
                ValueRangeAnalysis::join, ValueRangeAnalysis::evaluate));
    }

    private static Range base(IRValue value) {
        return switch (value) {
            case IntConstant c -> new Range(c.value(), c.value());
            case LongConstant c -> new Range(c.value(), c.value());
            default -> full(value.kind());
        };
    }

    private static Range evaluate(IRValue value, Map<IRValue, Range> facts) {
        return switch (value) {
            case Convert convert -> convert(convert, facts.get(convert.operand1()));
            case BinaryOperator bin -> binary(bin, facts.get(bin.left()), facts.get(bin.right()));
            default -> base(value);
        };
    }

    private static Range convert(Convert op, Range input) {
        return switch (op.op()) {
            case INT_TO_LONG -> input;
            case UINT_TO_LONG -> input.isNonNegative() ? input : new Range(0, 0xffff_ffffL);
            case LONG_TO_INT -> narrow(input, Integer.MIN_VALUE, Integer.MAX_VALUE);
            case INT_TO_BYTE -> narrow(input, Byte.MIN_VALUE, Byte.MAX_VALUE);
            case INT_TO_UBYTE -> narrow(input, 0, 255);
            case INT_TO_CHAR -> narrow(input, 0, Character.MAX_VALUE);
            case INT_TO_SHORT -> narrow(input, Short.MIN_VALUE, Short.MAX_VALUE);
            case INT_TO_BOOLEAN, OBJECT_TO_BOOLEAN -> new Range(0, 1);
            default -> full(op.kind());
        };
    }

    private static Range narrow(Range input, int min, int max) {
        return input.min() >= min && input.max() <= max ? input : new Range(min, max);
    }

    private static Range binary(BinaryOperator op, Range left, Range right) {
        var full = full(op.kind());
        try {
            var result = switch (op.op()) {
                case ADD -> new Range(Math.addExact(left.min(), right.min()),
                        Math.addExact(left.max(), right.max()));
                case SUB -> new Range(Math.subtractExact(left.min(), right.max()),
                        Math.subtractExact(left.max(), right.min()));
                case MUL -> multiply(left, right);
                case AND -> and(left, right, full);
                case OR -> or(left, right, full);
                case SHR, USHR -> shift(left, right, full, op.op() == BinOp.USHR, op.kind());
                default -> full;
            };
            return result.min() < full.min() || result.max() > full.max() ? full : result;
        } catch (ArithmeticException overflow) {
            return full;
        }
    }

    private static Range multiply(Range a, Range b) {
        long x = Math.multiplyExact(a.min(), b.min());
        long y = Math.multiplyExact(a.min(), b.max());
        long z = Math.multiplyExact(a.max(), b.min());
        long w = Math.multiplyExact(a.max(), b.max());
        return new Range(Math.min(Math.min(x, y), Math.min(z, w)),
                Math.max(Math.max(x, y), Math.max(z, w)));
    }

    private static Range and(Range a, Range b, Range full) {
        if (a.isNonNegative() && b.isNonNegative()) return new Range(0, Math.min(a.max(), b.max()));
        if (a.isNonNegative()) return new Range(0, a.max());
        if (b.isNonNegative()) return new Range(0, b.max());
        return full;
    }

    private static Range or(Range a, Range b, Range full) {
        if (!a.isNonNegative() || !b.isNonNegative()) return full;
        // Smaller operands can set any bit below the highest possible one.
        long highest = Long.highestOneBit(a.max() | b.max());
        return new Range(0, highest == 0 ? 0 : highest | (highest - 1));
    }

    private static Range shift(Range value, Range count, Range full, boolean unsigned, TypeKind kind) {
        if (count.min() != count.max()) return full;
        int distance = (int) count.min() & (IntegralFacts.width(kind) - 1);
        if (distance == 0) return value;
        if (unsigned && !value.isNonNegative()) return full;
        return new Range(value.min() >> distance, value.max() >> distance);
    }

    private static Range join(Range a, Range b) {
        return new Range(Math.min(a.min(), b.min()), Math.max(a.max(), b.max()));
    }

    private static Range full(TypeKind kind) {
        return switch (kind) {
            case I -> new Range(Integer.MIN_VALUE, Integer.MAX_VALUE);
            case J -> new Range(Long.MIN_VALUE, Long.MAX_VALUE);
            default -> throw new IllegalArgumentException("Integral value expected");
        };
    }

}
