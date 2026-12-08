package retail.algo;

/**
 * Weighted max-min fair share ("water-filling") with demand caps.
 * <p>Find the water level L such that x_i = min(need_i, L * weight_i) and sum x_i = supply.
 * Requests are sorted by need_i / weight_i (the level at which request i becomes saturated). Walking
 * that order, a request that fits below the current level is fully served; the first one that does not
 * fit ends the walk, and all remaining requests share what is left in proportion to their weights.
 * Integer rounding uses the largest-remainder method so no unit is lost.
 * <p>Complexity: O(n log n) (dominated by the sort), O(n) extra space.
 * In the continuous model every request with positive weight receives a positive share (no starvation);
 * after integer rounding, a request whose proportional share is below one unit may still receive zero.
 */
public final class WeightedFairShareStrategy implements AllocationStrategy {
    @Override public int[] allocate(int supply, int[] need, double[] weight, long[] createdAt) {
        int n = need.length;
        int[] x = new int[n];
        if (n == 0 || supply <= 0) return x;
        double[] ratio = new double[n];
        double totalW = 0;
        for (int i = 0; i < n; i++) {
            double w = Math.max(weight[i], 1e-9);
            ratio[i] = need[i] / w;
            totalW += w;
        }
        Integer[] order = AllocationStrategy.orderDescending(negate(ratio));      // ascending ratio
        double left = supply;
        int k = 0;
        for (; k < n; k++) {
            int i = order[k];
            double w = Math.max(weight[i], 1e-9);
            if (ratio[i] * totalW <= left + 1e-9) {          // level high enough to saturate i
                x[i] = need[i];
                left -= need[i];
                totalW -= w;
            } else break;
        }
        if (k < n && left > 0) {
            int remaining = n - k;
            double[] frac = new double[remaining];
            int[] idx = new int[remaining];
            int given = 0;
            for (int m = 0; m < remaining; m++) {
                int i = order[k + m];
                double share = left * Math.max(weight[i], 1e-9) / totalW;
                int fl = (int) Math.floor(share);
                x[i] = Math.min(fl, need[i]);
                frac[m] = share - fl;
                idx[m] = i;
                given += x[i];
            }
            int leftover = (int) Math.round(left) - given;
            Integer[] byFrac = AllocationStrategy.orderDescending(frac);
            for (int m = 0; m < remaining && leftover > 0; m++) {
                int i = idx[byFrac[m]];
                if (x[i] < need[i]) { x[i]++; leftover--; }
            }
        }
        return x;
    }
    private static double[] negate(double[] a) {
        double[] r = new double[a.length];
        for (int i = 0; i < a.length; i++) r[i] = -a[i];
        return r;
    }
    @Override public String name() { return "WeightedFairShare"; }
}
