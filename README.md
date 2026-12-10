# Supermarket Distribution and Stock Optimisation System (CPS5001, Assessment 2)

Java 21, no external libraries. ~2,500 lines in `src/main/java/retail`.

## Build and run (command line)
```
mkdir -p out && javac -d out $(find src -name '*.java')
java -cp out retail.app.Main            # demonstration of every requirement area
java -cp out retail.test.SelfTests      # 16 unit/property tests
java -Xmx4g -cp out retail.bench.Benchmark e1 e2 e3 e4 e5 e6 e7 e8 sim   # writes results/*.csv
python3 report/analyse.py               # figures + statistics (needs pandas, numpy, scipy, matplotlib)
```
IntelliJ: open the folder, mark `src/main/java` as Sources Root, run `retail.app.Main`.
(Optional: port `SelfTests` to JUnit 5; each `static void` test is a plain assertion block.)

## Packages
| Package | Contents |
|---|---|
| `retail.model` | Product, Supplier, Category, StockHolder (abstract) -> Store, DistributionCentre, ReplenishmentRequest, Shipment, SaleRecord |
| `retail.ds` | IndexedMaxHeap (priority queue with O(log n) update/remove), Trie |
| `retail.algo` | Sorting (merge/quick/insertion), Searching (binary search, lowerBound, prefixRange), TopK, AllocationStrategy + 4 strategies, AllocationMetrics |
| `retail.service` | InventoryService, RequestManager, AllocationEngine, DemandAnalyser, SupermarketSystem (facade / dynamic events) |
| `retail.sim` | DataGenerator (seeded), Simulation (multi-day closed loop) |
| `retail.bench` | Benchmark harness (warm-up, trials, 95% CI) |
| `retail.test` | SelfTests |

## Documentation
| Path | Contents |
|---|---|
| `docs/uml_diagrams/` | UML diagrams as draw.io sources with PNG exports: class, sequence, activity, architecture |
| `results/*.csv` | Raw benchmark data (experiments e1 to e8 and the simulation) |
| `report/analyse.py`, `report/build_report.py` | Scripts that build the figures and statistics |
| `report/figures/` | Report figures (data structures, algorithms, quality, scalability, simulation) |
| `report/stats.txt` | Statistical results used in the report |
