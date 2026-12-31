package com.v7878.dex.ir.code.enums;

/**
 * The dispatch kind of a method call: how the target method is bound to the call.
 */
public enum InvokeKind {
    VIRTUAL, SUPER, DIRECT, STATIC, INTERFACE
}
