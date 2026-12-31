package com.v7878.dex.util;

import com.v7878.dex.immutable.ProtoId;
import com.v7878.dex.immutable.TypeId;

import java.util.ArrayList;
import java.util.Collections;

public class ProtoDescriptor {
    private ProtoDescriptor() {
    }

    public static ProtoId parseProto(String descriptor) {
        if (!descriptor.startsWith("(")) {
            throw new IllegalArgumentException("Not a proto descriptor: " + descriptor);
        }
        var parameters = new ArrayList<TypeId>();
        int length = descriptor.length();
        int index = 1;
        while (index < length && descriptor.charAt(index) != ')') {
            int start = index;
            while (index < length && descriptor.charAt(index) == '[') {
                index++;
            }
            if (index == length) {
                throw new IllegalArgumentException("Incomplete parameter type: " + descriptor);
            }
            if (descriptor.charAt(index) == 'L') {
                index = descriptor.indexOf(';', index);
                if (index < 0) {
                    throw new IllegalArgumentException("Unterminated parameter type: " + descriptor);
                }
            }
            index++;
            parameters.add(TypeId.of(descriptor.substring(start, index)));
        }
        if (index == length) {
            throw new IllegalArgumentException("Unterminated parameter list: " + descriptor);
        }
        var returnType = TypeId.of(descriptor.substring(index + 1));
        return ProtoId.raw(returnType, Collections.unmodifiableList(parameters));
    }
}
