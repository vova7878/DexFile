package com.v7878.dex.ir.convert;

import com.v7878.dex.immutable.MethodImplementation;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.analysis.BeyondDexPass;
import com.v7878.dex.ir.analysis.IRPass;
import com.v7878.dex.ir.analysis.IRVerificationException;
import com.v7878.dex.ir.analysis.VerifyPass;

import java.util.List;
import java.util.Objects;

/**
 * Lowers one method's IR into a dex method implementation: a linear
 * instruction stream, a try-block set, a debug-item list and a register
 * count.
 * <p>
 * Conversion operates on the supplied graph in place. Any caller-supplied passes
 * run before verification. All overloads then apply {@link BeyondDexPass} to the
 * verified graph and verify it again. Changes persist even if lowering fails.
 * <p>
 * Source positions and local-variable ranges follow the instructions that
 * carry them. Release mode omits local-variable writes and debug events
 * for locals while retaining source positions.
 * <p>
 * A normal edge to the method exit must leave a return instruction.
 * The register count including incoming arguments must fit in 16 bits,
 * and an invocation can pass at most 255 register words.
 * <p>
 * A {@code ThrowingIdentity} materializes its reference constant under
 * its exception handlers. A {@code CheckCast} performs a runtime cast,
 * including when its operand is a constant.
 * <p>
 * Unsigned division and remainder lower to invokes of
 * {@code java.lang.Integer} and {@code java.lang.Long} unsigned helpers,
 * which exist from API 24; a caller targeting a lower API must expand those
 * operations beforehand.
 */
public final class ToDex {

    private ToDex() {
    }

    /**
     * Lowers the method, running the verification pass first.
     *
     * @throws IRConversionException   when the method cannot be lowered
     * @throws IRVerificationException when the method fails verification
     */
    public static MethodImplementation convert(IRMethod ir) {
        return convert(ir, false);
    }

    /**
     * Verifies and lowers the method in the requested mode.
     *
     * @throws IRConversionException   when the method cannot be lowered
     * @throws IRVerificationException when the method fails verification
     */
    public static MethodImplementation convert(IRMethod ir, boolean release) {
        Objects.requireNonNull(ir);
        VerifyPass.verifyComplete(ir);
        return convertVerified(ir, release);
    }

    /**
     * Runs the passes, appends the verification pass, then lowers.
     *
     * @throws IRConversionException   when the method cannot be lowered
     * @throws IRVerificationException when the method fails verification
     */
    public static MethodImplementation convert(IRMethod ir,
                                               List<? extends IRPass> passes) {
        return convert(ir, passes, false);
    }

    /**
     * Runs the passes, verifies the result and lowers it in the requested mode.
     *
     * @throws IRConversionException   when the method cannot be lowered
     * @throws IRVerificationException when the method fails verification
     */
    public static MethodImplementation convert(IRMethod ir,
                                               List<? extends IRPass> passes,
                                               boolean release) {
        Objects.requireNonNull(ir);
        var passList = List.copyOf(passes);
        VerifyPass.verifyComplete(ir);
        for (var pass : passList) {
            pass.pass(ir);
        }
        VerifyPass.verifyComplete(ir);
        return convertVerified(ir, release);
    }

    private static MethodImplementation convertVerified(IRMethod ir,
                                                        boolean release) {
        BeyondDexPass.INSTANCE.pass(ir);
        VerifyPass.verifyComplete(ir);
        return DexWriterPlan.run(ir, release);
    }
}
