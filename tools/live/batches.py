"""Extract numerical worker results for the RC10 benchmark, excluding game identifiers."""
import argparse
import csv
from pathlib import Path
import re

def records(root,label):
    if not re.fullmatch(r"r6-(?:battle-)?[bs]\d+",label):
        raise ValueError("Expected a 0.6.0 candidate or validation label")
    battle="battle-" in label
    shadow="-s" in label
    folder=root/label
    log=(folder/"agent.log").read_text(encoding="utf-8")
    trial=(folder/"trial.log").read_text(encoding="utf-8")
    if "failed" in trial or "end "+("CombatState" if battle else "CampaignState") not in trial:
        raise ValueError("Incomplete simulation "+label)
    if re.search(r"Skipped|Skip unknown|disabled|mismatches=[1-9]|Startup skipped|Falling back",log):
        raise ValueError("Unexpected agent error "+label)
    def parse(key):
        line,=re.findall(r"\[Parallel Sector\] "+key+" (.+)",log)
        return {key:int(value) for key,value in re.findall(r"(\w+)=(\d+)",line)}
    name="Combat" if battle else "Orbit"
    data=parse(name+" batches")
    timer=parse("Limiter timer")
    demand=parse("Demand sources") if shadow and not battle else {}
    if data["hits"]<1 or data["mismatches"] or data["checked"]!=(data["hits"] if shadow else 0):
        raise ValueError("Inconsistent worker results "+label)
    if shadow and battle:
        if parse("Grid queries")["validated"]<1:raise ValueError("No grid validation")
    if shadow and not battle:
        if demand["validated"]<1 or not re.search("Direct market reads=[1-9]",log):
            raise ValueError("No market validation")
    def row(name,d):
        total=d["hits"]+d["late"]+d.get("changed",d.get("stale",0))
        if total==0 or d.get("eligible",total)!=total:raise ValueError("Missing probes")
        return [label,name,"shadow" if shadow else "live",d.get("issued",d.get("submitted")),d.get("finished",d.get("completed")),
                total,d["hits"],d["late"],d.get("changed",d.get("stale")),d["checked"],d["mismatches"],
                round(100*(total-d["late"])/total,2) if name!="Fleet" else "",
                round(100*d["hits"]/total,2),round(d["workerNs"]/1e6,4)]
    yield row(name,data)+[timer["waits"],timer["over6ms"],timer["multiMs"],demand.get("validated","")]
    if shadow and not battle:
        line,=re.findall(r"\[Parallel Sector\] Fleet search (submitted=.+)",log)
        fleets={k:int(v) for k,v in re.findall(r"(\w+)=(\d+)",line)}
        if fleets["checked"]!=fleets["hits"] or fleets["mismatches"]:raise ValueError("Fleet validation")
        yield row("Fleet",fleets)+["","","",""]

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("evidence",type=Path)
    parser.add_argument("output",type=Path)
    parser.add_argument("labels",nargs="+")
    args=parser.parse_args()
    rows=[row for label in args.labels for row in records(args.evidence,label)]
    with args.output.open("w",encoding="utf-8",newline="") as f:
        writer=csv.writer(f)
        writer.writerow("trial worker mode issued finished probes hits late changed checked mismatches ready_percent hit_percent kernel_elapsed_ms timer_waits timer_over_6ms timer_2_to_4ms demand_lists_checked".split())
        writer.writerows(rows)
    print("Validated",len(rows),"worker summaries")
