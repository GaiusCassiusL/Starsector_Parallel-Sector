"""Compare wall times at consecutive game loop markers, with JFR disabled."""
from pathlib import Path
import argparse
import csv
import math
import re

def metrics(points):
    durations=sorted(p[1] for p in points)
    n=len(durations)
    if n<2: raise ValueError("Window too short")
    def low(frac):
        k=math.ceil(n*frac)
        return 1e9*k/sum(durations[-k:])
    total=sum(durations)
    cpu=sum(p[2] for p in points) if all(p[2]>=0 for p in points) else -1
    return [n,round(n*1e9/total,3),round(low(.01),3),round(low(.001),3),round(total/n/1e6,5),
            round(durations[math.ceil(n*.95)-1]/1e6,5),round(durations[math.ceil(n*.99)-1]/1e6,5),
            round(durations[-1]/1e6,5),round(cpu/n/1e6,5) if cpu>=0 else "",
            sum(v>16_666_667 for v in durations),sum(v>50_000_000 for v in durations)]

def read_gc(path):
    """Observed pauses and completed Shenandoah cycles by JVM uptime."""
    if not path.exists(): return []
    out=[]
    for line in path.read_text(encoding="utf-8",errors="replace").splitlines():
        match=re.match(r"\[([\d.]+)s\] GC\(\d+\) (.+?) ([\d.]+)ms$",line)
        if not match: continue
        t,kind,elapsed=match.groups()
        if kind.startswith("Pause "):
            out.append((float(t),float(elapsed),None,None))
        elif values:=re.search(r"(\d+)M->(\d+)M\(\d+M\)",kind):
            out.append((float(t),None,int(values[1]),int(values[2])))
    return out

def memory(events,start,end):
    if not events: return [""]*6
    window=[e for e in events if start<=e[0]<end]
    pauses=[e[1] for e in window if e[1] is not None]
    cycles=[e for e in window if e[2] is not None]
    return [len(pauses), round(sum(pauses),4), max(pauses,default=0), len(cycles),
            max((e[2] for e in cycles),default=""),max((e[3] for e in cycles),default="")]

def progression(trial,start,end):
    pattern=r"TRIAL (\d+) frame=\d+ paused=(true|false) time=(-?\d+) hyper=\w+ fleets=(\d+)"
    observations=[(int(t)/1000,paused,int(clock),int(fleets))
                  for t,paused,clock,fleets in re.findall(pattern,trial)
                  if start<=int(t)/1000<end]
    if len(observations)<2:return [""]*3
    first,last=observations[0],observations[-1]
    return [sum(o[1]=="true" for o in observations),
            round((last[2]-first[2])/(last[0]-first[0])),max(o[3] for o in observations)]

def extract(root,label,start,stop):
    trial=(root/label/"trial.log").read_text(encoding="utf-8")
    if "failed" in trial or not re.search(r"end (CampaignState|CombatState) frames=",trial):
        raise ValueError("Invalid trial "+label)
    marker=re.findall(r"TRIAL (\d+) starting (?:CampaignState|CombatState)",trial)
    if len(marker)!=1: raise ValueError("Expected one state start in "+label)
    offset=int(marker[0])/1000
    events=read_gc(root/label/"gc.log")
    with (root/label/"frames.csv").open(encoding="utf-8") as stream:
        rows=csv.reader(stream)
        if next(rows)!=["end_ns","interval_ns","cpu_ns"]:raise ValueError(label)
        data=[tuple(map(int,row)) for row in rows]
    if len(data)+1!=int(re.search(r"end \w+ frames=(\d+)",trial)[1]): raise ValueError("Incomplete frame sequence")
    prev=0
    for t,dt,cpu in data:
        if t-prev!=dt or dt<=0:raise ValueError("Invalid timestamp")
        prev=t
    if prev<stop*1e9: raise ValueError("Run shorter than measurement window")
    def segment(lo,hi):
        return [label,lo,hi,*metrics([p for p in data if lo*1e9<=p[0]<hi*1e9]),
                *memory(events,offset+lo,offset+hi),*progression(trial,offset+lo,offset+hi)]
    return [segment(start,stop)]+[segment(lo,lo+10) for lo in range(start,stop-9,10) if stop-start>10]

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("evidence",type=Path)
    parser.add_argument("out",type=Path)
    parser.add_argument("start",type=int)
    parser.add_argument("stop",type=int)
    parser.add_argument("labels",nargs="+")
    args=parser.parse_args()
    if args.start<0 or args.stop<=args.start: parser.error("Invalid time window")
    header="trial from_s to_s intervals avg_fps low_1 low_0.1 mean_ms p95_ms p99_ms max_ms main_cpu_ms over_16.67_ms over_50_ms".split()
    header+="pause_count pause_total_ms max_pause_ms completed_gc peak_pre_gc_MiB peak_post_gc_MiB".split()
    header+="paused_samples game_clock_units_per_s peak_sampled_fleets".split()
    all_rows=[]
    print(*header)
    for label in args.labels:
        rows=extract(args.evidence,label,args.start,args.stop)
        print(*rows[0])
        all_rows.extend(rows)
    with args.out.open("w",newline="",encoding="utf-8") as f:
        writer=csv.writer(f)
        writer.writerow(header)
        writer.writerows(all_rows)
if __name__=="__main__":
    main()
