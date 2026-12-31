package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

import java.util.Objects;

public final class LocalPut extends BinaryInstruction {
    public LocalPut(IRMethod owner) {
        super(owner);
    }

    public static LocalPut of(IRMethod owner) {
        return new LocalPut(owner);
    }

    public static LocalPut of(IRMethod owner, DefineLocal local, IRValue value) {
        var instruction = new LocalPut(owner);
        instruction.setOperand1(Objects.requireNonNull(local));
        instruction.setOperand2(Objects.requireNonNull(value));
        return instruction;
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }
}
