# R11/R12 priority audit checkpoint (P0/P1/P2)

Base f06c164d92bc365aff3e00698647eb2580eef4aa. This is a bounded candidate on fix/farmesh-r10-stalls, not a verified fix for all priority items.

## Implemented changes
- e1b7604: reuse exact camera X/Z + tier/cell inputs and unchanged ordered ring-key snapshots. Still run cache pruning, speed estimate, direction-dependent ordering and coverage work. No camera quantization, changed radius or reduction of geometry. Default on, A/B -Dradar.farmesh.opt.noRingReuse=true.
- 5b95f6f / e0e3654: bounded time reservation for atomic colour atlas flush; keep 250us minimum lane budget where possible, reserve at most half of budget; estimate capped at 20ms. No deferred atlas publication or hard bound on a single GL call. Only applied to strict/pressure lane path. Default on, A/B -Dradar.farmesh.opt.noFlushReserve=true. Reset estimates and frame colour accounting on world change.
- 23a2adc: worker-only DH read history uses primitive long map; preserve zero-value membership, TTL/retry and world epoch handling. Existing data-read policy is unchanged.
- 4d862c8 / 8063bd0: default manual seated audit now separately counts loaded/unloaded/changed endpoint observations for stored player coordinate and actual camera coordinate, split by front/back and missing Pre. Stored position can be in shipyard; camera is not seat coordinate. Uses existing ClientLevel.hasChunk API (also used in DhGroundDhProbe); does not request loads. Endpoint checks do not imply continuous chunk presence. No forced entity render.

## Executed offline tests
- Exact DhGroundUploadPacer blob ace291b07804419351231267fdf5419fbdfe9534 and FlushReserveCheck blob 32bcae444541c2c0dd105704d9898bc4144535b1 compiled locally with javac --release 17 and ran 118909 budget/estimate cases PASS.
- Exact DhGroundStallSampler blob 51bf3c83701d36ddf61f4614513093d94f6518cf and StallSamplerCheck blob 88e88cc0442c478b4d93a782a0b451442946a375 compiled locally with javac --release 17; default lock-owner mode 19 checks PASS, explicit false 19 PASS. This checks admission/signatures, not actual lock ownership.
- 23/23 structural source assertions on latest changes. Full Forge build and real GL validation not available. Ring reuse and fastutil integration have not been executed in-game. No measured FPS gain.

## Priority status / remaining work
P0: DH lock owner and local-player visibility root cause still unconfirmed. Use default normal trace and separate trace start stacks. Compare optional noDhL1Feed=true only in a separate run. Do not bypass DH locks or force local render. Need matched missing-model time, player/camera chunk groups and actual owner evidence (JVM may not report it).
P1: rings, atomic flush reservation implemented; third-party VS JSON delta and server chunk/ticket long-tail remain open. Spark server report is whole-session including idle/startup and not a client profile; acquire separate matched live client/server samples. No physical or entity tracking rules modified.
P2: read-history allocation reduction implemented; GC attribution and TAOV client sync need live allocation/stack evidence and exact dependency versions/source. No heap tuning or third-party patch applied.
All new normal optimizations default on; two diagnostics default on only during relevant manual traces. DH L1 isolation remains off. Preserve integration branch and frozen V4e.1. Compile this branch before any game test; compare identical settings, routes, altitude, shader and camera, capture TXT/CSV and latest.log. Do not declare all priorities resolved until matched runtime evidence passes.
