"""Reads results/*.csv, produces report/figures/*.png and prints the statistics quoted in the report."""
import pandas as pd, numpy as np, matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from scipy import stats
R="results/"; F="report/figures/"
plt.rcParams.update({"font.size":8,"axes.grid":True,"grid.alpha":.3,"figure.dpi":200})

def series(df, variant): 
    d=df[df.variant==variant].sort_values("size"); return d["size"].values.astype(float), d["mean"].values, d["ci95"].values
def slope(x,y):
    s,i,r,_,_=stats.linregress(np.log(x),np.log(y)); return s,r*r
def plot(ax, df, variants, labels=None, title="", ylabel="", err=True):
    for k,v in enumerate(variants):
        x,y,c=series(df,v); ax.errorbar(x,y,yerr=c if err else None,marker="o",ms=3,lw=1,capsize=2,label=(labels or variants)[k])
    ax.set_xscale("log"); ax.set_yscale("log"); ax.minorticks_off(); ax.set_title(title); ax.set_xlabel("n"); ax.set_ylabel(ylabel); ax.legend(fontsize=6)

e1=pd.read_csv(R+"e1.csv"); e2=pd.read_csv(R+"e2.csv"); e3=pd.read_csv(R+"e3.csv"); e4=pd.read_csv(R+"e4.csv")
e5=pd.read_csv(R+"e5.csv"); e6=pd.read_csv(R+"e6.csv"); e7=pd.read_csv(R+"e7.csv"); e8=pd.read_csv(R+"e8.csv")
q=pd.read_csv(R+"e4_quality.csv"); sq=pd.read_csv(R+"sim_quality.csv"); ss=pd.read_csv(R+"sim_seeds.csv"); sm=pd.read_csv(R+"sim.csv")

# Fig 1: data structure choices
fig,ax=plt.subplots(1,3,figsize=(9,2.7))
plot(ax[0],e1,["hashmap","binary_search","linear_scan"],["HashMap","binary search","linear scan"],"(a) Product lookup","ns per lookup")
plot(ax[1],e3,["indexed_heap","sorted_array","unsorted_array"],["indexed heap","sorted array","unsorted array"],"(b) Priority queue workload","ms")
plot(ax[2],e7,["treemap_index","full_scan"],["TreeMap level index","full scan"],"(c) Low-stock query","µs per query")
plt.tight_layout(); plt.savefig(F+"fig1_structures.png"); plt.close()

# Fig 2: sorting and allocation runtime
fig,ax=plt.subplots(1,2,figsize=(6.5,2.7))
e2r=e2.copy(); e2r["variant"]=e2r.variant.str.replace("_random","")
plot(ax[0],e2r,["merge_sort","quick_sort","java_timsort","insertion_sort"],["merge sort","quick sort","Arrays.sort","insertion sort"],"(a) Sorting random data","ms")
plot(ax[1],e4,["FCFS","PriorityGreedy","ValueDensity","WeightedFairShare"],title="(b) Allocation runtime",ylabel="ms")
plt.tight_layout(); plt.savefig(F+"fig2_algorithms.png"); plt.close()

# Fig 3: allocation quality
fig,ax=plt.subplots(1,4,figsize=(9,2.5))
for k,(col,t) in enumerate([("weighted_fill","Weighted fill rate"),("jain","Jain fairness"),("unserved","Requests receiving nothing"),("urgent_fulfilled","Top-20% urgent fully served")]):
    for s in q.strategy.unique():
        d=q[q.strategy==s]; ax[k].plot(d.scarcity,d[col],marker="o",ms=3,label=s)
    ax[k].set_title(t); ax[k].set_xlabel("supply / demand")
ax[0].legend(fontsize=5.5); plt.tight_layout(); plt.savefig(F+"fig3_quality.png"); plt.close()

# Fig 4: scalability + dynamics
fig,ax=plt.subplots(1,3,figsize=(9,2.7))
plot(ax[0],e5,["submit_requests","allocate_batch_fairshare","process_online_priority"],["submit","batch fair-share","online priority"],"(a) Request workload","ms"); ax[0].set_xlabel("requests")
plot(ax[1],e6,["surge_incremental","surge_full_refresh","delivery_product_index","delivery_scan_all_requests"],["surge: one product","surge: all requests","delivery: product index","delivery: scan all"],"(b) Dynamic events","µs per event"); ax[1].set_xlabel("open requests")
ing=e8[e8.variant=="ingest"]; ax[2].errorbar(ing["size"],ing["mean"],yerr=ing["ci95"],marker="o",ms=3,label="ingest")
for v in ["shortage_scan","consistent_stores","top10_products"]:
    d=e8[e8.variant==v]; ax[2].plot(d["size"],d["mean"],marker="o",ms=3,label=v)
ax[2].set_xscale("log"); ax[2].set_yscale("log"); ax[2].minorticks_off(); ax[2].set_title("(c) Demand analysis"); ax[2].set_xlabel("sales records"); ax[2].set_ylabel("ms"); ax[2].legend(fontsize=6)
plt.tight_layout(); plt.savefig(F+"fig4_scalability.png"); plt.close()

# Fig 5: simulation (paired differences vs FCFS)
fig,ax=plt.subplots(1,2,figsize=(6.5,2.7))
for cfg in ["FCFS","PriorityGreedy","ValueDensity","WeightedFairShare"]:
    d=sq[sq.config==cfg]; ax[0].plot(d.scarcity,d.lost_sales_pct,marker="o",ms=3,label=cfg)
ax[0].set_title("(a) Lost sales (mean of 10 seeds)"); ax[0].set_xlabel("supply / baseline demand"); ax[0].set_ylabel("% of demand"); ax[0].legend(fontsize=6)
print("\n== PAIRED simulation differences vs FCFS (lost sales, percentage points; 10 seeds)")
rows=[]
for cfg in ["PriorityGreedy","ValueDensity","WeightedFairShare","WeightedFairShare_noForecast"]:
    xs,ms,cs=[],[],[]
    for sc in sorted(ss.scarcity.unique()):
        a=ss[(ss.scarcity==sc)&(ss.config=="FCFS")].sort_values("seed").lost_pct.values
        b=ss[(ss.scarcity==sc)&(ss.config==cfg)].sort_values("seed").lost_pct.values
        diff=a-b; t=stats.ttest_rel(a,b); ci=stats.t.ppf(.975,9)*diff.std(ddof=1)/np.sqrt(10)
        xs.append(sc); ms.append(diff.mean()); cs.append(ci)
        print(f"{cfg:30s} scarcity {sc}: FCFS-{cfg} = {diff.mean():.3f} ±{ci:.3f} pp  ({100*diff.mean()/a.mean():.1f}% relative)  p={t.pvalue:.2g}")
    if cfg!="WeightedFairShare_noForecast": ax[1].errorbar(xs,ms,yerr=cs,marker="o",ms=3,capsize=2,label=cfg)
ax[1].axhline(0,color="k",lw=.7); ax[1].set_title("(b) Reduction in lost sales vs FCFS (paired, 95% CI)"); ax[1].set_xlabel("supply / baseline demand"); ax[1].set_ylabel("percentage points"); ax[1].legend(fontsize=6)
plt.tight_layout(); plt.savefig(F+"fig5_simulation.png"); plt.close()
# forecast ablation
a=ss[ss.config=="WeightedFairShare"].sort_values(["scarcity","seed"]).lost_pct.values; b=ss[ss.config=="WeightedFairShare_noForecast"].sort_values(["scarcity","seed"]).lost_pct.values
print("forecast ablation paired t-test p =",stats.ttest_rel(a,b).pvalue, " mean diff",(b-a).mean())

print("\n== log-log growth exponents (slope, R^2)")
def rep(df,v,label):
    x,y,_=series(df,v); s,r2=slope(x,y); print(f"{label:34s} slope={s:.2f} R2={r2:.3f}")
for v in ["hashmap","binary_search","linear_scan"]: rep(e1,v,"lookup "+v)
for v in ["merge_sort_random","quick_sort_random","java_timsort_random"]: rep(e2,v,"sort "+v)
for v in ["indexed_heap","sorted_array","unsorted_array"]:
    d=e3[(e3.variant==v)&(e3["size"]>=4000)&(e3["size"]<=64000)]; s,r2=slope(d["size"].values.astype(float),d["mean"].values); print(f"pq {v} (4k-64k)               slope={s:.2f} R2={r2:.3f}")
d=e3[(e3.variant=="indexed_heap")&(e3["size"]>=8000)]; s,r2=slope(d["size"].values.astype(float),d["mean"].values); print(f"pq indexed_heap 8k-1M              slope={s:.2f} R2={r2:.3f}")
for v in ["FCFS","PriorityGreedy","ValueDensity","WeightedFairShare"]:
    d=e4[(e4.variant==v)&(e4["size"]>=10000)]; s,r2=slope(d["size"].values.astype(float),d["mean"].values); print(f"alloc {v} (10k-1M)  slope={s:.2f} R2={r2:.3f}")
for v in ["submit_requests","allocate_batch_fairshare","process_online_priority"]:
    d=e5[(e5.variant==v)&(e5["size"]>=5000)]; s,r2=slope(d["size"].values.astype(float),d["mean"].values); print(f"e2e {v}      slope={s:.2f} R2={r2:.3f}")
for v in ["surge_incremental","surge_full_refresh","cancel_indexed_heap","cancel_plain_list","delivery_product_index","delivery_scan_all_requests"]: rep(e6,v,"event "+v)
for v in ["treemap_index","full_scan"]: rep(e7,v,"lowstock "+v)
rep(e8,"ingest","demand ingest"); rep(e8,"shortage_scan","demand shortage scan")
print("\nsim runtime vs records:"); x=sm["size"].values.astype(float); y=sm["mean"].values; print(sm[["size","mean","ci95"]].to_string(), "slope=%.2f"%slope(x,y)[0])
print("\n== Speed-ups at largest size")
for (df,a,b,l) in [(e1,"linear_scan","hashmap","lookup scan/hash"),(e1,"binary_search","hashmap","lookup bin/hash"),(e7,"full_scan","treemap_index","lowstock"),(e6,"surge_full_refresh","surge_incremental","surge"),(e6,"delivery_scan_all_requests","delivery_product_index","delivery")]:
    xa=df[df.variant==a].sort_values("size").iloc[-1]; xb=df[df.variant==b].sort_values("size").iloc[-1]; print(f"{l}: {xa['mean']/xb['mean']:.0f}x at n={int(xa['size'])}")
x=e3[(e3["size"]==64000)].set_index("variant")["mean"]; print("PQ 64k: heap",x["indexed_heap"],"sorted",x["sorted_array"],"unsorted",x["unsorted_array"])
print("\ne4 quality table:\n",q.to_string())
print("\nsim_quality:\n",sq.to_string())
