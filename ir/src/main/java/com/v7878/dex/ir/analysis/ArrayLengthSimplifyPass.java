package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.ArrayLength;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.NewArray;

/**
 * Reuses an array length after successful evaluation on every path.
 * An array length read also recovers the size of its dominating allocation.
 */
public final class ArrayLengthSimplifyPass implements IRPass {
    public static final ArrayLengthSimplifyPass INSTANCE = new ArrayLengthSimplifyPass();

    private ArrayLengthSimplifyPass() {
    }

    private record Key(IRValue array) {
    }

    @Override
    public void pass(IRMethod method) {
        RedundantChecks.eliminate(method, node -> switch (node) {
            case ArrayLength read when read.array() != null -> new Key(read.array());
            case NewArray alloc -> new Key(alloc);
            default -> null;
        }, node -> node instanceof NewArray alloc ? alloc.size() : node);
    }

}
