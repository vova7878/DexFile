package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.enums.BinOp;

import java.util.Objects;

/**
 * Folds a {@link BinaryOperator} whose operands are constants into the exact
 * constant result.
 * <p>
 * Every operation folds when both operands are constants, including integral
 * division and remainder. Signed and unsigned division and remainder fold with
 * exact Java and dex semantics: integral overflow wraps, so {@code INT_MIN / -1}
 * is {@code INT_MIN} and {@code INT_MIN % -1} is zero, and the unsigned
 * operations use {@code divideUnsigned} and {@code remainderUnsigned}. A zero
 * integral divisor is never folded because the operation throws. Float and
 * double operations fold with Java semantics, including NaN, infinities,
 * negative zero and rounding; a floating NaN result folds to the canonical NaN
 * constant. Integral operations wrap at thirty-two or sixty-four bits; shifts
 * mask the distance as Java and dex do, and a long shift takes its int
 * distance.
 * <p>
 * Substitutes the result in operands, phi inputs and survival requirements.
 * The instruction stays in the graph until {@link DeadCodeEliminationPass}
 * can remove it.
 */
public final class BinaryConstantFoldPass implements IRPass {
    public static final BinaryConstantFoldPass INSTANCE =
            new BinaryConstantFoldPass();

    private BinaryConstantFoldPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        FoldSupport.fold(method, ConstantEvaluator::evaluate);
    }

    static IRValue fold(BinOp op, TypeKind kind, IRValue left, IRValue right) {
        return switch (kind) {
            case I -> foldInt(op, left, right);
            case J -> foldLong(op, left, right);
            case F -> foldFloat(op, left, right);
            case D -> foldDouble(op, left, right);
            default -> null;
        };
    }

    private static IRValue foldInt(BinOp op, IRValue left, IRValue right) {
        if (!(left instanceof IntConstant a) || !(right instanceof IntConstant b)) {
            return null;
        }
        int x = a.value();
        int y = b.value();
        return switch (op) {
            case ADD -> IntConstant.of(x + y);
            case SUB -> IntConstant.of(x - y);
            case MUL -> IntConstant.of(x * y);
            case AND -> IntConstant.of(x & y);
            case OR -> IntConstant.of(x | y);
            case XOR -> IntConstant.of(x ^ y);
            case SHL -> IntConstant.of(x << y);
            case SHR -> IntConstant.of(x >> y);
            case USHR -> IntConstant.of(x >>> y);
            case DIV -> y == 0 ? null : IntConstant.of(x / y);
            case REM -> y == 0 ? null : IntConstant.of(x % y);
            case UDIV -> y == 0 ? null
                    : IntConstant.of(Integer.divideUnsigned(x, y));
            case UREM -> y == 0 ? null
                    : IntConstant.of(Integer.remainderUnsigned(x, y));
        };
    }

    private static IRValue foldLong(BinOp op, IRValue left, IRValue right) {
        if (!(left instanceof LongConstant a)) {
            return null;
        }
        long x = a.value();
        if (op == BinOp.SHL || op == BinOp.SHR || op == BinOp.USHR) {
            if (!(right instanceof IntConstant b)) {
                return null;
            }
            int y = b.value();
            return switch (op) {
                case SHL -> LongConstant.of(x << y);
                case SHR -> LongConstant.of(x >> y);
                case USHR -> LongConstant.of(x >>> y);
                default -> null;
            };
        }
        if (!(right instanceof LongConstant b)) {
            return null;
        }
        long y = b.value();
        return switch (op) {
            case ADD -> LongConstant.of(x + y);
            case SUB -> LongConstant.of(x - y);
            case MUL -> LongConstant.of(x * y);
            case AND -> LongConstant.of(x & y);
            case OR -> LongConstant.of(x | y);
            case XOR -> LongConstant.of(x ^ y);
            case DIV -> y == 0 ? null : LongConstant.of(x / y);
            case REM -> y == 0 ? null : LongConstant.of(x % y);
            case UDIV -> y == 0 ? null
                    : LongConstant.of(Long.divideUnsigned(x, y));
            case UREM -> y == 0 ? null
                    : LongConstant.of(Long.remainderUnsigned(x, y));
            default -> null;
        };
    }

    private static IRValue foldFloat(BinOp op, IRValue left, IRValue right) {
        if (!(left instanceof FloatConstant a)
                || !(right instanceof FloatConstant b)) {
            return null;
        }
        float x = a.value();
        float y = b.value();
        return switch (op) {
            case ADD -> canonicalFloat(x + y);
            case SUB -> canonicalFloat(x - y);
            case MUL -> canonicalFloat(x * y);
            case DIV -> canonicalFloat(x / y);
            case REM -> canonicalFloat(x % y);
            default -> null;
        };
    }

    private static IRValue foldDouble(BinOp op, IRValue left, IRValue right) {
        if (!(left instanceof DoubleConstant a)
                || !(right instanceof DoubleConstant b)) {
            return null;
        }
        double x = a.value();
        double y = b.value();
        return switch (op) {
            case ADD -> canonicalDouble(x + y);
            case SUB -> canonicalDouble(x - y);
            case MUL -> canonicalDouble(x * y);
            case DIV -> canonicalDouble(x / y);
            case REM -> canonicalDouble(x % y);
            default -> null;
        };
    }

    private static FloatConstant canonicalFloat(float value) {
        return FloatConstant.of(Float.isNaN(value) ? Float.NaN : value);
    }

    private static DoubleConstant canonicalDouble(double value) {
        return DoubleConstant.of(Double.isNaN(value) ? Double.NaN : value);
    }
}
