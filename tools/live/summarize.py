"""Create tables from local trial evidence. Supply a JDK 28 java executable."""
import argparse
import csv
import re
import subprocess
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("java")
parser.add_argument("evidence",type=Path)
parser.add_argument("out",type=Path)
parser.add_argument("labels",nargs="+")
args=parser.parse_args()
jar=Path(__file__).resolve().parents[2]/"dist/ParallelSector.jar"
args.out.mkdir(exist_ok=True,parents=True)
summary=[]
scripts=[]
for label in args.labels:
    directory=args.evidence/label
    trial=(directory/"trial.log").read_text(encoding="utf-8")
    marker=re.search(r"TRIAL (\d+) starting (CampaignState|CombatState)",trial)
    if not marker or "TRIAL " not in trial or "end "+marker[2] not in trial:
        raise ValueError("Incomplete trial "+label)
    campaign=marker[2]=="CampaignState"
    launch=float(marker[1])/1000
    command=[args.java,"-Dstdout.encoding=UTF-8","-jar",str(jar),str(directory/"session.jfr")]
    def run(*window):
        return subprocess.check_output(command+list(map(str,window)),encoding="utf-8",errors="replace")
    full=run()
    bounds=re.search(r"^([\d.]+) to ([\d.]+)  com.fs.starfarer.\w+."+marker[2]+"$",full,re.M)
    first,last=map(float,bounds.groups())
    if campaign:
        start=round(first+10,3)
        stop=start+60
    elif label=="pack":
        start,stop=162,242
    else:
        start,stop=12,54
    if not (first<=start<stop<=last):
        raise ValueError("Trial too short for requested interval "+label)
    report=run(start,stop)
    (directory/"window.txt").write_text(report,encoding="utf-8")
    def find(pattern):
        return re.search(pattern,report,re.M).groups()
    cycles,cycle_ms=find(r"GC cycles (\d+) \(([\d.]+) ms")
    heap,alloc=find(r"Max sampled GC heap (.+?) \| estimated allocations ([\d.]+)")
    n,=find(r"\((\d+) loop intervals\)")
    perf=find(r"Loop FPS ([\d.]+) \| 1% low ([\d.]+) \| 0.1% low ([\d.]+) \| mean ([\d.]+) ms \| p95 ([\d.]+) ms \| p99 ([\d.]+)")
    cpu=find(r"Loop thread ([\d.]+) CPU ms/interval \(([\d.]+)%")
    phases=re.findall(r"\b[a-zA-Z]+ ([\d.]+)",find(r"^Inclusive ms/interval (.+)$")[0])
    if len(phases)!=8: raise ValueError("Missing timing phase")
    weather=find(r"Weather (\d+) calls, (\d+) columns, ([\d.]+) ms/interval")
    gc=directory/"gc.log"
    pauses=["","",""]
    if gc.is_file():
        # Approximate clock alignment from the first post-start marker.
        seconds=launch-first
        events=re.findall(r"^\[([\d.]+)s\].* Pause .* ([\d.]+)ms$",gc.read_text(),re.M)
        values=[float(ms) for t,ms in events if start<=float(t)-seconds<=stop]
        pauses=[len(values),round(sum(values),4),max(values,default="")]
    summary.append([label,marker[2],start,round(stop,3),n,*perf,*cpu,*phases,*weather,alloc,heap,cycles,cycle_ms,*pauses])
    section=report.split("Campaign and combat scripts",1)[1].split("JFR thread CPU",1)[0]
    for row in section.splitlines()[1:]:
        match=re.match(r"^\s*([\d.]+)\s+(\d+)\s+([\d.]+)  (.+) ([^ ]+)$",row)
        if match:
            total,calls,peak,src,name=match.groups()
            scripts.append([label,name,src,total,calls,peak,round(float(total)/int(n),7)])
for filename,head,rows in [
    ("Live.csv","run state from_s to_s intervals avg_fps low_1 low_0.1 avg_ms p95_ms p99_ms cpu_ms cpu_pct render_ms campaign_or_base_ms combat_ms economy_ms location_ms fleet_ai_ms collision_ms script_ms weather_calls weather_cols weather_ms alloc_MiB_s peak_gc_heap gc_cycles concurrent_cycle_ms pause_events pauses_ms max_pause_ms",summary),
    ("Scripts.csv","run class source inclusive_ms calls max_ms ms_per_interval",scripts)]:
    with (args.out/filename).open("w",newline="",encoding="utf-8") as f:
        writer=csv.writer(f)
        writer.writerow(head.split())
        for row in rows:
            if len(row)!=len(head.split()): raise ValueError(row)
            writer.writerow(row)
    print(filename,len(rows))
