package retail.algo;

/**
 * Quality measures for one allocation round.
 * <ul>
 *  <li>fillRate: units given / units requested.</li>
 *  <li>weightedFill: sum w_i x_i/need_i / sum w_i (priority-aware service level).</li>
 *  <li>jain: Jain's fairness index over x_i/need_i, 1 = perfectly even, 1/n = one request gets everything.</li>
 *  <li>unserved: fraction of requests that received nothing (stock-out risk).</li>
 *  <li>urgentFulfilled: fraction of the top-20% priority requests that were fully satisfied.</li>
 * </ul>
 */
public record AllocationMetrics(double fillRate, double weightedFill, double jain,
                                double unserved, double urgentFulfilled) {
    public static AllocationMetrics of(int[] x, int[] need, double[] w) {
        int n = need.length;
        if (n == 0) return new AllocationMetrics(1, 1, 1, 0, 1);
        double given = 0, asked = 0, wf = 0, wsum = 0, s1 = 0, s2 = 0;
        int unserved = 0;
        for (int i = 0; i < n; i++) {
            double frac = need[i] == 0 ? 1 : (double) x[i] / need[i];
            given += x[i]; asked += need[i];
            wf += w[i] * frac; wsum += w[i];
            s1 += frac; s2 += frac * frac;
            if (x[i] == 0 && need[i] > 0) unserved++;
        }
        double jain = s2 == 0 ? 1 : (s1 * s1) / (n * s2);
        Integer[] order = AllocationStrategy.orderDescending(w);
        int top = Math.max(1, (int) Math.ceil(n * 0.2)), full = 0;
        for (int k = 0; k < top; k++) if (x[order[k]] >= need[order[k]]) full++;
        return new AllocationMetrics(asked == 0 ? 1 : given / asked, wsum == 0 ? 1 : wf / wsum,
                jain, (double) unserved / n, (double) full / top);
    }
}
