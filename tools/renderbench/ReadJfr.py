from pathlib import Path
import argparse,collections,json,subprocess
ROOT=Path(__file__).resolve().parents[2];p=argparse.ArgumentParser();p.add_argument('profile');a=p.parse_args();profile=ROOT/'.verification'/a.profile;rows=[]
for source in sorted(profile.glob('render-*.jfr')):
 raw=subprocess.check_output([str(ROOT/'.verification/toolchain/jdk-21.0.12.1+1/bin/jfr.exe'),'print','--json','--events','jdk.ExecutionSample',str(source)],encoding='utf8')
 events=json.loads(raw)['recording']['events'];inclusive=collections.Counter();exclusive=collections.Counter();n=0
 for event in events:
  v=event['values'];thread=v.get('sampledThread',{});
  if thread.get('javaName')!='Render thread':continue
  frames=v.get('stackTrace',{}).get('frames',[]);names=[]
  for frame in frames:
   method=frame['method'];names.append(method['type']['name'].replace('/','.')+'.'+method['name'])
  if names:exclusive[names[0]]+=1;inclusive.update(set(names));n+=1
 row=dict(stage=source.stem,samples=n,exclusive=exclusive.most_common(12),inclusive=inclusive.most_common(18));rows.append(row)
(profile/'jfr-summary.json').write_text(json.dumps(rows,indent=2)+'\n');print(json.dumps(rows))
