# V3 hydrology pure Java checks

Run `python tools/ai/continent_hydrology_v3/hydrology/run_checks.py` with JDK 17. `TERRAIN_JDK` may point to another JDK 17 installation. The fixture uses the actual production guide, builder, shaping, lake/index classes, `CampaignSingleZone` and `ZoneFieldConstants`. Its unused world-installation bridge is a transparent stand-in; it does not test Forge hooks, actual chunk decoration or fluid ticks.

Observed run (2026-12-12):

```text
fixtureChecks=8124
shoreContactChecks=32303 contacts=63 adjacentPairs=19111
seed=12345 samples=3304 riverPoints=50928 reaches=20 mountainLakes=2 giantLakes=3 checks=87750
seed=42 samples=3008 riverPoints=46636 reaches=14 mountainLakes=2 giantLakes=3 checks=138167
seed=-174 samples=3018 riverPoints=46813 reaches=19 mountainLakes=2 giantLakes=3 checks=189623
PASS 189623 pure hydrology assertions
```

The straight-river fixture measures continuous actual water columns rather than an influence radius. It checks a water span of at least 100 blocks and a core at least 40 blocks wide whose depth is 20 or more. Negative coordinates and bucket seams are compared against an independent brute-force union of all river-point disks. Lake shoreline samples use the same immutable basin object that production uses, and the query must return a uniform level throughout the lake. A v2 read/write must preserve both its version and the exact serialized bytes; its old depth rule and 3D noise remain active.

Generated-guide cases use an explicit synthetic height function so they are hydrology tests, not evidence of actual Minecraft world generation. They exercise source extension, lake attachment, non-increasing downstream levels, matching reach junctions, shared lake/river levels, main-channel depth, kilometre-scale lake dimensions and byte-identical reloads. Real Minecraft density, saved v2 oracle and surface-generation checks are recorded by the independent review suite.

The shore-contact regression covers a wide channel whose centreline stays outside a lake while its water touches the lake shore. It verifies that the contacting footprint shares the lake level, the upstream approach descends gradually, and a nearby parallel channel with no footprint contact keeps its independent level. It also queries 19,111 pairs of actual adjacent wet columns across the side join. The independent native suite originally found a seven-block water wall at seed 12345, `(-11841,12718)` near lake level 84; after the footprint-aware repair both adjacent columns are level 84. Its before/after evidence is in `tools/ai/continent_hydrology_20261212/review/`.
