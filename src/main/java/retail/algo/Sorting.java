package retail.algo;

import java.util.*;

/**
 * Hand-written sorting algorithms (no use of Arrays.sort / Collections.sort).
 * <ul>
 *   <li>mergeSort: stable, O(n log n) worst case, O(n) extra space. Default for ranking.</li>
 *   <li>quickSort: in place, O(n log n) expected, O(n^2) worst case (mitigated by random pivot,
 *       median-of-three-like insertion cut-off).</li>
 *   <li>insertionSort: O(n^2) worst, O(n) on nearly sorted data, used below a cut-off.</li>
 * </ul>
 */
public final class Sorting {
    private static final int CUTOFF = 16;
    private Sorting() { }

    public static <T> void insertionSort(T[] a, Comparator<? super T> c) { insertion(a, 0, a.length - 1, c); }

    private static <T> void insertion(T[] a, int lo, int hi, Comparator<? super T> c) {
        for (int i = lo + 1; i <= hi; i++) {
            T v = a[i];
            int j = i - 1;
            while (j >= lo && c.compare(a[j], v) > 0) { a[j + 1] = a[j]; j--; }
            a[j + 1] = v;
        }
    }

    /** Stable top-down merge sort. */
    public static <T> void mergeSort(T[] a, Comparator<? super T> c) {
        if (a.length < 2) return;
        T[] aux = a.clone();
        msort(a, aux, 0, a.length - 1, c);
    }

    private static <T> void msort(T[] a, T[] aux, int lo, int hi, Comparator<? super T> c) {
        if (hi - lo < CUTOFF) { insertion(a, lo, hi, c); return; }
        int mid = (lo + hi) >>> 1;
        msort(a, aux, lo, mid, c);
        msort(a, aux, mid + 1, hi, c);
        if (c.compare(a[mid], a[mid + 1]) <= 0) return;          // already ordered
        System.arraycopy(a, lo, aux, lo, hi - lo + 1);
        int i = lo, j = mid + 1;
        for (int k = lo; k <= hi; k++) {
            if (i > mid) a[k] = aux[j++];
            else if (j > hi) a[k] = aux[i++];
            else if (c.compare(aux[j], aux[i]) < 0) a[k] = aux[j++];
            else a[k] = aux[i++];
        }
    }

    /** In-place randomised quicksort (Hoare-style partition, insertion sort for small ranges). */
    public static <T> void quickSort(T[] a, Comparator<? super T> c) {
        qsort(a, 0, a.length - 1, c, new Random(12345));
    }

    private static <T> void qsort(T[] a, int lo, int hi, Comparator<? super T> c, Random rnd) {
        while (hi - lo >= CUTOFF) {
            T pivot = a[lo + rnd.nextInt(hi - lo + 1)];
            int i = lo, j = hi;
            while (i <= j) {
                while (c.compare(a[i], pivot) < 0) i++;
                while (c.compare(a[j], pivot) > 0) j--;
                if (i <= j) { T t = a[i]; a[i] = a[j]; a[j] = t; i++; j--; }
            }
            // recurse into the smaller part, loop on the larger => O(log n) stack depth
            if (j - lo < hi - i) { qsort(a, lo, j, c, rnd); lo = i; }
            else { qsort(a, i, hi, c, rnd); hi = j; }
        }
        insertion(a, lo, hi, c);
    }

    /** Convenience: returns a new list sorted with merge sort. */
    @SuppressWarnings("unchecked")
    public static <T> List<T> sorted(Collection<T> items, Comparator<? super T> c) {
        T[] arr = (T[]) items.toArray();
        mergeSort(arr, c);
        return new ArrayList<>(Arrays.asList(arr));
    }
}
