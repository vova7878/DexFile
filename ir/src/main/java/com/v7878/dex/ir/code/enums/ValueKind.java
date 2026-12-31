package com.v7878.dex.ir.code.enums;

import static com.v7878.dex.util.ShortyUtils.invalidShorty;

import com.v7878.dex.immutable.TypeId;
import com.v7878.dex.ir.TypeKind;

public enum ValueKind {
    Z, B, S, C, I, F, J, D, L;

    public static ValueKind of(TypeId type) {
        var shorty = type.getShorty();
        return switch (shorty) {
            case 'Z' -> Z;
            case 'B' -> B;
            case 'S' -> S;
            case 'C' -> C;
            case 'I' -> I;
            case 'F' -> F;
            case 'J' -> J;
            case 'D' -> D;
            case 'L' -> L;
            // V
            default -> throw invalidShorty(shorty);
        };
    }

    public TypeKind typeKind() {
        return switch (this) {
            case Z, B, S, C, I -> TypeKind.I;
            case F -> TypeKind.F;
            case J -> TypeKind.J;
            case D -> TypeKind.D;
            case L -> TypeKind.L;
        };
    }
}
