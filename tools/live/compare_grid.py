from pathlib import Path
import csv, subprocess, re, hashlib, sys
root=Path(__file__).resolve().parents[2]
w=root/"work/r8"
game=Path(sys.argv[1])
classes=Path(sys.argv[2]).resolve()/'classes'
if not (classes/'GridBench.class').is_file(): raise ValueError('Pass the verification output folder after the game path')
jar={'0.7.0': w/'previous.jar','0.8.0': root/'dist/ParallelSector.jar'}
if hashlib.sha256(jar['0.7.0'].read_bytes()).hexdigest()!='7ca995dc64873003d782da40b961d2c561f5b687b2cafaf59b736d1c4727b087':raise ValueError('Expected 0.7.0')
out=[]
checks={}
for i in range(4):
 for version in (list(jar) if i%2==0 else list(reversed(jar))):
    agent=str(jar[version])
    args=[str(game/'jdk-28+29/bin/java.exe'),'--enable-native-access=ALL-UNNAMED','-XX:+UseShenandoahGC','-Djava.library.path='+str(game/'starsector-core/native/windows'),'-javaagent:'+agent+'='+str(root/'grid.properties'),'-cp',str(classes)+';'+agent+';'+str(game/'starsector-core/*'),'GridBench']
    trial=subprocess.run(args,cwd=w,text=True,encoding='utf-8',errors='replace',capture_output=True,check=True)
    log=trial.stderr+trial.stdout
    if 'Verified com/fs/starfarer/combat/E/G$o' not in log or 'Parallel Sector '+version+' |' not in log:
        raise ValueError('Missing grid transformation or incorrect version')
    data=list(csv.reader(row for row in trial.stdout.splitlines() if re.match('^[0-9]+,',row)))
    if len(data)!=9:raise ValueError('missing rows')
    for row in data:
        if checks.setdefault(tuple(row[:2]),row[-1])!=row[-1]:raise ValueError('changed order')
        out.append([i+1,version,*row])
with open(root/'docs/results/R8Grid.csv','w',encoding='utf-8',newline='') as f:
    writer=csv.writer(f)
    writer.writerow('pair version objects range median_ns p95_ns bytes_per_query digest'.split())
    writer.writerows(out)
print('Validated queries',len(out))
