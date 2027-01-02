"""Render audited, matched campaign and combat trials without external assets."""
from html import escape
from pathlib import Path
from statistics import mean
import csv
import re
import sys
from audit import LEGACY7

names={"original":"No agent","combined":"0.6.0 Combined","adaptive":"0.7.0 Adaptive",
       "sweep":"0.7.0 Sweep","combat":"0.6.0 Combat","balanced":"0.7.0 Balanced"}
names.update({"adaptive8":"0.8.0 Adaptive","sweep8":"0.8.0 Sweep"})
colors={"adaptive8":"#8ce6fc","sweep8":"#8ce6fc","original":"#efbd82","combined":"#adbaff","adaptive":"#6fe1c1","sweep":"#6fe1c1",
        "combat":"#adbaff","balanced":"#a3d9fe"}


def read(path):
    with path.open(encoding="utf-8-sig",newline="") as f:
        return list(csv.DictReader(f))


def chart(folder,label,title):
    data=read(folder/(label+"FPS.csv"))
    trials=read(folder/(label+"Audit.csv"))
    mapping={r["trial"]:r["profile"]+("8" if r["trial"].startswith("r8-") and
             r["agent_sha256"] not in ("",LEGACY7) else "") for r in trials}
    if len(trials)!=len(mapping) or set(mapping)!={r["trial"] for r in data}:raise ValueError(label)
    if len({r["harness_sha256"] for r in trials})!=1:raise ValueError("Mixed harnesses")
    if any(not re.fullmatch(r"r[78]-[a-z0-9-]+",t) for t in mapping):raise ValueError("Trial label")
    stop=max(int(r["to_s"]) for r in data)
    summary=[r for r in data if (int(r["from_s"]),int(r["to_s"]))==(10,stop)]
    if set(mapping)!={r["trial"] for r in summary} or len(mapping)!=len(summary):raise ValueError("Missing summary")
    groups={}
    for r in summary:groups.setdefault(mapping[r["trial"]],[]).append(r)
    def avg(rows,key):return mean(float(r[key]) for r in rows)
    control=next((p for p in ("adaptive","sweep") if p in groups and p+"8" in groups),"original")
    base=avg(groups[control],"avg_fps")
    result=[f"<section><p class=eyebrow>{len(summary)} runs • seconds 10–{stop}</p><h2>{escape(title)}</h2>",
            f"<table><thead><tr><th>Configuration<th>Runs<th>FPS<th>vs {names[control]}<th>1% low<th>CPU ms<th>Worst ms</tr></thead><tbody>"]
    for profile,group in sorted(groups.items(),key=lambda item: (not item[0].endswith("8"),item[0]!=control)):
        if profile not in names: raise ValueError(profile)
        value=avg(group,"avg_fps")
        delta="—" if profile==control else f"{(value/base-1)*100:+.1f}%"
        result.append(f"<tr><th style='color:{colors[profile]}'>{names[profile]}<td>{len(group)}<td>{value:.1f}<td>{delta}"
                      f"<td>{avg(group,'low_1'):.1f}<td>{avg(group,'main_cpu_ms'):.2f}"
                      f"<td>{max(float(r['max_ms']) for r in group):.1f}</tr>")
    result.append("</tbody></table><p>Each point shows ten seconds of play. Select a run below to show or hide its line.</p>")
    result.append(f"<svg viewBox='0 0 880 280' role='img' aria-label='{escape(title)} FPS over time'>")
    def x(t):return 50+795*(t-10)/(stop-10)
    def y(v):return 242-v*0.88
    for v in range(0,251,50):
        result.append(f"<path d='M50 {y(v)}H845' stroke='#30465b'/><text x='4' y='{y(v)+5}'>{v}</text>")
    for t in range(10,stop+1,20):
        result.append(f"<text x='{x(t)}' y='268' text-anchor='middle'>{t}s</text>")
    toggles=[]
    seen={}
    for t,p in mapping.items():
        idx=seen.get(p,0)
        seen[p]=idx+1
        stroke=colors[p]
        dots=[r for r in data if r["trial"]==t and int(r["to_s"])-int(r["from_s"])==10]
        if [int(r["from_s"]) for r in dots]!=list(range(10,stop-9,10)):raise ValueError("Gaps in "+t)
        points=" ".join(f"{x(int(r['from_s'])+5):.1f},{y(float(r['avg_fps'])):.1f}" for r in dots)
        dash=["none","7 5","2 4","11 4 2 4","12 3"][idx%5]
        result.append(f"<polyline id='{t}' stroke-width='2.7' fill='none' stroke='{stroke}' stroke-dasharray='{dash}' points='{points}'><title>{t}</title></polyline>")
        overall=next(r for r in summary if r["trial"]==t)
        toggles.append(f"<label style='color:{stroke}'><input type='checkbox' checked data-line='{t}'>{names[p]} · run {idx+1} · {float(overall['avg_fps']):.1f} FPS</label>")
    result.append("</svg><div>"+"".join(toggles)+"</div>")
    result.append(f"<p><a href='{label}FPS.csv'>Frame summaries</a> &nbsp; <a href='{label}Audit.csv'>Build and input checks</a></p></section>")
    return "".join(result)


if __name__=="__main__":
    target=Path(sys.argv[1])
    parts=[chart(target.parent,*item.split("=",1)) for item in sys.argv[2:]]
    if not parts:raise ValueError("Pass one or more report stems with titles")
    page="""<!doctype html><html lang=en><meta charset=utf-8>
<meta name=viewport content="width=device-width, initial-scale=1">
<title>Parallel Sector · Windows frame measurements</title>
<style>
body{background:#0b1623;color:#ebf2fb;font:16px/1.55 system-ui,sans-serif;margin:0}
main{margin:4rem auto;padding:0 4%;max-width:980px}h1{font-size:clamp(30px,5vw,52px);margin:0;line-height:1.14}
p{color:#b9c9de;max-width:79ch}.eyebrow{color:#70debf;text-transform:uppercase;letter-spacing:2px;font-size:.82rem}
section{padding:1rem 3%;margin:2rem 0;background:#112134;border:1px solid #2c435d;border-radius:12px;overflow:auto}
h2{margin:.2em 0 .75em}table{width:100%;border-collapse:collapse;font-variant-numeric:tabular-nums}
th,td{border-bottom:1px solid #30465b;text-align:right;padding:.6rem;white-space:nowrap}th:first-child{text-align:left}
svg{width:100%;min-width:560px}text{fill:#b9c9de;font-size:14px}div{display:flex;gap:1rem;flex-wrap:wrap}
input{accent-color:#6fe1c1;margin-right:.4rem}label{cursor:pointer;font-size:.89rem}a{color:#9edcff}
</style><main><p class=eyebrow>Parallel Sector · RC10 · Java 28 · Windows 11</p>
<h1>Frame times under load</h1>
<p>Each line represents a fresh game launch on the same PC at 1280 × 800, VSync off, with a 240 FPS cap.
Only direct measurements appear here. The control keeps the rest of the launcher chain for that workload.</p>
<p>FPS, the 1% low and main-thread CPU time per frame are arithmetic means of run summaries. The 1% low uses
the mean duration of the slowest 1% of intervals in each run. Worst ms is the longest single interval.
Small differences can fall within run-to-run variation. The lines show how warmup and stalls affect the comparison.</p>
"""+"".join(parts)+"""
</main><script>
for (const control of document.querySelectorAll('[data-line]')) control.onchange=()=>{
document.getElementById(control.dataset.line).style.display=control.checked?'':'none'
}
</script></html>"""
    target.write_text(page,encoding="utf-8",newline="\n")
