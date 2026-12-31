package com.v7878.dex.io;

import java.util.Objects;

public interface RandomInput extends RandomAccess {
    default void readFully(byte[] arr) {
        readFully(arr, 0, arr.length);
    }

    default void readFully(byte[] arr, int off, int len) {
        Objects.checkFromIndexSize(off, len, arr.length);
        if (len == 0) {
            return;
        }
        for (int i = 0; i < len; i++) {
            arr[i + off] = readByte();
        }
    }

    default byte[] readByteArray(int length) {
        byte[] result = new byte[length];
        readFully(result);
        return result;
    }

    default short[] readShortArray(int length) {
        short[] result = new short[length];
        for (int i = 0; i < length; i++) {
            result[i] = readShort();
        }
        return result;
    }

    default int[] readIntArray(int length) {
        int[] result = new int[length];
        for (int i = 0; i < length; i++) {
            result[i] = readInt();
        }
        return result;
    }

    default long[] readLongArray(int length) {
        long[] result = new long[length];
        for (int i = 0; i < length; i++) {
            result[i] = readLong();
        }
        return result;
    }

    default boolean readBoolean() {
        return readByte() != 0;
    }

    /**
     * Reads one byte, advancing the position by one.
     *
     * @throws IndexOutOfBoundsException if no byte is available
     */
    byte readByte();

    /**
     * Reads one byte as an unsigned value in 0..255.
     */
    default int readUByte() {
        return readByte() & 0xff;
    }

    default short readShort() {
        return (short) readUShort();
    }

    default int readUShort() {
        int shift = isBigEndian() ? 8 : 0;
        return readUByte() << shift | readUByte() << (8 - shift);
    }

    default char readChar() {
        return (char) readUShort();
    }

    default int readInt() {
        int shift = isBigEndian() ? 16 : 0;
        return readUShort() << shift | readUShort() << (16 - shift);
    }

    default int readSmallUInt() {
        int pos = position();
        int out = readInt();
        if (out < 0) {
            throw new IllegalStateException(
                    "Out of range small uint at position " + pos);
        }
        return out;
    }

    default int readSmallUIntWithM1() {
        int pos = position();
        int out = readInt();
        if (out != -1 && out < 0) {
            throw new IllegalStateException(
                    "Out of range small uint at position " + pos);
        }
        return out;
    }

    default long readLong() {
        int shift = isBigEndian() ? 32 : 0;
        return (readInt() & 0xffffffffL) << shift | (readInt() & 0xffffffffL) << (32 - shift);
    }

    default float readFloat() {
        return Float.intBitsToFloat(readInt());
    }

    default double readDouble() {
        return Double.longBitsToDouble(readLong());
    }

    /**
     * Reads a uleb128 value; all 32 bits are returned, so a value with bit
     * 31 set is negative as an int.
     */
    default int readULeb128() {
        return Leb128.readUnsignedLeb128(this);
    }

    /**
     * Reads a uleb128 value that must fit in 31 bits, that is a
     * non-negative int.
     */
    default int readSmallULeb128() {
        int pos = position();
        int out = readULeb128();
        if (out < 0) {
            throw new IllegalStateException(
                    "Out of range small uleb128 at position " + pos);
        }
        return out;
    }

    /**
     * Reads an sleb128 value.
     */
    default int readSLeb128() {
        return Leb128.readSignedLeb128(this);
    }

    /**
     * Reads a dex string item: a uleb128 utf16_size, MUTF-8 data and a zero
     * terminator.
     */
    default String readMUTF8() {
        return MUTF8.readMUTF8(this);
    }

    /**
     * Reads MUTF-8 data and a zero terminator, checking them against the
     * given utf16_size.
     */
    default String readMUTF8(int expected_length) {
        return MUTF8.readMUTF8(this, expected_length);
    }

    /**
     * Copies length bytes to out, advancing both positions.
     *
     * @throws IndexOutOfBoundsException if length is negative or exceeds the available bytes
     */
    default void writeTo(RandomOutput out, long length) {
        if (length < 0 || length > available()) {
            throw new IndexOutOfBoundsException("Invalid transfer length: " + length);
        }
        for (int i = 0; i < length; i++) {
            out.writeByte(readByte());
        }
    }

    /**
     * Copies all remaining bytes to out.
     */
    default void writeTo(RandomOutput out) {
        writeTo(out, available());
    }

    @Override
    default RandomInput duplicate() {
        return duplicateAt(position());
    }

    @Override
    default RandomInput duplicate(int offset) {
        return duplicateAt(Math.addExact(position(), offset));
    }

    @Override
    RandomInput duplicateAt(int position);

    @Override
    RandomInput markAsStart();
}
