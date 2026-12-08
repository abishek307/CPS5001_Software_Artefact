package retail.algo;

import java.util.*;

/**
 * Selects the k largest items with a bounded min-heap in O(n log k) time and O(k) space, which beats
 * sorting everything (O(n log n)) when k is much smaller than n ("top 10 products").
 */
public final class TopK {
    private TopK() { }

    @SuppressWarnings("unchecked")
    public static <T> List<T> largest(Iterable<T> items, int k, Comparator<? super T> cmp) {
        if (k <= 0) return new ArrayList<>();
        T[] heap = (T[]) new Object[k];
        int size = 0;
        for (T item : items) {
            if (size < k) { heap[size] = item; siftUp(heap, size, cmp); size++; }
            else if (cmp.compare(item, heap[0]) > 0) { heap[0] = item; siftDown(heap, size, 0, cmp); }
        }
        T[] out = Arrays.copyOf(heap, size);
        Sorting.mergeSort(out, cmp.reversed());           // descending
        return new ArrayList<>(Arrays.asList(out));
    }

    /** The k smallest items, ascending. */
    public static <T> List<T> smallest(Iterable<T> items, int k, Comparator<? super T> cmp) {
        return largest(items, k, cmp.reversed());
    }

    private static <T> void siftUp(T[] h, int i, Comparator<? super T> c) {
        T v = h[i];
        while (i > 0) {
            int p = (i - 1) >>> 1;
            if (c.compare(v, h[p]) >= 0) break;
            h[i] = h[p]; i = p;
        }
        h[i] = v;
    }
    private static <T> void siftDown(T[] h, int size, int i, Comparator<? super T> c) {
        T v = h[i];
        while (true) {
            int l = 2 * i + 1;
            if (l >= size) break;
            int r = l + 1;
            int m = (r < size && c.compare(h[r], h[l]) < 0) ? r : l;
            if (c.compare(h[m], v) >= 0) break;
            h[i] = h[m]; i = m;
        }
        h[i] = v;
    }
}
