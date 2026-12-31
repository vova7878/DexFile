package com.v7878.dex.util;

public class MathUtils {
    public static boolean isPowerOfTwo(int value) {
        return value > 0 && (value & (value - 1)) == 0;
    }

    private static void checkAlignment(int alignment) {
        if (!isPowerOfTwo(alignment)) {
            throw new IllegalArgumentException("Alignment must be a positive power of two: " + alignment);
        }
    }

    public static boolean isAligned(int value, int alignment) {
        checkAlignment(alignment);
        return (value & (alignment - 1)) == 0;
    }

    public static int roundDown(int x, int alignment) {
        checkAlignment(alignment);
        return x & -alignment;
    }

    public static int roundUp(int x, int alignment) {
        checkAlignment(alignment);
        return Math.addExact(x, alignment - 1) & -alignment;
    }

    public static boolean swidth(int value, int width) {
        int empty_width = 32 - width;
        return value << empty_width >> empty_width == value;
    }

    public static boolean uwidth(int value, int width) {
        return value >>> width == 0;
    }

    public static boolean hwidth32(int value, int width) {
        return (value & (-1 >>> width)) == 0;
    }

    public static boolean swidth(long value, int width) {
        int empty_width = 64 - width;
        return value << empty_width >> empty_width == value;
    }

    public static boolean uwidth(long value, int width) {
        return value >>> width == 0L;
    }

    public static boolean hwidth64(long value, int width) {
        return (value & (-1L >>> width)) == 0;
    }

    public static int extend_sign32(int value, int width) {
        int shift = 32 - width;
        return (value << shift) >> shift;
    }

    public static long extend_sign64(long value, int width) {
        int shift = 64 - width;
        return (value << shift) >> shift;
    }
}
