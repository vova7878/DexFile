package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.GetOperation;
import com.v7878.dex.ir.code.iface.StaticFieldAccess;

import java.util.Objects;

/**
 * A static field read.
 */
public final class StaticGet extends PlainThrowingInstruction
        implements StaticFieldAccess, GetOperation {
    private FieldId field;

    public StaticGet(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static StaticGet of(IRMethod owner) {
        return new StaticGet(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static StaticGet of(IRMethod owner, FieldId field) {
        var instruction = new StaticGet(owner);
        instruction.setField(Objects.requireNonNull(field));
        return instruction;
    }

    @Override
    public FieldId field() {
        return field;
    }

    @Override
    public void setField(FieldId field) {
        this.field = field;
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return field == null ? TypeKind.V : TypeKind.of(field.getType());
    }
}
