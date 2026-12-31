package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;

public final class DefineLocal extends PlainInstruction {
    // Вся информация nullable
    private String name;
    private TypeId type;
    private String signature;

    public DefineLocal(IRMethod owner) {
        super(owner);
    }

    public static DefineLocal of(IRMethod owner) {
        return new DefineLocal(owner);
    }

    public static DefineLocal of(IRMethod owner, TypeId type, String name, String signature) {
        var local = new DefineLocal(owner);
        local.setType(type);
        local.setName(name);
        local.setSignature(signature);
        return local;
    }

    @Override
    public boolean canThrow() {
        return false;
    }

    @Override
    public TypeKind kind() {
        // У самой инструкции нет типа, потому что она не производит значение
        return TypeKind.V;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public TypeId type() {
        return type;
    }

    public void setType(TypeId type) {
        this.type = type;
    }

    public String signature() {
        return signature;
    }

    public void setSignature(String signature) {
        this.signature = signature;
    }
}
