# Shared direct radio

The active backend is revision2 on the files VPS. It uses Java21, the unchanged
JLayer1.0.1 and SVC2.6.22/opus4j JARs already present in the accepted pack.
It never loads Minecraft or opens a game world. See `docs/DIRECT_RADIO.md` for
the actual receipts and acceptance limits.

- `build.py --revision 2`: build a candidate standalone service under `.verification`.
- `deploy.py`: verify hashes, install the owned loopback service and fixed HTTPS
  route, check Nginx and reload it. Only the owned radio service may restart;
  Minecraft is untouched. Existing version directories are immutable.
- `check.py 1 --seconds 120 --pair --label repeat-r2`: measure two real TLS/Opus
  clients without recording audio; station2 uses the same client decoder.
- `jitter_check.py`: pause **only the owned radio JVM** for350ms, resume it in a
  finally block, and assert that both client buffers absorb the pause.
- `load_check.py`: ten TLS listeners and live CPU/memory/source-count evidence.
- `accept.py`: bind the wire and native-client evidence to the UI SHA256.
- `release.mjs`: create the signed40→41 release from the launcher repository;
  reusing an already published sequence is deliberately rejected.
- `delivery.py`: actual HTTPS Launcher Installer, repair and repeat in a fresh
  synthetic profile. User profiles are never passed to Installer.
- `finish.py`: final main/VPS checks and immutable revision2 public receipts.

Native fixtures use `tools/vehicle-audio/prepare.py --direct --service` and
`prepare_skat.py --direct`, inherited owner audio preferences, separate worlds
and the complete pack including DH. They must not run beside an owner's heavy
Minecraft client. Do not modify frozen candidates or overwrite old receipts to
hide failures; use a new profile/artifact revision when changing code.
