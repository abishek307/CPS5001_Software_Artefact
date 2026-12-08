package retail.algo;

/** Baseline: first-come-first-served. O(n log n) for the sort by creation time. */
public final class FcfsStrategy implements AllocationStrategy {
    @Override public int[] allocate(int supply, int[] need, double[] weight, long[] createdAt) {
        double[] key = new double[need.length];
        for (int i = 0; i < key.length; i++) key[i] = -createdAt[i];     // earlier = larger key
        return AllocationStrategy.greedy(supply, need, AllocationStrategy.orderDescending(key));
    }
    @Override public String name() { return "FCFS"; }
}
