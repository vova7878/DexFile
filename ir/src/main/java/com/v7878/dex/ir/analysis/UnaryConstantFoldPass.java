package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.UnaryOperator;

import com.v7878.dex.ir.code.enums.UnOp;

import java.util.Objects;

/**
 * Folds a {@link UnaryOperator} over a constant into the exact constant
 * result: negation for the int, long, float and double kinds and bitwise
 * complement for the integral kinds; a floating NaN result folds to the
 * canonical NaN constant.
 * <p>
 * Substitutes the result in operands, phi inputs and survival requirements.
 * The instruction stays in the graph until {@link DeadCodeEliminationPass}
 * can remove it.
 */
public final class UnaryConstantFoldPass implements IRPass {
    public static final UnaryConstantFoldPass INSTANCE =
            new UnaryConstantFoldPass();

    private UnaryConstantFoldPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        FoldSupport.fold(method, ConstantEvaluator::evaluate);
    }

    static IRValue fold(UnOp op, TypeKind kind, IRValue operand) {
        return switch (op) {
            case NEG -> negate(kind, operand);
            case NOT -> invert(kind, operand);
        };
    }

    private static IRValue negate(TypeKind type, IRValue operand) {
        return switch (type) {
            case I -> operand instanceof IntConstant value
                    ? IntConstant.of(-value.value()) : null;
            case J -> operand instanceof LongConstant value
                    ? LongConstant.of(-value.value()) : null;
            case F -> operand instanceof FloatConstant value
                    ? floatConstant(-value.value()) : null;
            case D -> operand instanceof DoubleConstant value
                    ? doubleConstant(-value.value()) : null;
            default -> null;
        };
    }

    private static IRValue invert(TypeKind type, IRValue operand) {
        return switch (type) {
            case I -> operand instanceof IntConstant value
                    ? IntConstant.of(~value.value()) : null;
            case J -> operand instanceof LongConstant value
                    ? LongConstant.of(~value.value()) : null;
            default -> null;
        };
    }

    private static FloatConstant floatConstant(float value) {
        return FloatConstant.of(Float.isNaN(value) ? Float.NaN : value);
    }

    private static DoubleConstant doubleConstant(double value) {
        return DoubleConstant.of(Double.isNaN(value) ? Double.NaN : value);
    }
}
