import assert from 'node:assert/strict';
import { execFileSync, spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const tools = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(tools, '../..');
const target = path.join(root, '.verification/port-market');
const runtime = path.join(root, '.verification/client-comfort-dedicated-20261010/runtime');
const base = path.join(root, '.verification/family-voyage/run-zpupxa/server');
const released = path.join(root, '.verification/family-release59/source');
const jdk = path.join(root, '.verification/toolchain/jdk-21.0.12.1+1/bin');
const market = path.resolve(root, process.argv[2] ?? 'build/libs/erez-port-market-0.1.0.jar');
const social = path.join(target, 'social/erez-social-0.1.1.jar');
const lc = path.join(released, 'mods/lightmanscurrency-1.21-2.3.0.6.jar');
const run = fs.mkdtempSync(path.join(target, 'orders-'));
const classes = path.join(run, 'classes');
const server = path.join(run, 'server');
const mods = path.join(server, 'mods');
const config = path.join(server, 'config');
const normalize = value => value.replaceAll('\\', '/');
const settings = { cwd: root, windowsHide: true, stdio: 'inherit' };
const sha256 = file => createHash('sha256').update(fs.readFileSync(file)).digest('hex');

for (const dir of [mods, config, path.join(classes, 'META-INF')]) fs.mkdirSync(dir, { recursive: true });
const candidates = [market, social, lc].map(file => {
    const staged = path.join(mods, path.basename(file));
    fs.copyFileSync(file, staged);
    assert.equal(sha256(file), sha256(staged), `${file} changed while staging`);
    return staged;
});
const classpath = fs.readFileSync(path.join(root, '.verification/create-expansion-r1/compile-classpath.txt'), 'utf8').trim();
const compileArgs = path.join(run, 'compile.args');
fs.writeFileSync(compileArgs, `-proc:none\n-encoding UTF-8\n-cp "${candidates.map(normalize).join(';')};${classpath}"\n-d "${normalize(classes)}"\n"${normalize(path.join(tools, 'MarketOrdersCheck.java'))}"\n`);
execFileSync(path.join(jdk, 'javac.exe'), ['@' + compileArgs], settings);
fs.writeFileSync(path.join(classes, 'META-INF/neoforge.mods.toml'),
    'modLoader="javafml"\nloaderVersion="[4,)"\nlicense="Apache-2.0"\n[[mods]]\nmodId="erez_market_orders_check"\nversion="1"\ndisplayName="Isolated port orders check"\n');
execFileSync(path.join(jdk, 'jar.exe'), ['--create', '--file', path.join(mods, 'market-orders-check.jar'), '-C', classes, '.'], settings);
for (const name of fs.readdirSync(path.join(base, 'mods'))) {
    if (/^(erez-family-planning|family-voyage-probe|Female-Gender-Mod)/.test(name)) continue;
    fs.copyFileSync(path.join(base, 'mods', name), path.join(mods, name));
}
for (const name of ['lightmanscurrency-common.txt', 'lightmanscurrency-server.txt']) {
    fs.copyFileSync(path.join(released, 'config', name), path.join(config, name));
}
fs.cpSync(path.join(released, 'config/lightmanscurrency'), path.join(config, 'lightmanscurrency'), { recursive: true });
fs.copyFileSync(path.join(base, 'vm-args.txt'), path.join(server, 'vm-args.txt'));
fs.writeFileSync(path.join(server, 'eula.txt'), 'eula=true\n');

fs.writeFileSync(path.join(server, 'server.properties'),
    'server-ip=127.0.0.1\nserver-port=0\nlevel-name=fixture\nlevel-type=minecraft:flat\ngenerate-structures=false\nonline-mode=false\nenforce-secure-profile=false\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\nenable-rcon=false\n');
console.log(run);
const [marketSha256, socialSha256, lightmansCurrencySha256] = candidates.map(sha256);
const proof = { marketSha256, socialSha256, lightmansCurrencySha256 };
for (const phase of ['warm', 'cold']) {
    const logFile = path.join(server, `${phase}.log`);
    const log = fs.openSync(logFile, 'wx');
    const args = ['-Xms256m', '-Xmx2800m', '-XX:ActiveProcessorCount=2', `-Derez.market.orders.phase=${phase}`,
        '@vm-args.txt', '@' + path.join(runtime, 'classpath-args.txt'), '@' + path.join(runtime, 'program-args.txt')];
    const child = spawn(path.join(jdk, 'java.exe'), args, { cwd: server, windowsHide: true, stdio: ['ignore', log, log] });
    fs.closeSync(log);
    const timeout = setTimeout(() => child.kill(), 240_000);
    const exit = await new Promise((resolve, reject) => {
        child.once('error', reject);
        child.once('exit', resolve);
    }).finally(() => clearTimeout(timeout));
    const logText = fs.readFileSync(logFile, 'utf8');
    assert.equal(exit, 0, logText.slice(-7000));
    assert.match(logText, /Started \[DhServerWorld\] of type \[SERVER_ONLY\]/);
    const result = path.join(server, `market-order-fixture-${phase}.json`);
    assert.ok(fs.existsSync(result), logText.slice(-7000));
    proof[phase] = JSON.parse(fs.readFileSync(result, 'utf8'));
    assert.equal(proof[phase].passed, true);
}
fs.writeFileSync(path.join(run, 'proof.json'), JSON.stringify(proof, null, 2) + '\n');
console.log(JSON.stringify(proof));
