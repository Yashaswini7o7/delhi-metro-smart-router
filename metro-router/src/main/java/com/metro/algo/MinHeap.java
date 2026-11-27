package com.metro.algo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Array-backed binary min-heap.
 *
 * Kept from the original project (which had its own Heap.java) and made generic.
 * java.util.PriorityQueue would work too; writing it yourself is what lets you
 * answer "how does a heap work?" in an interview.
 *
 * Layout: for node at index i, children are at 2i+1 and 2i+2, parent at (i-1)/2.
 * add  -> append at the end, then sift UP   : O(log n)
 * poll -> move last to root, then sift DOWN : O(log n)
 * peek -> root                              : O(1)
 */
public final class MinHeap<T> {

    private final List<T> data = new ArrayList<>();
    private final Comparator<? super T> cmp;

    public MinHeap(Comparator<? super T> cmp) {
        this.cmp = cmp;
    }

    public void add(T item) {
        data.add(item);
        siftUp(data.size() - 1);
    }

    public T peek() {
        if (data.isEmpty()) {
            throw new NoSuchElementException("heap is empty");
        }
        return data.get(0);
    }

    public T poll() {
        T top = peek();
        T last = data.remove(data.size() - 1);
        if (!data.isEmpty()) {
            data.set(0, last);
            siftDown(0);
        }
        return top;
    }

    public boolean isEmpty() {
        return data.isEmpty();
    }

    public int size() {
        return data.size();
    }

    private void siftUp(int i) {
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (cmp.compare(data.get(i), data.get(parent)) >= 0) {
                return;
            }
            swap(i, parent);
            i = parent;
        }
    }

    private void siftDown(int i) {
        int n = data.size();
        while (true) {
            int left = 2 * i + 1;
            int right = left + 1;
            int smallest = i;
            if (left < n && cmp.compare(data.get(left), data.get(smallest)) < 0) {
                smallest = left;
            }
            if (right < n && cmp.compare(data.get(right), data.get(smallest)) < 0) {
                smallest = right;
            }
            if (smallest == i) {
                return;
            }
            swap(i, smallest);
            i = smallest;
        }
    }

    private void swap(int a, int b) {
        T tmp = data.get(a);
        data.set(a, data.get(b));
        data.set(b, tmp);
    }
}
