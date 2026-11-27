"""Derive release readiness from exact artifacts and completed test receipts."""
from pathlib import Path
import argparse,datetime,hashlib,json,re
R=Path(__file__).resolve().parents[2];S=R/'.verification/ntm-r1'
p=argparse.ArgumentParser();p.add_argument('--write',action='store_true');a=p.parse_args()
load=lambda p:json.loads(p.read_text(encoding='utf-8'))
current=load(S/'compat-candidate.json');core=load(S/'vehicle-core-candidate.json');candidate=load(S/'release47-candidate.json')
checks={};details={}
def check(name,fn):
    try:
        value=fn();assert value is not False;checks[name]=True;details[name]=value
    except (AssertionError,KeyError,FileNotFoundError,TypeError) as e:checks[name]=False;details[name]=str(e)
def native(name,warm=False):
    root=R/'.verification'/name;f=load(root/'ntm-fixture.json');d=load(root/('ntm-native-warm.json' if warm else 'ntm-native-validation.json'))
    assert f['compat_sha256']==current['sha256'] and f['vehicle_core']['sha256']==core['sha256']
    assert d['passed'] and d['cold'] is (not warm) and d['heap_max']==7168*1024**2
    assert d['flywheel_backend_sodium']=='flywheel:indirect' and d['flywheel_backend_complementary']=='colorwheel:indirect'
    assert d['rotation_degrees_sodium']>1 and d['rotation_degrees_complementary']>1
    guard=load(root/('warm-owned-memory-guard.json' if warm else 'cold-owned-memory-guard.json'));assert not guard['killed_owned_fixture']
    assert guard['minimum_available_bytes']['commit']>=600*1024**2
    return dict(profile=name,cold=d['cold'],checks=len(d['cases']),guard=guard)
def server(name,cold=False):
    d=load(S/(name+('-cold.json' if cold else '-warm.json')))
    artifact_provenance='exact runtime receipt'
    if not cold and d.get('source')=='cold-start validation' and 'artifacts' not in d:
        start=load(S/(name+'-cold-start.json'));after=load(S/(name+'-cold.json'))
        assert start['warm_before_cold']==d['report'] and start['previous_exit']==0 and not start['production_changed']
        assert after['state']=='exited' and after['report']['passed'] and after['report']['cold'] and not after['errors']
        d=dict(d,artifacts=after['artifacts'],production_jars_unchanged=after['production_jars_unchanged'])
        artifact_provenance='warm report validated before cold start; exact same-container artifacts verified after cold stop'
    assert d['state']=='exited' and d['exit']==0 and not d['oom'] and not d['errors'] and d['report']['passed']
    assert d['production_jars_unchanged'] and d['artifacts']['erez-ntm-compat-0.1.0-candidate.jar']==current['sha256']
    assert any(n.startswith('interstice-') and h==core['sha256'] for n,h in d['artifacts'].items())
    return dict(run=name,cold=cold,checks=len(d['report']['cases']),report=d['report'],artifact_provenance=artifact_provenance)
def stress(name,mode):
    result=server(name);d=result['report'];assert d['mode']==mode and d['radiation_and_fallout_enabled']
    assert d['nukes_alive']==0 and d['fallout_alive']==0 and d['worker_refs']==0
    assert d['first_fallout_publication_tickets']<512
    assert d['peak_observed_nuclear_dose']>0 and d['contamination_enabled_from_data'] and d['radiation_enabled_from_data'] and d['radiation_half_life_seconds']==120
    if mode=='paired':assert d['completed_fallout_jobs']==2
    if mode=='tsarfull':
        assert d['completed_fallout_jobs']==1 and d['completed_fallout_chunks']==19476
        if (S/(name+'-progress-trace.json')).exists():
            trace=load(S/(name+'-progress-trace.json'));rows=[r for sample in trace['samples'] for r in sample['fallout']]
            assert rows and max(r['publishedChunks'] for r in rows)>=19476-100 and rows[-1]['pendingChunks']<=100
            result['progress_trace']=dict(samples=len(trace['samples']),last_observed_pending=rows[-1]['pendingChunks'],maximum_observed_published=max(r['publishedChunks'] for r in rows))
        else:
            recovered=load(S/(name+'-recovered.json'));assert name=='tsarfull5' and recovered['passed'] and recovered['completed_fallout_chunks']==19476 and recovered['worker_refs']==0
            assert recovered['fixture_sha256']==load(S/(name+'-warm.json'))['artifacts']['erez-ntm-stress.jar']
            result['progress_trace']=dict(not_reconstructed=True,reason='Windows observer session interrupted; final runtime asserts each actual rain removed with pending0 and failureNull',completed_chunks_directly_asserted=19476)
    if (S/(name+'-guard.json')).exists():
        guard=load(S/(name+'-guard.json'));assert not guard['stopped_owned_fixture'] and not guard['production_stopped'];result['guard']=guard
    else:
        recovered=load(S/(name+'-recovered.json'));assert name=='tsarfull5' and recovered['passed'] and recovered['production_not_restarted_during_fixture'] and recovered['production_jars_unchanged']
        assert recovered['fixture_state']['ExitCode']==0 and not recovered['fixture_state']['OOMKilled']
        coverage=load(S/(name+'-log-coverage-corrected.json'))
        assert coverage['passed'] and coverage['timezone'].split()[-1]=='+0500' and coverage['supersedes_prior_utc_log_interpretation']
        assert coverage['production_player_joins_during_interval']==0 and coverage['production_log_lines_in_interval']>0
        for actual,original in [('interval_start_utc','StartedAt'),('interval_finish_utc','FinishedAt')]:
            assert datetime.datetime.fromisoformat(coverage[actual])==datetime.datetime.fromisoformat(recovered['fixture_state'][original].replace('Z','+00:00'))
        result['recovered_final_evidence']={k:v for k,v in recovered.items() if k not in {'production_player_joins_during_interval','production_log_lines_in_interval','production_logs'}}
        result['corrected_production_log_coverage']=coverage
    return result
check('current_bytes',lambda:hashlib.sha256(Path(current['jar']).read_bytes()).hexdigest()==current['sha256'] and hashlib.sha256(Path(core['jar']).read_bytes()).hexdigest()==core['sha256'])
def closure():
    assert candidate['compat']['sha256']==current['sha256'] and candidate['core']['sha256']==core['sha256']
    assert len(candidate['files'])==117 and candidate['client_jars']==98 and candidate['base_files_preserved']==108
    root=Path(candidate['root']);assert {p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file()}==set(candidate['files'])
    for n,h in candidate['files'].items():assert re.fullmatch(r'[A-Za-z0-9._/-]+',n) and hashlib.sha256((root/n).read_bytes()).hexdigest()==h
    for row in candidate['source_offers']:assert hashlib.sha256(Path(row['path']).read_bytes()).hexdigest()==row['sha256']
    return dict(files=117,client_jars=98,unchanged=108)
check('pack_closure',closure)
check('native_warm',lambda:native('ntm-native-r15',True));check('native_cold',lambda:native('ntm-native-r15'))
def actual_bomb():
    root=R/'.verification/ntm-native-r16';fixture=load(root/'ntm-fixture.json');d=load(root/'ntm-native-validation.json');guard=load(root/'owned-memory-guard.json')
    assert fixture['compat_sha256']==current['sha256'] and fixture['vehicle_core']['sha256']==core['sha256']
    assert d['passed'] and d['actual_bomb_radius']==120 and d['full_fallout_completed'] and d['dh_loaded'] and not guard['killed_owned_fixture']
    return dict(report=d,guard=guard,profile=root.name)
check('native_actual_bomb',actual_bomb)

def repeated_bombs():
    root=R/'.verification/ntm-native-r18';fixture=load(root/'ntm-fixture.json');d=load(root/'ntm-native-validation.json');guard=load(root/'owned-memory-guard.json');profile=load(S/'native18-profile.json')
    assert fixture['compat_sha256']==current['sha256'] and fixture['vehicle_core']['sha256']==core['sha256']
    assert d['passed'] and d['actual_bombs']==2 and d['actual_bomb_radius']==120 and d['full_fallout_completed'] and d['dh_loaded']
    assert not guard['killed_owned_fixture'] and guard['minimum_available_bytes']['commit']>=600*1024**2
    assert profile['recording_sha256']==hashlib.sha256((root/'ntm-blast-profile.jfr').read_bytes()).hexdigest()
    assert any('colorwheel.compile.' in row['method'] for row in profile['render_inclusive'])
    return dict(profile=root.name,report=d,guard=guard,peak_frame_profile=profile,limitation='First-use Colorwheel OIT shader compilation can pause a frame. R16 reached3020ms; R18 first625ms/repeat220ms. No claim of stall-free nuclear effects.')
check('native_repeated_bombs_profile',repeated_bombs)
def fleet():
    p=R/'.verification/ntm-native-r13';warm=load(p/'ntm-fleet-warm.json');cold=load(p/'ntm-native-validation.json')
    assert warm['passed'] and cold['passed'] and warm['collision_snapshot_concurrency']['stable_snapshot_reads']==2000000
    assert cold['all_four_cold_state_checked'] and cold['cold_reload_passed'] and cold['dh_loaded']
    assert load(p/'ntm-fixture.json')['vehicle_core']['sha256']==core['sha256']
    parity=load(S/'compat-priority-parity.json');assert parity['passed'] and parity['current_sha256']==current['sha256']
    assert parity['base_sha256']==load(p/'ntm-fixture.json')['compat_sha256'] and parity['added']==['pro/erez/ntmcompat/mixin/FalloutPriorityChunksMixin.class']
    assert parity['changed_existing']==['erez-ntm-compat.mixins.json']
    for name in ['warm-owned-memory-guard.json','cold-owned-memory-guard.json']:assert not load(p/name)['killed_owned_fixture']
    return dict(core=core['sha256'],snapshot_reads=2000000,warm_and_cold=True,geometry_preserved=True,addon_parity=parity)
check('fleet_snapshot_regression',fleet)
check('dedicated_warm',lambda:server('runtime14'));check('dedicated_cold',lambda:server('runtime14',True))
check('sable_world_claims',lambda:server('sable4'))
def dedicated_tcp():
    remote=server('network5');root=R/'.verification/ntm-native-r21';fixture=load(root/'ntm-fixture.json');client=load(root/'ntm-native-validation.json');guard=load(root/'owned-memory-guard.json');tunnel=load(root/'network-tunnel.json');compiled=load(S/'network-fixtures.json')
    assert fixture['compat_sha256']==current['sha256'] and fixture['vehicle_core']['sha256']==core['sha256']
    assert client['passed'] and client['dedicated_tcp'] and client['dh_loaded'] and client['connection_type']=='NEOFORGE'
    assert client['reactor_screen']!=client['shredder_screen'] and client['heap_max']==7168*1024**2
    assert not guard['killed_owned_fixture'] and guard['minimum_available_bytes']['commit']>=600*1024**2
    assert not tunnel['public_port_opened'] and tunnel['local']=='127.0.0.1:26749' and tunnel['remote']=='container-loopback:25565' and tunnel['namespace_relay'] and tunnel['container']=='erezcraft-ntm-20261105-network5'
    assert tunnel['tcp_and_udp'] and tunnel['udp_sent']>0 and tunnel['udp_received']>0 and not tunnel['errors']
    digest=hashlib.sha256((root/'mods/erez-ntm-native.jar').read_bytes()).hexdigest()
    assert digest==compiled['server_fixture_sha256']==compiled['client_fixture_sha256']==load(S/'network5-warm.json')['artifacts']['erez-ntm-network.jar']
    assert load(S/'network5-start.json')['network_loopback_only']
    return dict(dedicated=remote,native=client,guard=guard,tunnel=tunnel,common_test_fixture_sha256=digest,owner_credentials_used=False)
check('native_dedicated_tcp',dedicated_tcp)
check('paired_blasts',lambda:stress('stress9','paired'));check('radius500_full',lambda:stress('tsarfull5','tsarfull'))
def math():
    for name in ['fma-exact-check.json','fma-real-host.json','decay-exact-check.json','decay-real-host.json']:
        d=load(S/name);assert d['passed']
    return dict(fma_pc=load(S/'fma-exact-check.json'),fma_host=load(S/'fma-real-host.json'),decay_pc=load(S/'decay-exact-check.json'),decay_host=load(S/'decay-real-host.json'))
check('exact_math',math)
check('v6_preserved',lambda:load(S/'v6-comparison.json')['passed'])
def launcher():
    d=load(S/'launcher-release/source-checks.json');assert d['passed'] and d['core_tests']==71 and d['core_failed']==0 and d['svelte_errors']==0
    for name in ['native-memory-policy.json','native-boot.json','signed.json']:assert load(S/'launcher-release'/name)['passed']
    assert load(S/'launcher-release/signed.json')['sha256']==d['sha256'];return d
check('launcher_memory_policy',launcher)
def owner_options():
    inherited=load(R/'.verification/ntm-native-r18/inherited-settings.json')
    owner=Path(load(R/'.verification/settings-audio-r1/owner-path.json')['instance'])/'options.txt'
    assert not inherited['owner_options_written'] and not inherited['worlds_or_credentials_copied'] and inherited['sound_keys_inherited']==11
    assert hashlib.sha256(owner.read_bytes()).hexdigest()==inherited['owner_options_sha256']
    return dict(options_sha256=inherited['owner_options_sha256'],sound_keys=11,unchanged=True,read_only=True)
check('owner_options_preserved',owner_options)
ready=all(checks.values());print(json.dumps(dict(release_ready=ready,checks=checks,missing={n:details[n] for n,v in checks.items() if not v})))
if a.write:
    assert ready,'Never mark incomplete acceptance ready'
    report=dict(schema=3,updated_utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),release_ready=True,published=False,production_sequence=46,target_sequence=47,current_compat=dict(current,status='accepted exact-artifact candidate; not yet published'),current_core=dict(core,runtime_verified=True),checks=checks,evidence=details,open=['Capacity with 10 real players is not measured','Natural Survival and complete NTM production chains, every specialty weapon and reactor meltdown are not exhaustively tested','Large explosions remain expensive; measured tick percentiles and maximums are reported without a 20 TPS guarantee','Native macOS has not been tested for this release'])
    report['open'].append('First-use Colorwheel OIT shader compilation can stall a frame: R16 maximum3020ms; profiled R18 first625ms and repeat220ms. Nuclear effects are not guaranteed stall-free.')
    report['open'].append('Claims do not grant radiation immunity: the protected living dosimeter received2500RAD from MK5. Controlled entity blast/fire tests used statFacNoRad; do not describe OPAC coverage as universal protection against all NTM hazards.')
    report['open'].append('Windows observer interruption lost the full5 continuous memory minimum and fine progress trace. Final PASS is from actual completed-job assertions, clean Docker exit/noOOM and production log coverage; missing telemetry was not reconstructed.')
    (R/'docs/verification/NTM_ACCEPTANCE.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
