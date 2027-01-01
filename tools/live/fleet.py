"""Extract whole-run tactical worker totals without copying game or save identifiers."""
import argparse
import csv
from pathlib import Path
import re

fields="submitted completed pairs busy small unsupported late stale hits checked accepted excluded workerNs mismatches".split()

def collect(root,label):
    if not re.fullmatch(r"[a-z0-9_-]+",label):
        raise ValueError("Invalid label")
    trial=(root/label/"trial.log").read_text(encoding="utf-8")
    log=(root/label/"agent.log").read_text(encoding="utf-8")
    if "end CampaignState" not in trial or "failed" in trial:
        raise ValueError("Incomplete trial "+label)
    if "disabled" in log or "Skip" in log or not all("Verified com/fs/starfarer/campaign/"+s in log
            for s in ("ai/TacticalModule","BaseCampaignEntity")):
        raise ValueError("Missing or disabled transformation "+label)
    mode,=re.findall(r"Fleet search=(validate|parallel) ",log)
    summary,=re.findall(r"Fleet search (submitted=.*)",log)
    values={k:int(v) for k,v in re.findall(r"(\w+)=(\d+)",summary)}
    if values.keys()!=set(fields) or values["mismatches"] or values["hits"]<=0 or values["accepted"]<=0 or (
        values["hits"]>values["pairs"] or values["excluded"]>values["accepted"] or
        values["checked"]!=(values["hits"] if mode=="validate" else 0)):
        raise ValueError("Inconsistent fleet counts "+label)
    return [label,mode,*(values[k] for k in fields)]

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("evidence",type=Path)
    parser.add_argument("output",type=Path)
    parser.add_argument("labels",nargs="+")
    args=parser.parse_args()
    rows=[collect(args.evidence,label) for label in args.labels]
    with args.output.open("w",newline="",encoding="utf-8") as dst:
        writer=csv.writer(dst)
        writer.writerow(["trial","mode",*fields])
        writer.writerows(rows)
    print("Verified",len(rows),"fleet logs")
