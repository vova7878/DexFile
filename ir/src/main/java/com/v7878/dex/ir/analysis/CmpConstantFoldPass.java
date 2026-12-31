package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.enums.CmpOp;

import java.util.Objects;

/**
 * Folds a {@link Cmp} over two constants into the exact {@code I} result.
 * <p>
 * The signed and unsigned integral comparisons yield {@code -1}, {@code 0} or
 * {@code 1}; the floating-point comparisons yield the same values with a NaN
 * operand following the operation's policy ({@code -1} for the {@code L}
 * variants and {@code 1} for the {@code G} variants) and with positive and
 * negative zero equal; {@code REF_NE} yields {@code 1} for different reference
 * constants and {@code 0} for equal ones. Both operands must be constants of
 * the operation's kind.
 * <p>
 * Substitutes the result in operands, phi inputs and survival requirements.
 * The instruction stays in the graph until {@link DeadCodeEliminationPass}
 * can remove it.
 */
public final class CmpConstantFoldPass implements IRPass {
    public static final CmpConstantFoldPass INSTANCE = new CmpConstantFoldPass();

    private CmpConstantFoldPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        FoldSupport.fold(method, ConstantEvaluator::evaluate);
    }

    static Integer compare(CmpOp op, IRValue left, IRValue right) {
        return switch (op) {
            case ICMPS, ICMPU -> {
                if (!(left instanceof IntConstant a)
                        || !(right instanceof IntConstant b)) {
                    yield null;
                }
                yield op == CmpOp.ICMPS
                        ? Integer.compare(a.value(), b.value())
                        : Integer.compareUnsigned(a.value(), b.value());
            }
            case JCMPS, JCMPU -> {
                if (!(left instanceof LongConstant a)
                        || !(right instanceof LongConstant b)) {
                    yield null;
                }
                yield op == CmpOp.JCMPS
                        ? Integer.signum(Long.compare(a.value(), b.value()))
                        : Integer.signum(Long.compareUnsigned(a.value(), b.value()));
            }
            case FCMPL, FCMPG -> {
                if (!(left instanceof FloatConstant a)
                        || !(right instanceof FloatConstant b)) {
                    yield null;
                }
                float x = a.value();
                float y = b.value();
                if (Float.isNaN(x) || Float.isNaN(y)) {
                    yield op == CmpOp.FCMPL ? -1 : 1;
                }
                if (x < y) {
                    yield -1;
                }
                if (x > y) {
                    yield 1;
                }
                yield 0;
            }
            case DCMPL, DCMPG -> {
                if (!(left instanceof DoubleConstant a)
                        || !(right instanceof DoubleConstant b)) {
                    yield null;
                }
                double x = a.value();
                double y = b.value();
                if (Double.isNaN(x) || Double.isNaN(y)) {
                    yield op == CmpOp.DCMPL ? -1 : 1;
                }
                if (x < y) {
                    yield -1;
                }
                if (x > y) {
                    yield 1;
                }
                yield 0;
            }
            case REF_NE -> {
                if (!(left instanceof Constant)
                        || !(right instanceof Constant)) {
                    yield null;
                }
                yield left.equals(right) ? 0 : 1;
            }
        };
    }
}
