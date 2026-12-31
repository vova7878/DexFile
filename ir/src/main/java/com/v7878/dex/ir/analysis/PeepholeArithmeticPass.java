package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.enums.BinOp;

import java.util.Objects;

/**
 * Simplifies integral arithmetic and bitwise identities to fixed points.
 * <p>
 * Only {@code I} and {@code J} kinds are simplified; float and double
 * operations are excluded because NaN payloads, signed zero and rounding make
 * the analogous identities unsound (for example {@code NaN - NaN} is NaN, not
 * zero, and {@code -0.0 + 0} is {@code +0.0}). The integral identities are:
 * {@code x + 0}, {@code 0 + x}, {@code x - 0} and {@code x * 1}, {@code 1 * x}
 * become {@code x}; {@code x * 0} and {@code 0 * x} become zero; {@code x & -1}
 * and {@code -1 & x} become {@code x}; {@code x & 0} and {@code 0 & x} become
 * zero; {@code x | 0}, {@code 0 | x}, {@code x ^ 0} and {@code 0 ^ x} become
 * {@code x}; {@code x | -1} and {@code -1 | x} become {@code -1}; {@code x - x}
 * and {@code x ^ x} become zero; {@code x / 1}, {@code x} unsigned-divided by
 * one and {@code x} shifted by a zero distance become {@code x};
 * {@code x % 1}, {@code x % -1} and {@code x} unsigned-remainder by one become
 * zero.
 * <p>
 * The same-value identities {@code x - x} and {@code x ^ x} require the
 * operands to be the same value: the same object identity, or two constants
 * that are structurally equal ({@code equals}) because equal constants denote
 * the same value. Non-constant operands compare by reference identity only.
 * <p>
 * A shift direction ({@code SHL}, {@code SHR}, {@code USHR}) masks its constant
 * distance the way dex and Java do: the low five bits for an {@code I}
 * operation and the low six bits for a {@code J} operation. A constant distance
 * whose masked value differs from its raw value is rewritten in place to the
 * masked constant ({@code << 33} becomes {@code << 1}, {@code << 64} becomes
 * {@code << 0}); a masked distance of zero then makes the shift an identity.
 * The distance of a {@code J} shift is an {@code I} constant, as the model
 * requires.
 * <p>
 * Substitutes the result in operands, phi inputs and survival requirements.
 * The instruction stays in the graph until {@link DeadCodeEliminationPass}
 * can remove it.
 * Division and remainder by the constant one (and signed remainder by minus
 * one) cannot throw and are classified as pure once their result is unused, so
 * the dead-code pass removes them as well. Unary operations have no integer
 * identity over an arbitrary operand. The pass is a singleton, deterministic
 * and idempotent.
 */
public final class PeepholeArithmeticPass implements IRPass {
    public static final PeepholeArithmeticPass INSTANCE =
            new PeepholeArithmeticPass();

    private PeepholeArithmeticPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        FoldSupport.fold(method, PeepholeArithmeticPass::simplify);
    }

    private static IRValue simplify(IRInstruction instruction) {
        if (!(instruction instanceof BinaryOperator binop)) {
            return null;
        }
        var op = binop.op();
        var left = binop.left();
        var right = binop.right();
        if (op == null || left == null || right == null) {
            return null;
        }
        if ((op == BinOp.SHL || op == BinOp.SHR || op == BinOp.USHR)
                && right instanceof IntConstant count) {
            int masked = count.value() & (binop.kind() == TypeKind.I ? 31 : 63);
            if (masked != count.value()) binop.setRight(IntConstant.of(masked));
            return masked == 0 ? left : null;
        }
        var simple = switch (binop.kind()) {
            case I -> simplifyIntegral(op, TypeKind.I, left, right);
            case J -> simplifyIntegral(op, TypeKind.J, left, right);
            default -> null;
        };
        if (simple != null) return simple;
        return simplifyNested(binop);
    }

    private static IRValue simplifyIntegral(BinOp op, TypeKind kind,
                                            IRValue left, IRValue right) {
        return switch (op) {
            case ADD -> isConstant(kind, right, 0) ? left
                    : isConstant(kind, left, 0) ? right : null;
            case SUB -> isConstant(kind, right, 0) ? left
                    : sameValue(left, right) ? zero(kind) : null;
            case MUL -> isConstant(kind, right, 1) ? left
                    : isConstant(kind, left, 1) ? right
                    : isConstant(kind, right, 0) || isConstant(kind, left, 0)
                    ? zero(kind) : null;
            case AND -> isConstant(kind, right, -1) ? left
                    : isConstant(kind, left, -1) ? right
                    : isConstant(kind, right, 0) || isConstant(kind, left, 0)
                    ? zero(kind) : null;
            case OR -> isConstant(kind, right, 0) ? left
                    : isConstant(kind, left, 0) ? right
                    : isConstant(kind, right, -1) || isConstant(kind, left, -1)
                    ? ones(kind) : null;
            case XOR -> isConstant(kind, right, 0) ? left
                    : isConstant(kind, left, 0) ? right
                    : sameValue(left, right) ? zero(kind) : null;
            case SHL, SHR, USHR -> null;
            case DIV, UDIV -> isConstant(kind, right, 1) ? left : null;
            case REM -> isConstant(kind, right, 1)
                    || isConstant(kind, right, -1) ? zero(kind) : null;
            case UREM -> isConstant(kind, right, 1) ? zero(kind) : null;
        };
    }

    private static IRValue simplifyNested(BinaryOperator outer) {
        if (!(outer.left() instanceof BinaryOperator inner) || inner.kind() != outer.kind())
            return null;
        if (outer.op() == BinOp.SUB && inner.op() == BinOp.SUB
                && inner.right() == outer.right()) {
            return inner.left();
        }
        if (outer.op() == BinOp.AND && inner.op() == BinOp.AND
                && outer.right() instanceof IntConstant mask
                && inner.right() instanceof IntConstant previous
                && (previous.value() & mask.value()) == previous.value()) {
            outer.setRight(previous);
            return null;
        }
        if (outer.op() == BinOp.AND && inner.op() == BinOp.AND
                && outer.right() instanceof LongConstant mask
                && inner.right() instanceof LongConstant previous
                && (previous.value() & mask.value()) == previous.value()) {
            outer.setRight(previous);
            return null;
        }
        return null;
    }

    private static boolean isConstant(TypeKind kind, IRValue value,
                                      long expected) {
        return switch (kind) {
            case I -> value instanceof IntConstant constant
                    && constant.value() == (int) expected;
            case J -> value instanceof LongConstant constant
                    && constant.value() == expected;
            default -> false;
        };
    }

    private static boolean sameValue(IRValue left, IRValue right) {
        return left == right || (left instanceof Constant
                && right instanceof Constant && left.equals(right));
    }

    private static IRValue zero(TypeKind kind) {
        return kind == TypeKind.I ? IntConstant.ZERO : LongConstant.ZERO;
    }

    private static IRValue ones(TypeKind kind) {
        return kind == TypeKind.I ? IntConstant.of(-1)
                : LongConstant.of(-1L);
    }
}
