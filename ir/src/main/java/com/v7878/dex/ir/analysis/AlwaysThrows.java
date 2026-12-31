package com.v7878.dex.ir.analysis;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayGet;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.FillArrayData;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceGet;
import com.v7878.dex.ir.code.InstancePut;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.InvokePolymorphic;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.Monitor;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.Parameter;
import com.v7878.dex.ir.code.Throw;
import com.v7878.dex.ir.code.enums.InvokeKind;

import java.util.Objects;

/**
 * Classifies an instruction as always throwing: the instruction cannot complete
 * normally and always raises an exception.
 * <p>
 * The classification is conservative and stateless. An instruction always
 * throws when it is one of the following:
 * <ul>
 *     <li>an integral division or remainder ({@code DIV}, {@code REM},
 *     {@code UDIV}, {@code UREM}) whose divisor is a constant zero of the
 *     operation's kind, raising {@code java.lang.ArithmeticException};</li>
 *     <li>a null-sensitive operation whose receiver, array, object or monitor
 *     operand is a {@link NullConstant}: {@link ArrayLength}, {@link ArrayGet},
 *     {@link ArrayPut}, {@link FillArrayData}, {@link InstanceGet},
 *     {@link InstancePut}, {@link Monitor}, a non-static {@link Invoke} with a
 *     null receiver, and an {@link InvokePolymorphic} with a null receiver,
 *     raising {@code java.lang.NullPointerException}; a static invoke is never
 *     classified by its receiver;</li>
 *     <li>a {@link NewArray} with a negative constant size, raising
 *     {@code java.lang.NegativeArraySizeException};</li>
 *     <li>a {@link Throw}, which always propagates: its thrown type is
 *     {@code java.lang.NullPointerException} when its operand is a
 *     {@link NullConstant}, the operand's static upper bound when the operand
 *     is a parameter with a declared reference type or the result of a
 *     {@link CheckCast} to a reference type, and unknown otherwise.</li>
 * </ul>
 * <p>
 * A {@link CheckCast} is never classified as always throwing. Determining whether
 * its operand can satisfy the cast may require class hierarchy information.
 * <p>
 * The classification is deterministic for every instruction shape and does not
 * modify the graph.
 */
public final class AlwaysThrows {
    private static final TypeId ARITHMETIC_EXCEPTION =
            TypeId.of("Ljava/lang/ArithmeticException;");
    private static final TypeId NULL_POINTER_EXCEPTION =
            TypeId.of("Ljava/lang/NullPointerException;");
    private static final TypeId NEGATIVE_ARRAY_SIZE_EXCEPTION =
            TypeId.of("Ljava/lang/NegativeArraySizeException;");
    private static final Result NORMAL = new Result(false, null);

    private AlwaysThrows() {
    }

    /**
     * The classification of one instruction: whether it always throws and the
     * statically known type of the thrown exception.
     *
     * @param alwaysThrows whether the instruction cannot complete normally
     * @param thrownType   the statically known thrown exception type, or
     *                     {@code null} when the instruction does not always
     *                     throw or the thrown type is unknown
     */
    public record Result(boolean alwaysThrows, TypeId thrownType) {
    }

    /**
     * Classifies the instruction.
     *
     * @throws NullPointerException the instruction is {@code null}
     */
    public static Result analyze(IRInstruction instruction) {
        Objects.requireNonNull(instruction);
        return switch (instruction) {
            case BinaryOperator binop -> analyzeBinary(binop);
            case ArrayLength length -> nullOperand(length.array())
                    ? npe() : NORMAL;
            case ArrayGet get -> nullOperand(get.array()) ? npe() : NORMAL;
            case ArrayPut put -> nullOperand(put.array()) ? npe() : NORMAL;
            case FillArrayData fill -> nullOperand(fill.array())
                    ? npe() : NORMAL;
            case InstanceGet get -> nullOperand(get.object()) ? npe() : NORMAL;
            case InstancePut put -> nullOperand(put.object()) ? npe() : NORMAL;
            case Monitor monitor -> nullOperand(monitor.object())
                    ? npe() : NORMAL;
            case Invoke invoke -> invokeAlwaysThrows(invoke) ? npe() : NORMAL;
            case InvokePolymorphic invoke -> nullOperand(invoke.receiver())
                    ? npe() : NORMAL;
            case NewArray array -> {
                if (array.size() instanceof IntConstant size
                        && size.value() < 0) {
                    yield new Result(true, NEGATIVE_ARRAY_SIZE_EXCEPTION);
                }
                yield NORMAL;
            }
            case Throw thr -> analyzeThrow(thr);
            default -> NORMAL;
        };
    }

    /**
     * Returns whether the instruction always throws.
     *
     * @throws NullPointerException the instruction is {@code null}
     */
    public static boolean isAlwaysThrowing(IRInstruction instruction) {
        return analyze(instruction).alwaysThrows();
    }

    private static Result analyzeBinary(BinaryOperator binop) {
        if (!binop.canThrow()) {
            return NORMAL;
        }
        boolean zero = switch (binop.kind()) {
            case I -> binop.right() instanceof IntConstant divisor
                    && divisor.value() == 0;
            case J -> binop.right() instanceof LongConstant divisor
                    && divisor.value() == 0;
            default -> false;
        };
        return zero ? new Result(true, ARITHMETIC_EXCEPTION) : NORMAL;
    }

    private static boolean invokeAlwaysThrows(Invoke invoke) {
        var kind = invoke.invokeKind();
        return kind != null && kind != InvokeKind.STATIC
                && nullOperand(invoke.receiver());
    }

    private static boolean nullOperand(IRValue value) {
        return value instanceof NullConstant;
    }

    private static Result npe() {
        return new Result(true, NULL_POINTER_EXCEPTION);
    }

    private static Result analyzeThrow(Throw thr) {
        var exception = thr.exception();
        if (exception instanceof NullConstant) {
            return npe();
        }
        return new Result(true, staticReferenceType(thr.owner(), exception));
    }

    private static TypeId staticReferenceType(IRMethod method,
                                              IRValue value) {
        if (value instanceof Parameter parameter) {
            return declaredParameterType(method, parameter);
        }
        if (value instanceof CheckCast cast) {
            return cast.targetType();
        }
        return null;
    }

    private static TypeId declaredParameterType(IRMethod method,
                                                Parameter parameter) {
        var index = parameter.index();
        var parameters = method.parameters();
        if (index < 0 || index >= parameters.size()
                || parameters.get(index) != parameter
                || parameter.kind() != TypeKind.L) {
            return null;
        }
        var declared = method.callProto().getParameterTypes().get(index);
        return declared.isReference() ? declared : null;
    }
}
