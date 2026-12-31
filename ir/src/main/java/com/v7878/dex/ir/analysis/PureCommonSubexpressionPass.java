package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.enums.Cnv;

import java.util.HashMap;
import java.util.Map;

/**
 * Reuses dominating pure numeric expressions. Operand order matters except
 * for commutative integer operations. Instructions carrying survival
 * requirements remain in the graph.
 */
public final class PureCommonSubexpressionPass implements IRPass {
    public static final PureCommonSubexpressionPass INSTANCE = new PureCommonSubexpressionPass();

    private PureCommonSubexpressionPass() {
    }

    @Override
    public void pass(IRMethod method) {
        RedundantChecks.eliminate(method, new Numbering()::key);
    }

    private record Key(Enum<?> op, TypeKind kind, int left, int right) {
    }

    // Direct operands precede their users in the reachable snapshot. Phis are
    // opaque leaves, so even a loop needs no recursive expression comparison.
    private static final class Numbering {
        private final Map<IRValue, Integer> values = new HashMap<>();
        private final Map<Key, Integer> expressions = new HashMap<>();

        private int number(IRValue value) {
            return values.computeIfAbsent(value, ignored -> values.size());
        }

        Key key(IRInstruction node) {
            if (!Purity.isPure(node)) return null;
            var key = switch (node) {
                case BinaryOperator bin -> binary(bin);
                case UnaryOperator un -> new Key(un.op(), un.kind(), number(un.operand1()), -1);
                case Convert op when op.op() != Cnv.OBJECT_TO_BOOLEAN ->
                        new Key(op.op(), op.kind(), number(op.operand1()), -1);
                case Cmp cmp when cmp.op() != CmpOp.REF_NE ->
                        new Key(cmp.op(), cmp.kind(), number(cmp.left()), number(cmp.right()));
                default -> null;
            };
            // Equivalent expressions can have the same number in sibling
            // branches. Only the dominator walk authorizes a substitution.
            if (key != null)
                values.put(node, expressions.computeIfAbsent(key, ignored -> values.size()));
            return key;
        }

        private Key binary(BinaryOperator bin) {
            int left = number(bin.left());
            int right = number(bin.right());
            boolean commutative = switch (bin.op()) {
                case ADD, MUL, AND, OR, XOR -> bin.kind() == TypeKind.I || bin.kind() == TypeKind.J;
                default -> false;
            };
            return commutative && left > right
                    ? new Key(bin.op(), bin.kind(), right, left)
                    : new Key(bin.op(), bin.kind(), left, right);
        }
    }
}
