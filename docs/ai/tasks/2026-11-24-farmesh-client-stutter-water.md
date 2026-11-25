# FAR-MESH 客户端卡顿与水色（11-24）

- 状态：待审
- 来源：规划/审查会话 AIRC（session_01AcTM7RwTmU4xiUJQxVQZV1）派发；用户实机：32 线程单人档，DH 2.4.5 + C2ME + Embeddium，开网格移动 当前 34 / 最低 3 / 平均 44 fps；截图 `plan/pl025-speed-dh-four-issues:docs/ai/tasks/img/field-1124/`
- 执行：Claude（本会话）｜审查：AIRC
- 基线：`feat/farmesh-after-freeze@934b3c1a`｜分支：`feat/farmesh-client-stutter-water`
- 部署：本卡不部署；未构建整模组 jar
- 文件范围：`dhground/client/` 的 DhGroundMeshBuild、DhGroundMeshColours、DhGroundMeshPart、DhGroundPalette、DhGroundLook（加字段）、DhGroundMesh 的 accept/fill/upload/swap/status 段（绘制顺序、合成、天空未动）；新类 DhGroundFrameClock、DhGroundMeshScratch；`DhGroundRings.split` 一处剪枝（公共包，服务端 DhGroundAhead 也用，输出不变）；`far_mesh.fsh` 只动水分支三处（见 §3.2）
- 未改：协议/通道版本、Registry ID、NBT、SavedData、配置键、vs2/

## 1 测量：长停顿路径按实测排序（模块台架，真源码 + MC 替身，4 核容器）
| 路径（线程） | 旧：均值 / 最长 | 新 | 备注 |
|---|---|---|---|
| `DhGroundMesh.rings()` → `DhGroundRings.tiers` 的 `split` 递归（客户端 tick，每 0.5 s） | 208 / 284 ms（wanted≈1100） | 0.21 / 4.0 ms（JIT 期） | **333 ms 级停顿的主因**：`split` 对每片走完下面整棵四叉树（顶档 4^8）。status 从未计时 |
| `accept()` 逐片 `DhGroundMeshColours.put`（客户端线程） | 粗档 6–7 / 19 ms 每片，≤200 片/s | 渲染线程 0.02–0.05 ms 每片（拷像素+上传） | 取色挪到 1–3 个取色线程（核数/8） |
| 部件上传（渲染线程，已有预算 1.5 ms） | 实机最长 17.77 ms | 预算扣掉本帧 tick 已用；回收的 VertexBuffer 隔 3 帧再用；字节相同的部件不重传 | 17.77 ms 疑为复用 GPU 仍在读的缓冲时驱动同步（运行待验） |
| 线程外建缓冲（filler） | 实机最长 46.6 ms | 每片 0.03–0.12 ms；工作数组线程内复用 | 不在渲染线程 |
| cover 交接（渲染线程 4.41 ms） | — | 未改 | 只是 clone + 投递，4.41 ms 应是首次建线程/GC |
| 纹理首次创建（每档 2 张 ~1152²） | 与上同帧 | 每帧最多建一档 | |
| GC | 台架 G1 年轻代 2–3 ms，前 5 s 有大对象分配 | — | 渲染线程本模块 Java 分配：取色每片约 24–30 KB → ≈0；建缓冲每片 20–27 KB → 13–20 KB（线程外） |
| 单人档内置服务端出片 | 未测（不属本卡；threads=0 自动 = 核数/4，2–8） | — | 交服务端出片会话 |

**台架移动场景**（`BenchFrames`，60 fps，200 片/s，前 5 s 预热不计；含 tick 与收片，不含 GL 上传与绘制调用）：
| 场景 | 旧 p99 / 最长 | 新 p99 / 最长 | 新 >4 ms 帧 |
|---|---|---|---|
| 250 m/s，最细 t0 | 269 / 429 ms | 1.61 / 3.47 ms | 0 / 2100 |
| 250 m/s，最细 t3（约 700 m 高） | 241 / 422 ms | 1.10 / 1.84 ms | 0 / 2100 |
| 100 m/s，最细 t0 | 250 / 402 ms | 1.60 / 3.76 ms | 0 / 2100 |
原始输出：`tools/ai/farmesh/modbench/frames-result.txt`。多次运行里偶有 4.0–6.6 ms 的单帧（容器 4 核与取色线程、GC 争用），台架不保证每轮最大都 ≤4 ms。

## 2 等价性证明（旧代码同输入对比）
- `RingsSame`：126 组（from 0–6 × cells 16/48/100 × 6 个相机，含原点与 ±100 万格）输出逐元素相同。
- `ColoursSame`：拆分后的 `pixels()+put()` 与旧 `put()` 在 9 档 × 25 片上 460 800 个 texel 相同（改水色前测）。
- `BuildSame`：工作数组复用后 `DhGroundMeshBuild.tile` 在 9 档 × 4 种 band/flat/detail 组合 1008 片上字节相同。

## 3 改动
### 3.1 卡顿
- `DhGroundRings.Rings.split`：方块到相机的切比雪夫距离 > 更细各档最大半径 → false（精确）。
- `DhGroundMeshColours.pixels()`（任意线程，纯计算）/`put(t, px, sharp, had)`（渲染线程）；旧签名保留。
- `DhGroundMesh`：`accept` 只投递；`colourOne` 在 `upload()` 里与部件上传共用预算（各至少一次）；上传颜色后才 `HAVE.put`（旧不变量不变）；取色中的片 `COLOURING` 不重复请求；`forget()` 清队列（按 generation 丢弃旧结果）。
- 部件按位置 4×4 片分组；档原点在相机 2048 格内保持；部件带字节哈希（CRC32+Adler32+长度），与在用部件相同则沿用，不上传。
- `DhGroundFrameClock`：status 追加“渲染线程本模块单帧 median/p99/最长（tick、收片、渲染阶段各自最长）”“渲染线程 / 本模块线程分配 MB/s”“整帧（开关网格都记）：一秒内最低 fps、最长帧、p99”；`/radar_farmesh resetstats` 重新计。
### 3.2 水色
- `DhGroundPalette.vanillaWater`：原版俯视模型 = A·T·群系水色 + (1−A)·海床·光照(15−深度)；A=0.706、T=0.694 取自 1.20.1 `water_still.png` 实测均值；光照按 LightTexture（默认亮度 0.5）。texel 除以水面顶点光 235/255，画出来即模型色。`DhGroundLook.waterTint` = 群系原始水色。冰面里的水道也用它（原来是固定钢蓝）。
- `far_mesh.fsh` 水分支：不做 +15% 饱和；空气（含去饱和、雾色）、天空反射、云影都乘 `airW = smoothstep(0, 0.35, 1−T)`：交界处≈0，约 3 km 起全量。暖色本来就不作用于水。颜色分辨率与地表同一套 texel（几何粗、颜色不粗、远处随档降低）。

## 4 验收与现状
| 验收 | 状态 |
|---|---|
| 渲染线程本模块单帧 p99 ≤2 ms、最大 ≤4 ms（台架移动） | 模块台架已验（上表，不含 GL）；整游戏运行待验 |
| 分配速率前后对比 | 模块台架：见 §1；实机看 status 新项 |
| status 补单帧最长与分配速率 | 已加，编译通过，运行待验 |
| 开/关网格同航线最低帧对比方法 | 见 §5 |
| 水：交界不成线，报两侧平均色差 | 模型计算（`tools/ai/farmesh/waterborder.py`，6 种群系 × 3 深度 × 交界 192/256/512 m）：h200 均值 dE 0.3–0.8、最大 1.4；h700 均值 0.8–1.2、最大 2.0（旧：均值 22、最大 41，沼泽最差）。用户截图标定：真区块水 (41,95,129)，模型深暖洋 (35,86,119)，旧网格 (36,66,119)。**截图（晴天无光影 h200/h700）运行待验** |
| 不得染紫 | 水不吃暖色；颜色只来自群系水色与海床；冰冻海洋原版水色本身偏蓝紫 (57,56,201)，照原版 |

编译：`dhground` 整包（真源码 + 3 个替身类：RadarAddonMod、VsPhysics、SafeClientDispatch）对 MC 1.20.1 官方名 + Forge 47.2.0 javac 通过。整模组 `reobfJar` 未跑（容器 Gradle 起不来）。GLSL 未经编译器检查（改动 3 行）。

## 5 给用户：同一航线开/关网格最低帧（最少步骤）
1. 进单人档，`/gamemode spectator`，`/tp @s 0 250 0 90 20`（定点、朝东、略俯）。
2. `/radar_farmesh off`，等 30 s，`/radar_farmesh resetstats`，按住 Ctrl+W 直飞 60 s，`/radar_farmesh status`，截图末尾 `whole frame ... lowest fps ..., longest frame ...`。
3. 回到第 1 步的点，`/radar_farmesh on`，等 30 s，resetstats，同样飞 60 s，status 截图（这次还看 `render thread a frame, this mod: p99 / at most` 与 `allocated`）。
4. 再关一次照第 2 步飞一遍（第二遍区块已缓存会更顺，开网格那遍和两遍关的平均比）。
5. 贴三张截图。

## 6 风险与未知
- 部件沿用靠字节哈希，碰撞概率 2^-64；band 盒子每移动一片时其带内部件仍要重传（约一半）。
- 取色在线程外读群系注册表与标签（只读，进世界后不变）；如有模组在运行中改群系注册会有风险。
- 交界色差只对模型算了；原版海床实际方块、平滑光照、群系混合半径、DH 是否关原版雾，都会让真值偏几/255。
- `DhGroundRings` 在公共包：服务端出片会话需知道（行为不变）。

## 7 第二轮（AIRC 11-24 追加要求；证据标注：读码推断 / 模块台架已测 / 整机台架已验 / 实机已验）
### 7.1 “每秒一次停顿”
- 开网格时客户端线程上本模块的周期性工作只有：`tick0` 里 rings 每 10 tick（每秒 2 次）、asks 每 2 tick、holes 每 40 tick（仅 meshHoleLog）；渲染阶段 cover 交接最多每 0.1 s。其中只有 rings 曾经重：旧版 208 ms 均值/284 ms 最长（模块台架已测）。每秒 2 次、每次 200+ ms，正是“每秒一卡”；关网格不走这段，所以关了不卡（与用户实机一致；整机台架待验）。
- 服务端发送不是按秒突发（读码推断）：`DhGroundBudget` 是连续补充的令牌桶（上限 2 秒量）；每 tick 最多发 4 包×8 片；`govern()`、`RATE.sample` 每 20 tick 但都在服务端线程。客户端旧 accept 是一包（≤8 片）一次在客户端线程取色，粗档每包可达 50–150 ms（模块台架已测单片数）。
- 现在所有周期性工作都计入 status 和 `DhGroundFrameClock.snapshot()`：tick（含 rings、asks）、tiles come、render stage（含 cover 交接、取色放入、部件上传、换层），每项累计/次数/单次最长/单帧最长。
- rings 以前不在 status 里的原因：status 只给“建缓冲/上传/换层/cover”四项计了时（都是 7d 以后加渲染线程预算时的东西），rings 是更早的环逻辑，跑在 tick 里，从没被当成热点量过（读码推断）。

### 7.2 内存/GC（用户崩溃报告：12 s、7 s 全进程停顿，物理线程同停，提交内存 32.1/39.3 GB）
- 本模块客户端常驻（读码推断 + 大小按类型估）：每档两张颜色纹理 1152²×4 B 的 NativeImage = 5.3 MB，9 档 × 2 = **约 96 MB 本地内存**（不在 Java 堆，但计入进程提交量；显存另有同样一份）；BufferBuilder 池按“同时在途部件数”增长、本地内存永不释放（1.20.1 没有释放接口），在途上限约几十个 × 256–512 KB = **数十 MB 本地**；瓦片数据 HAVE ≈ 2000 片 × 1.5–5.5 KB = 3–11 MB 堆。
- 两处堆泄漏已修：`FIRST_LIVE`（每片首次上屏时间）从不清理，连退出世界都不清；`EVER_ASKED` 只在退出世界时清。长飞行里随访问过的片数线性增长（几十万片≈几十 MB，哈希表扩容数组几 MB）。现改为随 rings 修剪到“已有/仍要”（读码推断，编译通过）。
- 没有 ≥16 MB 的单次 Java 分配（读码推断：最大数组是取色的 int[2048]、纹理在本地内存）。
- 服务端（交服务端出片会话）：`kept`（TILES_KEPT 8192）超限时 `removeIf(isDone)` **一次清掉全部已完成片**（几十 MB 同时变垃圾，且这些长寿对象多已晋升老年代）——会推高老年代、诱发混合/Full GC；建议改为按访问顺序淘汰一小批（读码推断）。
- 12 s / 7 s 停顿最可能是 Full GC 或系统换页（提交量 32.1/39.3 GB 已近上限），本模块的 Java 分配速率（台架每秒几 MB）解释不了（模块台架已测）。用户取证步骤：
  1. 启动参数加 `-Xlog:gc*,safepoint:file=gc.log:time,uptime,level,tags:filecount=5,filesize=20m`，复现一次后把 `gc.log*` 发回（看停顿时刻有没有 `Pause Full` 或长 safepoint）；
  2. 或装 spark：进档后 `/sparkc gcmonitor`（客户端）与 `/spark gcmonitor`（内置服），停顿时聊天栏会报 GC 类型与时长；飞 10 分钟后 `/sparkc heapsummary`、`/spark heapsummary` 各一份；
  3. 同时开任务管理器“性能-内存”，记下停顿时“已提交”是否顶到上限；
  4. `/radar_farmesh selfcheck route` 的文件里已有 GC 次数/时间与堆峰值。

### 7.3 审查必修 B/C 与 D 的说明
- B：取色任务 `catch Throwable` + `finally` 必定交回结果（失败 px=null，计 colourFailed，该片不在 ASKED 也不在 COLOURING，下次照常再问）；建缓冲整段包在 `catch Throwable` 里，失败交回 {tier, generation, FAILED}：渲染线程丢掉该档已上传的新部件（不含沿用的在用部件）、BUILDING=false、该档重建，计 buildFailed。status：being worked out N（最久等待 s）、failed；tiers being built N（最久等待 s）、builds failed。
- C：`COLOURING` 改为 key → 投递时刻；丢弃（generation 不符）与正常取回都用 `remove(key, 投递时刻)`，只清自己那条，不会误清新一代同 key 的条目；`forget()` 仍整表清空。generation 只在 `forget()` 里变（读码确认）。
- D1 沿用部件的释放路径（读码逐条核过）：换层：先 `LIVE[t].removeIf(STAGING[t]::contains)` 再 `close(LIVE[t])`，沿用的进新 LIVE；`forget()`（退出/换世界、`/radar_farmesh off`、光影回退、groundless 判定前的世界切换都走它）：先 `STAGING.removeIf(LIVE::contains)` 再分别 close，各释放一次；建缓冲失败：同样先剔除再 close STAGING；generation 中途变化：旧代 READY 只 release RenderedBuffer、不建 VB，`same()` 前先判 generation，旧代不会产生沿用引用；纹理槽开关只动纹理不动 VB；`same()` 只匹配本档 LIVE，同一组键在一次构建里唯一，一个在用部件最多被一个 STAGING 引用。`close()` 进 VB_FREE 带帧号，3 帧后才复用。S1（进出/切维度/开关各 20 次）待整机台架。
- D2 原点保持的精度（计算）：顶点相对原点最远约 64 km+2 km，float ulp 7.8 mm，与原来（原点=相机）相同；近处顶点离原点最多约 3 km，ulp 0.24 mm（原来近处 <0.06 mm）；平移量 o−cam ≤2048，ulp 0.24 mm。网格最近处在真区块外 ≥200 格，0.24 mm 对应 1.2e-6 rad，1080p 一个像素约 1.3e-3 rad，抖动 <0.001 像素。雾距与曲率用同一视空间位置，量级相同。
- D3 顶点数：`VERTICES[t]` 在换层时按新 LIVE 全部部件（含沿用）的 `vertices` 求和，沿用部件带原值，status 正确。
- 泄漏速率估计（计算）：250 m/s、最细 t0、cells 48 时每档前缘每秒新进约 1.5·v/格距 片，九档合计约 94 片/s ≈ 34 万片/小时；FIRST_LIVE（并发表节点+Long+Integer ≈70 B）约 24 MB/h，EVER_ASKED 约 19 MB/h，合计约 40–45 MB/h，表数组扩到 2–4 MB；不到 16 MB 大对象，但长寿进老年代。
- F：模型 (35,86,119) 与用户截图真区块 (41,95,129) 差约 dE 4–5，来源尚未分开：截图是 WebP 有损、取样点在近处斜视、群系未知（按暖洋估计；温和/海洋混合半径会改色）、水面贴图动画帧。整机截图实测交界前不把它写成已解释。
- 地面云影：交界处同样会有台阶（地面云影从近处就有，原版地面没有），我没动地面分支；已告知天空会话。

### 7.4 AO（谷底按曲率压暗；与远景主线约定）
- 顶点 colour 的 b 通道 = ao（255 不压暗）；着色器乘法那一行由远景主线加（陆地，FarLight / FarArt / SP-B 三条路）。
- MeshBuild：每个角点按**不带近档起伏**的角点高度算离散拉普拉斯 lap=(四邻和−4h)/(4c)（凹为正，格/格），ao=1−0.4·smoothstep(0.05,0.6,lap)，下限 0.6；过渡带内按 band 权重混向粗档：粗档值按它自己的角点算、在它的四边形里按两三角形（a d e / e b a）插值，与粗档自己画出来的一致；水面顶点和海平面下角点 255；裙边取顶边。
- 模块测试 `AoTest`（模块台架已测）：平地全 255；V 形谷底 239、坡上 255；不低于 0.6；片边共享的 1089 处（带/不带起伏）都只有一个值（带起伏的高度会在片外角点两边不一致，所以 AO 不用它）；过渡带外缘 128 处与粗档自己的值相差 0/255。建缓冲每片耗时不变。参数以远景主线 sky5 的地表亮度比（0.9–1.1）为准再调。

### 7.5 水面观感（AIRC 任务三，无光影路径）与 GLSL 检查
- `far_mesh.fsh` 水分支：两尺度波纹（约 9 与 45 格，值噪声梯度，300–3000 格内淡出）倾斜法线（切向轴由 ModelViewMat 取世界东/南，相机转动不游动）；按反射仰角取天色：地平线=当帧雾色、高处=新 uniform `FarSkyTop`（原版天色，**待远景主线在设置 uniform 处每帧填 level.getSkyColor**；未填时用霾色）；亮度封顶 1.15×雾色亮度（与 DhGroundMeshSky.capped 同规则），雨天/夜晚随雾色变暗不发白；菲涅尔 0.02+0.98(1−cos)^5；太阳/月亮高光只在 SunDir/SunColour 已设时（FarLight.x）且乘晴天系数 FarCloud.z。全部乘 airW，交界处≈0。
- airW 改为 smoothstep(0.02, 0.4, 1−T)：交界模型色差（含新反射）h200 均值 dE 0.3–0.7、h700 0.5–0.8，最大 1.4（`waterborder.py` 已按新着色器更新）。
- GLSL：容器装了 glslangValidator 15.1，`far_mesh.vsh`+`far_mesh.fsh` 编译并链接通过；对照：e5f4d3fdb 之前那版（`flat` 关键字）同一工具报错，说明检查有效。
- 四时段（正午/黄昏/午夜/雨）× 无光影/BSL 截图与同位置真区块并排：整机台架待验。BSL（FarMode 1）水面这次没改。

### 7.6 夜晚与反射上限（AIRC 11-24 V8，参考 user-night-bad / user-sunset-approved）
- 夜晚（提交 2db06098e，单独可回退）：水面 texel 是正午模型（0.99），现在每帧乘“真实水面此刻的光”/0.99：直接读原版光照贴图里“天光 15、方块光 0”那一格（`DhGroundWaterLight`，LightTexture.lightPixels，SRG f_109871_，ObfuscationReflectionHelper），所以夜晚、雨、雷、闪电、亮度选项、夜视、黑暗效果、改光照贴图的模组，都与旁边真区块水面同一个数；读不到时退回 getSkyDarken 近似并记一行日志。两侧同乘一个数，交界比值按构造为 1（海床项在夜里略有近似）。整机待验：午夜/雨天与真区块水面比值 0.9–1.1。
- 反射（下一提交，单独可回退）：去掉 1.15×雾色的固定上限；天空反射=当帧原版天色沿反射方向（地平线雾色→高处 FarSkyTop），不会亮于那片天，所以夜里暗、雨里灰、对着落日亮；高光单独：乘太阳高度 smoothstep(−0.02,0.12)、晴天系数 FarCloud.z（雨 0）、此刻水面光照亮度（月光下弱）；仍全部乘 airW。

### 7.7 split 剪枝等价（门槛：≥1e5 组，模块台架已测）
`RingsEquivalence`（tools/ai/farmesh/modbench，离线断言，不同即 exit 1）：**419 050 组全部与闭式参考逐元素相同**（边界 319 050：from 0–8 × top × cells{16,17,47,48,49,64,100,128,255,256} × 各档片边/角 0、±1e-9、±0.5、±1，原点/±37 片/负坐标/±3e7 附近，片中心恰在各档半径 0、±1、±1e-9、+0.5（轴向与对角）；随机 100 000：±3e7/±1e5/±2e3 跨度、任意 from/top/cells）；其中 **85 116 组同时与字面旧代码逐元素相同**（顶档≤4 全部 + 其余 1/400 抽样）。耗时 983 s（4 核容器）。

### 7.8 FM2-0 §2 计时补项（编译通过，运行待验）
- `DhGroundFrameClock` / `snapshot()` 新增：每帧上传字节（顶点部件按实际字节；纹理按每片 2 张块+边框+邻边条 12 416 B）与上传次数、帧末 backlog（已建待传部件 + 已取色待放入 + 取色中 + 待建档数）、整档 swap 事件环（最近 64 次：时刻、档、部件数、沿用数、顶点数、耗时）。status 追加：每帧上传 KB 中位/p99/最大、backlog 最大/当前、swap 次数。
- “预算前至少各执行一次”的路径（读码）：仍存在——`upload()` 每帧无条件先做 1 次取色放入和 1 次部件上传，再看预算。单次不可分的上限：一个部件（按位置 4×4 片，≤16 片，约 230 KB 顶点，一次 glBufferData）+ 一片纹理块（约 12 KB，5 次 glTexSubImage）+ 每帧至多一档纹理首建（2 张 1152² RGBA，约 10.6 MB，glTexImage）+ 若该部件凑齐一档则一次 swap（只换引用、关旧 VB 进回收池，不上传）。没有“整档一次性上传”的路径（换层前部件已分帧传完）。纹理首建只在每档第一次出现时，各世界一次。

### 7.9 WATER-0 结论与 WATER-1 海床着色（11-25）
- WATER-0 A 组（台架B，ef59190e6，deep_ocean 4848.5/-1356.5，外缘水深≈28，composite 关）：带亮度 ×1.58；diag2 去网格水后带内回到网格关；diag1 带内紫色混色、diag4 无青。AIRC 按事先因果判据裁定"透出网格水面"成立（判据 d 口径缺陷，记不成立）。整机台架已验。
- WATER-1（7dcf7e201，编译通过 + GLSL 通过，运行待验）：水纹理 alpha 存水深（每格 6，1–16，0=未知；<0.4，水仍 <0.5）；地面趟海床 × skyLight(15−深)/skyLight(15)，未知按 3 格，≥15 格为光照图底值（≈0.03，不黑）；之后照常 × FarWaterLight。沙岸外环的"陆"判定改为 alpha 阶跃。
- WATER-0 B 组（6e5fdf2c8，composite 开 DH 开）：带内网格水让位、背后是 DH 海底，带亮度 0.0434 ≈ 网格关 0.0432。整机台架已验。
- WATER-1 运行验证（台架B 452d93aa7 起，jar 26dbdadaa，composite 开，单机位、无光影；整机台架已验）：DH 开时露出的网格海床 0.0403 对紧邻"原版水且海床在"0.0402 = 1.00（00173fd90 为 2.07）；NODH 带 0.0426 / 内侧真水 0.0414 = 1.029，按行 1.01–1.07，过 0.9–1.1（网格关 0.1042）；深度未知各档 0.0%。待：多机位/时段、光影下、composite 默认开的决定（深度合成会话 / AIRC）。
- 只在原版水后、原版海床未加载处可见（composite 地面趟）；composite 关时被网格水面盖住，旧画法不变。接入效果待台架 B 组 owner 视图 + composite 开复测。

### 7.10 候选阻塞 A：低帧率瓦片到达（11-25，9312070c0）
- 现象（台架 D，BSL+llvmpipe <1 fps）：8 min wanted 1119 / come 0，HAVE 187 全是替身。根因（读码）：放入按帧预算、按到达顺序，低帧率下每帧 ≈1 片，替身先到先占。
- 改：放入按需要程度（wanted→替身，细档先）；按时间配额（到片率×帧长 + 积压/2 s，乘实测单片代价，帧上限 <50 ms 2 ms、≥50 ms max(4 ms, 2%)≤20 ms）；同档多片帧末合批上传（行内相近块一框）。开关 meshPutQuota / meshBatchUpload，关即原行为。
- 证据：编译通过；BatchTest 模块台架已测（GPU 副本逐位等于图像；16 片/帧 1.03 次上传/片，原 5.33）；吞吐与冷启动到齐待台架 D。吞吐表见 AIRC 消息：片/秒 = fps×帧上限/c，5 fps 下 200 片/秒需 c≤0.1 ms。

### 7.11 交界亮度 V3 重测（台架C 27b5c7f65，DH 开，整机台架已验）
- 水（after）：主口径 0.67/0.69/0.74/0.71/0.68（正午/黄昏/午夜/雨/雷）偏低，原因是真实侧 24–40 px 落在 WATER-0 浅色带内（正午带内 (38,72,138)、带外 (33,58,109)、网格 (32,59,112)）。**带外口径 1.04/1.06/0.99/0.73/1.06**，除雨外全过 0.9–1.1。**以后水面交界以带外口径为主。**
- 陆（after）：1.01/1.10/0.94/1.34/1.36；冻结 1.21/2.73/13.7/1.88/6.99（午夜 13.7 是冻结版夜间陆地问题，本版夜间改动已修）。两 jar 几何不同，非严格 A/B。
- **未解决：雨天网格水比真实水暗约 27%（带外 0.73），其余时段 0.99–1.06。** sRGB 看是等比变暗非色相偏移 ⇒ 疑在每帧乘的 FarWaterLight（光照图“天光15/方块光0”那格）与原版雨天平滑光照的减光曲线不同。已加诊断 4fee783aa：status 输出 `water light now r g b (noon 0.99), rain, thunder, sky darken`；待台架 C 补雨/正午各一次 status + F3 天光等级后定修法。
- 冻结组“DH/网格 4.16 倍、网格灰霾”是冻结版问题，after 同处 0.82–0.86，不再追。两次 DH 状态不同（冻结外侧是 DH 水、after 是雾）**未查明**，留观察。

### 7.12 发版前范围（用户经 AIRC，11-25）
- 候选锁定 d28c87917，feat/farmesh-unified-composite 冻结；出包前只保留：B 编译+冒烟、B 高速飞行动态 a、D 光影开 + meshWithShaders=off 的 GL 状态。
- 挪到发版后（已通知台架撤回）：光学水面/AO 验证（台架D）、meshPutQuota/meshBatchUpload=false 对照（台架D）、dhprobe 海岸/建筑两处与雨天 water light 小测（台架C）、DH L1 接入。
- 发版后待办：雨天网格水偏暗 27%（7.11）；L1 接入（FM2-1a §7.8 初步结论）；光学水面/AO 默认值。后续改动只推本分支。

## 8 审查结论（审查者填）
