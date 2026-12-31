package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.enums.Cnv;

import java.util.LinkedHashMap;
import java.util.Objects;

/**
 * Removes narrowing conversions whose complete proven input range fits the result.
 */
public final class RangeSimplifyPass implements IRPass {
    public static final RangeSimplifyPass INSTANCE = new RangeSimplifyPass();

    private RangeSimplifyPass() {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var ranges = ValueRangeAnalysis.analyze(method);
        var replacements = new LinkedHashMap<IRValue, IRValue>();
        for (var node : IRRewriter.reachable(method)) {
            if (!(node instanceof Convert convert) || convert.op() == null || convert.operand1() == null)
                continue;
            if (convert.operand1().kind() != convert.op().sourceKind()) continue;
            if (convert.operand1().kind() != TypeKind.I && convert.operand1().kind() != TypeKind.J)
                continue;
            var range = ranges.get(convert.operand1());
            if (identity(convert.op(), range)) replacements.put(convert, convert.operand1());
        }
        if (!replacements.isEmpty()) IRRewriter.substitute(method, replacements);
    }

    private static boolean identity(Cnv conversion, ValueRangeAnalysis.Range range) {
        return switch (conversion) {
            case INT_TO_BYTE -> range.min() >= Byte.MIN_VALUE && range.max() <= Byte.MAX_VALUE;
            case INT_TO_UBYTE -> range.min() >= 0 && range.max() <= 255;
            case INT_TO_CHAR -> range.min() >= 0 && range.max() <= Character.MAX_VALUE;
            case INT_TO_SHORT -> range.min() >= Short.MIN_VALUE && range.max() <= Short.MAX_VALUE;
            case LONG_TO_INT -> false;
            case INT_TO_BOOLEAN ->
                    range.min() == 0 && range.max() == 0 || range.min() == 1 && range.max() == 1;
            default -> false;
        };
    }
}
