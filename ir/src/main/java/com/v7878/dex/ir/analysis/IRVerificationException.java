package com.v7878.dex.ir.analysis;

/**
 * Thrown by {@link VerifyPass} when the IR contradicts the model's invariants.
 */
public class IRVerificationException extends RuntimeException {
    public IRVerificationException(String message) {
        super(message);
    }

    public IRVerificationException(String message, Throwable cause) {
        super(message, cause);
    }
}
