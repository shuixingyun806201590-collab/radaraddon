# DH ownership bridge: verified target ABI

The bridge is optional and has no hard DH imports. Unsupported layouts and missing
matching upload footprints must leave ownership unavailable. They must never be
replaced by a configured radius or a whole section bounding box.

## Official reference artifacts

| DH / Minecraft | Official Modrinth version | SHA-1 |
| --- | --- | --- |
| 3.2.0-b / 1.20.1 Forge/Fabric | `FWGxbEM3` | `5667440fdca4d4543c345c9ba6fda2dda64928ca` |
| 2.4.5-b / 1.20.1 Forge/Fabric | `lC6CwqPp` | `ce3814dd5971edda4d04c3a42ef0df5c6cf8e10d` |

Sources: [3.2.0-b artifact](https://modrinth.com/mod/distanthorizons/version/FWGxbEM3)
and [2.4.5-b artifact](https://modrinth.com/mod/distanthorizons/version/lC6CwqPp).
Method descriptors and instruction order were inspected with the JDK `javap`
module against those downloaded jars, without starting Minecraft.

## Selected opaque pass

Both hooks target `com.seibel.distanthorizons.core.render.renderer.LodRenderer`.

* 3.2: `renderTerrain(IDhTerrainRenderer, RenderBufferHandler,
  core.render.RenderParams, boolean, IProfilerWrapper):void` returns after the
  selected terrain renderer has consumed `getColumnRenderBuffers()`.
* 2.4.5: `renderLodPass(IDhApiShaderProgram, RenderBufferHandler,
  core.render.renderer.RenderParams, boolean):void` owns the GL draw loop.

Only opaque passes with the same actual `ClientLevel` object and exact main
camera are accepted. Shadow and nested skipped frames are rejected. The selected
list is the public `SortedArraySet`, using `size()` and `get(int)`; it is not
assumed to implement `java.util.List` or `Iterable`.

## Upload association without changing future semantics

Target: `core.dataObjects.render.bufferBuilding.LodBufferContainer`.

**3.2:** the static `tryMakeAndUploadBuffersAsync(long, IDhClientLevel,
ArrayList, ArrayList):CompletableFuture` receives final opaque CPU bytes. Its
instruction order constructs a fresh container synchronously, then queues GPU
work. HEAD copies the footprint; constructor
`<init>(long, core.pos.blockPos.DhBlockPos)` RETURN attaches the token only when
its section position matches. `buffersUploaded` remains false until DH finishes
the upload. Method RETURN removes the thread-local token. No future is replaced.

**2.4.5:** `makeAndUploadBuffersAsync(LodQuadBuilder):CompletableFuture` builds
the opaque CPU `ArrayList` synchronously into local slot 3, followed by transparent
bytes in slot 4. The first `ArrayList` STORE captures ownership and clears any
previous upload's attached footprint on this container. In
`lambda$makeAndUploadBuffersAsync$0(ArrayList,ArrayList):void`, bytecode sets
`buffersUploaded=true` at offsets 49–51, then calls the original future's
`complete(this)` at offsets 54–59. The FIELD/PUTFIELD/AFTER injection attaches the
matching pending snapshot between those operations. The future object and its
cancellation behavior remain unchanged; CPU buffers are freed afterwards.

## Vertex layout and ownership granularity

Both jars write four consecutive 16-byte vertices per quad. X/Y/Z are unsigned
shorts at offsets 0/2/4; normal index is the byte at offset 13. The UP and DOWN
indices are 1 and 0. The 3.2 texture id replaces padding at bytes 14–15 without
changing position or normal offsets. The GL position attribute is unsigned short.
`ColumnRenderSource` contains 64 by 64 columns, with data detail equal to section
detail minus 6. Consequently each column's block width is `sectionWidth / 64`.

The parser unions actual opaque horizontal quad footprints into those source
columns, verifies the quad's four corners and alignment, and merges only fully
filled power-of-two squares. It emits **fully covered chunks of at least 16 by
16 blocks**. Missing chunks inside a section remain unowned. A partial subchunk
surface is not expanded to cover its unknown surroundings. Such partial surfaces
and purely transparent-only surfaces retain pixel-depth occlusion; this bridge
does not claim full horizontal ownership for them.

Supported section widths are 64 through 32768 blocks. Larger or malformed vertex
layouts are explicitly unavailable. Each snapshot also records every CPU VBO's
vertex count. The render-thread consumer checks matching uploaded VBO counts and
live GL ids (and modern IBO ids), without taking DH upload or database locks.
The published view is bounded to 16384 rectangles. An overflow is unavailable,
not silently truncated. No native vertex data is retained after capture.

## Projection semantics

In both verified jars, `nearClipPlane` can hold the pre-clamp value while the
actual `dhProjectionMatrix` uses a 7.5-block near plane. The bridge obtains near
from `m23 / (m22 - 1)` and retains the pass's far value to avoid precision loss in
`m22 + 1`. It verifies the forward perspective form, including `m22 <= -1`,
negative `m23`, `m32=-1`, zero `m33`, and no oblique X/Y terms in the Z row.
Other depth conventions are rejected explicitly.

`hasFrame()` means a validated current main-camera DH pass and projection.
`ready()` additionally means complete matching ownership metadata. Missing
ownership holds FarMesh without discarding the valid DH depth domain used by
clouds. Frame start and level replacement invalidate previous observations.

## Reproducible checks and limits

Run `python tools/ai/farmesh_cloud_regression/coverage_probe.py`. The script
compiles the actual collector, footprint parser, and both new Mixins against
explicit boundary fixtures, using Java 17 syntax/bytecode on the available JDK.
It checks 31 view/geometry/projection boundaries, 18 invalid/capacity cases, and
9 upload-hook lifetime/future-identity cases: **58 fixture assertions**.

Optional `--dh-jar PATH` runs the actual footprint parser against that jar's real
`DhSectionPos` implementation, including negative coordinates near the world
border and 64–32768-block sections. The two reference jars add 12 assertions
each: **82 assertions in the recorded run**.

These checks do not perform a Forge build, a Mixin transformation in the full mod
environment, or in-game rendering. Those remain separate integration gates.
Shader regressions are covered by the adjacent real OpenGL probes. The bridge's
coverage is established for the two inspected standard OpenGL draw paths; custom
replacement renderers and different DH ABIs require separate validation.
