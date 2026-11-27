# EREZ Create Compatibility

Small Apache-2.0 adapter for Brewery 2.1.13 and Sable 2.0.6. It registers no items,
blocks, recipes, packets or world generation. Original third-party and Interstice
JARs remain intact.

The unmodified combination duplicated seven drinks into fourteen when a filled
eight-block Brewery barrel was assembled in Sable and then broken. Read-only
inspection of the saved entity regions confirmed both stacks. Sable copies the
block-entity NBT before removing the source blocks; Brewery interpreted that
removal as destruction, dropped the old inventory and dismantled peer parts.

The adapter wraps Sable's common `moveBlocks` call in an exception-safe, nested,
thread-local source scope. Brewery's four barrel removal callbacks bypass their
destructive behavior only for positions actually being transferred in that
source level. Vanilla block-entity cleanup is retained. Unrelated and destination
containers keep ordinary removal behavior; normal destruction still drops the
inventory. No work is added to driving or rendering loops.

Build with `tools/create-expansion/BuildCompat.py` using the pinned pack classpath
and cached MixinExtras 0.5.3. Runtime MixinExtras is already supplied by NeoForge.
The compatibility JAR is recorded separately from the seven official addon JARs.

See `docs/CREATE_EXPANSION.md` and its JSON receipts for acceptance and release
status. Dedicated tests cover relocation, exact drink counts, ordinary destruction
and destruction of an unrelated barrel while another transfer scope is active.
