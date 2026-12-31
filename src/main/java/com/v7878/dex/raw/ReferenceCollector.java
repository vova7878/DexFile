package com.v7878.dex.raw;

import com.v7878.dex.ReferenceType;
import com.v7878.dex.immutable.CommonAnnotation;
import com.v7878.dex.immutable.bytecode.Instruction;
import com.v7878.dex.immutable.bytecode.iface.DualReferenceInstruction;
import com.v7878.dex.immutable.bytecode.iface.SingleReferenceInstruction;
import com.v7878.dex.immutable.value.EncodedAnnotation;
import com.v7878.dex.immutable.value.EncodedArray;
import com.v7878.dex.immutable.value.EncodedEnum;
import com.v7878.dex.immutable.value.EncodedField;
import com.v7878.dex.immutable.value.EncodedMethod;
import com.v7878.dex.immutable.value.EncodedMethodHandle;
import com.v7878.dex.immutable.value.EncodedMethodType;
import com.v7878.dex.immutable.value.EncodedString;
import com.v7878.dex.immutable.value.EncodedType;
import com.v7878.dex.immutable.value.EncodedValue;

import java.util.List;

// The order of the first encounter matters for pools indexed in insertion order.
abstract class ReferenceCollector {
    abstract void collect(ReferenceType type, Object value);

    final void fillInstruction(Instruction value) {
        if (value instanceof SingleReferenceInstruction first) {
            collect(first.getReferenceType1(), first.getReference1());
        }
        if (value instanceof DualReferenceInstruction second) {
            collect(second.getReferenceType2(), second.getReference2());
        }
    }

    final void fillValues(List<EncodedValue> values) {
        for (var value : values) fillEncodedValue(value);
    }

    final void fillCommonAnnotation(CommonAnnotation annotation) {
        collect(ReferenceType.TYPE, annotation.getType());
        for (var element : annotation.getElements()) {
            collect(ReferenceType.STRING, element.getName());
            fillEncodedValue(element.getValue());
        }
    }

    private static final class Cursor {
        final Cursor parent;
        final EncodedValue container;
        int index;

        Cursor(Cursor parent, EncodedValue container) {
            this.parent = parent;
            this.container = container;
        }
    }

    final void fillEncodedValue(EncodedValue value) {
        Cursor cursor = null;
        while (true) {
            if (value instanceof EncodedArray) {
                cursor = new Cursor(cursor, value);
            } else if (value instanceof EncodedAnnotation annotation) {
                collect(ReferenceType.TYPE, annotation.getType());
                cursor = new Cursor(cursor, value);
            } else if (value instanceof EncodedString string) {
                collect(ReferenceType.STRING, string.getValue());
            } else if (value instanceof EncodedType type) {
                collect(ReferenceType.TYPE, type.getValue());
            } else if (value instanceof EncodedEnum constant) {
                collect(ReferenceType.FIELD, constant.getValue());
            } else if (value instanceof EncodedField field) {
                collect(ReferenceType.FIELD, field.getValue());
            } else if (value instanceof EncodedMethodType proto) {
                collect(ReferenceType.PROTO, proto.getValue());
            } else if (value instanceof EncodedMethod method) {
                collect(ReferenceType.METHOD, method.getValue());
            } else if (value instanceof EncodedMethodHandle handle) {
                collect(ReferenceType.METHOD_HANDLE, handle.getValue());
            }
            for (; ; ) {
                if (cursor == null) return;
                if (cursor.container instanceof EncodedArray array) {
                    var values = array.getValue();
                    if (cursor.index < values.size()) {
                        value = values.get(cursor.index++);
                        break;
                    }
                } else {
                    var elements = ((EncodedAnnotation) cursor.container).getElements();
                    if (cursor.index < elements.size()) {
                        var element = elements.get(cursor.index++);
                        collect(ReferenceType.STRING, element.getName());
                        value = element.getValue();
                        break;
                    }
                }
                cursor = cursor.parent;
            }
        }
    }
}
