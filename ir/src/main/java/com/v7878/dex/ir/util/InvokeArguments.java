package com.v7878.dex.ir.util;

import com.v7878.dex.ir.code.IRValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The variable-arity argument storage shared by the invoke families.
 */
public final class InvokeArguments {
    private final ArrayList<IRValue> arguments = new ArrayList<>();

    private final List<IRValue> view = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            Objects.checkIndex(index, size());
            return arguments.get(index);
        }

        @Override
        public int size() {
            return arguments.size();
        }
    };

    /**
     * The arguments in call order; a live view.
     */
    public List<IRValue> view() {
        return view;
    }

    public int size() {
        return arguments.size();
    }

    public IRValue get(int index) {
        Objects.checkIndex(index, arguments.size());
        return arguments.get(index);
    }

    /**
     * Appends one argument.
     */
    public void add(IRValue argument) {
        arguments.add(Objects.requireNonNull(argument));
    }

    /**
     * Replaces the argument at {@code index}.
     */
    public void set(int index, IRValue argument) {
        arguments.set(Objects.checkIndex(index, arguments.size()),
                Objects.requireNonNull(argument));
    }

    /**
     * Removes the argument at {@code index} and returns it.
     */
    public IRValue remove(int index) {
        return arguments.remove(Objects.checkIndex(index, arguments.size()));
    }

    public void clear() {
        arguments.clear();
    }
}
