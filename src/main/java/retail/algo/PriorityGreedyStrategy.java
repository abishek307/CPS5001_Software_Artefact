package retail.algo;

/** Serve requests strictly in descending priority score until stock runs out. O(n log n). */
public final class PriorityGreedyStrategy implements AllocationStrategy {
    @Override public int[] allocate(int supply, int[] need, double[] weight, long[] createdAt) {
        return AllocationStrategy.greedy(supply, need, AllocationStrategy.orderDescending(weight));
    }
    @Override public String name() { return "PriorityGreedy"; }
}
