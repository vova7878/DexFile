package com.v7878.dex.ir.util;

import java.util.AbstractList;
import java.util.Iterator;
import java.util.ListIterator;
import java.util.NoSuchElementException;

/**
 * Read-only {@code List} base backed by its owner: {@link #size()} and {@link #get(int)} answer
 * from the owner's current state, so the view follows mutations without being rebuilt.
 * <p>
 * The mutators of the {@code List} contract throw {@code UnsupportedOperationException}.
 */
public abstract class LiveAbstractList<T> extends AbstractList<T> {

    public LiveAbstractList() {
    }

    @Override
    public abstract int size();

    @Override
    public Iterator<T> iterator() {
        return listIterator(0);
    }

    @Override
    public ListIterator<T> listIterator(int index) {
        var n = size();
        if (index < 0 || index > n) {
            throw new IndexOutOfBoundsException(
                    "Index: " + index + ", Size: " + n);
        }
        return new ListItr(index);
    }

    /**
     * Unlike the iterators of {@code AbstractList}, {@code next()} does not translate an
     * {@code IndexOutOfBoundsException} thrown by {@link #get} into a
     * {@code NoSuchElementException}: a failed element computation must surface as the original
     * error, not as the end of the list.
     */
    private class ListItr implements ListIterator<T> {
        private int cursor;

        ListItr(int index) {
            cursor = index;
        }

        @Override
        public boolean hasNext() {
            return cursor < size();
        }

        @Override
        public boolean hasPrevious() {
            return cursor > 0;
        }

        @Override
        public T next() {
            if (cursor >= size()) {
                throw new NoSuchElementException();
            }
            return get(cursor++);
        }

        @Override
        public T previous() {
            if (cursor <= 0) {
                throw new NoSuchElementException();
            }
            return get(--cursor);
        }

        @Override
        public int nextIndex() {
            return cursor;
        }

        @Override
        public int previousIndex() {
            return cursor - 1;
        }

        @Override
        public void remove() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void set(T t) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void add(T t) {
            throw new UnsupportedOperationException();
        }
    }
}
