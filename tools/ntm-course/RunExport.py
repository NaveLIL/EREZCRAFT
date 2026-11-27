"""Run the NTM registry audit in a fresh, network-isolated local test world."""
import argparse
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import zipfile

from BuildIndex import pack_sha, sha


ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / '.verification/ntm-course'
DEFAULT_PACK = ROOT / '.verification/port-market/launcher-trial-4/source'
DEFAULT_RUNTIME = ROOT / '.verification/client-comfort-dedicated-20261010/runtime'
DEFAULT_JAVA = ROOT / '.verification/toolchain/jdk-21.0.12.1+1/bin'
EXPORT_MOD = 'erez_ntm_recipe_export'
CLIENT_PREFIXES = (
    'bookpaste-', 'chat_heads-', 'colorwheel-', 'Controlling-', 'CustomPlayerModels-',
    'derenderpatcher-', 'erez-avatars-', 'erezcraft-client-ui-', 'ImmediatelyFast-',
    'InventoryProfilesNext-', 'iris-', 'lambdynamiclights-', 'libIPN-', 'MouseTweaks-',
    'Searchables-', 'shulkerboxtooltip-', 'sodium-', 'xaerominimap-', 'xaeroworldmap-',
)


def local_port():
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        sock.bind(('127.0.0.1', 0))
        return sock.getsockname()[1]


def quote(path):
    return '"' + str(path).replace('\\', '/') + '"'


def build_addon(javabin, runtime, pack, work):
    classpath = (runtime / 'classpath-args.txt').read_text(encoding='utf-8').splitlines()[1].strip('"')
    ntm = next((pack / 'mods').glob('ntm-decentralized-*.jar'))
    classes = work / 'classes'
    classes.mkdir()
    args = work / 'javac.args'
    args.write_text('\n'.join([
        '-proc:none', '-encoding', 'UTF-8', '-cp', quote(f'{classpath};{ntm}'),
        '-d', quote(classes), quote(Path(__file__).with_name('ExportRuntime.java')),
    ]) + '\n', encoding='utf-8')
    subprocess.run([str(javabin / 'javac.exe'), '@' + str(args)], check=True, cwd=ROOT)
    jar = work / 'server/mods/ntm-recipe-export.jar'
    with zipfile.ZipFile(jar, 'w', compression=zipfile.ZIP_DEFLATED) as dest:
        for file in classes.rglob('*.class'):
            dest.write(file, file.relative_to(classes).as_posix())
        dest.writestr('META-INF/neoforge.mods.toml', f'''modLoader="javafml"
loaderVersion="[4,)"
license="MIT"
[[mods]]
modId="{EXPORT_MOD}"
version="1"
displayName="EREZCRAFT isolated NTM registry export"
[[dependencies.{EXPORT_MOD}]]
modId="hbm"
type="required"
versionRange="[1.0.0-beta.14]"
ordering="AFTER"
side="SERVER"
''')


def prepare(pack, work, datapacks):
    profile = work / 'server'
    mods = profile / 'mods'
    mods.mkdir(parents=True)
    included, excluded = {}, {}
    for jar in sorted((pack / 'mods').glob('*.jar')):
        if jar.name.startswith(CLIENT_PREFIXES):
            excluded[jar.name] = sha(jar)
            continue
        target = mods / jar.name
        shutil.copyfile(jar, target)
        included[jar.name] = sha(target)
    assert len(included) > 60 and any(name.startswith('DistantHorizons-3.3.3-') for name in included)
    assert any(name.startswith('ntm-decentralized-') for name in included)
    config = profile / 'config'
    config.mkdir()
    config_hashes = {}
    for file in sorted((pack / 'config').glob('hbm-*.toml')):
        target = config / file.name
        shutil.copyfile(file, target)
        config_hashes[file.name] = sha(target)
    assert {'hbm-content.toml', 'hbm-runtime.toml'} <= config_hashes.keys()
    (profile / '.owned-ntm-course-export').write_text('Fresh local test world for read-only recipe export.\n', encoding='utf-8')
    (profile / 'eula.txt').write_text('eula=true\n', encoding='utf-8')
    port = local_port()
    (profile / 'server.properties').write_text(f'''server-ip=127.0.0.1
server-port={port}
online-mode=false
enforce-secure-profile=false
white-list=true
enforce-whitelist=true
enable-rcon=false
level-name=owned-ntm-registry
level-type=minecraft:flat
generator-settings={{"biome":"minecraft:plains","layers":[{{"block":"minecraft:bedrock","height":1}},{{"block":"minecraft:dirt","height":2}},{{"block":"minecraft:grass_block","height":1}}]}}
generate-structures=false
view-distance=3
simulation-distance=3
spawn-protection=0
max-tick-time=60000
''', encoding='utf-8')
    (profile / 'whitelist.json').write_text('[]\n', encoding='utf-8')
    data = profile / 'owned-ntm-registry/datapacks'
    datapack_hashes = {}
    for datapack in datapacks:
        if datapack.name in datapack_hashes:
            raise ValueError(f'Duplicate data pack name: {datapack.name}')
        data.mkdir(parents=True, exist_ok=True)
        target = data / datapack.name
        datapack_hashes[datapack.name] = pack_sha(datapack)
        if datapack.is_dir():
            shutil.copytree(datapack, target)
        else:
            shutil.copyfile(datapack, target)
        assert pack_sha(target) == datapack_hashes[datapack.name]
    record = {'includedJarSha256': included, 'excludedClientJarSha256': excluded,
              'configSha256': config_hashes, 'datapackSha256': datapack_hashes,
              'dedicated': True, 'network': '127.0.0.1', 'copiedWorld': False}
    (work / 'input.json').write_text(json.dumps(record, indent=2) + '\n', encoding='utf-8')
    return profile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', type=Path, default=DEFAULT_PACK)
    parser.add_argument('--runtime', type=Path, default=DEFAULT_RUNTIME)
    parser.add_argument('--java-bin', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--datapack', type=Path, action='append', default=[])
    parser.add_argument('--prepare-only', action='store_true')
    args = parser.parse_args()
    pack, runtime, javabin = (path.resolve(strict=True) for path in (args.pack, args.runtime, args.java_bin))
    WORK.mkdir(parents=True, exist_ok=True)
    assert WORK.resolve().is_relative_to((ROOT / '.verification').resolve())
    work = Path(tempfile.mkdtemp(prefix='runtime-', dir=WORK))
    profile = prepare(pack, work, [path.resolve(strict=True) for path in args.datapack])
    build_addon(javabin, runtime, pack, work)
    print(f'OWNED NTM export: {work}', flush=True)
    if args.prepare_only:
        return
    vm_args = work / 'vm-args.txt'
    vm_args.write_text('\n'.join(line for line in (runtime / 'vm-args.txt').read_text(encoding='utf-8').splitlines()
                                  if not line.startswith('-Derezcraft.comfortDedicatedProbe=')) + '\n', encoding='utf-8')
    environment = os.environ.copy()
    environment.pop('MOD_CLASSES', None)
    command = [str(javabin / 'java.exe'), '-Xms512m', '-Xmx4G', '-XX:+UseG1GC', '-XX:ActiveProcessorCount=2',
               '@' + str(runtime / 'classpath-args.txt'), '@' + str(vm_args), '@' + str(runtime / 'program-args.txt')]
    with (work / 'server.log').open('xb') as log:
        subprocess.run(command, cwd=profile, env=environment, stdin=subprocess.DEVNULL, stdout=log,
                       stderr=subprocess.STDOUT, timeout=360, check=True, creationflags=subprocess.CREATE_NO_WINDOW)
    result = profile / 'ntm-live-recipes.json'
    evidence = json.loads(result.read_text(encoding='utf-8'))
    if not evidence['passed']:
        raise RuntimeError(evidence['error'])
    print(json.dumps({'path': str(result), 'loaded': len(evidence['recipes']), 'sha256': sha(result),
                      'serverJars': len(json.loads((work/'input.json').read_text())['includedJarSha256'])}, indent=2))


if __name__ == '__main__':
    main()
