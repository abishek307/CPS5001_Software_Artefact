package retail.algo;

/**
 * Fractional-knapsack greedy. Objective: maximise sum_i weight_i * (x_i / need_i) with x_i <= need_i
 * and sum x_i <= supply. Each unit given to request i is worth weight_i / need_i, constant in x_i, so
 * serving requests in descending weight/need order is provably optimal for this objective (exchange
 * argument). It therefore acts as the theoretical upper bound for weighted fill-rate, at the price of
 * favouring small requests. O(n log n).
 */
public final class ValueDensityStrategy implements AllocationStrategy {
    @Override public int[] allocate(int supply, int[] need, double[] weight, long[] createdAt) {
        double[] density = new double[need.length];
        for (int i = 0; i < density.length; i++) density[i] = need[i] <= 0 ? 0 : weight[i] / need[i];
        return AllocationStrategy.greedy(supply, need, AllocationStrategy.orderDescending(density));
    }
    @Override public String name() { return "ValueDensity"; }
}
