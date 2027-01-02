"""Produce an audit of observed worker output, without launcher or save paths."""
import argparse
import csv
from pathlib import Path
import re


def records(root,label):
    if not re.fullmatch(r"r[78]-[a-z0-9_-]+",label): raise ValueError(label)
    folder=root/label
    log=(folder/"agent.log").read_text(encoding="utf-8")
    trial=(folder/"trial.log").read_text(encoding="utf-8")
    if "failed" in trial or not re.search(r"end (CampaignState|CombatState) frames=",trial):
        raise ValueError("Incomplete workload "+label)
    if re.search(r"Skipped|Skip unknown|disabled|mismatches=[1-9]|Startup skipped|Falling back|mismatch\.",log):
        raise ValueError("Unexpected agent error "+label)
    battle="end CombatState" in trial
    services={"Orbit":"Orbit batches issued","Proximity":"Proximity hits","Fleet":"Fleet search submitted",
              "Market":"Market batches","Weather":"Weather lookahead issued",
              "Combat":"Combat batches issued","Sweep":"Sweep batches"}
    found={}
    for worker,marker in services.items():
        if battle!=(worker in ("Combat","Sweep")):continue
        lines=[line for line in log.splitlines() if line.startswith("[Parallel Sector] "+marker+"=")]
        if not lines:continue
        line,=lines
        d={key:int(value) for key,value in re.findall(r"(\w+)=(\d+)",line)}
        found[worker]=d
    if not found: raise ValueError("No worker statistics "+label)
    def counts(marker):
        lines=[s for s in log.splitlines() if s.startswith("[Parallel Sector] "+marker+"=")]
        if not lines:return {}
        line,=lines
        return {key:int(value) for key,value in re.findall(r"(\w+)=(\d+)",line)}
    rates=counts("Orbit rates hits")
    schedule=counts("Fleet schedule scheduled")
    grid=counts("Combat ordered")
    weather=counts("Weather calls")
    if rates and rates["checked"] not in (0,rates["hits"]):raise ValueError("Orbit rate checks")
    if schedule and schedule["claimed"]>schedule["scheduled"]:raise ValueError("Fleet forecast accounting")
    for worker,d in found.items():
        sent=d.get("issued",d.get("submitted",d.get("batches","")))
        completed=d.get("completed",d.get("finished",""))
        hits=d.get("hits",d.get("ready",0))
        late=d["late"]
        changed=d.get("changed",d.get("stale",0))
        checked=d.get("checked","")
        if worker=="Market" and hits+late!=sent:raise ValueError("Incomplete market accounting")
        if worker=="Combat" and hits!=d["queries"]+d["removals"]:raise ValueError("Incomplete grid accounting")
        if worker=="Combat" and checked:
            if checked!=hits+found.get("Sweep",{}).get("hits",0):raise ValueError("Grid checks")
        if worker in {"Proximity","Orbit","Fleet"} and checked and checked!=hits:
            raise ValueError("Shadow check count "+label+" "+worker)
        # Weather jobs can serve multiple strips. There is no 1:1 definition
        # of readiness. Fleet stale candidates fail matching before readiness.
        total=hits+changed+late
        timely=round(100*(hits+changed)/total,2) if total and worker not in {"Weather","Fleet"} else ""
        hit_rate=round(100*hits/total,2) if total and worker!="Weather" else ""
        yield [label,worker,sent,completed,hits,late,changed,checked,d.get("mismatches",""),
               timely,hit_rate,round(d["workerNs"]/1e6,3) if "workerNs" in d else "",
               d.get("hostile",""),d.get("rays",""),d.get("skipped",""),
               schedule.get("scheduled","") if worker=="Fleet" else "",
               schedule.get("claimed","") if worker=="Fleet" else "",
               rates.get("hits","") if worker=="Orbit" else "",
               rates.get("checked","") if worker=="Orbit" else "",
               grid.get("ordered","") if worker=="Combat" else "",
               grid.get("prefix","") if worker=="Combat" else "",
               weather.get("calls","") if worker=="Weather" else "",
               round(100*d["cells"]/weather["cells"],2) if worker=="Weather" and weather.get("cells") else ""]


if __name__=="__main__":
    cli=argparse.ArgumentParser()
    cli.add_argument("evidence",type=Path)
    cli.add_argument("output",type=Path)
    cli.add_argument("labels",nargs="+")
    args=cli.parse_args()
    if len(set(args.labels))!=len(args.labels):raise ValueError("Duplicate trial")
    rows=[r for label in args.labels for r in records(args.evidence,label)]
    with args.output.open("w",encoding="utf-8",newline="") as file:
        out=csv.writer(file)
        out.writerow("trial worker submitted completed hits late changed checked mismatches timely_percent hit_percent worker_ms hostile_pairs ray_count skipped scheduled claimed rates rate_checks ordered prefix weather_calls weather_cell_percent".split())
        out.writerows(rows)
    print("Checked",len(rows),"worker reports")
