package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FloatConstant;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.enums.Cnv;

import java.math.BigInteger;
import java.util.Objects;

/**
 * Folds a {@link Convert} over a constant into the exact constant result.
 * <p>
 * All conversions fold: the widenings, the truncating and saturating casts
 * from float and double (a NaN becomes zero), the narrow int conversions
 * (sign-extending byte and short, zero-extending unsigned byte and char, and
 * the zero-or-one boolean), the unsigned reinterpretations and
 * {@code OBJECT_TO_BOOLEAN} (null becomes zero, a non-null reference constant
 * becomes one). The unsigned long conversions round correctly through the
 * unsigned magnitude of the long, and a floating NaN result folds to the
 * canonical NaN constant.
 * <p>
 * Substitutes the result in operands, phi inputs and survival requirements.
 * The instruction stays in the graph until {@link DeadCodeEliminationPass}
 * can remove it.
 */
public final class ConvertConstantFoldPass implements IRPass {
    public static final ConvertConstantFoldPass INSTANCE =
            new ConvertConstantFoldPass();

    private ConvertConstantFoldPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        FoldSupport.fold(method, ConstantEvaluator::evaluate);
    }

    static IRValue fold(Cnv conversion, IRValue operand) {
        return switch (conversion) {
            case INT_TO_LONG -> foldInt(operand,
                    LongConstant::of);
            case INT_TO_FLOAT -> foldInt(operand,
                    value -> FloatConstant.of((float) value));
            case INT_TO_DOUBLE -> foldInt(operand,
                    DoubleConstant::of);
            case LONG_TO_INT -> foldLong(operand,
                    value -> IntConstant.of((int) value));
            case LONG_TO_FLOAT -> foldLong(operand,
                    value -> FloatConstant.of((float) value));
            case LONG_TO_DOUBLE -> foldLong(operand,
                    value -> DoubleConstant.of((double) value));
            case FLOAT_TO_INT -> foldFloat(operand,
                    value -> IntConstant.of((int) value));
            case FLOAT_TO_LONG -> foldFloat(operand,
                    value -> LongConstant.of((long) value));
            case FLOAT_TO_DOUBLE -> foldFloat(operand,
                    ConvertConstantFoldPass::toDouble);
            case DOUBLE_TO_INT -> foldDouble(operand,
                    value -> IntConstant.of((int) value));
            case DOUBLE_TO_LONG -> foldDouble(operand,
                    value -> LongConstant.of((long) value));
            case DOUBLE_TO_FLOAT -> foldDouble(operand,
                    ConvertConstantFoldPass::toFloat);
            case INT_TO_BYTE -> foldInt(operand,
                    value -> IntConstant.of((byte) value));
            case INT_TO_UBYTE -> foldInt(operand,
                    value -> IntConstant.of(value & 0xFF));
            case INT_TO_CHAR -> foldInt(operand,
                    value -> IntConstant.of(value & 0xFFFF));
            case INT_TO_SHORT -> foldInt(operand,
                    value -> IntConstant.of((short) value));
            case INT_TO_BOOLEAN -> foldInt(operand,
                    value -> IntConstant.of(value != 0 ? 1 : 0));
            case UINT_TO_LONG -> foldInt(operand,
                    value -> LongConstant.of(Integer.toUnsignedLong(value)));
            case UINT_TO_FLOAT -> foldInt(operand, value ->
                    FloatConstant.of((float) Integer.toUnsignedLong(value)));
            case UINT_TO_DOUBLE -> foldInt(operand, value ->
                    DoubleConstant.of((double) Integer.toUnsignedLong(value)));
            case ULONG_TO_FLOAT -> foldLong(operand, value ->
                    FloatConstant.of(unsignedLong(value).floatValue()));
            case ULONG_TO_DOUBLE -> foldLong(operand, value ->
                    DoubleConstant.of(unsignedLong(value).doubleValue()));
            case OBJECT_TO_BOOLEAN -> objectToBoolean(operand);
        };
    }

    private interface IntFolder {
        IRValue apply(int value);
    }

    private interface LongFolder {
        IRValue apply(long value);
    }

    private interface FloatFolder {
        IRValue apply(float value);
    }

    private interface DoubleFolder {
        IRValue apply(double value);
    }

    private static IRValue foldInt(IRValue operand, IntFolder folder) {
        return operand instanceof IntConstant value
                ? folder.apply(value.value()) : null;
    }

    private static IRValue foldLong(IRValue operand, LongFolder folder) {
        return operand instanceof LongConstant value
                ? folder.apply(value.value()) : null;
    }

    private static IRValue foldFloat(IRValue operand, FloatFolder folder) {
        return operand instanceof FloatConstant value
                ? folder.apply(value.value()) : null;
    }

    private static IRValue foldDouble(IRValue operand, DoubleFolder folder) {
        return operand instanceof DoubleConstant value
                ? folder.apply(value.value()) : null;
    }

    private static IRValue objectToBoolean(IRValue operand) {
        if (operand instanceof NullConstant) {
            return IntConstant.ZERO;
        }
        if (operand instanceof Constant) {
            return IntConstant.of(1);
        }
        return null;
    }

    private static DoubleConstant toDouble(float value) {
        double result = value;
        return DoubleConstant.of(Double.isNaN(result) ? Double.NaN : result);
    }

    private static FloatConstant toFloat(double value) {
        float result = (float) value;
        return FloatConstant.of(Float.isNaN(result) ? Float.NaN : result);
    }

    private static BigInteger unsignedLong(long value) {
        var magnitude = BigInteger.valueOf(value);
        if (magnitude.signum() < 0) {
            magnitude = magnitude.add(BigInteger.ONE.shiftLeft(64));
        }
        return magnitude;
    }
}
