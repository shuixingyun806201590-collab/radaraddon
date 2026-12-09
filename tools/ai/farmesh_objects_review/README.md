# Independent observed-object review fixtures

These checks execute actual production material/capture logic or GLSL. They do not substitute a full Forge build, an installed-modpack run, Distant Horizons rendering, or a flight performance check.

## Minecraft material and vertical occupancy

```bash
python tools/ai/farmesh_objects_review/run_material_review.py \
  --runtime /absolute/path/to/official-mc-1.20.1-runtime \
  --output /absolute/path/to/review-output
```

The runtime contains the official Mojang-mapped `server-mojmap-1.20.1.jar`, its original bundled libraries, and a `classpath.txt` containing their classpath. No Minecraft palette, block state, map color, fluid, or geometry implementation is replaced. The isolated bootstrap does not perform a server data reload, so the fixture binds its actual vanilla leaves/log/fluid tag members through Minecraft's registry API. The only compile boundary is the unrelated VS live-level/shipyard guard; both methods throw if called. This fixture deliberately does not call live chunk capture.

Cases cover a hollow log house with a red roof, same-height recoloring, an odd-coordinate one-block trunk and separate canopy, pink cherry leaves, air beneath an overhang, water/lava, waterlogged stairs, glass, complete empty replacement, and overflow rejection. A deliberately over-complex solid fixture checks the optional interior-material reduction preserves exposed tops, chunk boundaries, and cavity walls/floors.

Compilation uses `-source 17 -target 17` on the host JDK because the available host omits `ct.sym`. It is a real Minecraft API compile, not a Java 17 platform-library or full-mod compatibility guarantee.

## Captured terrain through a complete 64-block group

```bash
python tools/ai/farmesh_objects_review/run_terrain_budget_review.py \
  --runtime /absolute/path/to/official-mc-1.20.1-runtime \
  --capture-classes /absolute/path/to/capture-check-output/classes \
  --client-classes /absolute/path/to/client-check-output/classes \
  --output /absolute/path/to/group-review-output
```

First run the capture and client check scripts to provide their explicitly documented boundary fixtures. This check recompiles the production capture, geometry, and vertex-writer functions. It reuses `ObservedCaptureChecks.terrain` directly, tiles its actual 384-block-high observed chunk into a 4×4 group, and measures the final raw faces, greedy quads, vertex count, and byte size. Both 1.2% and 5.5% ore fixtures include a cave, a hollow house, and a tree. This targets the concrete risk that individually valid snapshots could always overflow the client group budget. Vertex writing uses the client check's `BufferBuilder` capture boundary; no actual GL upload or gameplay timing is claimed.

## Actual GLSL compilation and pixels

```bash
python tools/ai/farmesh_objects_review/run_shader_compile.py
python tools/ai/farmesh_objects_review/run_shader_pixels.py
```

These require the system `libEGL.so.1` and `libGL.so.1` with a surfaceless Mesa desktop OpenGL context. They read the actual `far_mesh.vsh`, `far_mesh.fsh`, and JSON defaults, report shader SHA-256 hashes, and compile/link using the real driver. The second command also draws controlled one-pixel fixtures through those shaders.

Pixel cases verify actual object RGB, distinct roof/wall shading, solid/water passes, B-channel replacement of estimated terrain, continued vanilla/DH R/G ownership, absence of neighboring-chunk mask leakage, and freedom from old terrain atlas color/seabed-depth contamination. No image generation or visual mockup is involved. These isolated shader pixels do not prove complete game render-stage ordering, GPU upload pacing, shader-pack compatibility, or final gameplay appearance.
