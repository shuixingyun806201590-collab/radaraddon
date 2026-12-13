# N90M / Z90M body and controller resources

Baseline: `integrate-sead-dead-20261210@ed9a201e6e3e0a3ff41f6fea7c6690ade97a9681`.
The local exact-file baseline is `4ad1744`; it contains the same fetched blob bytes,
not a source-history clone. The original fixtures and their manifest stay unchanged.

## Changes

Coordinates below are in the original VMod grid, before TAOV offsets.

| Model | AI schematic | AI manager | Ground core | Weapon mount | Ground placement anchor |
| --- | --- | --- | --- | --- | --- |
| N90M | `(0,-1,0)` | `(1,-1,0)` | `(3,-1,0)` | CBC `(2,-2,0)` | `(2,-2,0)` |
| Z90M | `(-1,-1,0)` | `(0,-1,0)` | `(3,0,0)` | RCWS `(1,1,0)` | `(1,-1,0)` |

The two AI cells replace named internal armour cells below the roof. The N90M
ground core previously occupied `(5,-1,0)`, inside a turret glue box. It exchanges
places with the armour at `(3,-1,0)`; the old cell retains matching armour.
All three controllers now stay outside the moving turret glue boxes. Existing
weapon/track/companion/mount blocks retain their positions and block data.

Both generated copies have an explicit `DriveModel` and a single sealed APS
launcher with its existing four rounds plus `aps_sealed=1` and
`aps_sealed_remaining=4`. N90M metadata uses `cbc`, Z90M uses `rcws`; both retain
west-facing cores. Elevation metadata is -5/+25 degrees for the N90M CBC cannon
and -60/+60 degrees for the Z90M native RCWS. Ground placement anchors stay at the
hull floor. The combat implementation owns targeting and the requested reload
times; the generator does not implement weapon timing.

The original N90M's eight entities are all Create super-glue entities. Their
eight exact regions are preserved in both output coordinate frames. Z90M's
fixture has zero entities; its four UR77 launchers are retained. The immutable
`.vschem` source files, including their full `entityData`, are not rewritten.

## Validation

- `python tools/ai/guards_blueprint.py --check` passes: generated resources exactly
  match the packing result, 222 N90M cells and 150 Z90M cells.
- `python tools/ai/test_guards_blueprint.py` passes against the actual original
  VMod fixtures. This checks every coordinate/state/NBT entry, permits only the
  listed cell exchanges and additive tags, checks all glue bounds, ensures the
  three controllers stay on the hull, and cross-checks TAOV and ground resources.
- The same hidden-controller test rejects both old bundled resources from the
  baseline. `baseline-negative.json` records the actual rejection.
- `result.json` pins the six source/resource file hashes used for these results.

These are offline resource and conversion checks. Game spawning, assembled
turret animation, targeting and firing require runtime verification with the
combined Java changes. Existing spawned vehicles are not rewritten by this tool;
use newly spawned N90M / Z90M vehicles to test the changed body layout.
