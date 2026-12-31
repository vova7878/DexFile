package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.UnOp;

import java.util.Objects;

/**
 * Classifies instructions by purity: a pure instruction has no observable
 * effect and cannot throw, so it can be dropped when its produced value is
 * unused.
 * <p>
 * Pure are a completely built {@link BinaryOperator} that cannot throw, a
 * {@link UnaryOperator}, a {@link Convert} and a {@link Cmp}. An integral
 * division or remainder ({@code DIV}, {@code REM}, {@code UDIV},
 * {@code UREM}) cannot throw when its divisor is a non-zero constant of the
 * operation's kind, so such an instruction is pure; a zero constant divisor
 * or a non-constant divisor may throw and is impure. Everything else
 * is impure: control flow, branches, switches, returns, the method exit,
 * throws, memory reads and writes, monitors, allocations, invokes, checks and
 * conversions that may throw, and {@code InstanceOf}, which the model marks as
 * throwing. Structural instructions such as {@code Nop}, phi collectors and
 * catch handler entries are not pure-removable. Constants, parameters and phi
 * nodes are values, not instructions, and are never classified by this
 * predicate.
 * <p>
 * The classification is deterministic and stateless.
 */
public final class Purity {

    private Purity() {
    }

    /**
     * Returns whether the instruction is pure: it has no observable effect and
     * cannot throw, so dropping it is safe when its produced value is unused.
     * Integral division and remainder count as non-throwing when the divisor is
     * a non-zero constant of the operation's kind.
     */
    public static boolean isPure(IRInstruction instruction) {
        Objects.requireNonNull(instruction);
        return switch (instruction) {
            case BinaryOperator binop -> binop.op() != null
                    && binop.kind() != TypeKind.V
                    && binop.left() != null
                    && binop.right() != null
                    && hasNonThrowingDivisor(binop);
            case UnaryOperator unary -> unary.op() != null
                    && unary.kind() != TypeKind.V
                    && unary.operand1() != null
                    && (unary.op() != UnOp.NOT
                    || unary.kind() == TypeKind.I
                    || unary.kind() == TypeKind.J);
            case Convert convert -> convert.op() != null
                    && convert.operand1() != null;
            case Cmp cmp -> cmp.op() != null
                    && cmp.left() != null
                    && cmp.right() != null;
            default -> false;
        };
    }

    private static boolean hasNonThrowingDivisor(BinaryOperator binop) {
        if (!binop.canThrow()) {
            return true;
        }
        return switch (binop.kind()) {
            case I -> binop.right() instanceof IntConstant divisor
                    && divisor.value() != 0;
            case J -> binop.right() instanceof LongConstant divisor
                    && divisor.value() != 0;
            default -> false;
        };
    }
}
