"""Install only the accepted additions, after a second empty-server check."""
from pathlib import Path
import hashlib, json, os, re, shutil, subprocess, time

root = Path('/opt/minecraft/erezcraft')
stage = root / 'staging/comfort-quests-alpha53'
data = root / 'data'
container = 'erezcraft-minecraft-1'
bridge = 'erezcraft-bublik-rcon-service'
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()

def docker(*args, timeout=60):
    return subprocess.check_output(['docker', *args], text=True, timeout=timeout).strip()

def state(name=container):
    return json.loads(docker('inspect', '-f', '{{json .State}}', name))

def rcon(command):
    return docker('exec', container, 'rcon-cli', command, timeout=30)

def players():
    return int(re.search(r'There are (\d+) of ', rcon('list'))[1])

def inventory():
    return {p.name: sha(p) for p in (data/'mods').glob('*.jar')}

assert stage.resolve().parent == root/'staging' and not stage.is_symlink()
proof = json.loads((stage/'acceptance.json').read_text())
assert proof['native_passed'] and proof['dedicated_warm_cold_passed'] and proof['installer_passed']
expected = proof['files']
baseline = proof['baseline']
assert len(baseline) == 90 and inventory() == baseline
assert len(expected) == 19 and sum(p.startswith('mods/') for p in expected) == 2
for rel, digest in expected.items():
    assert rel.startswith(('mods/', 'config/heracles/', 'config/erezcraft-notices/'))
    target, source = data/rel, stage/'incoming'/rel
    assert target.resolve().is_relative_to(data.resolve()) and not target.is_symlink()
    assert source.resolve().is_relative_to((stage/'incoming').resolve()) and sha(source) == digest
    assert not target.exists(), 'Refusing to replace an existing configuration: '+rel
assert state()['Health']['Status'] == 'healthy'
online = players()
if online:
    print(json.dumps(dict(installed=False, online=online)), flush=True)
    raise SystemExit(0)

policy = json.loads(docker('inspect', '-f', '{{json .HostConfig.RestartPolicy}}', container))
restart = policy['Name'] or 'no'
if restart == 'on-failure' and policy['MaximumRetryCount']:
    restart += ':'+str(policy['MaximumRetryCount'])
bridge_was_running = state(bridge)['Running']
changed = []
stopped = False
try:
    # Close Bublik's persistent RCON session before Minecraft shuts down.
    if bridge_was_running:
        docker('stop', '--time', '15', bridge, timeout=30)
    rcon('save-all flush')
    docker('update', '--restart=no', container)
    if players():
        print(json.dumps(dict(installed=False, online=players())), flush=True)
        raise SystemExit(0)
    try:
        rcon('stop')
    except subprocess.CalledProcessError:
        pass
    for _ in range(100):
        current = state()
        if current['Status'] == 'exited':
            stopped = True
            break
        time.sleep(1)
    assert stopped and state()['ExitCode'] == 0 and inventory() == baseline, 'Graceful shutdown not confirmed'
    properties = (data/'server.properties').read_text()
    level_name = next(v.split('=',1)[1] for v in properties.splitlines() if v.startswith('level-name='))
    level = data/level_name/'level.dat'
    assert level.resolve().is_relative_to(data.resolve())
    assert level.is_file()
    saved_world = sha(level)
    protected = {str(p.relative_to(data)):sha(p) for p in [data/'ops.json', data/'server.properties'] if p.is_file()}
    for rel in expected:
        target = data/rel
        target.parent.mkdir(parents=True, exist_ok=True)
        pending = stage/('pending-'+str(len(changed)))
        assert not pending.exists()
        shutil.copyfile(stage/'incoming'/rel, pending)
        pending.chmod(0o644)
        os.replace(pending, target)
        changed.append(target)
    assert sha(level) == saved_world and all(sha(data/p)==digest for p,digest in protected.items())
    additions = {rel.removeprefix('mods/'):h for rel,h in expected.items() if rel.startswith('mods/')}
    assert inventory() == baseline | additions
    docker('start', container)
    deadline = time.monotonic()+360
    while time.monotonic() < deadline:
        current = state()
        if current.get('Health',{}).get('Status') == 'healthy':
            break
        assert current['Running'] and not current['OOMKilled'], 'Minecraft failed to start'
        time.sleep(3)
    assert state()['Health']['Status'] == 'healthy'
    log = (data/'logs/latest.log').read_text(errors='replace')
    assert 'Done (' in log
    assert not any(s in log for s in ['Failed to load quest', 'Exception in server tick loop', 'ModLoadingException'])
    loaded = list((data/'config/heracles/quests').glob('*.json'))
    assert len(loaded) == 14 and inventory() == baseline | additions
    result = dict(installed=True, healthy=True, mods=92, unchanged=90,
                  online_before=online, graceful_exit=0, saved_world_unchanged_during_install=True,
                  ops_and_server_properties_preserved=True, quest_files=14, files=expected,
                  baseline=baseline, normal_rcon_restored=bridge_was_running)
    (stage/'server53.json').write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result), flush=True)
except Exception:
    if stopped and not state()['Running']:
        # Newly added files only; no production worlds or previous JARs are touched.
        for target in reversed(changed):
            rollback = stage/('rollback-'+str(changed.index(target)))
            os.replace(target, rollback)
        docker('start', container)
    raise
finally:
    docker('update', '--restart='+restart, container)
    if bridge_was_running and not state(bridge)['Running']:
        docker('start', bridge)
