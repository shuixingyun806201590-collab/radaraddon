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

## 8 审查结论（审查者填）
