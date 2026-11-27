# EREZ NTM Compatibility

Community addon by EREZ Dev, not made by SecretAgent12 and not affiliated with NTM: Decentralized Edition.

This separate Apache-2.0 addon targets the unmodified NeoForge 1.21.1 beta.14 release of [NTM: Decentralized Edition](https://github.com/SecretAgent12/NTM-Decentralized-Edition) and Open Parties and Claims 0.33.0. It contains no NTM assets. NTM keeps its own licenses, credits and original JAR.

The addon provides exact scalar math on processors without hardware FMA, an allocation-free decay kernel, claim checks for MK5 terrain work and Sable bodies, nonblocking visibility checks while nuclear terrain loads, loaded-only radiation shielding checks, priority loading for neighbours needed to publish fallout work, and release of a redundant client baking cache. Explosion sizes and radiation are retained. These are targeted compatibility fixes, not a guarantee for every NTM weapon or arbitrary concurrent explosions.

Build from the EREZCRAFT workspace with `python tools/ntm/BuildCompat.py` after preparing the pinned Java 21 / NeoForge compile classpath and the original dependency JARs. The script records checksums and runs raw-bit comparisons. Test fixtures in `tools/ntm` use synthetic worlds and are never installed in the published pack.

The corresponding upstream source is commit `cb1f3d28c3bc11629a3bd96d128bde4ba639603f`. Its source archive, LGPL/GPL texts, additional notices and asset licenses accompany the EREZCRAFT download offer. The original project and its contributors retain their rights.
