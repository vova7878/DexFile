package com.v7878.dex.ir.code.enums;

public enum Condition {
    EQ_OBJ, // ==
    NE_OBJ, // !=
    EQ_INT, // ==
    NE_INT, // !=
    LT_INT, // <
    GE_INT, // >=
    GT_INT, // >
    LE_INT; // <=

    public Condition inverse() {
        return switch (this) {
            // obj
            case EQ_OBJ -> NE_OBJ; // == -> !=
            case NE_OBJ -> EQ_OBJ; // != -> ==
            // int
            case EQ_INT -> NE_INT; // == -> !=
            case NE_INT -> EQ_INT; // != -> ==
            case LT_INT -> GE_INT; // < -> >=
            case GE_INT -> LT_INT; // >= -> <
            case GT_INT -> LE_INT; // > -> <=
            case LE_INT -> GT_INT; // <= -> >
        };
    }

    /**
     * Whether the condition compares references rather than ints.
     */
    public boolean isObject() {
        return this == EQ_OBJ || this == NE_OBJ;
    }
}
