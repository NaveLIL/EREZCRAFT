"""Select G1 only for an unstarted disposable runner, never owner/launcher defaults."""
from pathlib import Path
import argparse,json
ROOT=Path(__file__).resolve().parents[2]
p=argparse.ArgumentParser();p.add_argument('profile');a=p.parse_args()
profile=(ROOT/'.verification'/a.profile).resolve()
assert profile.parent==ROOT/'.verification' and (profile/'.owned-ntm-native').is_file()
assert not (profile/'saves').exists() and not (profile/'logs').exists()
f=profile/'runner/src/main.rs';s=f.read_text();assert 'let prepared=game::prepare_local' in s
s=s.replace('let prepared=game::prepare_local','let mut prepared=game::prepare_local')
anchor='assert!(prepared.game_args.iter().any('
assert s.count(anchor)==1
s=s.replace(anchor,'prepared.jvm_args.retain(|v|v!="-XX:+UseZGC"&&v!="-XX:+ZGenerational");prepared.jvm_args.extend(["-XX:+UseG1GC".into(),"-XX:MaxGCPauseMillis=20".into()]);\n '+anchor)
f.write_text(s)
(profile/'diagnostic-gc.json').write_text(json.dumps({'collector':'G1','diagnostic_only':True,'production_launcher_changed':False,'graphics_quality_changed':False},indent=2)+'\n')
print('Disposable runner only: G1 diagnostic configured')
