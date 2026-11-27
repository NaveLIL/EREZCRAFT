import assert from 'node:assert/strict';
import { writeFileSync } from 'node:fs';
import { PrismaClient } from 'D:/repos/bublik-worktrees/minecraft-social-economy/node_modules/@prisma/client';
import { Rcon } from 'D:/repos/bublik-worktrees/minecraft-social-economy/node_modules/rcon-client';
import { ErezIdentityClient } from 'D:/repos/bublik-worktrees/minecraft-social-economy/src/modules/minecraft/services/erez-identity';
import { ShekelLedger } from 'D:/repos/bublik-worktrees/minecraft-social-economy/src/modules/minecraft/services/shekel-ledger';
import { processShekelBatch } from 'D:/repos/bublik-worktrees/minecraft-social-economy/src/modules/minecraft/services/shekel-bridge';

async function main() {
  assert.equal(process.env.EREZ_OWNED_E2E, 'social-e2e-20261102');
  assert.match(process.env.DATABASE_URL!, /^postgresql:\/\/fixture:owned_fixture_only@127\.0\.0\.1:15461\/social_fixture/);
  const phase = process.argv[2]; assert.ok(['commit', 'resume', 'finish'].includes(phase));
  const raw = new Rcon({ host: '127.0.0.1', port: 15475, password: process.env.EREZ_E2E_RCON!, timeout: 10000 });
  raw.on('error', () => undefined); await raw.connect();
  const db = new PrismaClient(); const ledger = new ShekelLedger(db); const guild = '123456789012345678';
  const identity = new ErezIdentityClient('https://auth.erezcraft.com/', process.env.EREZ_E2E_IDENTITY_TOKEN!);
  const uuid = process.env.EREZ_E2E_UUID!;
  let identityAvailable = true, member = true, drop = '', identityCalls = 0;
  const deps = {
    command: async (command: string) => {
      if (drop && command.startsWith('erezsocial_bridge transfers ' + drop + ' ')) { drop = ''; throw Error('SIMULATED_REPLY_LOSS'); }
      return { success: true, response: await raw.send(command) };
    },
    identity: async (player: string) => { identityCalls++; if (!identityAvailable) throw Error('SIMULATED_IDENTITY_OUTAGE'); return identity.resolve(player); },
    member: async () => member, ledger, current: () => true,
  };
  const status = async () => JSON.parse(await raw.send('erezsocial_fixture status'));
  const bound = await identity.resolve(uuid); assert.ok(bound && bound.uuid === uuid);
  const wallet = async () => (await db.economyProfile.findUniqueOrThrow({ where: { guildId_userId: { guildId: guild, userId: bound!.discordId } } })).wallet;
  const request = async (direction: string, amount: number) => { await raw.send(`erezsocial_fixture request ${direction} ${amount}`); };
  const proof: Record<string, unknown> = { phase, passed: false, actualRcon: true, actualPostgres: true, actualErezIdHttps: true, productionWalletsChanged: false };
  try {
    assert.equal((await status()).ready, true);
    if (phase === 'commit') {
      // The URL guard above permits only this disposable three-table fixture.
      await db.economyTransaction.deleteMany(); await db.operationClaim.deleteMany(); await db.economyProfile.deleteMany();
      await db.economyProfile.create({ data: { guildId: guild, userId: bound!.discordId, wallet: 100 } });
      assert.equal((await status()).balance, 100); await request('fromdiscord', 30);
      drop = 'settle'; await assert.rejects(processShekelBatch(guild, deps), /SIMULATED_REPLY_LOSS/);
      assert.equal(await wallet(), 70); assert.equal((await status()).balance, 100);
      assert.equal((await status()).receipts[0].phase, 'REQUESTED');
      proof.sqlCommitBeforeLostReply = true;
    } else if (phase === 'resume') {
      identityAvailable = false; const before = identityCalls;
      assert.equal(await processShekelBatch(guild, deps), 1); assert.equal(identityCalls, before);
      assert.equal((await status()).balance, 130); assert.equal(await wallet(), 70);
      identityAvailable = true; await request('todiscord', 20);
      drop = 'ack'; await assert.rejects(processShekelBatch(guild, deps), /SIMULATED_REPLY_LOSS/);
      assert.equal((await status()).balance, 110); assert.equal(await wallet(), 90);
      assert.equal((await status()).receipts[0].phase, 'APPLIED'); proof.recoveredAfterColdRestart = true; proof.lostAckAfterBothCommits = true;
    } else {
      identityAvailable = false; const before = identityCalls;
      assert.equal(await processShekelBatch(guild, deps), 1); assert.equal(identityCalls, before);
      assert.equal(await processShekelBatch(guild, deps), 0);
      assert.equal((await status()).balance, 110); assert.equal(await wallet(), 90);
      identityAvailable = true; await request('fromdiscord', 1000); assert.equal(await processShekelBatch(guild, deps), 1);
      await new Promise(resolve => setTimeout(resolve, 2100)); member = false; await request('todiscord', 10);
      assert.equal((await status()).balance, 100); assert.equal(await processShekelBatch(guild, deps), 1);
      assert.equal((await status()).balance, 110); assert.equal(await wallet(), 90);
      assert.equal(await processShekelBatch(guild, deps), 0); assert.equal((await status()).balance + await wallet(), 200);
      assert.equal(await db.economyTransaction.count(), 2); assert.equal(await db.operationClaim.count(), 4);
      assert.ok((await status()).receipts.every((t: any) => t.phase === 'ACKED'));
      proof.repeatedDeliveryNoDuplicate = true; proof.rejectedReservationRefunded = true; proof.finalCombinedShekels = 200; proof.auditEntries = 2;
    }
    proof.passed = true;
    writeFileSync(process.env.EREZ_E2E_RESULT!, JSON.stringify(proof, null, 2) + '\n'); console.log(JSON.stringify(proof));
  } finally {
    if (process.env.EREZ_E2E_STOP === '1') { await raw.send('save-all flush'); await raw.send('stop').catch(() => undefined); }
    await raw.end(); await db.$disconnect();
  }
}
main().catch(error => { console.error(error instanceof Error ? error.message : 'Fixture failed'); process.exitCode = 1; });
