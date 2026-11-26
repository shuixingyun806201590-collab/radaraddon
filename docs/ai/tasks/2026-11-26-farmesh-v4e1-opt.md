# FARMESH-OPT / VS-GHOST / FOG-WALL — V4e.1 性能与视角异常
状态：用户已批准将问题纳入计划；未开始根因修复。执行：Claude Fable 5.1（A，跨模块定位），审查：Claude Opus 5.5 高（独立会话）；由用户决定是否派单。GPT 本次只登记计划，不部署。
分支 `feat/farmesh-v4e1-opt`；基线 `freeze/farmesh-atmosphere-v4e1` @ e576983849aba9320e467295204b658587aefc59。V4f 保留实验；FCL 独立，不在本卡混入。

## 1. 用户证据
- 2026-11-26：用户实机认可画质，FPS 略低，明显优于 Claude 初始版本（无 FPS 数字，非量化性能结论）。Spark https://spark.lucko.me/YWgUV5BEvK ，本次尚无可读采样结果，不能据此认定热点。
- 两张用户截图 image(20261125-214304).png、image(20261125-214334).png（聊天附件，未上传仓库）：倾斜视角下海/天背景出现大面积浅蓝灰、硬边多边形，另图与真实木质乘坐平台同时可见；用户明确确认轮廓对应所乘 VS 船体。表现像残影/遮罩，不等于光照投影。未确认实际运行 JAR SHA、光影启停、DH 状态、帧持续时间或发生阶段。
- P0：不能让船体几何/深度残留投射到远景。先证明归属；不得把用户确认轮廓与根因等同。

## 2. P0 VS-GHOST 定位（先测后修）
1. 同一船体与世界机位，最小无光影/有光影 × FAR-MESH 开/关 × DH 开/关（逐项而非全量盲跑）；确认关闭 FAR-MESH 是否仍有轮廓。记录版本、配置、渲染路径、船 ID、相机世界位置、roll/pitch/yaw、坐标与时间戳。对照静止、滚转、快速转向、高空/低空、下船、第三人称、切换光影/窗口。短视频或连续帧记录残影是否锁屏、跟随船或留在世界。
2. 若只在 FAR-MESH 开启时出现：无光影重点 DhGroundComposite/prime、G/W 阶段及 legacy；光影重点 DhGroundMeshAfterPack.keepDepth/keepView/prime/end、DH 深度与 sky/composite ownership。检查同帧 scene depth、DH depth、mesh depth、owner、合成前后颜色；确认深度近远面、viewport、FBO、frame id、世界 generation、实际 VS camera transform 与 roll 一致。旧帧残留、投影不一致、船体被误认作地形或水面、GL 状态泄漏皆是候选，不能预设其中之一。若 FAR-MESH 关闭仍复现，转 VS/Embeddium/Oculus 路径定位。
3. 可选低开销诊断，按需单帧或限频抓取；禁每帧同步 readback/glFinish；记录 shadow/main pass、depth capture/consume frame 与有效性。用 synthetic depth silhouette 测错误 ownership、帧序不匹配、滚转矩阵和保护区域，随后真 VS 台架和实机验证。
4. 修复只针对已证实路径；失效证据不允许覆盖近景，禁止粗暴屏蔽所有 VS 实体、关闭正常深度测试、扩大偏置、整船透明或牺牲视距。不得改变 VS 物理、协议、DH 设置/库。保留 TK-023 所有不变量。

## 2a. P0 FOG-WALL — 特定视角白色雾幕（独立现象，与 VS-GHOST 共用台架）
- 新用户上报（2026-11-26）：仅在特定视角出现类似白色雾气屏障，截图 image(20261125-214937).png、image(20261125-214954).png（聊天附件，未入库）。两图均为乘坐 VS 木质平台、显著滚转视角、太阳可见；地平线附近可见宽亮雾带/灰白渐变。静态图不足以确定是否是异常雾墙、正常太阳散射或突然切换；以用户的角度触发描述为复现线索，尚不确定光影、DH、实际 JAR SHA、触发角范围及是否同 VS-GHOST 根因。
- 优先检查 V4e.1 的实际相机旋转与屏幕射线重建（DhGroundMeshAfterPack.keepView/end、INV 矩阵、horizonPoints、DhGroundMeshSky 以及 DhGroundMesh 的 dip/sky/雾盘）；核对 inverse projection/view 的坐标约定、roll/pitch、视线相对世界 up 的点积、地平线与球面曲率、接近零的交点分母与方向分支、矩阵和深度是否同帧。其次检查 FAR-MESH 外缘雾盘/雾带、云层合成、BSL 自身光晕/散射、ownership 边界，以及加载区/LOD 环切换。均是假设，不直接认定。
- 共用 §2 相机及深度采集。保持相机世界位置、FOV、分辨率、时间、天气、DH 加载状态固定，分别缓慢扫 yaw/pitch/roll（含接近 90°、过零和倒飞），记录异常首次出现及消失的角度；对照不乘船的相同相机姿态。优先做 FAR-MESH on/off，随后只按归属做光影/DH 对照。录制连续帧，判断亮雾是屏幕锁定、世界固定、跟随太阳还是环边界，以及跨角度是否不连续。避免把正常随视角变化的天光当成缺陷。
- 如证实在 FAR-MESH：同一姿态下分离 sky/ground/cloud/composite 输出；先做离线完整旋转矩阵的射线、地平线和雾权重连续性测试（有限值、角度连续、正负 roll 对称于场景条件），再用 GL 合成与真实 VS 台架确认。不能通过关闭正常大气散射、抹平所有雾带或减少视距来规避。
- 验收：在复现角度附近缓慢扫视不再出现非物理突变白幕，正常晨昏辉光/远景雾/海天融合仍保留；正滚转、倒飞、离船、无光影/有光影的受支持路径无新增近景覆盖，且无新增 GL 错误或显著帧时负担。保留冻结 V4e.1 对照截图和触发角/帧序证据。与 VS-GHOST 分开判定通过，除非有证据证明同根因。

## 2b. P0 LAND-STUTTER — 高速减速/降落期间的区块加载帧时尖峰
- 用户 2026-11-26 新报告：高速飞行后减速至正常速度或降落，开始加载区块时出现掉帧。Spark https://spark.lucko.me/D5oxLQgFNO （页面与 raw 接口本次均无法读取，未取得调用树，不认定热点）。独立于持续低 FPS、VS-GHOST、FOG-WALL；用户尚未提供帧时、速度阈值、持续时间、实机 jar SHA/配置。
- 已读冻结源码 DhGroundMesh.rings/low/fill/quota/uploadOne：最细档 from 按相机海拔而非速度切换；水平速度参与请求排序与前视距离；low() 在 from<=3 切换；下降可能同时启用更细 LOD 与 detail/flat 规则，减速可能改变前视请求优先级。上传已有共享时间预算、分片、复用和 backlog quota，慢帧条件下可提高预算（上限 20ms），但单次上传仍可能超预算。上述是可验证的机制，不是本次实测根因。先同时排查 vanilla/Embeddium 区块编译和 GPU 上传、VS 船区块、DH 数据/LOD 生成、服务端 chunk 发送/生成与客户端 FAR-MESH 的并发竞争。
- 复现：同一世界、VS 船、航线、固定 RD/LOD/分辨率/BSL，分别水平减速（海拔不变）、恒速下降（速度不变）、减速+下降、低速常态；冷区/预加载回访各一组，FAR-MESH on/off 配对，必要时 DH on/off；同一轨迹不得用 server tick setPosRaw 模拟（TK-023 已知会同步生成区块）。以开始减速/下降、进入近区、新 chunk 接收为时间锚，记录连续帧时、FPS、1% low、median/p95/p99/max、>33/50/100ms 帧数、恢复到稳态所需时间，同时采集客户端 render/main/worker、服务端 MSPT/TPS、chunk pending/build/upload、FAR-MESH from/top、wanted/READY/COLOURED/TO_PUT、morph、upload bytes/budget/swap/GC。若启用 GPU timer，只用延迟读取，不阻塞渲染线程。先量测再排序。
- 候选优化（按证据选择，不全部默认实现）：A. 高度档切换迟滞/预测式渐进启用；保持粗档直到细档与真实块可绘制（TK-023 cover 不变量），合并重复/过期请求，不引入空洞或显著迟滞；B. 近区加载高压时用有上下限的共享预算、背压与优先级，让可见原版块和关键远景先完成，适度摊开远景颜色/网格构建与上传，避免慢帧→增预算→更慢的正反馈；C. 小粒度上传/复用 VBO、过期结果取消与回收、避免同片重复构建，预热适量缓存但禁止同步预加载世界、无限缓存、无界积压；D. 如 vanilla/DH/VS 本身为热点，按实际接口做协同而非冒充本模组可控制全部加载。只读已有块/数据，遵守 TK-023，不调 DH 持久配置/数据库，不改变 VS 物理。
- 验收：同一配对轨迹上降低尾部帧时、严重慢帧数和恢复时间；同时核对正常区块抵达时间、远景覆盖率、LOD 接缝、近景遮挡、纹理槽归属与内存/队列稳定；禁止仅把卡顿转移到随后几秒或以降低稳态画质、视距、冻结区块加载来通过。具体数值门槛待基线测量，原有 P0 各自独立验收。与 §3 的性能采集共用工具；本次只登记计划，未修代码、未编译、未部署。

## 3. P1 性能
- 固定分辨率、BSL 设置、DH 加载状态、视距、机位、世界时间、航线；对照冻结版、FAR-MESH off、候选。先预热，再重复测静止/高速飞行，报告平均 FPS、median/p95/p99 frame ms、1% low、CPU 工作线程/分配与 GC、GPU pass time（异步 timer queries，避免同步读回）。Spark 只能支持 CPU 采样结论，不冒充 GPU 计时。优先排查深度复制、MRT/合成、shader 热路径、瓦片重复上传及生成预算，按证据排序；不通过降低画质或视距换 FPS。
- 与 P0 共用采集工具，避免重复整机测试。保留 V4e.1 视觉、海岸、近景船体、水面、云、夜间、地平线；不要重新引入 V4f land MRT。
- 验收：相同场景下真实 VS 船体保持正常遮挡，无额外同形残影；连续滚转/转向及离船、切换渲染路径不复现；无新增 GL 错误、无近景误覆盖；保存截图/日志。性能候选需提供配对可复现帧时改善并证明无明显画质退化；目标值待基线测量，不伪造 FPS。
- 仅文档登记；无代码修复、无编译、无部署。冻结分支与 FCL 不变。

## 4. OPT-1 candidate (2026-11-26)
- 用户要求开始实施。P0 landing：默认启用候选 pacing（JVM -Dradar.farmesh.opt.noLandingPacer=true 精确恢复原调度路径）。高度细档切换或估算水平速度从 >=40 降低至少25% 标记2s过渡；过渡时慢帧或明显帧时尖峰触发 0.25–1ms 软预算。旧稳态慢机吞吐预算保留。三类上传压力时轮转、至少一类有机会；颜色结果入口每调用最多64，未消费结果保留。未改变 LOD 请求/覆盖规则、纹理槽、协议、距离或视觉。单次 GL 上传、纹理 flush、优先队列全量重排、fill/原版 chunk 等仍可能超预算；需监测延迟与积压，不能声称解决卡顿。status 加 pressured frames。新增纯 Java 真实源码测试工具，待执行。

## 5. OPT-2 candidate — current-frame scene depth guard
- Existing sceneFresh is cleared on end/release but not unconditionally at render-tick start. If AFTER_LEVEL consumption is skipped, earlier evidence can remain marked fresh. Reset on RenderTick START (not AFTER_SKY, which may be dispatched by another pass); invalidate before copy, reject invalid dimensions/depth/target, record FBO and level identity, reject changed dimensions/FBO/level before begin. No new texture or synchronous readback. Diagnostic stale scene skips in status. A/B -Dradar.farmesh.opt.noFrameGuard=true. Guard applies only to shader pack after-path, not proven to fix VS-GHOST. Failed frame deliberately leaves pack image intact, must verify no normal-frame misses or flashing on target hardware. No game compile/run yet.

## 6. OPT-3 candidate — rolled-camera horizon sampling
- Found deterministic assumption: old horizonPoints brackets increasing screen Y only, and regionalAir offsets +Y and weights along X regardless of roll. For upside-down/side-on cameras old probes can vanish or sample wrong sky. New dependency-free sampler estimates projected world-up from elevation gradient, scans clipped lines perpendicular to horizon tangent, and bisects target elevation. Regional offset uses projected up, locality uses tangent. No atmospheric strength, fog curve, distance, new render targets or textures changed. Degenerate/nonfinite gradients use zero probes and existing sky fallback. A/B -Dradar.farmesh.opt.noRolledHorizon=true; upright synthetic tests and actual BSL GL regression still required. This fixes a mathematical assumption, not proof FOG-WALL is solved. Added offline Java test script. Not deployed.

## 7. 本轮独立回归记录
- OpenJDK 21.0.12.1 本地 javac/java 实际执行：test_farmesh_landing_pacer.py 6962 断言通过；test_farmesh_rolled_horizon.py 17415 断言通过（roll -180..180，每度、三个目标仰角的合成透视射线；边界、误差、非有限输入）。本地四个文件 git blob SHA 与 OPT-3 提交逐一匹配。仅独立纯 Java 类，非整个 Forge 构建或 GL/实机验收。Frame guard 仅源码检查。Spark D5oxLQgFNO 与 raw=1 本轮再访问失败。冻结版/FCL 未改；不部署。下一步集中测真实 VS 滚转/降落、加载队列延迟、GL shader/正常机位回归，确认帧事件顺序。

## 8. Spark 分析交接（用户 2026-11-26 指定）
- 两份原始链接：[A：实机整体性能](https://spark.lucko.me/YWgUV5BEvK)、[B：减速/降落加载掉帧](https://spark.lucko.me/D5oxLQgFNO)。GPT 此前无法读取报告数据。由 Claude 在可访问环境中分析原报告，不要求重新跑游戏或修改代码。
- 统一输出位置：[Spark 分析交接及回填模板](2026-11-26-farmesh-spark-analysis.md)。Claude 将结果提交至本分支（或已有台架报告分支并提供具体提交链接），再交给 GPT 根据证据继续优化。不要将两份报告当成同场景严格 A/B。

## 9. OPT-4 — Spark 证据驱动的档级 shader 批处理
- Claude 回填 14abbb4ea：无光影逐 part apply/clear 8.42%、有光影 5.65%（渲染线程 CPU 采样占比；非 FPS/GPU）。按同档固定的 MV/proj/FarOrigin/FarFade/纹理，改为每档每绘制 pass 一次 apply/clear，part 仍原顺序 bind/draw；单 part 与 JVM -Dradar.farmesh.opt.noTierBatch=true 走旧路径。仅固定 far_mesh shader，当前 JSON 标准输入仅 ModelViewMat/ProjMat + Sampler0..2，保留其余命名 sampler/uniform；Iris 的 apply/解写锁/深度状态移到 beginTier，档末 clear。status 加上一完整 render tick 的 part draws/applies（不含 disk/天空等）。不改变几何、LOD、纹理、V4e.1 shader 或上传颗粒。未做 Forge/GL 验证；需两条路径逐像素与 GL state 回归、统计实际 apply 降幅与 FPS。未修改冻结分支。
- 暂不继续加码 OPT-1；B 的上传占比低且加载窗更低，无法确定单帧根因。保留开关待配对。后续优先天空/云顶点缓存和减少 draw call，但后者需避免大 VBO 加重上传尖峰。GC/换页、Xaero/DH/区块线程需独立诊断。

## 10. OPT-5a — exact sky/cloud CPU geometry reuse
- Keep original vertex count/order, shader, blend, pose, color quantization, elevation/curvature/fade formulas. Sky caches exact azimuth sin/cos including closing endpoint, computes elevation trig once per band, avoids duplicate skyGrade arrays. Cloud caches exact float XZ per inner/reach and computes Y/alpha once per each of 29 radial rows (instead of each of 8064 emitted vertices); dynamic altitude/rain/curve still evaluated each draw. Fixed arrays; no new GL resource, no rounding thresholds. This removes redundant CPU math, not VertexConsumer emission yet. Source review only; no performance claim or visual acceptance. Next evaluate VBO cache with uniform-driven motion or exact input cache; maintain V8 dusk pixel regression.

## 11. OPT-5b — exact-key cloud VBO reuse
- One persistent VBO, promoted only after two consecutive matching finite geometry inputs (inner/reach/cloudY-camY/curve/curveFrom/rain; exact bits). Misses during continuous descent stream the same geometry as 5a, rather than repeatedly rewriting the persistent VBO. Camera rotation, horizontal motion, time/color changes and texture drift do not invalidate unchanged geometry; original shader uniforms updated each draw. No new shader or LOD; release on forget; hit/build/stream counters in status. -Dradar.farmesh.opt.noCloudVbo=true retains 5a streaming. New pure-Java exact key test; full Forge/GL and V8 pixel comparisons pending. Benefits depend on level-flight/steady weather hit ratio; do not claim elimination of all cloud CPU costs or sky VBO caching yet.

- 实际本地 OpenJDK 21.0.12.1 执行 `tools/ai/test_farmesh_cloud_key.py`：7003 assertions PASS；源文件 blob e512a3a63001387542faa546d595fb48290fa2c0，测试脚本 blob cb350db38f7e44e7834fae9201cd14ae3a2db5f0 均与 OPT-5b GitHub 文件相同。仅验证缓存键、非有限输入、清理与每项几何参数失效，不验证 GPU/渲染/性能。天空/霾仍逐顶点提交，仅数学计算去重；后续需真正的参数化 VBO。未构建完整项目、未部署，冻结版未动。

## 12. OPT-6/7 — bounded grouping experiment, reuse lookup, allocation/cleanup
- Experimental JVM -Dradar.farmesh.opt.coarseBatch=true groups 4x4 instead of 2x4 only for smooth tiers >= from+3. Default remains 2x4; group mode encoded into key to prevent stale cross-layout reuse. Fewer draws in populated groups at the cost of larger uploads; require upload tail/visual checks before enabling default. No multi-draw/shared VBO arena yet.
- Live group index replaces linear search per uploaded part; built once at tier swap. Colour producer reserves rank fields to reuse result array. Build reuses method references per tier rather than per tile. Old-world generation checks before and between parts; forget handles failed-build marker without invalid cast. No further landing budget reduction based on inconclusive Spark B. Full build and game validation pending.

## 13. OPT-5c — optional parameterized GPU sky tint/haze
- JVM -Dradar.farmesh.opt.skyGpu=true enables a dedicated shader and two static VBO topologies (24/16 rings x48 quads), using per-elevation and per-azimuth uniform tables. Dynamic dip/radius/colour/alpha remain CPU-evaluated with original formulas, original quad order and byte colour quantization; camera pose and projection remain separate. No per-frame vertex emission/upload once built. Disabled by default: new shader is registered only when opted in, legacy tint/haze retained; high-altitude draw() remains 5a. GPU float math and blending/state differences require actual V8 noon/dusk/rain/roll pixel regression; no claim of pixel identity, full shader/Forge or real GPU verification yet. Buffers released on forget; status counters.

## 14. OPT-5d — optional dynamic cloud GPU rows
- JVM -Dradar.farmesh.opt.cloudGpu=true registers a separate vertex shader with the original far_cloud fragment shader. Static X/Z (exact old CPU float coordinates) plus radial-row index; upload 29 dynamic Y/quantized-alpha pairs as uniforms, not 8064 vertices. VBO rebuilt only when inner/reach changes, including continuous altitude/curve/rain updates without geometry upload. Original exact cache/streaming remains default. No texture/noise change; no shader-path default changes. Clear/unbind and restore cloud draw projection/modelview in finally. Release resources on forget. Requires full shader and V8 visual/state acceptance; no performance claim yet.

## 15. OPT-8 — manual flight trace and acceptance handoff
- /radar_farmesh trace start, fly normally, /radar_farmesh trace stop writes farmesh-flight-<timestamp>.txt and -frames.csv in game directory. Reuses preallocated 65536-frame trace (no coordinates; bounded ring). Appends estimated horizontal speed/height above sea, LOD tiers, last arrival backlog, pacer flag, prior draw/apply counters; latest available snapshots, not synchronized GPU/chunk measures. Existing per-frame CPU times/GC counts/MSPT retained; excludes collections across ignored pause gaps. Selfcheck/manual mutually exclusive. CSV formatting/file write only after stop. Frame clock clears last sample on pause/reset. No speculative extra throttles.
- Actual local verification at 537cd7a: OpenJDK 21 grouping class blob 0d772b0b1bdfb01e86a8227f4fd0ab276b0e39ba matched GitHub; 93,249 assertions on signed boundary/random coordinates, layout distinction and group invariance. Mesa 25.0.7 OpenGL 4.5 software context compiled/linked far_sky_cached.vsh+fsh and far_cloud_dynamic.vsh+far_cloud.fsh, all array endpoint locations valid and full uniform uploads no GL errors. Four shader blobs matched GitHub (d24db73f4a87cf426fff197d65b56784b7660ee9, c87412a261df3d01395ecfbbcae77e5dda3c6729, a1dcddc51f07944bc3181f35ccfa0ad06eaae228, 3a2e2474b31bc86bd3f289f0c48fe5ce4433ea8e). Shader interface validation only, not rendered pixel comparison or Forge integration. Manual trace and GL state integration source-reviewed only.
- Consolidated candidate: default OPT-1..5b, indexed lookup/cleanup/trace; experimental skyGpu/cloudGpu/coarseBatch remain opt-in. Acceptance: compile + default GL/V8 pixel checks; individual experimental toggles same-frame; real VS roll/ghost/fog; same flight A/B with trace + Spark all threads and GC monitor. Frozen V4e.1 untouched; no release merge/deploy or FPS claim before paired measurement.

## 16. OPT-9 / OPT-10 — 2026-11-26 user flight trace follow-up
- Source: user supplied farmesh-flight-1795651888464(1).txt and farmesh-flight-1795651888464-frames(1).csv (not uploaded as raw files). 33,612 rows; avg 77.9 FPS, 1% low 12.1, 0.1% low 3.7, 63 frames >100ms; max 1497.82ms with 1300.39ms after AFTER_LEVEL. CSV rechecked: all from_tier=1; height range 280.123–290.348 above sea; shader applies mean 8.00 for 179.38 part draws. Max sum colour/part upload/swap/true-colour among >100ms frames 3.694ms. 395–400s: 51 rows, median backlog 250, max 913, pacer on 39/51; whole-run pacer 221/33612. Backlog is a composite count (may count same tile in multiple states), not vanilla chunk queue; no paired old/off run, no proof of cause. No further budget reduction.
- OPT-9: append same sky-to-sky interval event offsets at AFTER_LEVEL LOWEST, RenderTick END HIGHEST/LOWEST, next START HIGHEST/LOWEST, completed flip/poll durations and counts via existing GpuProbe mixin callbacks, render-thread CPU delta if available, level event count. Missing hooks blank; overlapping fields not additive; event ordering is observational, not proof of GPU vs CPU. No GPU queries or synchronous reads in this change. Existing trace command unchanged. Shared GpuProbe only forwards observation calls, existing functionality unchanged. No FCL/frozen ref changes.
- OPT-10: pair wanted/stand-in demand snapshots for normal colour workers; skip stale generation, obsolete demand, superseded tokens before pixel build, discard stale results before ranking/texture commit; cancellation uses distinct sentinel, matching token removal allows re-request if wanted again. Preserve existing corrective recolour, coverage, LOD, upload budget. Switch -Dradar.farmesh.opt.noCancelColour=true for comparison. Count cancelled results in status. Source-level candidate; no full build, actual FPS or root-cause confirmation. Need paired flight and inspect new CSV offsets/counters.

## 17. OPT-11 — opt-in slow-frame stacks
- /radar_farmesh trace start stacks enables additional daemon sampling only for sky-to-sky gaps >=80ms and <2s, at most every 30ms, maximum 256 captured stacks (24 entries each). Captures only if same sky interval still active, labels monotonic time/frame start/capture duration/thread state. No render-thread join, no GL calls, no continuous logging; append to normal TXT on stop. Stack sampling can perturb frame timing and is opt-in; use ordinary trace for performance A/B, stacks for diagnosis. Cannot infer GPU time from Java stacks. Pure helper test added; actual execution status to be recorded separately.
