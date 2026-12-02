# Continuous aircraft condensation: isolated validation

These tools execute the actual production Java algorithms. They do **not**
substitute for a full Forge build, Minecraft/VS integration, Oculus/BSL rendering,
or a hardware frame-time comparison. Sky-cloud source and resources are outside
this test suite's write scope.

## Inputs and commands

Requires Python with NumPy and Pillow, Java with the `jdk.compiler` module, and
EGL/OpenGL (the recorded environment uses Mesa llvmpipe). Java is compiled with
source/target 17. The inherited `farmesh_cloud_regression/gl_harness.py` supplies
the actual EGL context; `gl_mesh.py` adds vertex and depth rasterization.

Run from the repository root. Give outputs a temporary/evidence path:

```bash
python tools/ai/vapor_cloud_regression/field_probe.py --out /tmp/vapor-field.json
python tools/ai/vapor_cloud_regression/mesh_probe.py --out /tmp/vapor-mesh --frames 24 --budget 20000
python tools/ai/vapor_cloud_regression/state_probe.py --out /tmp/vapor-state.json
python tools/ai/vapor_cloud_regression/baseline.py --root /path/to/pinned-baseline --out /tmp/vapor-baseline --frames 24
```

The exact old-source reference for the visual comparison is
`fix/farmesh-dh-ownership-cloud-20261202@43292f226968c7e1a8085063f03af41c365a267d`.
The baseline tool must run against that source snapshot, not the candidate with
new constructors and fields. No Git checkout is performed by these scripts.

## What runs

`field_probe.py` compiles the unmodified pure-Java field, worker result and cloud
transition classes. It checks connected density across a fuselage gap, finite
zero-bordered grids, memory limits across aircraft sizes, deterministic snapshots,
initial fade-in, same-grid and interrupted updates, zero-density fade-out, explicit
fade requests, old-result idempotence, new-result recovery, valid/invalid frame
changes, pause repeats and 60/144-Hz interpolation at long world times. The
optional isosurface optimization is compared to the legacy worker path for exact
physical density, visual density and emission data. A recorded 1e-10-block wing
span perturbation and a 28-million-block world/local round trip must not change
grid dimensions or make a visible cloud restart its fade.

`mesh_probe.py` compiles the full unmodified `VaporCloudMesh` and
`VaporCloudMaterial` classes with the same production fields. Its small external
`Vec3` substitute performs only vector normalization/cross products. A
`VertexConsumer` records the actual production positions and RGBA bytes. An
identity `Matrix4f` is used; nonidentity Minecraft pose matrices are unverified.
The recorded vertices are drawn in real OpenGL using a simple RGBA transfer shader,
normal alpha blending and an actual depth attachment for the occlusion case.

The mesh checks cover three strengths and four camera angles, near/inside views,
zero cloud, whole-volume triangle limits, back-to-front order, fixed-camera
animation, small uniform camera rotations, true material-period crossing,
repeated pause frames, large world translations, a rotated aircraft frame and
uniform ship scale. Scale geometry is compared at equal optical thickness
(opacity divided by scale), because an unnormalised longer optical path can
legitimately keep more tiny-alpha cells. Shader-pack tint is checked without
pretending that the RGBA fixture is a real shader pack.
Material checks verify spatial/time periodicity and fractional-time motion.
Default visual and temporal captures use the production 20,000-triangle share
(`240,000 / 12` configured aircraft; each cloud remains capped at 20,000). The
older iso-shell budget of 60,000 is unchanged. The earlier 5,000-triangle share
was visually too coarse and was not retained as the default; it remains a
low-detail/many-aircraft comparison and a documented visual limitation.

The small-rotation check guards against an isolated resampling jump: during a
fixed cloud/time orbit, a 0.25-degree step may not exceed the larger of 0.06 alpha
or five times the median maximum step in that sequence. This was added after the
first candidate exposed a discrete lattice-size change; it is kept unchanged for
subsequent candidates. The contact sheet and sequences still need visual review:
numeric passes alone do not establish good-looking clouds.

The optional CPU observations run the production mesh with a checksum consumer
instead of allocating vertex records. A common 1,500-draw warmup precedes 200
case-specific warmups and 100 measured iterations for one/four aircraft at 5,000
and 20,000 triangles per aircraft. Results are host/JIT-dependent costs of Java
geometry generation; they exclude buffering, upload, GPU execution and the game.
They are not an FPS measurement or a release-performance gate.

`baseline.py` runs the old production aerodynamics, the extracted unmodified
`VaporClient` emission methods and the complete old `VaporPuffs` class. Both its
textured quad and vertex-alpha fan geometries are rasterized; the exact puff PNG
is used. A fan result does not emulate BSL's shader or bloom.

`state_probe.py` compiles the actual `VaporCloudGlState` transaction and supplies
API state recorders with independent actual GL and Minecraft-cache values.
GL 4.0, ARB draw-buffers-blend, and GL 3.3 without independent factors are exercised
at 1/4/8 draw buffers, including disagreement before `prepare()` and raw mutations
behind the cache before `restore()`. It checks every attachment's enable/factors/
equations, source-over alpha, depth/cull/write, program, shader object and color.
The helper's actual emitted GL call traces are then replayed on native Mesa for
cases whose queried buffer limit matches that real context. Each attachment is
read back before, during and after the transaction. Capability branches are
selected by the Java recorder; native traces run on the single reported Mesa
context, not separate physical GL 3.3/4.0/ARB-only drivers. This checks state
transactions, not Minecraft/Oculus/BSL framebuffer integration.

The state helper reuses its arrays but queries every supported draw buffer each
save; at 8 draw buffers the indexed branch makes 61 state queries and the GL 3.3
uniform-factor branch makes 19. That native call overhead remains part of the
real-game performance acceptance and is not hidden by the geometry-only timing.

## Evidence and limits

Each report contains the source hashes of the bytes actually compiled, individual
checks and failures, renderer identity and timing scope. Intermediate failures and
rejected pictures must remain distinct from the final candidate. Sample/frame
counts are isolated fixtures, not independent real-game scenes. Output JSON is
strict (nonfinite values fail instead of silently becoming JSON NaN).

Original 73-check/UV animation regressions live in `vapor_animation_regression` and
remain independent. This suite does not replace those prior regression gates.

## Final execution provenance

The accepted high-detail mesh run explicitly passed `--budget 20000`, after the
5,000-budget comparison. Its exact executed script is retained with that run as
`mesh_probe.executed.py`. Afterwards only the script's default budget/CLI help
were changed from 5,000 to 20,000; assertions, material/mesh production sources,
fixture geometry and the explicit executed CLI argument were not changed. The
report's `tool_sha256` identifies the retained executed copy and may therefore
differ from the current convenience default in this directory. Do not replace
reported timings with a lower earlier run or describe the isolated preview as
real-game visual/performance acceptance.
