from pathlib import Path
import importlib.util,json,tempfile
spec=importlib.util.spec_from_file_location('verification_settings',Path(__file__).resolve().parents[1]/'verification_settings.py');helper=importlib.util.module_from_spec(spec);spec.loader.exec_module(helper)
with tempfile.TemporaryDirectory() as d:
 root=Path(d);owner=root/'owner';owner.mkdir();target=root/'.verification/new-profile';target.mkdir(parents=True)
 data=b'version:3955\nlang:ru_ru\nsoundCategory_master:0.23\nsoundCategory_music:0.0\nsoundDevice:"Headphones"\nkey_key.forward:key.keyboard.w\ncustom.future.preference:unchanged\nguiScale:3\n'
 (owner/'options.txt').write_bytes(data)
 receipt=helper.seed_options(owner,target,{'guiScale':2,'tutorialStep':'none'})
 result=(target/'options.txt').read_bytes();assert (owner/'options.txt').read_bytes()==data
 assert b'soundCategory_master:0.23' in result and b'soundCategory_music:0.0' in result and b'key_key.forward:key.keyboard.w' in result and b'custom.future.preference:unchanged' in result
 assert b'guiScale:2' in result and b'guiScale:3' not in result
 try:helper.seed_options(owner,target,{})
 except AssertionError:pass
 else:raise AssertionError('Existing profile overwritten')
 other=root/'.verification/forbidden';other.mkdir()
 try:helper.seed_options(owner,other,{'soundCategory_music':'1.0'})
 except AssertionError:pass
 else:raise AssertionError('Audio override allowed')
 print(json.dumps({'passed':True,'source_unmodified':True,'audio_controls_unknown_preferences_preserved':True,'test_display_override_only':True,'existing_profile_and_audio_override_rejected':True}))
