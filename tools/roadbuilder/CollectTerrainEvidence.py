"""Collect immutable results of the owned RD01 terrain scenarios, never run a world."""
from pathlib import Path
import hashlib
import json

ROOT = Path(__file__).resolve().parents[2]
STAGE = ROOT / '.verification/rd01-r1'


def read(relative):
    return json.loads((ROOT / relative).read_text(encoding='utf-8'))


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def select(value, keys):
    return {key: value[key] for key in keys}


paths = {
    'native': '.verification/rd01-native-r17/rd01-validation.json',
    'bridge_world': '.verification/rd01-native-r17/rd01-saved-bridge-check.json',
    'v6_warm': '.verification/rd01-native-r16/rd01-warm-validation.json',
    'v6_cold': '.verification/rd01-native-r16/rd01-validation.json',
    'v6_world': '.verification/rd01-native-r16/rd01-saved-bridge-check.json',
    'braking': '.verification/rd01-native-r19/rd01-validation.json',
    'dedicated': '.verification/rd01-r1/r5-warm-cold-receipt.json',
    'assets': '.verification/rd01-r1/asset-check.json',
    'shared_brake_adapter': '.verification/rd01-r1/fleet-brake-check.json',
}
data = {key: read(path) for key, path in paths.items()}
for key in ['native', 'bridge_world', 'v6_warm', 'v6_cold', 'v6_world', 'braking', 'assets', 'shared_brake_adapter']:
    assert data[key]['passed'], key
for key in ['native', 'v6_warm', 'v6_cold', 'braking']:
    assert data[key]['dh_loaded'] and not data[key]['owner_world_used'], key
server = data['dedicated']
assert server['probe_state'] == 'exited'
assert all(server[run]['passed'] and server[run]['dh_loaded'] for run in ['warm', 'cold'])
native = data['native']
assert native['hummer_bridge_crossed'] and native['eitan_bridge_crossed']
assert native['descent_finished'] == 32 and native['descent_drop_m'] > 1
assert native['asphalt_blocks'] == native['mixture_spent'] == 80
assert data['bridge_world']['all_piers_reach_bed'] and data['v6_world']['all_piers_reach_bed']
assert data['v6_warm']['v6_20m_unsupported_gap_refused']
assert data['v6_warm']['v6_low_deck_refused_for_wave_crest']
assert data['v6_cold']['cold_v6_bridge_owner_inventory_paused']
assert data['braking']['actual_braking_before_hole']
assert data['braking']['blocked_inventory_stable_100_ticks']
assert data['braking']['front_collider_to_hole_edge_m'] > 1
candidate = read('.verification/rd01-r1/candidate.json')
assert sha(Path(candidate['jar'])) == candidate['sha256']
profiles = ['rd01-native-r16', 'rd01-native-r17', 'rd01-native-r19']
for profile in profiles:
    fixture = read(f'.verification/{profile}/rd01-fixture.json')
    assert fixture['core']['sha256'] == candidate['sha256'], profile
    installed = ROOT / '.verification' / profile / 'mods' / Path(candidate['jar']).name
    assert sha(installed) == candidate['sha256'], profile
settings = read('.verification/rd01-native-r19/inherited-settings.json')
assert settings['sound_keys_inherited'] == 11 and not settings['owner_options_written']

report = {
    'date': '2026-11-01',
    'status': 'Terrain scenarios passed; full RD01 project acceptance remains open',
    'candidate_sha256': candidate['sha256'],
    'base_sha256': candidate['base_sha256'],
    'production_modified_by_this_work': False,
    'owner_world_used': False,
    'settings': settings,
    'native': select(native, [
        'dh_loaded', 'passed', 'earthwork_collected_dirt', 'earthwork_fill_spent',
        'asphalt_blocks', 'mixture_spent', 'slope_asphalt_rows', 'slope_rise_m',
        'hummer_climbed_m', 'eitan_climbed_m', 'bridge_finished',
        'bridge_modules_spent', 'hummer_bridge_crossed', 'eitan_bridge_crossed',
        'descent_finished', 'descent_drop_m',
    ]),
    'bridge_saved_world': data['bridge_world'],
    'v6_warm': {key: value for key, value in data['v6_warm'].items() if key != 'shutdown'},
    'v6_cold': {key: value for key, value in data['v6_cold'].items() if key != 'shutdown'},
    'v6_saved_world': data['v6_world'],
    'actual_braking': {key: value for key, value in data['braking'].items() if key != 'shutdown'},
    'braking_observation_clock': '100 client tick events after stop; not a server tick benchmark',
    'dedicated': {'run': 'r5', 'cpu_limit': 2, 'heap_gb': 3, 'container_limit_gb': 4,
                  'other_jars': 66, **server},
    'assets': data['assets'],
    'shared_brake_adapter': data['shared_brake_adapter'],
    'native_shutdown': {
        key: select(data[key]['shutdown'], [
            'timed_out', 'holders_not_ready_for_saving', 'save_futures_pending',
            'save_futures_failed', 'pending_generation_tasks',
        ]) for key in ['native', 'v6_cold', 'braking']
    },
    'evidence': {key: {'path': path, 'sha256': sha(ROOT / path)} for key, path in paths.items()},
    'scope_limits': [
        'Controlled disposable fixtures, finite stocks; not a Survival campaign',
        'Bridge drive lanes are copies of the actual paid bridge, not additional paid construction',
        'V6 integrated server used a ServerPlayer with a packet sink, not a network load player',
        'Dedicated V6 probe was not launched because of the host memory guard',
        'Dedicated sample is short; capacity for 10 players was not measured',
        'Native shutdown quietness timed out on Sable storage holders; final normal save and process exit succeeded',
        'Bridge support demolition beneath intact pavement is not a structural simulation',
        'V6 screenshots preserve darkness and do not constitute night-light visual acceptance',
    ],
    'open': [
        'Marker turns, shoulders and guardrails',
        'Multiple builders and intersecting projects',
        'Minimum-width UI, night-light visual acceptance and shader coverage',
        'Long-running server load, multi-client networking and Survival',
        'Sable storage-holder shutdown quietness',
    ],
}
destination = ROOT / 'docs/verification/RD01_TERRAIN_TESTS.json'
destination.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps({'receipt': str(destination), 'candidate_sha256': candidate['sha256'],
                  'terrain_scenarios_passed': True, 'production_modified': False}))
