package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.UnaryOperator;

import java.util.function.Function;

/**
 * Exact, side-effect-free constant computation shared by folding and SCCP.
 */
final class ConstantEvaluator {
    private ConstantEvaluator() {
    }

    /**
     * Returns a normal constant result, or null when unknown or throwing.
     */
    static IRValue evaluate(IRInstruction instruction,
                            Function<IRValue, IRValue> resolve) {
        if (!supported(instruction)) return null;
        var result = switch (instruction) {
            case BinaryOperator op -> BinaryConstantFoldPass.fold(op.op(), op.kind(),
                    resolve.apply(op.left()), resolve.apply(op.right()));
            case UnaryOperator op -> UnaryConstantFoldPass.fold(op.op(), op.kind(),
                    resolve.apply(op.operand1()));
            case Convert op -> ConvertConstantFoldPass.fold(op.op(), resolve.apply(op.operand1()));
            case Cmp op -> {
                var value = CmpConstantFoldPass.compare(op.op(), resolve.apply(op.left()),
                        resolve.apply(op.right()));
                yield value == null ? null : IntConstant.of(value);
            }
            default -> null;
        };
        return result instanceof Constant ? result : null;
    }

    static IRValue evaluate(IRInstruction instruction) {
        return evaluate(instruction, Function.identity());
    }

    static boolean supported(IRInstruction instruction) {
        return instruction instanceof BinaryOperator || instruction instanceof UnaryOperator
                || instruction instanceof Convert || instruction instanceof Cmp;
    }
}
