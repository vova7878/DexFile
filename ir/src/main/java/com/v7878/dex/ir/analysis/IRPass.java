package com.v7878.dex.ir.analysis;

import com.v7878.dex.ir.IRMethod;

/**
 * A graph transformation; implementations may mutate the method and do not roll back failures.
 */
@FunctionalInterface
public interface IRPass {
    void pass(IRMethod ir);
}
