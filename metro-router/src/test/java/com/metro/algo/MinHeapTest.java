package com.metro.algo;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinHeapTest {

    @Test
    void pollsInSortedOrder() {
        MinHeap<Integer> heap = new MinHeap<>(Integer::compare);
        List<Integer> values = new ArrayList<>();
        Random rnd = new Random(42);
        for (int i = 0; i < 1_000; i++) {
            int v = rnd.nextInt(500);
            values.add(v);
            heap.add(v);
        }
        Collections.sort(values);
        for (int expected : values) {
            assertEquals(expected, heap.poll());
        }
        assertTrue(heap.isEmpty());
    }

    @Test
    void emptyHeapThrows() {
        MinHeap<Integer> heap = new MinHeap<>(Integer::compare);
        assertThrows(NoSuchElementException.class, heap::poll);
    }
}
