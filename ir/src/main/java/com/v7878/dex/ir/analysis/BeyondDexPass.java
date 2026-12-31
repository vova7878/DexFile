package com.v7878.dex.ir.analysis;

import com.v7878.dex.immutable.MethodId;
import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.ArrayPut;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.BranchIf;
import com.v7878.dex.ir.code.Cmp;
import com.v7878.dex.ir.code.Convert;
import com.v7878.dex.ir.code.DoubleConstant;
import com.v7878.dex.ir.code.FilledNewArray;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.IntConstant;
import com.v7878.dex.ir.code.Invoke;
import com.v7878.dex.ir.code.LongConstant;
import com.v7878.dex.ir.code.NewArray;
import com.v7878.dex.ir.code.NullConstant;
import com.v7878.dex.ir.code.PhiCollector;
import com.v7878.dex.ir.code.PhiNode;
import com.v7878.dex.ir.code.UnaryOperator;
import com.v7878.dex.ir.code.enums.BinOp;
import com.v7878.dex.ir.code.enums.CmpOp;
import com.v7878.dex.ir.code.enums.Cnv;
import com.v7878.dex.ir.code.enums.Condition;
import com.v7878.dex.ir.code.enums.InvokeKind;
import com.v7878.dex.ir.code.enums.UnOp;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.code.iface.PlainExecution;
import com.v7878.dex.util.Ids;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Rewrites every beyond-dex operation of a method into dex-expressible
 * instructions.
 * <p>
 * An unsigned division or remainder becomes an invoke of the
 * {@code java.lang} unsigned helper, inheriting the catch edges of the
 * division. Integer comparisons and numeric conversions use straight-line
 * arithmetic. Reference comparisons and reference-to-boolean conversions
 * branch to select zero or one.
 * A filled-new-array with a wide component becomes a new-array plus one
 * wide store per element.
 * <p>
 * Each rewrite wires the fresh instructions into the graph through
 * {@link IRRewriter} and records a value substitution that is applied to
 * every operand, phi pair and debug value of the reachable graph once
 * all expansions are complete; the rewritten method verifies again.
 * <p>
 * The unsigned helpers of {@code java.lang.Integer} and
 * {@code java.lang.Long} exist from API 24; a caller targeting a lower
 * API must not feed unsigned divisions or remainders to this pass.
 */
public final class BeyondDexPass implements IRPass {
    public static final BeyondDexPass INSTANCE = new BeyondDexPass();

    private BeyondDexPass() {
    }

    @Override
    public void pass(IRMethod method) {
        new Expansion(method).run();
    }

    private static final class Expansion {
        private final IRMethod method;
        private final Map<IRValue, IRValue> substitution = new IdentityHashMap<>();

        Expansion(IRMethod method) {
            this.method = method;
        }

        void run() {
            // Expansions contain only dex operations.
            for (var instruction : IRRewriter.reachable(method)) {
                switch (instruction) {
                    case BinaryOperator binop when binop.op() == BinOp.UDIV
                            || binop.op() == BinOp.UREM -> rewriteUnsignedDivision(binop);
                    case Cmp cmp -> rewriteCompare(cmp);
                    case Convert convert -> rewriteConvert(convert);
                    case FilledNewArray fill when wideFillComponent(fill).isWidePrimitive() ->
                            rewriteWideFill(fill);
                    default -> {
                    }
                }
            }
            IRRewriter.substitute(method, substitution);
        }

        // ------------------------------------------------------------ divisions

        /**
         * An unsigned division or remainder becomes an invoke of the
         * {@code java.lang} unsigned helper; the invoke inherits the catch
         * edges.
         */
        private void rewriteUnsignedDivision(BinaryOperator binop) {
            boolean longs = binop.kind() == TypeKind.J;
            var owner = longs ? Ids.LONG_WRAPPER : Ids.INT_WRAPPER;
            var argument = longs ? TypeId.of("J") : TypeId.of("I");
            var target = MethodId.of(owner, binop.op() == BinOp.UREM
                            ? "remainderUnsigned" : "divideUnsigned",
                    ProtoId.of(argument, argument, argument));
            var invoke = Invoke.of(method, InvokeKind.STATIC,
                    target, null, binop.left(), binop.right());
            IRRewriter.replaceWith(binop, invoke);
            IRRewriter.moveCatches(binop, invoke);
            substitution.put(binop, invoke);
        }

        // ------------------------------------------------------------- compares

        private void rewriteCompare(Cmp cmp) {
            switch (cmp.op()) {
                case ICMPU, ICMPS -> rewriteIntCompare(cmp);
                case JCMPU -> rewriteUnsignedCompare(cmp, LongConstant.of(Long.MIN_VALUE));
                case REF_NE -> {
                    // the reference equality compare: equal operands produce
                    // zero, different operands one
                    var equal = BranchIf.of(method, Condition.EQ_OBJ,
                            cmp.left(), cmp.right());
                    phiDiamond(cmp, equal,
                            IntConstant.of(0), IntConstant.of(1));
                }
                default -> {
                }
            }
        }

        private void rewriteIntCompare(Cmp cmp) {
            var left = Convert.of(method, Cnv.INT_TO_LONG, cmp.left());
            var right = Convert.of(method, Cnv.INT_TO_LONG, cmp.right());
            left.setNext(right);
            Cmp result;
            if (cmp.op() == CmpOp.ICMPU) {
                var mask = LongConstant.of(0xffffffffL);
                var a = BinaryOperator.of(method, BinOp.AND, TypeKind.J, left, mask);
                var b = BinaryOperator.of(method, BinOp.AND, TypeKind.J, right, mask);
                result = Cmp.of(method, CmpOp.JCMPS, a, b);
                right.setNext(a);
                a.setNext(b);
                b.setNext(result);
            } else {
                result = Cmp.of(method, CmpOp.JCMPS, left, right);
                right.setNext(result);
            }
            IRRewriter.replaceWithChain(cmp, left, result);
            substitution.put(cmp, result);
        }

        /**
         * Biases both operands of an unsigned compare into the signed
         * domain with an exclusive or against the sign bit, rewriting the
         * compare in place.
         */
        private void rewriteUnsignedCompare(Cmp cmp, IRValue bias) {
            var biasedLeft = BinaryOperator.of(method, BinOp.XOR,
                    TypeKind.J, cmp.left(), bias);
            var biasedRight = BinaryOperator.of(method, BinOp.XOR,
                    TypeKind.J, cmp.right(), bias);
            IRRewriter.redirectEdges(cmp, biasedLeft);
            biasedLeft.setNext(biasedRight);
            biasedRight.setNext(cmp);
            cmp.setOp(CmpOp.JCMPS);
            cmp.setOperand1(biasedLeft);
            cmp.setOperand2(biasedRight);
        }

        /**
         * Builds the merge collector of a diamond: both branch paths carry
         * their values into the merge; the phi node is the diamond's result
         * value.
         */
        private void phiDiamond(IRInstruction expanded, BranchIf branch,
                                IRValue trueValue, IRValue falseValue) {
            var merge = PhiCollector.of(method);
            branch.setTrueTarget(merge);
            branch.setFalseTarget(merge);
            IRRewriter.replaceWithChain(expanded, branch, merge);
            var phi = PhiNode.of(merge);
            phi.add(branch.trueBranch(), trueValue);
            phi.add(branch.falseBranch(), falseValue);
            substitution.put(expanded, phi);
        }

        // ------------------------------------------------------------- converts

        private void rewriteConvert(Convert convert) {
            switch (convert.op()) {
                case INT_TO_UBYTE -> andInt(convert, IntConstant.of(0xFF));
                case INT_TO_BOOLEAN -> intToBoolean(convert);
                case OBJECT_TO_BOOLEAN -> phiDiamond(convert, BranchIf.of(method,
                                Condition.NE_OBJ, convert.operand1(), NullConstant.INSTANCE),
                        IntConstant.of(1), IntConstant.ZERO);
                case UINT_TO_LONG -> unsignedIntToLong(convert);
                case UINT_TO_FLOAT -> unsignedIntToFloating(convert, Cnv.LONG_TO_FLOAT);
                case UINT_TO_DOUBLE -> unsignedIntToFloating(convert, Cnv.LONG_TO_DOUBLE);
                case ULONG_TO_FLOAT -> unsignedLongToFloat(convert);
                case ULONG_TO_DOUBLE -> unsignedLongToDouble(convert);
                default -> {
                }
            }
        }

        private void andInt(Convert convert, IRValue mask) {
            var and = BinaryOperator.of(method, BinOp.AND,
                    TypeKind.I, convert.operand1(), mask);
            IRRewriter.replaceWith(convert, and);
            substitution.put(convert, and);
        }

        private void intToBoolean(Convert convert) {
            // For nonzero x, x or -x has its sign bit set, including MIN_VALUE.
            var x = convert.operand1();
            var neg = UnaryOperator.of(method, UnOp.NEG, TypeKind.I, x);
            var bits = BinaryOperator.of(method, BinOp.OR, TypeKind.I, x, neg);
            var result = BinaryOperator.of(method, BinOp.USHR, TypeKind.I, bits, IntConstant.of(31));
            neg.setNext(bits);
            bits.setNext(result);
            IRRewriter.replaceWithChain(convert, neg, result);
            substitution.put(convert, result);
        }

        /**
         * A zero-extended int widens exactly, and masking the sign
         * extension off the widened value leaves the unsigned thirty-two
         * bit pattern.
         */
        private void unsignedIntToLong(Convert convert) {
            var widen = Convert.of(method, Cnv.INT_TO_LONG, convert.operand1());
            var mask = BinaryOperator.of(method, BinOp.AND,
                    TypeKind.J, widen, LongConstant.of(0xFFFFFFFFL));
            widen.setNext(mask);
            IRRewriter.replaceWithChain(convert, widen, mask);
            substitution.put(convert, mask);
        }

        private void unsignedIntToFloating(Convert convert, Cnv finishKind) {
            var widen = Convert.of(method, Cnv.INT_TO_LONG, convert.operand1());
            var mask = BinaryOperator.of(method, BinOp.AND,
                    TypeKind.J, widen, LongConstant.of(0xFFFFFFFFL));
            var finish = Convert.of(method, finishKind, mask);
            widen.setNext(mask);
            mask.setNext(finish);
            IRRewriter.replaceWithChain(convert, widen, finish);
            substitution.put(convert, finish);
        }

        // For the upper half, preserve the discarded bit as a sticky bit
        // before rounding to float. Scaling the rounded result is exact.
        private void unsignedLongToFloat(Convert convert) {
            var value = convert.operand1();
            // Shift by zero or one. OR with bit zero is an identity for the unshifted case.
            var high = BinaryOperator.of(method, BinOp.USHR, TypeKind.J, value, IntConstant.of(63));
            var shift = Convert.of(method, Cnv.LONG_TO_INT, high);
            var half = BinaryOperator.of(method, BinOp.USHR, TypeKind.J, value, shift);
            var bit = BinaryOperator.of(method, BinOp.AND, TypeKind.J, value, LongConstant.of(1));
            var sticky = BinaryOperator.of(method, BinOp.OR, TypeKind.J, half, bit);
            var rounded = Convert.of(method, Cnv.LONG_TO_FLOAT, sticky);
            var factor = BinaryOperator.of(method, BinOp.ADD, TypeKind.I, shift, IntConstant.of(1));
            var scale = Convert.of(method, Cnv.INT_TO_FLOAT, factor);
            var result = BinaryOperator.of(method, BinOp.MUL, TypeKind.F, rounded, scale);
            high.setNext(shift);
            shift.setNext(half);
            half.setNext(bit);
            bit.setNext(sticky);
            sticky.setNext(rounded);
            rounded.setNext(factor);
            factor.setNext(scale);
            scale.setNext(result);
            IRRewriter.replaceWithChain(convert, high, result);
            substitution.put(convert, result);
        }

        // Both 32-bit halves are exact in double; only the addition rounds.
        private void unsignedLongToDouble(Convert convert) {
            var value = convert.operand1();
            var high = BinaryOperator.of(method, BinOp.USHR, TypeKind.J,
                    value, IntConstant.of(32));
            var low = BinaryOperator.of(method, BinOp.AND, TypeKind.J,
                    value, LongConstant.of(0xFFFFFFFFL));
            var highDouble = Convert.of(method, Cnv.LONG_TO_DOUBLE, high);
            var lowDouble = Convert.of(method, Cnv.LONG_TO_DOUBLE, low);
            var scale = BinaryOperator.of(method, BinOp.MUL, TypeKind.D,
                    highDouble, DoubleConstant.of(0x1.0p32));
            var sum = BinaryOperator.of(method, BinOp.ADD, TypeKind.D,
                    scale, lowDouble);
            high.setNext(low);
            low.setNext(highDouble);
            highDouble.setNext(lowDouble);
            lowDouble.setNext(scale);
            scale.setNext(sum);
            IRRewriter.replaceWithChain(convert, high, sum);
            substitution.put(convert, sum);
        }

        /**
         * The component type of a verified fill: the entry verification
         * guarantees a complete array-type slot.
         */
        private static TypeId wideFillComponent(FilledNewArray fill) {
            var array = Objects.requireNonNull(fill.arrayType());
            return Objects.requireNonNull(array.componentType());
        }

        // ------------------------------------------------------------- array fills

        /**
         * A wide-component filled-new-array becomes a new-array of the
         * fill's length plus one aput-wide per element; the elements are
         * arbitrary values and are stored as they come. Every instruction
         * of the chain inherits the fill's catch edges, and the fill's
         * value becomes the new-array's value.
         */
        private void rewriteWideFill(FilledNewArray fill) {
            var component = ValueKind.of(wideFillComponent(fill));
            var elements = fill.elements();
            var alloc = NewArray.of(method, fill.arrayType(),
                    IntConstant.of(elements.size()));
            var last = (PlainExecution) alloc;
            for (int i = 0; i < elements.size(); i++) {
                var put = ArrayPut.of(method, component, alloc,
                        IntConstant.of(i), elements.get(i));
                last.setNext(put);
                IRRewriter.copyCatches(fill, put);
                last = put;
            }
            IRRewriter.replaceWithChain(fill, alloc, last);
            IRRewriter.moveCatches(fill, alloc);
            substitution.put(fill, alloc);
        }
    }
}
