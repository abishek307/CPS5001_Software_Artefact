# Builds CPS5001_Report.pdf and checks the word count (limit 2400 words).
import re, sys
from reportlab.lib.pagesizes import A4
from reportlab.lib.units import cm
from reportlab.lib import colors
from reportlab.lib.styles import ParagraphStyle
from reportlab.lib.enums import TA_JUSTIFY, TA_CENTER
from reportlab.platypus import SimpleDocTemplate, Paragraph, Spacer, Image, Table, TableStyle, KeepTogether
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from PIL import Image as PI
D="/usr/share/fonts/truetype/dejavu/"
pdfmetrics.registerFont(TTFont("S",D+"DejaVuSerif.ttf")); pdfmetrics.registerFont(TTFont("SB",D+"DejaVuSerif-Bold.ttf"))
pdfmetrics.registerFont(TTFont("SI",D+"DejaVuSerif-Italic.ttf")); pdfmetrics.registerFont(TTFont("SBI",D+"DejaVuSerif-BoldItalic.ttf"))
pdfmetrics.registerFont(TTFont("A",D+"DejaVuSans.ttf")); pdfmetrics.registerFont(TTFont("AB",D+"DejaVuSans-Bold.ttf"))
pdfmetrics.registerFontFamily("S",normal="S",bold="SB",italic="SI",boldItalic="SBI")
body=ParagraphStyle("b",fontName="S",fontSize=9,leading=12.2,alignment=TA_JUSTIFY,spaceAfter=4.5)
h1=ParagraphStyle("h1",keepWithNext=1,fontName="AB",fontSize=11.5,leading=14,spaceBefore=8,spaceAfter=4,textColor=colors.HexColor("#1F3A5F"))
cap=ParagraphStyle("c",fontName="SI",fontSize=7.8,leading=9.6,alignment=TA_CENTER,spaceAfter=7,textColor=colors.HexColor("#333333"))
cell=ParagraphStyle("t",fontName="A",fontSize=7.3,leading=8.8)
cellh=ParagraphStyle("th",fontName="AB",fontSize=7.3,leading=8.8,textColor=colors.white)
title=ParagraphStyle("ti",fontName="AB",fontSize=15,leading=18,alignment=TA_CENTER,textColor=colors.HexColor("#1F3A5F"),spaceAfter=3)
sub=ParagraphStyle("su",fontName="A",fontSize=9,leading=11,alignment=TA_CENTER,spaceAfter=2)
story=[]; words=[]
def count(t): words.append(len(re.sub(r"<[^>]+>"," ",t).replace("&amp;","&").split()))
def H(t): count(t); story.append(Paragraph(t,h1))
def P(t): count(t); story.append(Paragraph(t,body))
def fig(path,w,caption):
    iw,ih=PI.open(path).size; img=Image(path,width=w*cm,height=w*cm*ih/iw)
    count(caption); story.append(KeepTogether([img,Paragraph(caption,cap)]))
def table(rows,widths,caption=None):
    data=[[Paragraph(c,cellh) for c in rows[0]]]+[[Paragraph(c,cell) for c in r] for r in rows[1:]]
    for r in rows: [count(c) for c in r]
    t=Table(data,colWidths=[x*cm for x in widths],repeatRows=1)
    t.setStyle(TableStyle([("BACKGROUND",(0,0),(-1,0),colors.HexColor("#1F3A5F")),("GRID",(0,0),(-1,-1),.3,colors.grey),
        ("VALIGN",(0,0),(-1,-1),"TOP"),("ROWBACKGROUNDS",(0,1),(-1,-1),[colors.white,colors.HexColor("#F0F3F8")]),
        ("TOPPADDING",(0,0),(-1,-1),2),("BOTTOMPADDING",(0,0),(-1,-1),2)]))
    items=[t]
    if caption: count(caption); items.append(Paragraph(caption,cap))
    story.append(KeepTogether(items))
F="figures/"; U="../docs/diagrams/"

for t,s in [("Supermarket Distribution and Stock Optimisation System",title),("CPS5001 Data Structures and Algorithms: Assessment 2 Technical Report",sub),("Student: [name and ID]",sub)]:
    count(t); story.append(Paragraph(t,s))
story.append(Spacer(1,6))

H("1. Introduction and architecture")
P("The system manages distribution centres (DCs), stores, products, stock, suppliers and replenishment requests, and decides how scarce stock is allocated. Its guiding principle is that every operation should touch only the data it concerns, never the whole inventory. Secondary indexes make this possible, and an observer (<i>StockListener</i>) keeps them consistent after each stock change. The code has four layers: <i>model</i> (entities), <i>ds</i> (indexed heap, trie), <i>algo</i> (sorting, searching, top-k, allocation strategies) and <i>service</i> (inventory, requests, allocation engine, demand analyser, and a facade handling operational events). Figures 1, 2 and 4 show the design; PlantUML sources are in <i>docs/uml</i>.")
fig(U+"01-class-diagram.png",17.2,"Figure 1. Class diagram: inheritance (StockHolder), Strategy pattern (AllocationStrategy), observer (StockListener) and the service facade.")
fig(U+"02-sequence-replenishment.png",11.8,"Figure 2. Sequence: urgent request, prioritisation, allocation, shipment and delivery.")

H("2. Inventory and distribution network")
P("Stores, DCs, products, categories, suppliers, store requirements (reorder and target levels) and availability are explicit classes. <i>Store</i> and <i>DistributionCentre</i> extend the abstract <i>StockHolder</i>, which keeps a HashMap of stock plus a TreeMap from stock level to product codes. Table 1 summarises the structures. Choices follow operation frequency: lookups and stock updates dominate and must be O(1) or O(log n), while catalogue changes are rare and may cost more.")
table([["Structure","Supports","Cost","Rationale"],
["HashMap code to Product","Find by code","O(1)","Most frequent query; memory O(n)"],
["EnumMap category to LinkedHashSet","Products in category","O(k)","Eight fixed keys, no hashing needed"],
["Trie on names","Name-prefix search","O(L+k)","Independent of catalogue size"],
["Sorted code array + binary search","Code range or prefix","O(log n + k)","Rebuilt lazily after rare catalogue changes"],
["Inverted index product to (DC to qty), plus totals","DCs holding a product; availability","O(1) / O(d)","Avoids scanning every DC"],
["TreeMap level to set (per holder and per product)","Below a stock threshold","O(log n + k)","Range query without a scan; updates cost O(log n)"]],
[4.1,3.6,2.1,7.0],"Table 1. Inventory data structures and justification.")
P("Updates cost more with a TreeMap (O(log n)) than with a HashMap (O(1)), which I accept because threshold queries would otherwise scan every product. Each index adds O(1) entries per stock record, so memory stays linear; I did not profile heap usage. Removing a product costs O(h), where h is the number of locations holding it. Measured at one million products (Figure 3a), HashMap lookup took 31 ns, binary search 1.0 µs and a linear scan 1.3 ms. The TreeMap threshold query took 99 µs against 38.7 ms for a full scan (393 times faster).")

H("3. Stock replenishment requests")
P("A request holds the store, product, quantity, stock at creation, priority (1 to 5), creation time, expected daily demand and delivery deadline. First-come-first-served ignores urgency, so each request receives a score: <i>0.30·deadline + 0.30·cover + 0.15·priority + 0.15·demand + 0.10·aging</i>. Deadline urgency is 1/(1+hours left/24), cover urgency is 1/(1+stock/expected demand), demand pressure is d/(d+20), and aging grows to 1 after 72 hours so low-priority requests are not starved. The weights are tunable heuristics (<i>ScoringWeights</i>), not fitted values. Open requests sit in an <b>indexed max-heap</b>: a binary heap plus a HashMap from request ID to heap position. Insert, re-score, cancel and poll cost O(log n), against O(n) for locating an element in <i>java.util.PriorityQueue</i>. Rebuilding every priority as time passes uses bottom-up heapify in O(n).")
P("<i>RequestManager</i> registers requests, rejects duplicates for the same store and product, and can raise requests automatically from the store's low-stock index. <i>AllocationEngine</i> processes requests in two ways: online, polling the heap in priority order and sourcing from the nearest DCs with stock; or in batch per product, where a pluggable strategy splits the supply. Stock leaves the DC at allocation, travels as a <i>Shipment</i> (ETA from distance) and reaches the store on arrival. A request that cannot be fully served becomes PARTIAL, stays in the heap with a refreshed score as a backorder, and is retried when stock arrives. At 64,000 requests, a mixed insert/update/cancel/poll workload took 41 ms on the heap, 337 ms on a sorted array and 1,143 ms on an unsorted array (Figure 3b). Fitted growth exponents were 1.28, 1.90 and 2.00, consistent with O(n log n) and O(n<super>2</super>).")
fig(F+"fig1_structures.png",17.2,"Figure 3. Data-structure benchmarks (log-log; bars are 95% confidence intervals): (a) lookup, (b) priority queue, (c) low-stock query.")

H("4. Stock allocation and optimisation")
P("When requests for one product exceed supply, <i>AllocationStrategy</i> (Strategy pattern) decides the split from need, priority score and creation time. Four algorithms are implemented and compared. <b>FCFS</b> is the baseline. <b>PriorityGreedy</b> serves requests fully in descending score. <b>ValueDensity</b> is a fractional-knapsack greedy: it maximises the weighted fill rate Σ w<sub>i</sub>x<sub>i</sub>/need<sub>i</sub> by serving requests in descending w<sub>i</sub>/need<sub>i</sub>. Each unit has constant value, so an exchange argument proves it optimal for that objective; a randomised test confirms no other strategy beats it. <b>WeightedFairShare</b> is weighted max-min fairness with demand caps (water-filling): x<sub>i</sub> = min(need<sub>i</sub>, L·w<sub>i</sub>), with L found by sorting requests on need<sub>i</sub>/w<sub>i</sub> and saturating small ones first. Integer rounding uses largest remainders, so no unit is lost (Figure 4).")
fig(U+"03-activity-allocation.png",4.4,"Figure 4. Weighted fair-share (water-filling) activity diagram.")
P("<b>Worked example.</b> A DC has 500 units and five stores need 200, 100, 150, 180 and 120 (750 in total, priorities 0.90, 0.35, 0.60, 0.25, 0.80). FCFS gives [200, 100, 150, 50, 0]; PriorityGreedy and ValueDensity give [200, 30, 150, 0, 120]; WeightedFairShare gives [163, 63, 109, 45, 120]. Weighted fill is 0.66, 0.83, 0.83 and 0.78, and Jain's fairness index is 0.70, 0.71, 0.71 and 0.88. Only the fair share serves every store.")
P("<b>Complexity.</b> Each strategy is O(n log n) in the sort and O(n) in space. Allocating a product with k open requests and d DCs costs O(k log k + k·d) including nearest-first sourcing. Measured runtimes for 10<super>6</super> requests were 414 ms (FCFS), 374 ms (PriorityGreedy), 420 ms (ValueDensity) and 701 ms (fair share), with fitted exponents of 1.03 to 1.18 (Figure 5b). Fair share costs about 1.7 times more (two sorts plus rounding).")
P("<b>Quality.</b> Over 500 random instances per supply level (50 requests each), priority-aware strategies beat FCFS on weighted fill (Figure 6). At supply equal to 60% of demand, weighted fill was 0.60 (FCFS), 0.81 (PriorityGreedy), 0.85 (ValueDensity) and 0.80 (fair share). The fair share left no request unserved, against 39% (FCFS and PriorityGreedy) and 31% (ValueDensity). It also had the best fairness (Jain 0.83 against 0.60). The cost is urgency: the share of the top-20% urgent requests fully served was 0.65 for fair share but 1.00 for PriorityGreedy. No strategy dominates, so the choice is a business policy: fair share avoids stock-outs at many stores, while greedy protects the most urgent ones.")
P("<b>Sub-optimal cases.</b> The allocation is imperfect in several ways. (1) Supply is pooled across DCs, then sourced nearest-first, which is not a minimum-cost transportation solution, and a store may receive stock that arrives after its deadline. (2) Products are allocated independently, so truck capacity and cross-product trade-offs are ignored. (3) Scores are heuristic, and a wrong weight misranks requests. (4) Rounding can leave a request with a share below one unit with nothing. (5) Allocation is myopic: it does not hold stock back for a larger future surge.")

H("5. Product searching and ranking")
P("Sorting and searching are hand-written rather than library calls. <i>Sorting</i> provides a stable top-down merge sort (O(n log n) worst case, O(n) space), a randomised in-place quicksort (O(n log n) expected, recursing into the smaller half) and insertion sort (a cut-off for small ranges). <i>Searching</i> provides lowerBound, binary search and prefix-range search (O(log n)), and <i>TopK</i> uses a bounded min-heap in O(n log k). Highest-demand and ranked products use TopK or merge sort; stores with the greatest need are ranked with TopK over a per-store counter updated on every allocation. Merge sort is the default ranking because it is stable and has no bad case. On one million random doubles, my quicksort took 218 ms, merge sort 267 ms and <i>Arrays.sort</i> 280 ms, so the hand-written versions are competitive (Figure 5a). Insertion sort needed 72 ms for 10,000 items against about 1.4 ms for the others, so it is only used on small ranges.")
fig(F+"fig2_algorithms.png",12.2,"Figure 5. (a) Sorting random data; (b) allocation runtime against number of requests.")

H("6. Demand analysis")
P("<i>DemandAnalyser</i> ingests sales as a stream and keeps daily series per product, per store and per store-product pair in growable arrays, so each record costs O(1) amortised and queries never re-read raw records. It uses only aggregation, ranking and statistics, with no machine learning. <b>High and low demand:</b> TopK over product totals, O(P log k). <b>Consistently high stores:</b> frequency analysis of weekly rank, counting stores in the top quartile in at least 75% of weeks. <b>Periodic demand:</b> weekday index (mean per weekday over overall mean) plus lag-7 autocorrelation, flagged when r<sub>7</sub> &gt; 0.4 and the peak index &gt; 1.15. <b>Unusual demand:</b> z-score of the last three days against an earlier baseline, with a Poisson floor on the deviation. <b>Trend:</b> least-squares slope relative to the mean. <b>Shortages:</b> days of cover (stock over recent daily demand) for pairs that have sales, classed as STOCKOUT, CRITICAL (under 1 day) or WARNING.")
P("On simulated data with injected patterns, the analyser recovered the weekend peak (index 1.66, r<sub>7</sub> = 0.67), the surging products (z up to 19.8) and rising products (about +9% per day). Ingest is linear at roughly 0.35 µs per record (615,000 records in 215 ms). Ranking and store analyses stayed at 0.3 to 2.3 ms because they depend on the number of products and stores, not records. The shortage scan took 27 ms and grows with the number of active pairs (Figure 7c).")

H("7. Dynamic stock management")
P("<i>SupermarketSystem</i> handles each event locally. A <b>delivery</b> adds stock and re-allocates only that product. An <b>urgent request</b> is scored, inserted in O(log n) and allocated immediately. A <b>product becoming unavailable</b> is excluded from allocation and its requests stay on hold. A <b>DC stock-out</b> removes the DC from the inverted index automatically. A <b>cancellation</b> removes the request from the heap and all indexes in O(log n). <b>Stock given to another store</b> reduces the DC total, so competing requests see it at once. <b>A demand surge</b> re-scores only that product's requests. With 80,000 open requests (Figure 7b), a surge cost 34 µs against 17.2 ms for re-scoring everything (499 times faster). A delivery cost 456 µs with the product index against 5.0 ms when scanning all requests (11 times faster, with a wide interval). Cancellation was a flat 2.7 µs. A plain list was faster below about 40,000 requests (18 µs at 80,000), so the heap's benefit is asymptotic and it additionally preserves priority order.")
fig(F+"fig4_scalability.png",17.2,"Figure 7. Scalability: (a) end-to-end request processing, (b) dynamic events, (c) demand analysis.")

H("8. Evaluation")
P("<b>Method.</b> All benchmarks ran on one machine (JDK 21, single thread) with 4 to 6 warm-up runs, then 5 to 10 timed trials, reporting the mean and a 95% Student-t interval. Setup was excluded, tiny operations were batched, and growth exponents came from log-log regression. The harness is <i>retail.bench.Benchmark</i>, and <i>report/analyse.py</i> regenerates all figures and statistics. Sixteen self-written unit and property tests pass, including heap against a reference model, sorts against <i>Arrays.sort</i>, stock conservation across allocation and delivery, and index consistency against brute force.")
P("<b>Scalability.</b> End-to-end, 40,000 requests over 400 stores and 4,000 products were submitted in 65 ms and allocated in about 250 ms; fitted exponents were 0.73 to 0.95, close to linear, though intervals were wide because of garbage collection (Figure 7a). The indexed heap handled 10<super>6</super> operations in 2.1 s. A 60-day closed-loop simulation covering 1.15 million store-product-days took 1.6 s.")
P("<b>Strategy comparison under a realistic workload.</b> The simulation (40 stores, 150 products, 3 DCs, 60 days, a 10-day four-fold surge on five products unknown to suppliers) ran the same ten random seeds per strategy, so differences are paired. Suppliers delivered 50% to 90% of baseline demand. Against FCFS, WeightedFairShare reduced lost sales by 1.56 ± 0.21 percentage points at 50% supply (11% relative) and by 0.50 ± 0.15 points at 90% (24% relative), with p &lt; 10<super>-4</super> at every level (Figure 8). PriorityGreedy reduced lost sales by 5% to 7% and ValueDensity by 2% to 5%. Absolute gains are small because stores held buffer stock. Giving the score a demand forecast from the analyser changed nothing measurable (paired p = 0.30), so in this workload the adaptive forecast is not justified. Late shipments were high (20% to 51% of units) because backorders arrive after short deadlines when supply is scarce.")
fig(F+"fig3_quality.png",17.2,"Figure 6. Allocation quality against supply/demand ratio (500 random instances per point).")
fig(F+"fig5_simulation.png",12.2,"Figure 8. Closed-loop simulation: (a) lost sales; (b) paired reduction against FCFS.")
P("<b>Threats to validity.</b> Data are synthetic, results come from one machine and JVM, small timings show JIT and garbage-collection noise, and weights and thresholds were set by judgement, not tuned on held-out data.")

H("9. Professional practice, ethics and real-world operation")
P("<b>Version control.</b> Development follows feature branches (for example <i>feature/indexed-heap</i>, <i>feature/allocation-strategies</i>, <i>feature/demand-analysis</i>), merged into <i>main</i> by pull request after the tests pass, with descriptive commit messages and release tags per milestone. Commands are in <i>docs/GIT_WORKFLOW.md</i>. <b>Ethics.</b> Allocation decides which stores go short, so the fairness metric is reported openly and the policy choice (fair share against priority) is left to the business. The data hold no personal information and scores are explainable. Risks include bias towards high-volume stores through the demand term, and over-reliance on automation, so planners should be able to override allocations. <b>Real deployment.</b> A production version would add persistent storage, concurrency (events are product-local, so processing could be sharded by product), live point-of-sale feeds, truck capacity and cost-based DC selection, perishability, and calibration of the weights against service-level targets.")

H("10. Conclusion")
P("The system meets every requirement with index-backed structures, and measurement supports the main decisions: the indexed heap (41 ms against 337 ms and 1,143 ms at 64,000 requests), per-product and per-holder indexes (up to 499 times faster events) and an O(n log n) fair-share allocator that cut lost sales by 11% to 24% against FCFS. Key weaknesses are the heuristic weights, myopic allocation and the unproven value of demand forecasts.")

doc=SimpleDocTemplate("../CPS5001_Report.pdf",pagesize=A4,leftMargin=1.9*cm,rightMargin=1.9*cm,topMargin=1.6*cm,bottomMargin=1.6*cm,title="CPS5001 Technical Report",author="Student")
def foot(c,d):
    c.saveState(); c.setFont("A",7.5); c.setFillColor(colors.grey); c.drawCentredString(A4[0]/2,0.9*cm,"CPS5001 Supermarket Distribution and Stock Optimisation System  |  page %d"%d.page); c.restoreState()
doc.build(story,onFirstPage=foot,onLaterPages=foot)
print("TOTAL WORDS (all text incl. title, captions, tables):",sum(words))
