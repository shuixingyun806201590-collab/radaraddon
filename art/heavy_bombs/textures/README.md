# FAB Minecraft albedo atlases

`fab3000.png` and `fab9000.png` are finished 512×512 atlas overrides, loaded by
`build.py` before the existing rack texture is packed. Keep their dimensions,
alpha masks, UV islands and padding unchanged. GBU-57 is not overridden.

The user rejected the first mottled texture as too busy. The current local
revision uses clean, almost uniform painted metal; only the original atlas seams,
small edge accents and FAB-3000 marking remain prominent.
`mc-metal-source.png` is the revised image-generation source. It is reduced to
32×32, converted to grayscale and posterized to 32 levels WITHOUT normalization,
then enlarged to 64×64 with nearest sampling. A tiled 512×512 copy modulates the
original albedo RGB by `0.98 + 0.02 * pattern`; original alpha is retained.
Original atlases are in commit cf52b49fc2c5384bd4c963c49558f36bf9cffd32.
Do not normalize the pattern or restore the old high-contrast camouflage.
The user approved uploading this revision on 2026-10-27.

FAB-9000 follow-up: the user requested texture-only refinement. The generated
`fab9000-panel-source.png` is reduced to 66×1, quantized to eight colors without
dithering, then repeated vertically to 66×12. It replaces only the main body UV
island at (77,2), with one pixel of edge padding. It adds two slim assembly seams
and a narrow ochre stripe, leaving large areas plain. Mesh JSON, UVs, glTF and
geometry buffers are unchanged; GLB and BBModel changes only embed the new PNG.
Preview: `preview/fab9000-refined-hero.png` and `fab9000-refined-side.png`.
Upload authorized on 2026-10-27; no game deployment requested.

Run `python art/heavy_bombs/build.py` to export GLB, glTF, BBModel and staging
assets. Copy the two resulting projectile PNGs from `game_ready` into
`src/main/resources/assets/radaraddon/textures/sam/` when updating game assets.
The imported rack texture remains unchanged.
