package com.v7878.dex.ir.convert;

/**
 * A method body cannot be converted between dex and IR.
 */
public class IRConversionException extends RuntimeException {

    public IRConversionException() {
    }

    public IRConversionException(String message) {
        super(message);
    }

    public IRConversionException(String message, Throwable cause) {
        super(message, cause);
    }

    public IRConversionException(Throwable cause) {
        super(cause);
    }
}
