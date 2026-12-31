package com.v7878.dex.ir.code;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.iface.VariableOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * An array allocation carrying its initial elements; an empty fill is legal.
 */
public final class FilledNewArray extends PlainThrowingInstruction implements VariableOperand {
    private TypeId array;
    private final ArrayList<IRValue> elements = new ArrayList<>();

    private final List<IRValue> elementsView = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            Objects.checkIndex(index, size());
            return elements.get(index);
        }

        @Override
        public int size() {
            return elements.size();
        }
    };

    public FilledNewArray(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static FilledNewArray of(IRMethod owner) {
        return new FilledNewArray(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots; an empty fill is legal.
     */
    public static FilledNewArray of(IRMethod owner, TypeId array, IRValue... elements) {
        var instruction = new FilledNewArray(owner);
        instruction.setArrayType(Objects.requireNonNull(array));
        for (var element : elements) {
            instruction.addElement(Objects.requireNonNull(element));
        }
        return instruction;
    }

    /**
     * The array type, or {@code null} when the slot is unset.
     */
    public TypeId arrayType() {
        return array;
    }

    /**
     * Fills or clears the array type slot.
     */
    public void setArrayType(TypeId array) {
        if (array != null) {
            checkArrayType(array);
        }
        this.array = array;
    }

    private static void checkArrayType(TypeId array) {
        Objects.requireNonNull(array);
        if (!array.isArray()) {
            throw new IllegalArgumentException("An array type expected: " + array);
        }
    }

    /**
     * The fill elements; a live view.
     */
    public List<IRValue> elements() {
        return elementsView;
    }

    /**
     * Appends one fill element.
     */
    public void addElement(IRValue element) {
        elements.add(Objects.requireNonNull(element));
    }

    /**
     * Replaces the fill element at {@code index}.
     */
    public void setElement(int index, IRValue element) {
        elements.set(Objects.checkIndex(index, elements.size()),
                Objects.requireNonNull(element));
    }

    /**
     * Removes the fill element at {@code index} and returns it.
     */
    public IRValue removeElement(int index) {
        return elements.remove(Objects.checkIndex(index, elements.size()));
    }

    public void dropElements() {
        elements.clear();
    }

    @Override
    public boolean canThrow() {
        return true;
    }

    @Override
    public TypeKind kind() {
        return TypeKind.L;
    }

    @Override
    public List<IRValue> operands() {
        return elementsView;
    }
}
