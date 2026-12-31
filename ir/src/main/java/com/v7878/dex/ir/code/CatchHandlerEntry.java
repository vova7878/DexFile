package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;

/**
 * The first instruction of a catch handler, and the collector of the catch branches.
 * <p>
 * It receives catch edges only and pre-creates the {@link ExceptionValue} of the caught
 * exception; the caught types live in the {@code Catch} edge kinds.
 */
public final class CatchHandlerEntry extends PhiCollector {
    private final ExceptionValue exceptionValue;

    public CatchHandlerEntry(IRMethod owner) {
        super(owner);
        this.exceptionValue = new ExceptionValue(this);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static CatchHandlerEntry of(IRMethod owner) {
        return new CatchHandlerEntry(owner);
    }

    /**
     * The caught exception, defined by this entry.
     */
    public ExceptionValue exceptionValue() {
        return exceptionValue;
    }

}
