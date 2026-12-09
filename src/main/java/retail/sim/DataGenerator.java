package retail.sim;

import retail.model.*;
import retail.service.SupermarketSystem;

import java.util.*;

/** Reproducible (seeded) generator for the distribution network, sales history and request workloads. */
public final class DataGenerator {
    private static final String[] ADJ = {"Fresh", "Organic", "Value", "Premium", "Classic", "Family", "Free-range", "Everyday"};
    private static final EnumMap<Category, String[]> NOUNS = new EnumMap<>(Category.class);
    static {
        NOUNS.put(Category.DAIRY, new String[]{"Milk", "Yoghurt", "Cheddar", "Butter", "Cream"});
        NOUNS.put(Category.BAKERY, new String[]{"Bread", "Bagels", "Croissants", "Rolls", "Muffins"});
        NOUNS.put(Category.PRODUCE, new String[]{"Apples", "Bananas", "Tomatoes", "Spinach", "Carrots"});
        NOUNS.put(Category.MEAT, new String[]{"Chicken", "Beef Mince", "Sausages", "Lamb", "Bacon"});
        NOUNS.put(Category.FROZEN, new String[]{"Peas", "Pizza", "Ice Cream", "Fish Fingers", "Chips"});
        NOUNS.put(Category.BEVERAGES, new String[]{"Cola", "Orange Juice", "Water", "Tea", "Coffee"});
        NOUNS.put(Category.HOUSEHOLD, new String[]{"Detergent", "Tissues", "Bin Bags", "Soap", "Sponges"});
        NOUNS.put(Category.SNACKS, new String[]{"Crisps", "Biscuits", "Nuts", "Chocolate", "Popcorn"});
    }

    private DataGenerator() { }

    /** Builds a network with the given sizes. Product codes are P00001..; stores S0001..; DCs DC01.. */
    public static SupermarketSystem buildNetwork(int dcs, int stores, int products, int suppliers, long seed) {
        Random rnd = new Random(seed);
        SupermarketSystem sys = new SupermarketSystem();
        for (int i = 1; i <= suppliers; i++) sys.inventory.addSupplier(new Supplier("SUP" + i, "Supplier " + i, 1 + rnd.nextInt(5)));
        Category[] cats = Category.values();
        for (int i = 1; i <= products; i++) {
            Category c = cats[rnd.nextInt(cats.length)];
            String[] nouns = NOUNS.get(c);
            String name = ADJ[rnd.nextInt(ADJ.length)] + " " + nouns[rnd.nextInt(nouns.length)] + " " + i;
            sys.inventory.addProduct(new Product(String.format("P%05d", i), name, c,
                    sys.inventory.getSupplier("SUP" + (1 + rnd.nextInt(suppliers))), 0.5 + rnd.nextDouble() * 9.5));
        }
        for (int d = 1; d <= dcs; d++) {
            DistributionCentre dc = new DistributionCentre(String.format("DC%02d", d), "Distribution Centre " + d,
                    rnd.nextDouble() * 400, rnd.nextDouble() * 400);
            sys.inventory.addDistributionCentre(dc);
            for (int p = 1; p <= products; p++)
                if (rnd.nextDouble() < 0.6) dc.setStock(String.format("P%05d", p), 200 + (int) (Math.exp(rnd.nextGaussian() * 0.7) * 1500));
        }
        for (int s = 1; s <= stores; s++) {
            Store st = new Store(String.format("S%04d", s), "Store " + s, rnd.nextDouble() * 400, rnd.nextDouble() * 400, 30, 120);
            sys.inventory.addStore(st);
            for (int p = 1; p <= products; p++)
                if (rnd.nextDouble() < 0.5) st.setStock(String.format("P%05d", p), rnd.nextInt(100));
        }
        return sys;
    }

    /**
     * Simulated daily sales: Zipf-like product popularity, lognormal store size, weekly seasonality for
     * beverages (weekend peak) and bakery (Saturday peak), a few consistently large stores, a few
     * products with a rising trend and a few products with a sudden surge in the final 3 days.
     * Only a subset (pairsPerStore) of products is sold at each store.
     */
    public static List<SaleRecord> generateSales(SupermarketSystem sys, int days, int pairsPerStore, long seed) {
        Random rnd = new Random(seed);
        List<Product> prods = new ArrayList<>(sys.inventory.allProducts());
        prods.sort(Comparator.comparing(Product::getCode));
        int np = prods.size();
        double[] pop = new double[np];
        for (int i = 0; i < np; i++) pop[i] = 40.0 / Math.pow(1 + rnd.nextInt(np), 0.8);       // Zipf-like
        Set<Integer> surge = new HashSet<>(), rising = new HashSet<>();
        for (int k = 0; k < Math.min(3, np); k++) surge.add(rnd.nextInt(np));
        for (int k = 0; k < Math.min(5, np); k++) rising.add(rnd.nextInt(np));
        List<Store> stores = new ArrayList<>(sys.inventory.stores());
        stores.sort(Comparator.comparing(Store::getId));
        Set<Integer> bigStores = new HashSet<>();
        for (int k = 0; k < Math.max(1, stores.size() / 10); k++) bigStores.add(rnd.nextInt(stores.size()));
        List<SaleRecord> out = new ArrayList<>();
        for (int si = 0; si < stores.size(); si++) {
            double scale = Math.exp(rnd.nextGaussian() * 0.3) * (bigStores.contains(si) ? 2.5 : 1.0);
            int[] chosen = new int[Math.min(pairsPerStore, np)];
            for (int k = 0; k < chosen.length; k++) chosen[k] = rnd.nextInt(np);
            for (int day = 0; day < days; day++) {
                for (int pi : chosen) {
                    Product p = prods.get(pi);
                    double lambda = pop[pi] * scale / 4.0;
                    int wd = day % 7;
                    if (p.getCategory() == Category.BEVERAGES && (wd == 5 || wd == 6)) lambda *= 1.8;
                    if (p.getCategory() == Category.BAKERY && wd == 5) lambda *= 1.6;
                    if (rising.contains(pi)) lambda *= 1.0 + 0.04 * day;
                    if (surge.contains(pi) && day >= days - 3) lambda *= 4.0;
                    int q = poisson(rnd, lambda);
                    if (q > 0) out.add(new SaleRecord(day, st(stores, si), p.getCode(), q));
                }
            }
        }
        return out;
    }
    private static String st(List<Store> stores, int i) { return stores.get(i).getId(); }

    public static int poissonPublic(Random rnd, double lambda) { return poisson(rnd, lambda); }

    static int poisson(Random rnd, double lambda) {
        if (lambda <= 0) return 0;
        if (lambda > 30) return Math.max(0, (int) Math.round(lambda + Math.sqrt(lambda) * rnd.nextGaussian()));
        double L = Math.exp(-lambda), p = 1; int k = 0;
        do { k++; p *= rnd.nextDouble(); } while (p > L);
        return k - 1;
    }

    /** Random request workload for benchmarks: n open requests over random (store, product) pairs. */
    public static int submitRandomRequests(SupermarketSystem sys, int n, long seed) {
        Random rnd = new Random(seed);
        List<Store> stores = new ArrayList<>(sys.inventory.stores());
        stores.sort(Comparator.comparing(Store::getId));
        List<Product> prods = new ArrayList<>(sys.inventory.allProducts());
        prods.sort(Comparator.comparing(Product::getCode));
        int made = 0, attempts = 0;
        while (made < n && attempts < n * 20) {
            attempts++;
            Store s = stores.get(rnd.nextInt(stores.size()));
            Product p = prods.get(rnd.nextInt(prods.size()));
            long now = sys.now();
            int qty = 20 + rnd.nextInt(180);
            double exp = 1 + rnd.nextDouble() * 30;
            long deadline = now + (6 + rnd.nextInt(66)) * 60L;
            if (sys.requests.submit(s.getId(), p.getCode(), qty, 1 + rnd.nextInt(5), exp, deadline, now - rnd.nextInt(600)) != null) made++;
        }
        return made;
    }
}
