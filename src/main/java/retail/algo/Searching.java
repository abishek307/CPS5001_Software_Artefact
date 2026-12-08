package retail.algo;

import java.util.List;
import java.util.function.Predicate;

/** Hand-written searching algorithms. */
public final class Searching {
    private Searching() { }

    /** O(n) scan; the baseline used in the benchmarks. */
    public static <T> int linearSearch(List<T> list, Predicate<T> p) {
        for (int i = 0; i < list.size(); i++) if (p.test(list.get(i))) return i;
        return -1;
    }

    /** Index of the first element >= key in a sorted String array (== length if none). O(log n). */
    public static int lowerBound(String[] sorted, String key) {
        int lo = 0, hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid].compareTo(key) < 0) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** Index of key in a sorted array or -1. O(log n). */
    public static int binarySearch(String[] sorted, String key) {
        int i = lowerBound(sorted, key);
        return (i < sorted.length && sorted[i].equals(key)) ? i : -1;
    }

    /** All entries with the given prefix from a sorted array: two binary searches + a range scan. */
    public static List<String> prefixRange(String[] sorted, String prefix) {
        int from = lowerBound(sorted, prefix);
        int to = lowerBound(sorted, prefix + Character.MAX_VALUE);
        return java.util.Arrays.asList(sorted).subList(from, to);
    }

    /** Index of the first value >= key in a sorted int array. O(log n). */
    public static int lowerBound(int[] sorted, int key) {
        int lo = 0, hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid] < key) lo = mid + 1; else hi = mid;
        }
        return lo;
    }
}
