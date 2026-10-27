# FAB Minecraft albedo atlases

`fab3000.png` and `fab9000.png` are finished 512×512 atlas overrides, loaded by
`build.py` before the existing rack texture is packed. Keep their dimensions,
alpha masks, UV islands and padding unchanged. GBU-57 is not overridden.

`mc-metal-source.png` is the image-generation source for the pixel clusters.
The source was reduced to 32×32, converted to grayscale, normalized and quantized
to five levels, then enlarged to 64×64 with nearest sampling. A tiled 512×512
copy modulates the original albedo RGB by `0.82 + 0.36 * pattern`; original alpha
is retained. Original atlases are in commit cf52b49fc2c5384bd4c963c49558f36bf9cffd32.
This gives roughly 16 chunky cells per metre without changing UVs or geometry.

Run `python art/heavy_bombs/build.py` to export GLB, glTF, BBModel and staging
assets. Copy the two resulting projectile PNGs from `game_ready` into
`src/main/resources/assets/radaraddon/textures/sam/` when updating game assets.
The imported rack texture remains unchanged.
