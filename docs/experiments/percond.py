import sys, math
import pandas as pd, numpy as np
csv = sys.argv[1]
rows=[]
for ln in open(csv,encoding="utf-8"):
    p=ln.rstrip("\n").split(",")
    if len(p)==11 and p[0].startswith("s") and p[1].isdigit():
        rows.append(dict(snap=p[0],line=int(p[1]),cond=p[3],app=int(p[4]),a8=int(p[5])))
d=pd.DataFrame(rows)
d["y_app"]=d.app.isin([7,9]).astype(int); d["y_a8"]=d.a8.isin([7,9]).astype(int)
print(f"{'cond':10s} {'卦':>3s} {'爻':>4s} {'app阳比':>7s} {'a8阳比':>7s} {'rho1_app':>9s} {'rho1_a8':>8s} {'se':>5s} {'冻结卦':>6s}")
for cond,x in d.groupby("cond"):
    m_app=x.y_app.mean(); m_a8=x.y_a8.mean()   # 全局均值，避免小样本偏差
    num_a=den_a=num_8=den_8=0.0; pairs=0; frozen=0
    for _,s in x.groupby("snap"):
        s=s.sort_values("line")
        va=s.y_app.values.astype(float); v8=s.y_a8.values.astype(float)
        if v8.std()==0: frozen+=1
        for i in range(1,len(va)):
            num_a+=(va[i]-m_app)*(va[i-1]-m_app); den_a+=(va[i]-m_app)**2
            num_8+=(v8[i]-m_a8)*(v8[i-1]-m_a8); den_8+=(v8[i]-m_a8)**2
        pairs+=len(va)-1
    se=1/math.sqrt(pairs) if pairs else float("nan")
    print(f"{cond:10s} {x.snap.nunique():3d} {len(x):4d} {m_app:7.3f} {m_a8:7.3f} "
          f"{num_a/den_a if den_a else float('nan'):9.3f} {num_8/den_8 if den_8 else float('nan'):8.3f} {se:5.2f} {frozen:6d}")
