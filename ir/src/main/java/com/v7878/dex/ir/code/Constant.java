package com.v7878.dex.ir.code;

/**
 * An immutable constant value; its type is fixed.
 */
public abstract sealed class Constant extends IRValue
        permits IntConstant, LongConstant, FloatConstant, DoubleConstant, StringConstant,
        TypeConstant, MethodHandleConstant, MethodTypeConstant, NullConstant {
    @Override
    public final IRInstruction source() {
        return null;
    }
}
