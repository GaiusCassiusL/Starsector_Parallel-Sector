"""Generate the offline RC10 comparison from the aggregate CSV only."""
import csv
from html import escape
import math
import re
import sys
from pathlib import Path
from statistics import mean

source,target=map(Path,sys.argv[1:3])
audited=len(sys.argv)==4
accelerated=audited and source.name=="AcceleratedFPS.csv"
paced=audited and source.name=="PacedFPS.csv"
final=audited and source.name=="FinalFPS.csv"
fast=audited and source.name in ("FastFPS.csv","FinalFPS.csv")
fleet=audited and source.name=="FleetFPS.csv"
balanced=audited and source.name=="BalancedFPS.csv"
battle=audited and source.name=="CombatBatchFPS.csv"
release6=balanced or battle
stop=70 if battle else 165 if accelerated else 130
current=audited and (release6 or fleet or paced or fast or source.name=="ReleaseFPS.csv")
if len(sys.argv) not in (3,4): raise ValueError("Usage: report.py measurements.csv output.html [builds.csv]")
with source.open(encoding="utf-8") as stream:
    rows=list(csv.DictReader(stream))
names={"a":"No Parallel Sector","b":"Earlier campaign build","c":"Earlier mod hooks"}
if audited:
    with Path(sys.argv[3]).open(encoding="utf-8") as stream:
        builds=list(csv.DictReader(stream))
    profile="mod-experiment" if accelerated else "campaign"
    if current:profile="fleet" if fleet else "paced" if final else "fast" if fast else "next"
    prefix="rev-" if accelerated else "normal-"
    if current:prefix="r5-" if fleet else "r4-"
    if release6:
        profile="combat" if battle else "balanced"
        prefix="r6-battle-" if battle else "r6-"
    refs=[r["agent_sha256"] for r in builds if r["profile"]==profile]
    if len(set(refs))!=1 or not re.fullmatch("[0-9a-f]{64}",refs[0]):
        raise ValueError("Mixed or missing campaign build")
    if current:
        profiles={"a":"previous","o":"original","b":"next"}
        if fast:profiles={"h":"fast","o":"original"}
        if final:profiles={"p":"paced","o":"original"}
        if paced:
            profiles={"n":"next","o":"original","p":"paced"}
            if any(r["profile"]!="original" and r["agent_sha256"]!=refs[0] for r in builds):
                raise ValueError("Different agent versions in pacing comparison")
        if fleet:
            profiles={"a":"paced","o":"original","b":"fleet"}
            if any(r["profile"]=="paced" and r["agent_sha256"]!="860dd42cc4401590e924f14b1e7b4c0446968c54bf150b03dd4d816d7310cfac" for r in builds):
                raise ValueError("Unexpected 0.4.0 control")
        if balanced:
            profiles={"a":"paced","b":"balanced","o":"original"}
            if any(r["profile"]=="paced" and r["agent_sha256"]!="2492d3f5c3109d15367000d5aff81dbd22617859148962858f040ebab384670f" for r in builds):
                raise ValueError("Unexpected 0.5.0 control")
        if battle:profiles={"a":"original","b":"combat"}
        if any(not re.fullmatch(prefix+r"[a-z][1-9]\d*",r["trial"]) or r["profile"]!=profiles.get(r["trial"][len(prefix)]) for r in builds):
            raise ValueError("Unexpected release configuration")
        if len(set(r["harness_sha256"] for r in builds))!=1:
            raise ValueError("Different benchmark harnesses")
    elif any(r["profile"]!=("original" if r["trial"].startswith(prefix+"a") else profile) for r in builds):
        raise ValueError("Unexpected accelerated configuration")
    names={"a":"No Parallel Sector","b":"Early mod experiment" if accelerated else "0.3.0 campaign"}
    if current:names={"a":"No Parallel Sector","c":"0.3.0 campaign","b":"0.4.0 pack"}
    if paced:names={"a":"No Parallel Sector","c":"0.4.0 pack","b":"0.4.0 with pacing"}
    if fast:names={"a":"No Parallel Sector","b":"0.4.0 fast"}
    if final:names={"a":"No Parallel Sector","b":"0.4.0 paced"}
    if fleet:names={"a":"No Parallel Sector","c":"0.4.0 paced","b":"0.5.0 fleet"}
    if balanced:names={"a":"No Parallel Sector","c":"0.5.0 paced","b":"0.6.0 balanced"}
    if battle:names={"a":"No Parallel Sector","b":"0.6.0 combat"}
colors={"a":"#667489","b":"#007967","c":"#b84e17","d":"#6842a4"}
markers={"a":"circle","b":"square","c":"diamond","d":"triangle"}
trials={}
segments={}
for row in rows:
    key=row["trial"]
    if not re.fullmatch(prefix+r"[abconph][1-9]\d*" if audited else r"rate-[abc][1-9]\d*",key): raise ValueError(key)
    i,j=int(row["from_s"]),int(row["to_s"])
    if (i,j)==(10,stop):
        if key in trials or not battle and int(row["paused_samples"])!=0:raise ValueError("Check trial "+key)
        trials[key]=row
    elif j-i==10 and 10<=i<(160 if accelerated else stop):
        if (key,i) in segments:raise ValueError("Duplicate segment")
        segments[key,i]=row
    else: raise ValueError("Unexpected time range")
if audited and [r["trial"] for r in builds]!=list(trials): raise ValueError("Run IDs differ from audit")
def group(key):
    if battle:return key[len(prefix)]
    if final:return "b" if key[3]=="p" else "a"
    if fast:return "b" if key[3]=="h" else "a"
    if paced:return {"o":"a","n":"c","p":"b"}[key[3]]
    if current:return {"o":"a","a":"c","b":"b"}[key[3]]
    if audited:return "a" if key.startswith(prefix+"a") else "b"
    return "d" if key=="rate-c3" else key.split("-")[1][0]
if "rate-c3" in trials:names["d"]="0.2.0 mod hooks"
groups={g:[key for key in trials if group(key)==g] for g in names}
if not all(groups.values()): raise ValueError("Missing configuration")
def value(group,metric,i=None):
    return mean(float((trials[key] if i is None else segments[key,i])[metric]) for key in groups[group])
def point(group,x,y):
    if markers[group]=="circle":return f'<circle cx="{x}" cy="{y}" r="4.5"/>'
    if markers[group]=="square":return f'<rect x="{x-4.5}" y="{y-4.5}" width="9" height="9"/>'
    if markers[group]=="triangle":return f'<path d="M{x},{y-6}l5.5,10 -11,0z"/>'
    return f'<path d="M{x},{y-6}l6,6 -6,6 -6,-6z"/>'
def graph(metric,title,unit):
    steps=range(10,160 if accelerated else stop,10)
    values={g:[value(g,metric,i) for i in steps] for g in names}
    peak=max(v for line in values.values() for v in line)
    scale=next(d for d in (0.1,0.2,0.5,1,2,5,10,20,25,40,50,100,200,400,500,1000) if peak<=d*6)
    ceiling=scale*math.ceil(peak/scale)
    def y(v):return round(263-v/ceiling*226,2)
    def x(k):return round(60+(k+.5)*840/len(steps),2)
    out=[f'<svg role="img" viewBox="0 0 930 306" aria-label="{title} by ten-second window">',
        f'<text x="58" y="19">{title} · {unit}</text>']
    for j in range(round(ceiling/scale)+1):
        v=scale*j
        out.extend([f'<line x1="60" x2="900" y1="{y(v)}" y2="{y(v)}" stroke="#dbe1e8"/>',
                    f'<text x="46" y="{y(v)+5}" text-anchor="end">{v:g}</text>'])
    for k,i in enumerate(steps):
        out.append(f'<text x="{x(k)}" y="289" text-anchor="middle">{i+5 if accelerated else f"{i}–{i+10}"}</text>')
    for g,vs in values.items():
        pts=" ".join(f"{x(k)},{y(v)}" for k,v in enumerate(vs))
        out.append(f'<polyline points="{pts}" fill="none" stroke-width="2.7" stroke="{colors[g]}"/>')
        for k,v in enumerate(vs):
            out.append(f'<g fill="{colors[g]}" stroke="#fff" stroke-width="1.2"><title>{names[g]}, {steps[k]}–{steps[k]+10} s, {v:.2f} {unit}</title>{point(g,x(k),y(v))}</g>')
    return ''.join(out)+"</svg>"
def summary(g):
    v=value(g,"avg_fps")
    diff=(v/value("a","avg_fps")-1)*100
    desc=f"{diff:+.1f}% vs control" if g!="a" else "Control"
    count=len(groups[g])
    return f'<article style="--ink:{colors[g]}"><b>{names[g]}</b><div>{v:.1f} <small>FPS</small></div>{desc} · {count} run{"s" if count!=1 else ""}</article>'
def row_html(key,r):
    cols=[("avg_fps",2),("low_1",2),("low_0.1",2),("mean_ms",3),("p95_ms",2),("p99_ms",2),("max_ms",1),("main_cpu_ms",3),("over_50_ms",0)]
    return '<tr><th style="color:'+colors[group(key)]+'">'+key.split("-")[-1].upper()+'</th>'+''.join(
        f'<td>{float(r[name]):.{n}f}</td>' for name,n in cols)+'</tr>'
metrics=[("avg_fps","Average FPS","FPS"),("low_1","1% low","FPS"),("p99_ms","p99 time","ms"),
         ("main_cpu_ms","Main thread","ms per frame"),("max_ms","Longest frame","ms")]
css="""
:root{font:16px/1.5 system-ui,sans-serif;color:#142139;background:#f3f5f7}
body{max-width:1010px;margin:auto;padding:3vw}header{font-weight:650;letter-spacing:1.6px;color:#007967;font-size:14px}
h1{font-size:clamp(25px,4vw,42px);letter-spacing:-1.1px;margin:7px 0}h2{font-size:20px;margin:0 0 13px}
p{margin:8px 0 16px;color:#445268}section,article{background:white;border-radius:12px;padding:20px;margin:14px 0;border:1px solid #dbe1e8}
main{display:grid;grid-template-columns:repeat(auto-fit,minmax(216px,1fr));gap:12px}article{border-top:4px solid var(--ink);margin:0;padding:16px;font-size:14px}
b,article div{color:var(--ink)}article div{font-size:34px;font-weight:660;letter-spacing:-.8px}small{font-size:16px}
figure{display:none;margin:14px 0 0}input{position:absolute;opacity:0}label{display:inline-block;cursor:pointer;padding:6px 12px;border-radius:5px;margin:2px 1px;font-size:14px}
input:checked+label{background:#142139;color:white}input:focus-visible+label{outline:3px solid #c78025}
svg{width:100%;min-width:656px;display:block}svg text{font:14px system-ui;fill:#445268}
aside,figure{overflow-x:auto}table{border-collapse:collapse;width:100%;font-size:14px;white-space:nowrap;font-variant-numeric:tabular-nums}th,td{padding:9px;text-align:right;border-bottom:1px solid #e5e9ec}th:first-child{text-align:left}
figcaption,footer{font-size:14px;color:#445268}footer{margin:20px 0 26px}footer a{color:#007967}
@media print{label,input{display:none}figure{display:block!important;break-inside:avoid}article,table{break-inside:avoid}body{padding:0}}
"""
css+=''.join(f'#m{k}:checked~.plot{k}{{display:block}}' for k in range(len(metrics)))
controls=''.join(f'<input type="radio" id="m{k}" name="metric" {"checked" if k==0 else ""}><label for="m{k}">{title}</label>' for k,(_,title,_) in enumerate(metrics))
plots=''.join(f'<figure class="plot{k}">{graph(m,title,u)}<figcaption>Seconds since entering the campaign. Points average the same ten-second window across runs. Hover for values.</figcaption></figure>' for k,(m,title,u) in enumerate(metrics))
legend=" · ".join(f'<b style="color:{colors[g]}">{icon} {names[g]}</b>' for g,icon in zip(names,"●■◆▲"))
description="""<p>A is the control. B enables system-name and weather optimizations. B1 used an earlier build than B2. These runs predate weather lookahead. C1 and C2 add Roider and AoTD. C3 also avoids creating an iterator when the demand map is empty. It is a separate single observation.</p>"""
if audited and not accelerated:
    description=f"""<p>A omits Parallel Sector. The candidate enables campaign weather and system name comparison reuse with the same JAR in each run. Its SHA-256 starts with {refs[0][:12]}. Combat and mod hooks are off. Compare each adjacent pair in launch order and note the range between controls.</p>"""
if accelerated:
    description=f"""<p>A keeps the installed agents. B adds Parallel Sector with asynchronous weather, system names, market lists, Roider and AoTD hooks. All B trials use the same JAR with SHA-256 beginning {refs[0][:12]}. Look at the spread between controls before interpreting a difference. See the benchmark notes for stalls and late-run sensitivity.</p>"""
    plots=plots.replace("Seconds since entering the campaign.", "Midpoints of complete ten-second windows through 160 s. The summary and table also include the final five seconds.")
if current and not fast and not battle:
    delta=(value("b","avg_fps")/value("c","avg_fps")-1)*100
    description=f"""<p>The new profile averaged {delta:+.2f}% compared with 0.3.0. Both use the same weather and system name optimizations. The new profile also enables faction keys, system IDs, orbit dispatch, market lists, Roider and AoTD. All candidate runs used the same JAR with SHA-256 beginning {refs[0][:12]}. The O controls omit Parallel Sector. A uses the archived release and B uses 0.4.0.</p>"""
if paced:
    description=f"""<p>The pacing profile averaged {delta:+.2f}% compared with the same JAR with pacing off. P and N use build {refs[0][:12]}… and differ only in the optional one-millisecond wait guard for Fast Rendering. O omits Parallel Sector. The game used the same 240 FPS limit throughout. Run-to-run variation includes different stall timing.</p>"""
if fast:
    description=f"""<p>H adds the 0.4.0 fast profile with the optional 60 ms wait budget. O omits Parallel Sector. Both keep Fast Rendering, the other installed agents and the 240 FPS cap. Both H runs use the same JAR with SHA-256 beginning {refs[0][:12]}. This test measures the whole profile. The target wait length remains unchanged.</p>"""
if final:
    description=f"""<p>P uses the release JAR with paced.properties. O omits Parallel Sector. Both retain Fast Rendering, the rest of the agent chain and the 240 FPS cap. Both P trials use build {refs[0][:12]}…. The budget allows up to 20 one-millisecond active waits per second after repeated late sleeps. All campaign and pack options are enabled together. See the benchmark notes for earlier trials and the experimental 60 ms budget.</p>"""
if fleet:
    paired=mean(float(trials[key]["avg_fps"]) for key in ("r5-b1","r5-b2"))
    shift=(paired/value("c","avg_fps")-1)*100
    description=f"""<p>A1 and A2 use the archived 0.4.0 paced profile. B1 and B2 enable the 0.5.0 fleet worker alongside those optimizations. The average change across these pairs was {shift:+.2f}%. O1 and O2 omit Parallel Sector and bracket B3, a separate check of the whole profile. The top cards include all runs. All B trials use build {refs[0][:12]}… and keep the 240 FPS cap. The individual trials include long stalls and differ in how much time they spend waiting.</p>"""
if balanced:
    if len(groups["b"])!=3: raise ValueError("Expected three balanced runs")
    first,second,third=(key[len(prefix):].upper() for key in groups["b"])
    paired=mean(float(trials[key]["avg_fps"]) for key in groups["b"][:2])
    shift=(paired/value("c","avg_fps")-1)*100
    description=f"""<p>A1 and A2 use the archived paced build. {first} and {second} use the 0.6.0 balanced profile, a change of {shift:+.2f}% in the first two pairs. O1 and O2 omit Parallel Sector and bracket the additional {third} run. The cards include all seven runs. Build {refs[0][:12]}… includes a limiter change and campaign optimizations. The comparison measures their combined effect.</p>"""
if battle:
    plots=plots.replace("entering the campaign","starting combat")
    description=f"""<p>The same automated battle ran with the original game configuration and with the 0.6.0 combat profile, build {refs[0][:12]}…. Both sides deploy five Eagles, five Condors and five Hammerheads. Combat includes fighters and projectiles. The limiter, compact iterator and grid worker are enabled together, and the battle evolves differently on every run.</p>"""
description+="<p>CPU is the main thread per frame. The last column counts long frames. Lows invert the mean time of the slowest fraction of frames.</p>"
target.write_text(f"""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Parallel Sector | RC10 {"combat" if battle else "campaign"} timings</title><style>{css}</style><body>
<header>PARALLEL SECTOR  /  RC10  /  {"0.6.0" if release6 else "0.5.0" if fleet else "0.4.0" if current else "DEVELOPMENT" if accelerated else "0.3.0" if audited else "THROUGH 0.2.0"}</header><h1>{"Combat performance" if battle else "Normal-speed campaign performance" if balanced else "Campaign FPS with the fleet worker" if fleet else "Normal-speed campaign with the paced profile" if final else "Normal-speed campaign with the fast profile" if fast else "Normal-speed campaign and frame pacing" if paced else "Campaign at 2× speed" if accelerated else "Normal-speed campaign" if audited else "Historical campaign frame times"}</h1>
<p>{"Automated battle without gameplay mods." if battle else "One copied Nexerelin campaign with "+str(330 if current else 329)+" enabled mods."} Each run uses a fresh JVM and the same starting configuration. The timed window covers seconds 10–{stop}. JFR and validation are off.</p>
<main>{''.join(summary(g) for g in names)}</main>
<section><h2>How performance changed during play</h2><p>{legend}</p>
{controls}{plots}</section>
<section><h2>Individual runs in launch order</h2>
<aside><table><thead><tr><th>Run</th><th>FPS</th><th>1% low</th><th>0.1% low</th><th>Mean ms</th><th>p95 ms</th><th>p99 ms</th><th>Max ms</th><th>CPU ms</th><th>&gt;50 ms</th></tr></thead>
<tbody>{''.join(row_html(key,r) for key,r in trials.items())}</tbody></table></aside>
{description}</section>
<footer>Game loop intervals measured before render submission. The cards show the arithmetic mean of run averages. The graph shows mean per-window statistics, so short stalls can look less pronounced. Compare individual runs as well. These are CPU-side timings on one machine. Other packs and battles can behave differently. <a href="{escape(source.name)}">Aggregate CSV</a></footer></body></html>""",encoding="utf-8")
