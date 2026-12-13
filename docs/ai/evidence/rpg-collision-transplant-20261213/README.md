# PR17 collision repair transplanted onto current integration

- Current upstream: `ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`.
- Original PR17 head: `a5286d78ca18ff6fd84f62cb51499e2355fc1c63`.
- Local exact-source baseline: `1222aca39f392bb4bce5bbfebe25afe11b652b33`.
- Production scope: the original eleven PR17 paths only. Eight trailing empty
  EOF lines from the historical patch were removed; no behavioral change.

Nine production files match PR17 after that EOF normalization. `VsPhysics` keeps
all current methods and adds only the original eight-line `mountedShip` facade.
`WorldShipRayClip` keeps the current loaded-chunk/DDA implementation and adds the
original face-preserving contact wrappers. In particular, the current `loadedChunk`
and seven related traversal/transform methods remain byte-for-byte unchanged.

PR52's current `BreadRpgTerminal` is compiled unchanged by this rerun, including
its panel impact feedback, flash, nearby/far explosion sounds and combat effects
transport calls. Both current HE/HEAT procedures and the other seven compile
dependencies retain their exact current Git blobs. No PR52 production file is
overwritten with an old PR17 dependency. `preservation.json` records these checks;
`production-manifest.json` identifies each transplant source and resulting blob.

## Actual verification

Command:

```bash
python tools/ai/rpg_collision_regression/run.py --baseline-ref 1222aca \
  --output docs/ai/evidence/rpg-collision-transplant-20261213/candidate.json
```

Candidate: **123/123 assertions pass**. Current pre-transplant baseline: **3/3
original defects reproduced** (HEAT and HE cross the nearby wall, and the real
twelve-block safety gate rejects the valid contact). The Java assertion sources
are unchanged from PR17. See `run.log`, `candidate.json`, and `baseline.json`.

The historical harness initially lacked the API shapes added by PR52. Only
three test boundaries were extended: flash constant; combat effects forwarding
to the pre-existing recording world; and a non-panel `SingleUsePanel` adapter.
The native SingleUsePanel implementation and real particle/sound transport are
not tested by this suite. Preserved feedback is established by exact production
blob comparison, not claimed as an in-game visual/audio test.

The runner compiles real RPG classes and selected real methods against explicit
Minecraft/Forge/VS API doubles. It uses Java 21.0.13.1's compiler module with
`-source 17 -target 17`; this is not a complete Forge build or Java 17 standard
library ABI check. Actual DDA chunk traversal, moving/rotating VS runtime,
dedicated server/client, APS integration, `reobfJar`/`sealCores` and deployment
remain unverified here. No deployable jar was produced.

## Rerun in the full repository

The command above is the actual local exact-snapshot run. In a full repository use `--baseline-ref ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`; local `1222aca` is not a remote project commit. Independent review is in `review/FINAL.md`.
