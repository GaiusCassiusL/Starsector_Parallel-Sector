"""Summarize very long direct frame intervals, with no frame exclusions within each window."""
import argparse
from pathlib import Path
import csv
from fps import extract

def stalls(root,label,start,stop,peak=False):
    count=extract(root,label,start,stop)[0][3]
    with (root/label/"frames.csv").open(encoding="utf-8") as stream:
        rows=[r for r in csv.DictReader(stream)
              if start*1_000_000_000<=int(r["end_ns"])<stop*1_000_000_000]
    data=[int(r["interval_ns"]) for r in rows]
    if len(data)!=count: raise ValueError("Coverage changed")
    row=[label,start,stop,count,*[v for ms in (50,250,500,800) for v in
            (sum(d>ms*1_000_000 for d in data),round(sum(d for d in data if d>ms*1_000_000)/1e6,4))]]
    if peak:
        longest=rows[data.index(max(data))]
        cpu=int(longest["cpu_ns"])
        row.extend([int(longest["end_ns"])/1e9,max(data)/1e6,cpu/1e6 if cpu>=0 else ""])
    return row

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("root",type=Path)
    parser.add_argument("out",type=Path)
    parser.add_argument("start",type=int)
    parser.add_argument("stop",type=int)
    parser.add_argument("labels",nargs="+")
    parser.add_argument("--peak",action="store_true",help="Include the end time and main thread CPU for the longest interval")
    a=parser.parse_args()
    rows=[stalls(a.root,l,a.start,a.stop,a.peak) for l in a.labels]
    with a.out.open("w",newline="",encoding="utf-8") as f:
        writer=csv.writer(f)
        header=["trial","from_s","to_s","intervals",*[k for ms in (50,250,500,800)
                          for k in (f"count_over_{ms}",f"total_ms_over_{ms}")]]
        if a.peak:header+=["peak_end_s","peak_interval_ms","peak_main_cpu_ms"]
        writer.writerow(header)
        writer.writerows(rows)
