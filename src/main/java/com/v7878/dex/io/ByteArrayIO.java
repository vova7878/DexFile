package com.v7878.dex.io;

import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import java.util.zip.Adler32;

class ModifiableArray {
    private static final int MAX_ARRAY_SIZE = Integer.MAX_VALUE - 8;

    private byte[] data;
    private int data_size;

    ModifiableArray(int size) {
        this.data = new byte[size];
        this.data_size = 0;
    }

    ModifiableArray(byte[] new_data) {
        this.data = new_data.clone();
        this.data_size = data.length;
    }

    int size() {
        return data_size;
    }

    byte[] data() {
        return data;
    }

    byte[] copyData(int start) {
        return Arrays.copyOfRange(data, start, data_size);
    }

    void ensureSize(int new_size) {
        if (new_size < 0) {
            throw new IllegalArgumentException("Negative size: " + new_size);
        }
        if (new_size > data.length) {
            // Grow geometrically
            long grown = Math.max((long) data.length * 2, new_size);
            int capacity = (int) Math.min(grown, MAX_ARRAY_SIZE);
            if (capacity < new_size) {
                throw new OutOfMemoryError(
                        "Required array size too large: " + new_size);
            }
            data = Arrays.copyOf(data, capacity);
        }
        if (new_size > data_size) {
            data_size = new_size;
        }
    }

    void truncate(int new_size) {
        if (new_size < 0 || new_size > data_size) {
            throw new IllegalArgumentException(
                    "Invalid truncate size: " + new_size);
        }
        Arrays.fill(data, new_size, data_size, (byte) 0);
        data_size = new_size;
    }
}

/**
 * A growable, initially little-endian buffer. Seeking or duplicating beyond
 * the end extends the shared data with zeros. Reads never extend it.
 */
public class ByteArrayIO implements RandomIO {
    private static final int DEFAULT_SIZE = 4096; // 4 KiB
    private final ModifiableArray arr;
    private ByteOrder order;
    private int start;
    private int offset;

    private ByteArrayIO(ModifiableArray arr, int start, int offset, ByteOrder order) {
        this.arr = arr;
        this.start = start;
        this.offset = offset;
        this.order = order;
    }

    /**
     * Starts at position zero with a copy of the supplied data.
     */
    public ByteArrayIO(byte[] data) {
        this(new ModifiableArray(data), 0, 0, ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Creates an empty buffer with the given initial capacity in bytes.
     */
    public ByteArrayIO(int size) {
        this(new ModifiableArray(size), 0, 0, ByteOrder.LITTLE_ENDIAN);
    }

    public ByteArrayIO() {
        this(DEFAULT_SIZE);
    }

    public ByteOrder getByteOrder() {
        return order;
    }

    public void setByteOrder(ByteOrder order) {
        this.order = Objects.requireNonNull(order);
    }

    @Override
    public void writeByte(int value) {
        int index = offset;
        position(index + 1);
        arr.data()[start + index] = (byte) value;
    }

    @Override
    public byte readByte() {
        int index = Objects.checkIndex(start + offset, arr.size());
        offset++;
        return arr.data()[index];
    }

    /**
     * Returns the written data between the marked start and the current size.
     */
    public byte[] toByteArray() {
        return arr.copyData(Math.min(start, arr.size()));
    }

    /**
     * Discards the written data between the marked start and the current
     * size, keeping the capacity, and moves the position to zero.
     * Duplicates retain their positions and marks, even beyond the new end.
     * A view starting beyond the end has size zero.
     */
    public void reset() {
        arr.truncate(Math.min(start, arr.size()));
        offset = 0;
    }

    /**
     * Updates the digest with length bytes of the written data starting
     * at from, without copying.
     */
    public void updateDigest(MessageDigest md, int from, int length) {
        md.update(arr.data(), Objects.checkFromIndexSize(start + from, length, arr.size()), length);
    }

    /**
     * Updates the checksum with length bytes of the written data starting
     * at from, without copying.
     */
    public void updateDigest(Adler32 adler, int from, int length) {
        adler.update(arr.data(), Objects.checkFromIndexSize(start + from, length, arr.size()), length);
    }

    @Override
    public int size() {
        return Math.max(0, arr.size() - start);
    }

    @Override
    public int available() {
        return Math.max(0, arr.size() - (start + offset));
    }

    @Override
    public int position() {
        return offset;
    }

    @Override
    public void position(int new_position) {
        arr.ensureSize(start + new_position);
        offset = new_position;
    }

    @Override
    public ByteArrayIO duplicateAt(int new_position) {
        arr.ensureSize(start + new_position);
        return new ByteArrayIO(arr, start, new_position, order);
    }

    @Override
    public RandomIO markAsStart() {
        this.start += offset;
        this.offset = 0;
        return this;
    }
}
