package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.GetOperation;
import com.v7878.dex.ir.code.iface.InstanceFieldAccess;

import java.util.Objects;

/**
 * An instance field read.
 */
public final class InstanceGet extends UnaryThrowingInstruction
        implements InstanceFieldAccess, GetOperation {
    private FieldId field;

    public InstanceGet(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static InstanceGet of(IRMethod owner) {
        return new InstanceGet(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static InstanceGet of(IRMethod owner, FieldId field, IRValue object) {
        var instruction = new InstanceGet(owner);
        instruction.setField(Objects.requireNonNull(field));
        instruction.setObject(Objects.requireNonNull(object));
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
