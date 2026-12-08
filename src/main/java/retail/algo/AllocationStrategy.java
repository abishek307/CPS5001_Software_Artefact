package retail.algo;

/**
 * Strategy pattern: decides how a limited supply of ONE product is split between competing requests.
 * Contract: 0 <= result[i] <= need[i] and sum(result) <= supply.
 */
public interface AllocationStrategy {
    /**
     * @param supply    units available
     * @param need      units still required by each request
     * @param weight    multi-factor priority score of each request (higher = more important), > 0
     * @param createdAt creation time of each request (used by FCFS)
     */
    int[] allocate(int supply, int[] need, double[] weight, long[] createdAt);
    String name();

    /** Indices 0..n-1 ordered by the given key descending (ties by index) using our merge sort. */
    static Integer[] orderDescending(double[] key) {
        Integer[] idx = new Integer[key.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        Sorting.mergeSort(idx, (a, b) -> Double.compare(key[b], key[a]));
        return idx;
    }

    /** Greedy fill in the supplied order: serve each request fully until the supply runs out. */
    static int[] greedy(int supply, int[] need, Integer[] order) {
        int[] x = new int[need.length];
        int left = supply;
        for (int i : order) {
            if (left <= 0) break;
            int give = Math.min(left, need[i]);
            x[i] = give;
            left -= give;
        }
        return x;
    }
}
