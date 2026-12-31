package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.UseIndex;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.enums.BinOp;

import java.util.Objects;

/**
 * Canonicalizes constant-step induction multiplications into equivalent DEX shifts.
 */
public final class InductionVariableSimplifyPass implements IRPass {
    public static final InductionVariableSimplifyPass INSTANCE = new InductionVariableSimplifyPass();

    private InductionVariableSimplifyPass() {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var loops = LoopInfo.compute(method);
        var inductions = InductionVariableAnalysis.analyze(method, loops);
        for (var induction : inductions.values()) {
            for (var use : UseIndex.compute(method).usesOf(induction.phi())) {
                if (!(use instanceof UseIndex.Operand operand)
                        || !(operand.user() instanceof BinaryOperator bin)
                        || bin.op() != BinOp.MUL || bin.kind() != TypeKind.I && bin.kind() != TypeKind.J)
                    continue;
                var other = bin.left() == induction.phi() ? bin.right() : bin.left();
                Integer shift = shift(bin.kind(), other);
                if (shift == null) continue;
                bin.setOp(BinOp.SHL);
                bin.setLeft(induction.phi());
                bin.setRight(IntConstant.of(shift));
            }
        }
    }

    private static Integer shift(TypeKind kind, IRValue value) {
        long factor;
        if (value instanceof IntConstant constant && kind == TypeKind.I) factor = constant.value();
        else if (value instanceof LongConstant constant && kind == TypeKind.J)
            factor = constant.value();
        else return null;
        if (factor <= 0 || (factor & (factor - 1)) != 0) return null;
        return Long.numberOfTrailingZeros(factor);
    }
}
