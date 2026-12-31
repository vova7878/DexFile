package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.FieldId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.InstanceFieldAccess;
import com.v7878.dex.ir.code.iface.PutOperation;

import java.util.Objects;

/**
 * An instance field write.
 */
public final class InstancePut extends BinaryThrowingInstruction
        implements InstanceFieldAccess, PutOperation {
    private FieldId field;

    public InstancePut(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static InstancePut of(IRMethod owner) {
        return new InstancePut(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static InstancePut of(IRMethod owner, FieldId field, IRValue object, IRValue value) {
        var instruction = new InstancePut(owner);
        instruction.setField(Objects.requireNonNull(field));
        instruction.setObject(Objects.requireNonNull(object));
        instruction.setValue(Objects.requireNonNull(value));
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
    public IRValue value() {
        return operand2();
    }

    @Override
    public void setValue(IRValue value) {
        setOperand2(value);
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }
}
