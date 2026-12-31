package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.ValueOperand;

import java.util.Objects;

public final class ThrowingIdentity extends UnaryThrowingInstruction implements ValueOperand {
    public ThrowingIdentity(IRMethod owner) {
        super(owner);
    }

    public static ThrowingIdentity of(IRMethod owner) {
        return new ThrowingIdentity(owner);
    }

    public static ThrowingIdentity of(IRMethod owner, IRValue value) {
        var instruction = new ThrowingIdentity(owner);
        instruction.setValue(Objects.requireNonNull(value));
        return instruction;
    }

    @Override
    public IRValue value() {
        return operand1();
    }

    @Override
    public void setValue(IRValue value) {
        setOperand1(value);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        var input = value();
        if (input == null) return TypeKind.V;
        return input instanceof PhiNode || input instanceof ThrowingIdentity
                ? PhiNode.inferKind(this) : input.kind();
    }
}
