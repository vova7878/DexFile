package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.Nop;

/**
 * Removes no-ops unless they carry survival requirements.
 * A cycle of removable instructions retains one self-loop.
 */
public final class NopCleanupPass implements IRPass {
    public static final NopCleanupPass INSTANCE = new NopCleanupPass();

    private NopCleanupPass() {
    }

    @Override
    public void pass(IRMethod method) {
        IRRewriter.removeEmpty(method, Nop.class);
    }
}
