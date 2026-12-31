package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.enums.Cnv;

import java.util.IdentityHashMap;
import java.util.Objects;

/**
 * Collapses conversion pairs when a single conversion or the original input
 * gives the same result. Dead producers are left for {@link DeadCodeEliminationPass}.
 */
public final class RedundantConvertPass implements IRPass {
    public static final RedundantConvertPass INSTANCE = new RedundantConvertPass();

    private RedundantConvertPass() {
    }

    /**
     * Runs the pass over the method.
     */
    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var used = IRRewriter.usedValues(method);
        var replacements = new IdentityHashMap<IRValue, IRValue>();
        // In a verified graph each direct operand dominates its user, so BFS
        // visits every conversion's input before the conversion itself.
        for (var node : IRRewriter.reachable(method)) {
            if (!(node instanceof Convert outer) || !used.contains(outer) || outer.op() == null)
                continue;
            var input = replacements.getOrDefault(outer.operand1(), outer.operand1());
            while (input instanceof Convert inner && inner.op() != null && inner.operand1() != null) {
                var source = replacements.getOrDefault(inner.operand1(), inner.operand1());
                if (isIdentity(inner.op(), outer.op())) {
                    replacements.put(outer, source);
                    break;
                }
                var composed = compose(inner.op(), outer.op());
                if (composed == null) break;
                outer.setOp(composed);
                outer.setOperand1(source);
                input = source;
            }
        }
        if (!replacements.isEmpty()) IRRewriter.substitute(method, replacements);
    }

    private static boolean isIdentity(Cnv inner, Cnv outer) {
        return switch (inner) {
            case INT_TO_LONG, UINT_TO_LONG -> outer == Cnv.LONG_TO_INT;
            case INT_TO_DOUBLE -> outer == Cnv.DOUBLE_TO_INT;
            case FLOAT_TO_DOUBLE -> outer == Cnv.DOUBLE_TO_FLOAT;
            default -> false;
        };
    }

    private static Cnv compose(Cnv inner, Cnv outer) {
        return switch (inner) {
            case INT_TO_BYTE -> switch (outer) {
                case INT_TO_BYTE -> Cnv.INT_TO_BYTE;
                case INT_TO_UBYTE -> Cnv.INT_TO_UBYTE;
                case INT_TO_SHORT -> Cnv.INT_TO_BYTE;
                default -> null;
            };
            case INT_TO_UBYTE -> switch (outer) {
                case INT_TO_BYTE -> Cnv.INT_TO_BYTE;
                case INT_TO_UBYTE -> Cnv.INT_TO_UBYTE;
                case INT_TO_CHAR -> Cnv.INT_TO_UBYTE;
                case INT_TO_SHORT -> Cnv.INT_TO_UBYTE;
                default -> null;
            };
            case INT_TO_CHAR -> switch (outer) {
                case INT_TO_BYTE -> Cnv.INT_TO_BYTE;
                case INT_TO_UBYTE -> Cnv.INT_TO_UBYTE;
                case INT_TO_CHAR -> Cnv.INT_TO_CHAR;
                case INT_TO_SHORT -> Cnv.INT_TO_SHORT;
                default -> null;
            };
            case INT_TO_SHORT -> switch (outer) {
                case INT_TO_BYTE -> Cnv.INT_TO_BYTE;
                case INT_TO_UBYTE -> Cnv.INT_TO_UBYTE;
                case INT_TO_CHAR -> Cnv.INT_TO_CHAR;
                case INT_TO_SHORT -> Cnv.INT_TO_SHORT;
                default -> null;
            };
            case INT_TO_BOOLEAN -> switch (outer) {
                case INT_TO_BYTE -> Cnv.INT_TO_BOOLEAN;
                case INT_TO_UBYTE -> Cnv.INT_TO_BOOLEAN;
                case INT_TO_CHAR -> Cnv.INT_TO_BOOLEAN;
                case INT_TO_SHORT -> Cnv.INT_TO_BOOLEAN;
                case INT_TO_BOOLEAN -> Cnv.INT_TO_BOOLEAN;
                default -> null;
            };
            case OBJECT_TO_BOOLEAN -> switch (outer) {
                case INT_TO_BYTE -> Cnv.OBJECT_TO_BOOLEAN;
                case INT_TO_UBYTE -> Cnv.OBJECT_TO_BOOLEAN;
                case INT_TO_CHAR -> Cnv.OBJECT_TO_BOOLEAN;
                case INT_TO_SHORT -> Cnv.OBJECT_TO_BOOLEAN;
                case INT_TO_BOOLEAN -> Cnv.OBJECT_TO_BOOLEAN;
                default -> null;
            };
            case INT_TO_LONG -> switch (outer) {
                case LONG_TO_FLOAT -> Cnv.INT_TO_FLOAT;
                case LONG_TO_DOUBLE -> Cnv.INT_TO_DOUBLE;
                default -> null;
            };
            case UINT_TO_LONG -> switch (outer) {
                case LONG_TO_FLOAT, ULONG_TO_FLOAT -> Cnv.UINT_TO_FLOAT;
                case LONG_TO_DOUBLE, ULONG_TO_DOUBLE -> Cnv.UINT_TO_DOUBLE;
                default -> null;
            };
            case INT_TO_DOUBLE -> switch (outer) {
                case DOUBLE_TO_LONG -> Cnv.INT_TO_LONG;
                case DOUBLE_TO_FLOAT -> Cnv.INT_TO_FLOAT;
                default -> null;
            };
            case UINT_TO_DOUBLE -> switch (outer) {
                case DOUBLE_TO_LONG -> Cnv.UINT_TO_LONG;
                case DOUBLE_TO_FLOAT -> Cnv.UINT_TO_FLOAT;
                default -> null;
            };
            case FLOAT_TO_DOUBLE -> switch (outer) {
                case DOUBLE_TO_INT -> Cnv.FLOAT_TO_INT;
                case DOUBLE_TO_LONG -> Cnv.FLOAT_TO_LONG;
                default -> null;
            };
            default -> null;
        };
    }
}
