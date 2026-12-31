package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.IRRewriter;
import com.v7878.dex.ir.code.PhiCollector;

/**
 * Removes normal collectors without live phis unless they carry survival requirements.
 * A cycle of removable instructions retains one self-loop.
 */
public final class EmptyCollectorPass implements IRPass {
    public static final EmptyCollectorPass INSTANCE = new EmptyCollectorPass();

    private EmptyCollectorPass() {
    }

    @Override
    public void pass(IRMethod method) {
        IRRewriter.removeEmpty(method, PhiCollector.class);
    }
}
