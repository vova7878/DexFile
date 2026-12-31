package com.v7878.dex.ir.code;

import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.enums.ValueKind;
import com.v7878.dex.ir.code.iface.ArrayElementAccess;
import com.v7878.dex.ir.code.iface.VariableOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class FillArrayData extends PlainThrowingInstruction
        implements ArrayElementAccess, VariableOperand {
    private ValueKind component;
    private IRValue array;
    private final ArrayList<IRValue> values = new ArrayList<>();

    private final List<IRValue> valuesView = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            Objects.checkIndex(index, size());
            return values.get(index);
        }

        @Override
        public int size() {
            return values.size();
        }
    };

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            Objects.checkIndex(index, size());
            if (index == 0) {
                return array;
            }
            return values.get(index - 1);
        }

        @Override
        public int size() {
            return 1 + values.size();
        }
    };

    public FillArrayData(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static FillArrayData of(IRMethod owner) {
        return new FillArrayData(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots; an empty fill is
     * legal.
     */
    public static FillArrayData of(IRMethod owner, ValueKind component, IRValue array, IRValue... values) {
        var instruction = new FillArrayData(owner);
        instruction.setComponentKind(Objects.requireNonNull(component));
        instruction.setArray(Objects.requireNonNull(array));
        for (var value : values) {
            instruction.addValue(Objects.requireNonNull(value));
        }
        return instruction;
    }

    @Override
    public ValueKind componentKind() {
        return component;
    }

    private static void checkKind(ValueKind component) {
        Objects.requireNonNull(component);
        switch (component) {
            case Z, B, S, C, I, F, J, D -> { /* ok */ }
            default -> throw new IllegalArgumentException(
                    "Unsupported array component kind: " + component);
        }
    }

    @Override
    public void setComponentKind(ValueKind component) {
        if (component != null) {
            checkKind(component);
        }
        this.component = component;
    }

    @Override
    public IRValue array() {
        return array;
    }

    @Override
    public void setArray(IRValue array) {
        this.array = array;
    }

    /**
     * The fill constants; a live view.
     */
    public List<IRValue> values() {
        return valuesView;
    }

    /**
     * Appends one fill constant.
     */
    public void addValue(IRValue value) {
        values.add(Objects.requireNonNull(value));
    }

    /**
     * Replaces the fill constant at {@code index}.
     */
    public void setValue(int index, IRValue value) {
        values.set(Objects.checkIndex(index, values.size()),
                Objects.requireNonNull(value));
    }

    /**
     * Removes the fill constant at {@code index} and returns it.
     */
    public IRValue removeValue(int index) {
        return values.remove(Objects.checkIndex(index, values.size()));
    }

    public void dropValues() {
        values.clear();
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.V;
    }

    @Override
    public List<IRValue> operands() {
        return operands;
    }
}
