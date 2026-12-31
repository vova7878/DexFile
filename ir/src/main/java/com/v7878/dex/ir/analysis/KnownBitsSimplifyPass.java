package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.BinaryOperator;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.enums.BinOp;

import java.util.IdentityHashMap;
import java.util.Objects;

/**
 * Removes masks proven redundant by known bits, without using signed range guesses.
 */
public final class KnownBitsSimplifyPass implements IRPass {
    public static final KnownBitsSimplifyPass INSTANCE = new KnownBitsSimplifyPass();

    private KnownBitsSimplifyPass() {
    }

    @Override
    public void pass(IRMethod method) {
        Objects.requireNonNull(method);
        var bits = KnownBitsAnalysis.analyze(method);
        var replacements = new IdentityHashMap<IRValue, IRValue>();
        for (var node : IRRewriter.reachable(method)) {
            if (!(node instanceof BinaryOperator bin) || bin.op() != BinOp.AND) continue;
            var left = bits.get(bin.left());
            var right = bits.get(bin.right());
            if (covers(left, right)) replacements.put(bin, bin.left());
            else if (covers(right, left)) replacements.put(bin, bin.right());
        }
        if (!replacements.isEmpty()) IRRewriter.substitute(method, replacements);
    }

    private static boolean covers(KnownBitsAnalysis.KnownBits value, KnownBitsAnalysis.KnownBits mask) {
        if (mask.ones() == 0) return false;
        long widthMask = value.width() == 32 ? 0xffff_ffffL : -1L;
        return (~value.zeros() & ~mask.ones() & widthMask) == 0;
    }
}
