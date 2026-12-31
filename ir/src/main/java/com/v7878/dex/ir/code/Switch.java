package com.v7878.dex.ir.code;

import com.v7878.collections.IntMap;
import com.v7878.dex.ir.IRMethod;
import com.v7878.dex.ir.TypeKind;
import com.v7878.dex.ir.code.Transition.SwitchCase;
import com.v7878.dex.ir.code.Transition.SwitchDefault;
import com.v7878.dex.ir.code.iface.OneOperand;
import com.v7878.dex.ir.util.LiveAbstractList;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

/**
 * A multi-way branch on an {@code int} key.
 * <p>
 * The successor order is the default first, then the cases in ascending key order. The
 * default and any number of cases may share a target; every key keeps its own transition,
 * so shared targets carry parallel edges.
 */
public final class Switch extends IRInstruction implements OneOperand {
    private final IntMap<Transition> cases = new IntMap<>();
    private Transition defaultEdge;

    private final List<Transition> successors = new LiveAbstractList<>() {
        @Override
        public Transition get(int index) {
            Objects.checkIndex(index, size());
            if (defaultEdge != null) {
                if (index == 0) return defaultEdge;
                index--;
            }
            return cases.valueAt(index);
        }

        @Override
        public int size() {
            return (defaultEdge != null ? 1 : 0) + cases.size();
        }
    };

    private IRValue key;

    private final List<IRValue> operands = new LiveAbstractList<>() {
        @Override
        public IRValue get(int index) {
            if (index != 0) throw new IndexOutOfBoundsException("Index " + index);
            return key;
        }

        @Override
        public int size() {
            return 1;
        }
    };

    private final Set<Map.Entry<Integer, IRInstruction>> entriesView = new AbstractSet<>() {
        @Override
        public int size() {
            return cases.size();
        }

        @Override
        public Iterator<Map.Entry<Integer, IRInstruction>> iterator() {
            return new Iterator<>() {
                private int cursor;

                @Override
                public boolean hasNext() {
                    return cursor < cases.size();
                }

                @Override
                public Map.Entry<Integer, IRInstruction> next() {
                    if (cursor >= cases.size()) {
                        throw new NoSuchElementException();
                    }
                    int index = cursor++;
                    return Map.entry(cases.keyAt(index), cases.valueAt(index).to());
                }

                @Override
                public void remove() {
                    throw new UnsupportedOperationException();
                }
            };
        }
    };

    private final Map<Integer, IRInstruction> casesView = new AbstractMap<>() {
        @Override
        public int size() {
            return cases.size();
        }

        @Override
        public boolean isEmpty() {
            return cases.isEmpty();
        }

        @Override
        public boolean containsKey(Object key) {
            return key instanceof Integer value && cases.contains(value);
        }

        @Override
        public IRInstruction get(Object key) {
            if (!(key instanceof Integer value)) return null;
            var edge = cases.get(value);
            return edge == null ? null : edge.to();
        }

        @Override
        public boolean containsValue(Object value) {
            for (int i = 0; i < cases.size(); i++) {
                if (cases.valueAt(i).to().equals(value)) return true;
            }
            return false;
        }

        @Override
        public Set<Entry<Integer, IRInstruction>> entrySet() {
            return entriesView;
        }
    };

    public Switch(IRMethod owner) {
        super(owner);
    }

    /**
     * Constructs an instruction with every declarative slot unset.
     */
    public static Switch of(IRMethod owner) {
        return new Switch(owner);
    }

    /**
     * Constructs a complete instruction from its declarative slots.
     */
    public static Switch of(IRMethod owner, IRValue key) {
        var instruction = new Switch(owner);
        instruction.setKey(Objects.requireNonNull(key));
        return instruction;
    }

    @Override
    public IRValue operand1() {
        return key;
    }

    @Override
    public void setOperand1(IRValue key) {
        this.key = key;
    }

    public IRValue key() {
        return operand1();
    }

    /**
     * Fills or clears the key slot.
     */
    public void setKey(IRValue key) {
        setOperand1(key);
    }

    /**
     * The default target, or {@code null} when the slot is unset.
     */
    public IRInstruction defaultTarget() {
        return defaultEdge == null ? null : defaultEdge.to();
    }

    /**
     * Fills or clears the default target slot, relinking only the default's edge.
     */
    public Transition setDefault(IRInstruction target) {
        if (defaultTarget() == target) return defaultEdge;
        if (target != null) {
            Transition.checkNormalTarget(this, target);
        }
        if (defaultEdge != null) {
            Transition.unlink(defaultEdge);
            defaultEdge = null;
        }
        if (target != null) {
            var transition = Transition.prepare(SwitchDefault.INSTANCE, this, target);
            Transition.attach(transition);
            return defaultEdge = transition;
        }
        return null;
    }

    /**
     * The case map; a live unmodifiable view in ascending key order.
     */
    public Map<Integer, IRInstruction> cases() {
        return casesView;
    }

    /**
     * Links one case key to a target, relinking only that key's edge.
     * <p>
     * A {@code null} target removes the case; a key already mapped to the same target is a
     * no-op.
     */
    public Transition putCase(int key, IRInstruction target) {
        if (target == null) {
            removeCase(key);
            return null;
        }
        var old = cases.get(key);
        if (old != null && old.to() == target) {
            return old;
        }
        Transition.checkNormalTarget(this, target);
        if (old != null) {
            Transition.unlink(old);
            cases.remove(key);
        }
        var kind = old != null ? old.kind() : new SwitchCase(key);
        var transition = Transition.prepare(kind, this, target);
        Transition.attach(transition);
        cases.put(key, transition);
        return transition;
    }

    /**
     * Removes one case key with its edge.
     * <p>
     * Returns the previous target of the key, or {@code null} when the key was absent.
     */
    public IRInstruction removeCase(int key) {
        var old = cases.remove(key);
        if (old == null) {
            return null;
        }
        Transition.unlink(old);
        return old.to();
    }

    public Transition caseBranch(int key) {
        return cases.get(key);
    }

    public Transition defaultBranch() {
        return defaultEdge;
    }

    @Override
    public List<Transition> successors() {
        return successors;
    }

    @Override
    public List<IRValue> operands() {
        return operands;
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
