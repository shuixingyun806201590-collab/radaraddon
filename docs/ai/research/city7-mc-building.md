# Minecraft techniques for a procedural pre-war Rotterdam (1.20.1)

1 block = 1 m. **L-1** = projection layer, **L0** = facade plane, **L+1** = inner layer. **U-stair** = upside-down stair. "Back to wall" = the stair's tall side touches the wall. `create:` IDs are optional; check them against your version.
**Not in 1.20.1:** tuff stairs and tuff bricks, copper doors/trapdoors/grates, chiseled copper (all 1.21).

## 1. Facade depth

**D1. Street facades have two layers.** Brick goes in L0. Glass goes only in L+1, and only as `glass_pane`: a pane sits 7/16 into its block, so the shadow is about 1.44 blocks. Any wall wider than 5 blocks needs some depth. Side and rear walls can keep panes in L0.

```
Window section (street on the left)
        L-1   L0    L+1
 y+4          [Ln]  [B]   Ln = lintel in trim stone, 1 wider than the opening each side
 y+3          ( )   [f]   f  = white_stained_glass_pane (fanlight row)
 y+2    [T]   ( )   [g]   g  = glass_pane;  ( ) = open reveal
 y+1    [T]   ( )   [g]   T  = shutter: open trapdoor on the pier beside the opening
 y+0          [Si]  [B]   Si = stair, back to the glass (sloped sill), or bottom slab
```

- **Sills and lintels:** `smooth_sandstone`, `cut_sandstone_slab` or `smooth_quartz_slab`. Civic windows get a `chiseled_stone_bricks` keystone.
- **Shutters:** one trapdoor per side; trapdoors need no support block. Use `spruce_trapdoor` (dark, solid), `warped_trapdoor` (Dutch teal-green) or `mangrove_trapdoor` (oxblood). Apply them to about 40% of houses, all windows of a floor or none.
- **Pilasters and quoins:** facades 9 or more wide get 1-wide pilasters projecting 1 block every 3–4 blocks, each with a U-stair capital. Trim-stone quoins alternate 2 and 1 blocks long.
- **Horizontal lines:** one trim row at every floor line (flush, or a top slab at L-1).
- **Plinth:** 1–2 rows of `polished_deepslate`/`deepslate_bricks` (reads as bluestone), capped by a stair at L-1 with its back to the wall.
- **Cornice** (every flat-topped facade):

```
        L-2  L-1  L0
 y+2   [s ] [s ] [B ]   s = bottom slab (smooth_stone_slab / smooth_sandstone_slab)
 y+1        [U ] [B ]   U = U-stair, back to wall
 y+0        [c ] [F ]   F = trim-stone frieze; c = U-stair console on each pier, air between
```

- **Balconies:** a French balcony is `iron_bars` in the reveal of a tall window. A full balcony is a top-slab floor at L-1 with an `iron_bars` rail on U-stair brackets.
- **Oriels:** 3 wide, on the first floor, with the front face at L-1. Use `stripped_dark_oak_log` corner posts with panes between, a U-stair corbel row underneath, and a slab roof or balcony on top.

## 2. Wall texture and palettes

| Family | Base 75–85% | Secondary 10–20% | Accent ≤5% | Trim / plinth |
|---|---|---|---|---|
| Red brick | `bricks` | `granite`, `terracotta` | `red_nether_bricks` | smooth_sandstone / polished_deepslate |
| Dark brick | `bricks` | `red_terracotta`, `brown_terracotta` | `red_nether_bricks` | stone_bricks / deepslate_bricks |
| Yellow brick | `mud_bricks` | `packed_mud`, `terracotta` | `bricks` | smooth_quartz / polished_andesite |
| Stucco | `smooth_quartz`/`white_terracotta` | `calcite` | `diorite` | stone_bricks |
| Modernist | `white_concrete`, `calcite` | `mud_bricks` base band | coloured-concrete doors | smooth_stone_slab coping |

Create equivalents: `create:small_scoria_bricks` (dark brick), `create:cut_ochrum_bricks` (yellow brick), `create:cut_limestone` (trim).

**Noise rules:**
- Mix blocks with low-frequency noise in blobs 2–4 blocks across. Random single blocks ("splatter") look lazy.
- Never use parity patterns (checkerboard) or horizontal stripes of palette blocks.
- Keep the secondary blocks close in value to the base.
- Add about 15% more dark blocks in the bottom 2 rows, under sills and below eaves.
- Use at most 3–4 materials per facade.

## 3. Roofs

- **Pitch:** stairs alone give 45°, the Dutch minimum. For the typical pitch of about 63°, rise 2 per run 1 by putting a stair on a same-material block:

```
                     c    c = ridge cap: deepslate_tile_wall / slab (odd width -> 1-block apex)
                   s B    s = stair, back uphill; B = same-material block
                   B
               s B
               B
           u W            u = U-stair eave 1 past wall W (rear and side eaves only)
```

- **Materials:**
  - Glazed black tiles: `deepslate_tile_stairs`, plus 5–10% `polished_deepslate_stairs` near the eaves.
  - Red pantiles: `mangrove_stairs`, or `brick_stairs` with 15% `granite_stairs`.
  - Warehouses: `dark_oak_stairs`.
  - Civic buildings: `waxed_oxidized_cut_copper_stairs`.
  - Create: `create:copper_shingle_stairs`.
- **Parapets:** street gables and party walls rise 1 block above the roof surface, with a slab coping.
- **Gables:** a 2:1 roof gives a gable about W tall on a W-wide plot; use odd widths. Always outline the gable in contrasting coping stairs (`smooth_sandstone_stairs`, `stone_brick_stairs`), because 1 m curves only read when outlined.
  - *Step:* inset 1 per side every 2 rows, with a slab on each tread. The top step is 1–3 wide with a `lightning_rod` finial.
  - *Spout (warehouses):* stair edges at roof pitch, ending in a 1–3 wide spout 2 rows high with a slab cap. A loading-door column runs up the middle.
  - *Neck:* at about 40% of the gable height, step in to a neck W−4 wide (minimum 3) and 3–4 rows high. Each shoulder gets a "claw" (a stair over a U-stair, in trim stone). Top it with a stair–slab–stair pediment.
  - *Bell:* insets per side from the bottom are 0,0,1,1,1,1,2,3, with a stair at each change and a U-stair flare at the foot.
  - *Cornice:* a flat parapet with the cornice, and the roof hidden behind it. Optionally add a central raised attic 3×2 with a hoist hatch.
- **Hoist beam:** 2 `dark_oak_fence` sticking out from the apex, with a `chain` hanging from the tip. Put one on almost every gable.
- **Dormers:** 3 wide, every 4–5 blocks on long roofs, each with a mini gable.
- **Chimneys:** 1×2 brick on party walls, rising 2–3 above the ridge, with `brick_wall` pots. On about 1 in 4, put a lit `campfire` 1 block below the open top for smoke.

## 4. Ground floor and street

```
Shopfront, 7 wide
 y+5  U U U U U U U   cornice
 y+4  F F F F F F F   fascia (dark_oak_planks) + wall signs; wall banners hang over glass
 y+3  b g g b g g b   b = stripped_dark_oak_log; g = glass_pane
 y+2  b g g D g g b   D = door recessed to L+1, fanlight above
 y+1  b g g D g g b
 y+0  b r r s r r b   r = riser (polished_deepslate); s = stair step
```

- **Signs and awnings:** a `*_wall_hanging_sign` projects from a pier; awnings are top-half trapdoors at L-1.
- **Entrances:** houses get a 1–2 stair stoop with an `iron_bars` railing and the door set back 1. Use `spruce_door`, `dark_oak_door` or `warped_door`.
- **Below street level:** basement windows behind `iron_bars` in the plinth; cellar hatches of `iron_trapdoor` in the pavement.
- **Planters and lamps:** window boxes of persistent `azalea_leaves` faced with trapdoors. Every 8–12 blocks, a `lantern` hanging under a `dark_oak_fence` arm.

## 5. Variety along a row

- **Width and height:** plot width 5/6/7/8/9+ at 10/30/35/15/10%. 3–5 storeys, with neighbours differing by at most 1 storey (2 storeys at ≤10%).
- **Floor lines:** vary floor heights per house (4 vs 5) so window rows don't line up.
- **No repeats:** adjacent plots never share both gable type and palette. Emit 2–4 identical "builder's twins" 15% of the time.
- **Street mix:** about 60% brick, 20% stucco, 15% yellow, 5% special.
- **Depth:** keep facades on the building line; depth comes from stoops, oriels and cornices. Corner plots get +1 storey and an oriel.

## 6. Scale

- **Storeys:** ground floor 5 (shops 6), upper floors 4. Three-block storeys look like a dolls' house.
- **Windows:** 2×3 low, 2×2 higher, 1×2 attic, with 1-wide piers. Glass should be about 40–50% of the facade.
- **Doors:** 1×3 including the fanlight.
- **Footprints:** houses 5–9 × 10–20; warehouses 8–14 wide; civic 15–40 wide. Above about 15×15, split the roof.
- **Toy-like mistakes:** flush or 1×1 windows, no plinth, uniform heights, even-width flat apexes, eaves with no overhang or coping, saturated single-block walls, torches.

## 7. Interiors and lighting

- **Hidden light:** `light[level=10..12]` (an invisible block, added in 1.17) in the ceilings. Any block light stops hostile spawns.
- **Visible light:** `lantern` on a `chain`, `candle`.
- **Rooms:** plank floors with sideways `stripped_spruce_log` beams every 3 blocks, and a checkerboard hallway in `calcite` and `polished_blackstone`.
- **Furniture idioms:** stair chairs, fence + pressure plate tables, barrel cabinets, a `smoker` stove.

## 8. Highest payoff per block

1. Glass in L+1 with sills.
2. A 2:1 roof with parapet and coping.
3. Outlined gable shapes with a hoist beam.
4. 5/4-block storeys and 2×3 windows.
5. Constrained row variation with staggered floors.
6. Plinth and string courses.
7. A two-step cornice with consoles.
8. Clustered brick noise with weathering.
9. The shopfront module.
10. Chimneys, dormers, shutters and lanterns.

## Sources
- https://craftdex.net/de/articles/the-architecture-of-builds
- https://www.conquestreforged.com/guides/gradients
- https://westeroscraft.com/docs/building/fundamentals/gradients
- https://westeroscraft.com/docs/building/fundamentals/exteriors
- https://wiki.ronlab.site/content/minecraftwiki_en_all_maxi_2025-11/Tutorial%3ARoof_construction_guidelines
- https://wiki.ronlab.site/content/minecraftwiki_en_all_maxi_2025-11/Tutorials/Roof_decorations
- https://minecraft.wiki/w/Tutorial:Adding_beauty_to_constructions
- https://minecraft.wiki/w/Tutorial:Building_a_metropolis/Buildings_and_structures
- https://minecraft.wiki/w/Trapdoor
- https://minecraft.wiki/w/Light_(block)
- https://minesite-online.pages.dev/minecraft-base-building-guide-2026
- https://en.wikipedia.org/wiki/Dutch_gable
- https://en.wikipedia.org/wiki/Stepped_gable
- https://buffaloah.com/a/virtual/hol/amster/amstergables/
- https://dutchreview.com/cities/amsterdam/amsterdam-canal-houses/
- https://en.rotterdam.info/architecture
