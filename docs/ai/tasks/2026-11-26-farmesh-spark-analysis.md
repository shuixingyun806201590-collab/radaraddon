# FAR-MESH Spark 双报告分析交接
状态：Claude 已回填（见“回填”）。原交接说明：待 Claude 读取并回填。用户指定 Claude 分析、GPT 根据结果继续优化；不需额外整机测试，不改游戏代码。
关联任务：[V4e.1 OPT](2026-11-26-farmesh-v4e1-opt.md)，冻结基线 e576983849aba9320e467295204b658587aefc59。报告对应实机版本 SHA 尚未核实，不得自动归到 OPT-1/2/3。

## 原始报告
| ID | 用户报告场景 | 链接 |
|---|---|---|
| A | 画质很好、整体 FPS 略低，优于 Claude 初始版 | https://spark.lucko.me/YWgUV5BEvK |
| B | 高速后减速到正常速度或降落，开始加载区块时掉帧 | https://spark.lucko.me/D5oxLQgFNO |

## Claude 需要提供的证据
1. 各报告的 profiler 类型（CPU/wall/alloc 等，实际为准）、采样时间/时长、线程筛选、MC/Java/模组版本、环境、采样总量；若没有则标未知。报告若不可读，明确说明，不猜数据。
2. 客户端 Render thread/main 及 DH、Embeddium、VS、FAR-MESH worker 的关键调用树（仅报告存在的线程）。各列给完整类/方法路径、inclusive/self 或报告实际指标、单位、分母、样本数/占比；避免父子占比重复相加。若为服务端报告则另列 server thread/MSPT/TPS，不能据此认定客户端 FPS 原因。
3. 重点区分 chunk 接收/生成/编译/上传、GL 调用或等待、FAR-MESH 环/覆盖/颜色/网格/上传调度、DH 数据、VS、GC/分配。若报告支持时间切片，列 B 卡顿窗口及稳态对照；否则标明整段平均不能定位瞬时尖峰。Spark 不能直接证明 GPU shader 耗时。
4. 输出 A 与 B 各自 Top 热点（建议 5–10 项）、可复核调用树证据、是否支持 LAND-STUTTER 假设、对现有 OPT-1 的影响、优先优化建议与证据强弱；比较仅在采样方法、线程、分母可比时做，不是同条件 A/B。
5. 如可导出，附原始 JSON 或调用树截图/文本（排除账号、IP 等不必要私密信息），写清来源与报告 ID。优先摘要与少量关键证据，避免大段无关日志。

## 回填
状态：Claude 已回填（2026-11-26）。只读取两份报告的原始数据，未改游戏代码、未跑台架。

### 0. 两份报告的共同条件与限制（先读）
- 数据来源：`https://spark.lucko.me/<ID>?raw=1&full=true`（JSON）。原始 JSON 含玩家名/UUID/本机路径，故不入库；下文全部数字可用该接口复算。
- 类型：spark 1.10.53 **Java 采样器、执行(CPU)模式、间隔 4 ms、只采了 `Render thread` 一条线程**（threadDumper 仅 1 个线程 id）。不是 wall/alloc 报告，无 async-profiler。
- 环境：客户端+集成服；MC 1.20.1 / Forge 47.3.32；Java 21.0.7；Win11；32 线程；`-Xmx11366m` G1。radaraddon 0.1.6.9（**jar SHA 报告里没有，仍未核实**）、DH 2.4.5-b、Embeddium 0.3.31、Oculus 1.8.0、VS 2.3.0-beta.10、Xaero 小地图 24.2.0/世界地图 1.38.8、C2ME 0.2.0-alpha.12a、Create 0.5.1.j、Flywheel 0.6.11-13。
- **分母**：下文 % 一律 = 该方法 inclusive 采样时间 ÷ Render thread 全部采样时间（A 242 396 ms，B 67 204 ms）；标 self 的是独占时间。渲染线程全程在跑，所以 % ≈ 帧时间里渲染线程所占份额。父子项不可相加。
- **不能证明的**：① FPS/帧时分布（报告无帧时）；② GPU shader 耗时（采样只看到 Java 线程停在哪个 GL 调用里，驱动排队/同步等待会算在该调用头上）；③ worker 线程（DH/Embeddium 编译、FAR-MESH 着色/建网格、C2ME、集成服）——没采；④ 瞬时卡顿——时间窗只有分钟级（A 5 窗、B 2 窗），无法定位单帧尖峰。
- 集成服不是瓶颈：两份 TPS 均 20.0，MSPT 中位 1.6–2.4 ms，窗口内最大 47–57 ms。
- **GC（JVM 启动以来累计，非窗口值）**：A 结束时 G1 Young 584 次、均 31.9 ms、均隔 0.91 s；B 结束时 1256 次、均 34.1 ms、均隔 1.01 s。两份之间 763 s 内新增 672 次、合计约 24.2 s（≈3.2 % 时间，均 36 ms/次）。即**约每秒一次 30+ ms 的全停顿**，单次就超过 60 FPS 的两帧预算。这是独立于渲染热点的周期性卡顿来源；谁在分配未知（无 alloc 报告）。
- **内存**：物理内存 21.3/33.5 GB 已用，**交换区 A 33.6/36.2 GB、B 33.9/41.6 GB 已用**；堆 7.3 GB 已用 / 8.7–9.1 GB 已提交。交换区几乎用满时任何换页都会表现为随机长帧；本报告无法证明是否发生，但属须先排除的环境因素。
- 方法名为 SRG 名；括号内是我对应的官方名（m_109599_=LevelRenderer.renderLevel，m_172993_=renderChunkLayer，m_253207_=VertexBuffer.drawWithShader，m_166882_=draw，m_173363_/m_173362_=ShaderInstance.apply/clear，m_85950_=VertexConsumer.vertex，m_247697_=动画贴图 tickAndUpload，m_85435_=Window.updateDisplay）。未列出的保持 SRG 原样。

### A / YWgUV5BEvK（“画质很好、整体 FPS 略低”）
时长 242.4 s，4848 tick，窗口 13.6/60/60/60/48.7 s。**无光影路径**：`DhGroundMeshAfterPack.*`、`ShadowRenderer`、`CompositeRenderer` 均为 0；FAR-MESH 走 `compositePass`（统一深度合成）。

帧内大项（inclusive，括号为 5 个窗口各自的 %）：
| 项 | 全程 | 各窗 |
|---|---|---|
| `GameRenderer.m_109093_`（render） | 77.1 | 73.2/73.8/76.2/79.7/79.9 |
| └ `LevelRenderer.m_109599_`（renderLevel） | 62.3 | 56.3/56.5/58.7/68.1/68.2 |
| **FAR-MESH `DhGroundMesh.render`** | **33.2** | 36.5/37.4/40.1/25.8/27.5 |
| **DH `ClientApi.renderLods`** | **20.9** | 10.5/10.9/10.5/**34.3/32.4** |
| `ForgeGui.m_280421_`（HUD，全部覆盖层） | 11.5 | 13.6/13.7/13.0/9.0/9.6 |
| Xaero（`xaero.*` 合计，含 HUD 内小地图 3.8） | 6.6 | 6.8/8.4/7.1/5.2/5.4 |
| 动画贴图 `SpriteContents$Ticker.m_247697_` | 6.5 | 6.3–6.7 |
| `Window.m_85435_`（其中 `glfwSwapBuffers` 4.4） | 5.7 | 9.1/6.5/6.0/4.7/4.8 |
| 客户端 tick `Minecraft.m_91398_` | 5.9 | 5.1–6.9 |
| VS / Create / Embeddium / Flywheel / Iris | 1.6 / 1.7 / 1.1 / 0.8 / 0.7 | 基本不变 |

FAR-MESH 内部（`DhGroundMesh.render` 33.2 的拆分）：
| 路径 | % | 说明 |
|---|---|---|
| `compositePass` → `drawTiers` | 18.35 | 逐 part 调 `VertexBuffer.drawWithShader` 16.3 + `bind` 2.0 |
| 　其中 `nglDrawElements`（self） | 7.29 | 全报告最大的单个叶子；含驱动等待，不能拆出 GPU 份额 |
| 　其中 `ShaderInstance.apply` | 5.99 | 每个 part 重新 `glUseProgram`(1.87) + 全量 uniform 上传(2.8) + 绑贴图 |
| 　其中 `ShaderInstance.clear` | 2.43 | 每个 part 结束再 `glUseProgram(0)`(1.53) |
| `DhGroundMeshClouds.draw` | 4.40 | 其中 `Clouds.vertex`→`VertexConsumer.vertex` 3.93 为纯 CPU 逐顶点 |
| `DhGroundMeshSky.tint` | 3.34 | 每帧 CPU 重建天空网格（24×AROUND 个四边形） |
| `DhGroundMeshSky.ring`（各处合计） | 3.23 | 同上 |
| `DhGroundMeshSky.hazeBand` | 2.70 | 同上 |
| `DhGroundMesh.arrive`（含 `upload` 0.91、`uploadOne` 0.71） | 1.28 | 各窗 1.2–1.4，稳定 |
| `DhGroundMesh.tick`（`ask`/`DhGroundCover.askOrder` 0.37、`rings` 0.32） | 0.73 | 客户端 tick 内 |
| `DhGroundGlState.restore` / `DhGroundComposite.bind` / `prime` | 0.44 / 0.36 / 0.33 | |
- `VertexConsumer.vertex` self 合计 **10.1 %**（各窗 12.1/11.3/12.2/7.9/8.2），其中 `DhGroundMeshSky.vertex` 6.12、`DhGroundMeshClouds.vertex` 3.93——**天空/霾带/云每帧在 CPU 上经 Tesselator 逐顶点重建**，占渲染线程约一成，与 GPU 无关，是全报告最确定的可省项。
- 读码（`DhGroundMesh.drawTiers`，本分支 :913–932）：每个 part 调一次 `drawWithShader(mv, proj, shader)`，而 `mv/proj/FarOrigin/FarFade` 与贴图在同一档内不变 → apply+clear 的 8.4 % 是每 part 重复的状态开销。

DH 内部（20.9）：`LodRenderer.render` 15.5（5.3/5.0/5.0/**29.4/27.0**）+ `GLProxy.runRenderThreadTasks` 5.2（各窗 4.7–5.7，稳定；其中 `GLBuffer.uploadBuffer`→`nglBufferStorage` 2.8、`GLBuffer.destroyAsync` 1.2）。
- 后两分钟 DH 绘制从 5 % 升到 ~28 %：增量几乎全在内层 `renderLodPass` 9.5（1.0/0.5/0.2/**21.7/19.4**），即 `nglDrawElements` 4.2、`setShaderProgramMvmOffset` 4.0（0.4/0.4/0.2/**8.9/8.4**，内含 `glUseProgram` 2.1）和 `buildRenderList` 3.6（1.7→5.8）。**DH 每帧要画的 LOD 段数在第 4 窗起成倍增加**（视野/高度/位置变化所致，报告里没有相机数据，原因待验证）。同一时段 FAR-MESH 份额从 ~38 降到 ~27 只是分母被挤占，不代表它变快。
- `StackTraceElement.initStackTraceElements` self 1.47 %：全部来自 DH `GLProxy.queueRunningOnRenderThread`（`GLBuffer.destroyAsync` 1.00、`LodBufferContainer.close` 0.47）——DH 每次排队 GL 任务都抓一次调用栈。属 DH 自身开销，我方不可改，只能少触发其缓冲重建。

A 的 Top 热点（不重叠口径）：
1. FAR-MESH `drawTiers` 18.4（逐 part 状态重设 8.4 + draw 7.3 + bind 2.0）
2. DH `LodRenderer.render` 15.5（后两窗 ~28）
3. FAR-MESH 天空/霾/云 CPU 逐顶点 ≈10.1（`tint` 3.3 + `hazeBand` 2.7 + `Clouds.draw` 4.4 等）
4. HUD 11.5（Xaero 小地图 3.8、原版 HUD 2.7）
5. 动画贴图上传 6.5（≈3.2 ms/tick，`nglTexSubImage2D` 4.9）
6. DH 渲染线程任务 5.2（缓冲上传/销毁）
7. `glfwSwapBuffers` 4.4（等待 GPU/垂直同步都算在这里）
8. Xaero 世界地图（`xaero.map.*` 合计）2.3
9. FAR-MESH `arrive`/上传 1.3 + tick 0.7
- Embeddium 仅 1.1 %、VS 1.6 %：此场景下**原版区块绘制与 VS 不是渲染线程瓶颈**。

### B / D5oxLQgFNO（“高速后减速/降落，开始加载区块时掉帧”）
时长 67.2 s，1344 tick，仅两个窗口：W1 35.4 s（已加载区块 434，实体 2）、W2 31.8 s（区块 661，实体 10）。**有光影路径**：`net.irisshaders.*` 合计 25.6 %（两窗均 25.6），FAR-MESH 走 `DhGroundMeshAfterPack`。与 A 不是同条件，下列数字**不能与 A 直接比高低**。

| 项（inclusive） | 全程 | W1 → W2 |
|---|---|---|
| `GameRenderer.m_109093_`（render） | 69.0 | 70.7 → 67.0 |
| Iris 合计 | 25.6 | 25.6 → 25.6 |
| 　`ShadowRenderer.renderShadows`（阴影通道，其中区块层 7.2、实体 1.4） | 11.3 | 10.6 → 12.0 |
| 　`CompositeRenderer.renderAll`（合成，含 `glGenerateTextureMipmap` 1.15） | 4.2 | 4.2 → 4.3 |
| **FAR-MESH `DhGroundMesh.render`** | **16.8** | **19.2 → 14.0** |
| 　`drawTiers` → `DhGroundMeshAfterPack.draw` | 12.1 / 10.8 | 13.3 → 10.7 |
| 　　`nglDrawElements` 4.64、`ShaderInstance.apply` 3.96（uniform 1.95、`glUseProgram` 1.24）、`clear` 1.69 | | |
| 　`DhGroundMesh.arrive`（`upload` 1.24、`uploadOne` 0.83、`Colours.flush` 0.15） | 1.58 | **2.5 → 0.5** |
| 　`AfterPack.end` 1.19（`edgeField` 0.33、`dhDepth` 0.27）/ `light` 0.83 / `begin` 0.35 / `keepDepth` 0.24 | | 基本不变 |
| 　`DhGroundMesh.tick`（`askOrder` 0.49、`rings` 0.41） | 1.01 | 1.0 → 1.1 |
| HUD `ForgeGui.m_280421_`（Xaero 小地图 5.2、原版 3.7） | 15.2 | 15.2 → 15.2 |
| Xaero 合计 | 10.65 | 8.8 → **12.7** |
| 　世界地图 `MapWriter.onRender`（渲染线程上写新区块地图） | 3.29 | 1.6 → **5.2** |
| 动画贴图 `SpriteContents$Ticker.m_247697_` | 9.3 | 9.9 → 8.7（≈4.7 ms/tick） |
| Embeddium（`me.jellysquid.mods.sodium` 合计，多数在阴影/主通道绘制里） | 8.0 | 7.7 → 8.2 |
| 　`RenderSectionManager.update` | 1.18 | 0.7 → 1.7 |
| `Window.m_85435_`（`glfwSwapBuffers` 4.9） | 7.3 | 6.5 → 8.2 |
| DH `ClientApi.renderLods`（几乎全是 `runRenderThreadTasks` 4.34；`LodRenderer.render` 为 0，光影下 DH 由 Iris 管线绘制） | 4.55 | 3.9 → 5.3 |
| 区块包处理 `PacketUtils…run` / `ClientPacketListener.m_183388_` / `ClientChunkCache.m_194116_` | 0.74 / 0.49 / 0.42 | 0.5→1.0 / 0.1→0.9 / 0.1→0.8 |
| `LevelRenderer.m_194338_` | 1.52 | 1.0 → 2.1 |
| VS / Create / Flywheel | 2.05 / 1.65 / 1.52 | 1.7→2.5 / 持平 / 持平 |
- `glBindFramebuffer` self **8.0 %**（B 的最大叶子）：几乎全是 Iris（区块程序覆盖 bind/unbind 1.8、ClearPass 0.9、合成 0.6、ExtendedShader 1.2…），FAR-MESH 自己只占零头。
- 天空/霾/云的 CPU 逐顶点路径在 B 为 0（光影下不走）。

B 的 Top 热点：
1. Iris 阴影通道 11.3
2. FAR-MESH `AfterPack.draw` 10.8（draw 4.6 + 逐 part apply/clear 5.65）
3. 动画贴图上传 9.3
4. Xaero 10.65（小地图 5.2 + 世界地图写图 3.3，后者在加载窗翻三倍）
5. `glBindFramebuffer` 8.0（Iris）
6. Embeddium 8.0
7. `glfwSwapBuffers` 4.9
8. DH 渲染线程任务 4.3
9. Iris 合成 4.2
10. FAR-MESH `arrive`/上传 1.6 + `AfterPack.end/light/begin` 2.4

**对 LAND-STUTTER 假设的判断**
- 按“已加载区块 434→661”，W2 是进入加载的窗口。W2 里**上升**的渲染线程项是：Xaero 世界地图写图 +3.6、区块包接收/替换 +1.5、`RenderSectionManager.update` +1.0、`LevelRenderer.m_194338_` +1.1、DH 任务 +1.5、阴影通道 +1.4、`Window.m_85435_` +1.7。
- 同一窗里 FAR-MESH **下降**：`render` 19.2→14.0，`arrive`/上传 2.5→0.5。全程 FAR-MESH 上传合计仅 832 ms / 67 s。
- 结论（证据强度：弱→中）：**这份报告不支持“减速/降落掉帧主要由 FAR-MESH 渲染线程上传引起”**；渲染线程上能看到的加载期增量主要属于 Xaero 世界地图、原版/Embeddium 区块接入和 DH。但它也**不能否定**假设：① 32–35 s 的窗口平均会把几十毫秒的单次尖峰抹平；② worker 线程（FAR-MESH 着色/建网格、Embeddium 编译、C2ME）没采，CPU 争用看不到；③ 每秒一次 ~34 ms 的 GC 停顿本身就足以解释“加载时一顿一顿”，且加载期分配更多会更密，本报告无法区分。
- 高度档切换（`rings`/`low()`）在渲染线程上无可见成本（`rings` 0.4、`fill` 0.01）。

### 综合结论与下一轮优化优先级
**已证实（Spark 渲染线程采样直接可见）**
1. FAR-MESH 是无光影时渲染线程第一大户（A 33 %），有光影时第二（B 17 %）。两条路径里最大的都是 `drawTiers` 的**逐 part 绘制**：A 18.4、B 12.1，其中约 8.4（A）/5.65（B）是每个 part 重复的 `ShaderInstance.apply/clear`（切程序、全量 uniform、绑贴图），与画了多少三角形无关。
2. 无光影路径每帧 CPU 重建天空、霾带、云的顶点，约占渲染线程 10 %（A）。
3. DH 绘制量会随场景成倍变化（A 后两窗 5→28 %），届时它才是第一大户。
4. 与 FAR-MESH 无关的固定成本不小：动画贴图上传 6.5–9.3 %、HUD 11.5–15.2 %（Xaero 小地图 3.8–5.2）、Xaero 世界地图在加载期 5.2 %、光影阴影通道 11.3 %。
5. FAR-MESH 的到达/上传在两份报告里都很小（A 1.3 %，B 1.6 %），且在加载窗反而下降。
6. JVM 累计 GC：约每秒一次 32–36 ms 停顿；交换区接近用满。

**待验证推断**
- 逐 part 状态重设可省下的 8.4/5.65 是上限估计（apply 一次仍需保留）；`nglDrawElements` 7.3/4.6 里有多少是驱动同步等待未知。
- A 后两窗 DH 段数暴增的触发条件（高度？转向？DH 自己的 LOD 重建？）。
- 降落掉帧的主因在 GC / worker 争用 / 单次尖峰三者中的哪一个。

**无法测量（本数据）**：GPU 着色耗时、帧时分布与 1 % low、worker 线程、分配来源、单帧尖峰、所测 jar 的 SHA。

**给 GPT 的优化顺序（按“证据强 × 预期收益”）**
1. **P1｜`drawTiers` 一档只 apply 一次**（证据强）：`mv/proj/FarOrigin/FarFade`、贴图在同一档内不变；每档 `shader.apply()` 一次 → 对各 part 只 `bind()` + `draw()`（`VertexBuffer.draw`，不带 shader）→ 档末 `clear()`。光影路径同理：`DhGroundMeshAfterPack.draw` 现在每 part 重设 3 个 sampler、两个矩阵并 apply/clear，可提到档级，Iris 写锁在 apply 后解一次即可（须确认 `clear()` 之前锁状态不被别处改回）。上限约 A 8 % / B 5.6 % 渲染线程时间。须守：纹理槽归属、`DhGroundGlState` 还原、深度合成结果逐像素不变。
2. **P1｜减少 part 数**（证据中）：`nglDrawElements` + `bind` 在 A 占 9.3、B 4.6。同档相邻 part 合并 VBO，或用 `glMultiDrawElements`/一档一个 VBO。先在 `/radar_farmesh status` 里输出每帧 `drawn` 数（`drawTiers` 已返回该值），拿到实数再定做法。
3. **P1｜天空/霾带/云改为缓存 VBO**（证据强，仅无光影路径）：`DhGroundMeshSky.tint/hazeBand/ring` 与 `DhGroundMeshClouds.draw` 的几何只依赖少量参数（dip、颜色、太阳侧、云时间）。把几何做成静态 `VertexBuffer`，颜色/alpha/太阳侧权重放进 uniform 或仅在参数变化超过阈值时重建。上限约 10 % 渲染线程时间；**V8 日落外观为已验收项，必须像素对照**。
4. **P2｜DH 绘制暴增**：只可度量与协同，不改 DH 配置/库。先确认 A 后两窗的场景；检查 FAR-MESH 是否有触发 DH 缓冲重建的行为（`GLBuffer.destroyAsync` 稳定在 1.1–1.5 %，暂无此迹象）。
5. **P2｜LAND-STUTTER 需要新数据而不是继续改调度**：现有 OPT-1 pacer 针对的上传路径在 B 只占 1.6 % 且加载窗更低——**这份数据不能证明 OPT-1 有效，也不构成继续加码的依据**；保留开关做配对即可。下一份 spark 请用：`/sparkc profiler start --thread * --only-ticks-over 50`（或至少 `--thread *`），外加 `/sparkc gc` 与 `/sparkc health --memory`，降落时开 `/sparkc gcmonitor` 看停顿是否与掉帧同拍（分配采样依赖 async-profiler，Windows 上不可用，分配来源只能靠 JFR 或堆直方图另查）。同时请用户先释放内存/交换区再测一次，排除换页。
6. **环境项（非本模组，告知用户即可）**：Xaero 世界地图在加载期于渲染线程写图（5.2 %）；动画贴图上传每 tick 3–5 ms；光影阴影通道 11 %。这些不靠降低我方画质解决，也不擅自改用户设置。

复算方法：对 `threads[0].children`（扁平节点表，`childrenRefs` 为子节点下标，`times` 为各窗口毫秒）自根累加；self = 节点 `times` 之和 − 子节点之和；同名方法递归时只计最外层。
