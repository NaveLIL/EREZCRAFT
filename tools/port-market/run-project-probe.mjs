import assert from 'node:assert/strict';
import { execFileSync, spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const tools = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(tools, '../..');
const jdk = path.join(root, '.verification/toolchain/jdk-21.0.12.1+1/bin');
const fixture = path.join(root, '.verification/family-planning-e2e/run-11');
const stage = path.join(root, '.verification/family-release59/source/mods');
const runtime = path.join(root, '.verification/client-comfort-dedicated-20261010/runtime');
const probeRoot = path.join(root, '.verification/port-project-check');
const jar = path.resolve(root, process.argv[2] ?? 'build/libs/erez-port-market-0.1.0.jar');
const social = path.resolve(root, process.argv[3] ?? '.verification/port-market/social/erez-social-0.1.1.jar');
const interstice = 'interstice-0.7.0-preview.159-skat-docking-r10.jar';
const dh = 'DistantHorizons-3.3.3-1.21.1-fabric-neoforge.jar';
const files = [interstice, 'create-1.21.1-6.0.10.jar', 'create-aeronautics-bundled-1.21.1-1.3.2.jar',
    'azurecortex-neoforge-1.21.1-0.1.7.jar', 'lightmanscurrency-1.21-2.3.0.6.jar'];
const hash = file => createHash('sha256').update(fs.readFileSync(file)).digest('hex');
const normalized = file => file.replaceAll('\\', '/');
const settings = { cwd: root, stdio: 'inherit', windowsHide: true };

fs.mkdirSync(probeRoot, { recursive: true });
const run = fs.mkdtempSync(path.join(probeRoot, 'run-'));
const serverDir = path.join(run, 'server');
const mods = path.join(serverDir, 'mods');
const classes = path.join(run, 'classes');
const testData = path.join(serverDir, 'fixture/datapacks/port-project-fixture');
const dimensions = path.join(testData, 'data/interstice/dimension');
for (const dir of [mods, path.join(classes, 'META-INF'), dimensions]) fs.mkdirSync(dir, { recursive: true });
fs.writeFileSync(path.join(testData, 'pack.mcmeta'), JSON.stringify({ pack: {
    pack_format: 48, description: 'Fresh synthetic ground for the isolated NS-01/Anchor project probe',
} }));
fs.writeFileSync(path.join(dimensions, 'islands_v6.json'), JSON.stringify({ type: 'interstice:islands_tall', generator: {
    type: 'minecraft:flat', settings: { biome: 'minecraft:ocean', structure_overrides: [],
        layers: [{ block: 'minecraft:bedrock', height: 1 }] },
} }));
console.log('Owned port project fixture:', run);
const args = fs.readFileSync(path.join(fixture, 'compile.args'), 'utf8')
    .replace(/-cp "/, `-cp "${normalized(path.join(stage, interstice))};`)
    .replace(/-d "[^"]+"/, `-d "${normalized(classes)}"`)
    .replace(/"[^"]+\/FamilyE2EProbe\.java"/, `"${normalized(path.join(tools, 'PortProjectProbe.java'))}"`);
const javacArgs = path.join(run, 'compile.args');
fs.writeFileSync(javacArgs, args);
execFileSync(path.join(jdk, 'javac.exe'), ['@' + javacArgs], settings);
if (process.argv.includes('--compile-only')) process.exit(0);
fs.writeFileSync(path.join(classes, 'META-INF/neoforge.mods.toml'), [
    'modLoader="javafml"', 'loaderVersion="[4,)"', 'license="Apache-2.0"', '[[mods]]',
    'modId="erez_port_project_probe"', 'version="1"', 'displayName="Isolated Port Project probe"', '',
].join('\n'));
execFileSync(path.join(jdk, 'jar.exe'), ['--create', '--file', path.join(mods, 'port-project-probe.jar'), '-C', classes, '.'], settings);
for (const file of fs.readdirSync(path.join(fixture, 'server/mods'))) {
    if (!file.startsWith('erez-family-planning-') && !file.startsWith('owned-family-e2e')) {
        fs.copyFileSync(path.join(fixture, 'server/mods', file), path.join(mods, file));
    }
}
for (const file of files) fs.copyFileSync(path.join(stage, file), path.join(mods, file));
for (const file of [jar, social]) fs.copyFileSync(file, path.join(mods, path.basename(file)));
fs.copyFileSync(path.join(fixture, 'server/vm-args.txt'), path.join(serverDir, 'vm-args.txt'));
fs.writeFileSync(path.join(serverDir, 'eula.txt'), 'eula=true\n');

fs.writeFileSync(path.join(serverDir, 'server.properties'),
    'server-ip=127.0.0.1\nserver-port=0\nlevel-name=fixture\nlevel-type=minecraft:flat\ngenerate-structures=false\nonline-mode=false\nenforce-secure-profile=false\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\nenable-rcon=false\n');
assert.equal(hash(path.join(mods, dh)), '864e70def5b0d54d619b940b66bb2784e91d3f3fc253064fdc1b3fc5786cbfab');
assert.equal(hash(path.join(mods, interstice)), '97a351c4b3914c64689ffe51495ed5de518f2bfd3470ddf031a64c4999158125');
const marketSha256 = hash(path.join(mods, path.basename(jar)));
const socialSha256 = hash(path.join(mods, path.basename(social)));
console.log('Market SHA256:', marketSha256);
for (const mode of ['warm', 'cold']) {
    fs.writeFileSync(path.join(serverDir, '.owned-port-project'), mode + '\n');
    const logPath = path.join(serverDir, mode + '.log');
    const fd = fs.openSync(logPath, 'wx');
    const heap = process.env.EREZ_PORT_PROJECT_PROBE_HEAP ?? '2600m';
    const instance = spawn(path.join(jdk, 'java.exe'), ['-Xms384m', '-Xmx' + heap, '-XX:ActiveProcessorCount=2',
        '@vm-args.txt', '@' + path.join(runtime, 'classpath-args.txt'), '@' + path.join(runtime, 'program-args.txt')],
        { cwd: serverDir, stdio: ['ignore', fd, fd], windowsHide: true });
    fs.closeSync(fd);
    const deadline = setTimeout(() => instance.kill(), 420_000);
    const exit = await new Promise((resolve, reject) => instance.once('error', reject).once('exit', resolve))
        .finally(() => clearTimeout(deadline));
    const lines = fs.readFileSync(logPath, 'utf8');
    console.log(lines.split('\n').filter(line => /Project fixture phase|PASS port project|AssertionError|^Exception/.test(line)).slice(-20).join('\n'));
    assert.equal(exit, 0, `${mode} exit code, see ${logPath}`);
    assert.match(lines, /Started \[DhServerWorld\] of type \[SERVER_ONLY\]/);
    const failure = path.join(serverDir, 'port-project-failure.txt');
    assert.ok(!fs.existsSync(failure), fs.existsSync(failure) ? fs.readFileSync(failure, 'utf8') : '');
    assert.equal(fs.readFileSync(path.join(serverDir, `port-project-${mode}.txt`), 'utf8'), 'PASS');
}
fs.writeFileSync(path.join(run, 'proof.json'), JSON.stringify({ passed: true, warmCold: true,
    plotAndPermissions: true, physicalConstruction: true, twoOrdinaryDonors: true, actualSkatMooring: true,
    sameShipAndSignedLockerRequired: true, syntheticMovementBetweenPorts: true, fixtureVoyageDistanceMeters: 35,
    longRouteSetupBoundsValidated: true, fixtureTerrainGenerator: 'flat',
    ordinaryCargoRejected: true,
    fuelBunkerTransfersConserved: true, completedLedgerSurvivesColdRestart: true, marketSha256, socialSha256,
    intersticeSha256: hash(path.join(mods, interstice)), distantHorizons: '3.3.3' }, null, 2) + '\n');
