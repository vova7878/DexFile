package com.v7878.dex.ir.analysis;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.code.CheckCast;
import com.v7878.dex.ir.code.Constant;
import com.v7878.dex.ir.code.IRInstruction;
import com.v7878.dex.ir.code.IRValue;
import com.v7878.dex.ir.code.InstanceOf;
import com.v7878.dex.ir.code.NullConstant;

/**
 * Reuses the result of an identical check-cast or instance-of only after
 * successful completion on every path. Checks with survival requirements stay.
 */
public final class RedundantTypeCheckPass implements IRPass {
    public static final RedundantTypeCheckPass INSTANCE = new RedundantTypeCheckPass();

    private RedundantTypeCheckPass() {
    }

    private record Check(boolean cast, TypeId target, IRValue input) {
    }

    private static Check key(IRInstruction node) {
        return switch (node) {
            case CheckCast cast -> key(true, cast.targetType(), cast.value());
            case InstanceOf test -> key(false, test.targetType(), test.value());
            default -> null;
        };
    }

    private static Check key(boolean cast, TypeId target, IRValue input) {
        // Loading a reference constant can itself throw or produce a fresh object.
        if (input instanceof Constant && input != NullConstant.INSTANCE) return null;
        return new Check(cast, target, input);
    }

    @Override
    public void pass(IRMethod method) {
        RedundantChecks.eliminate(method, RedundantTypeCheckPass::key);
    }
}
