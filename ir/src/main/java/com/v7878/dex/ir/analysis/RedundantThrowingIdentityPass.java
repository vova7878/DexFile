package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.StringConstant;
import com.v7878.dex.ir.code.ThrowingIdentity;
import com.v7878.dex.ir.code.TypeConstant;

/**
 * Reuses a string or class loaded successfully on every path to a later load.
 * Preserves loads carrying survival requirements and the first load's handlers.
 */
public final class RedundantThrowingIdentityPass implements IRPass {
    public static final RedundantThrowingIdentityPass INSTANCE = new RedundantThrowingIdentityPass();

    private RedundantThrowingIdentityPass() {
    }

    @Override
    public void pass(IRMethod method) {
        RedundantChecks.eliminate(method, node -> {
            if (!(node instanceof ThrowingIdentity load)) return null;
            var value = load.value();
            return value instanceof StringConstant || value instanceof TypeConstant ? value : null;
        });
    }
}
