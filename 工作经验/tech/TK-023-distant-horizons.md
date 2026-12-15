# TK-023 与 Distant Horizons 对接（远景、高速地面、服务端限流）

- 状态：已缓解（容器已验，用户整合包待验）｜首次：2026-11-18｜最近复发：2026-12-10（V2 驻留交接）｜耗时：约 6 轮
- 关键词：DH Distant Horizons 2.4.5 远景 LOD 高速没有地面 飞行 地平线 服务器装DH卡 pregen 预生成 playerBandwidthLimit setApiValue overwriteChunkDataAsync registerWorldGeneratorOverride N-sized 低精度 customRenderObjectFactory DhApiRenderableBox getColumnDataAtBlockPos setPosRaw 同步加载
- 牵涉模块：`dh/`（DH-A）、`dhground/`（DH-B）、`vs2/` 的高速保护（VSPEED-2 / 2b）
- 相关任务卡 / 经验：策划卡 PL-024（分支 `plan/pl024-dh-ground-at-speed`，`docs/ai/tasks/2026-11-18-pl024-dh-ground-at-speed.md`）；[DH-B](../../docs/ai/tasks/2026-11-18-dh-b-rough-ground.md)；DH-A（`docs/ai/tasks/2026-11-18-dh-a-server-companion.md`，分支 `feat/dh-companion`）；[多船高速](../lessons/vs-many-fast-players.md)；[TK-017 台架](TK-017-real-game-test-in-container.md)

## 2026-12-15 道路和建筑

- [正式接入与验证](../../docs/ai/tasks/2026-12-15-dh-column.md)。2.4.5-b 在原生转换前直供完整页、转换后合入局部页，每次向 DH 移交独立列，不能复用已被池回收的对象。不要让导入自 DH 的数据回流。用真 Mixin、临时数据库与 GPU 像素分别核对缺块、齐块、退出和库摘要。
- 8×8 代表列原来埋在地里，侧面天光可能为零。三层测试只修草皮后仍有 32/48 黑面，要看相邻地表高度，暴露段沿用邻面天光，地下及方块光不变。隔离测试需初始化方块状态缓存并断言非空，防止空地形假通过。

## 症状
- 飞得快时前方和脚下没有地面：DH 开着，只在去过的地方有远景。
- 服务器装了 DH 之后每个玩家都卡（用户原话“炸 tps 还是炸网”）。
- 单人“有时一下子渲染很大范围、有时只渲染走过的”，服务器“从来没有很大范围”。

## 根因（读 DH 2.4.5 的字节码或容器实测确认过）
- DH 只画它数据库里有的；没有的由它自己的生成器从玩家脚下往外做，容器里每秒 12–37 个区块（2 条线程）。飞得比这快，新做出来的永远在身后。
- 服务端的 DH 默认：每人 500 KB/s、全服不限、每人每秒 20 个生成请求、最远 4096 区块。这些项在它内部的配置类里，公开接口里只有客户端的项。
- `/dh pregen` 只在专用服上注册；单人里是“未知命令”。

## 不变量（以后改代码不能破坏）
1. 本模组**不依赖 DH 编译**，对 DH 的一切访问按名字反射，找不到就整块停用并说明；没装 DH 时两端都不能报错。
2. 改 DH 的设置只用 `setApiValue`（“别的模组的值”，DH 不写进文件）；DH 不允许这样设的项不碰；停服时收回。**不调 `set` / `setWithoutSaving`，不写 DH 的配置文件和数据库**。
3. 高速时要让玩家看见地面，走“让 DH 画方块”（`customRenderObjectFactory` + `getRenderRegister`），不走 DH 的数据通道。
4. 读 DH 数据库的调用（`terrainRepo.get…`）不上客户端主线程，也**不放在要抢时间的路上等它**：DH 忙的时候它要等几秒。
5. 地面高度由服务端算（客户端没有生成器），颜色由客户端定（专用服没有草色表）；服务端只调生成器的函数，不生成、不加载区块。
6. 服务端替客户端做的事都要有额度、范围和总量上限；新包走独立通道，不占主通道。
7. 从生成器直接找地面的二分只在“下面实、上面空”的列上成立；列底不实心（末地、浮岛世界）= 没有地面，不画。
8. 对 DH 的阻塞调用要有看门狗：`terrainRepo` 的查询在 2.4.5 上抓到过永远不返回（栈在 `DhApiTerrainDataRepo.java:241`，等它的 `getAsync`）。
9. 换世界 / 关功能时，正在做的方块组要用做它时那个世界的句柄撤掉。
10. 用 DH 的客户端世界句柄：在已加载的句柄里找包着 `Minecraft.level` 的那个，找不到再用 `getSinglePlayerLevel()`（单人里列表中只有服务端世界）。

## 无效试法
- 把粗糙区块塞给 DH（`overwriteChunkDataAsync`）→ 接口都返回成功，3 万个区块 250 m/s 时画面里一个没有 → 这条通道离玩家近的先处理、每个重算光照，每秒一两百个，其余丢弃。（区块还必须 `setStatus(FULL)`，否则“Asking for biomes before we have biomes”。）
- 充当 DH 的生成器（`registerWorldGeneratorOverride`，要在第一个服务器 tick 就登记，晚 10 秒不生效）→ 每秒 140–320 个粗糙区块，是它自己的十倍，但 DH 按“近的先要”，250 m/s 时仍在身后。只适合没人飞时灌数据。
- 低精度生成（DH 的实验开关，`API_DATA_SOURCES`）→ DH 每秒只来要 7–20 片且多数是最细一档；生成器声明“只会粗的”则被拒（`does not meet requiredDataDetail level`）。数据点三处易错：高度不能为 0、Y 从世界最低处算、每个点的精度填 0。
- 8 格一格的方块、更宽更远的航道 → 一片 57–83 ms，算不过来。16 格、前 14 左右 6 是量出来能跟上的。
- 每片先问 DH 再向服务端要，画着的片定时全部重问 → 问询线程堵死 / DH 忙时一等 5 秒，前方不出地面。只在“DH 近来多答有”时先等也不行（DH-B2-P0）：专用服预生成区正是 DH 库最忙处。
- 连问 N 片没答就歇 60 s、算片线程 `NORM-1` → Windows 忙服上线程吃不到 CPU，客户端反复歇一分钟（PL-025 H2b）；现为 10 s 零回答才歇 10 s、线程 `NORM`。
- 测试服里每 tick 把玩家传送 12.5 格来模拟飞行 → Forge 的 `Entity.setPosRaw` 会同步生成玩家落进去的区块，服务器只剩 3–5 TPS，和 DH、和被测代码都无关。联机测高速只移动客户端镜头。
- 航道按“沿航向的行列取整到片”来列 → 斜着飞时有的片列两次、有的漏掉（地面上一个 128 格的洞）。要按“片中心是否落在航道矩形里”来取。

## FAR-MESH 网格远景（PL-025 §7d–§8，默认关；卡 [farmesh](../../docs/ai/tasks/2026-11-23-farmesh-sample.md)）
不变量：
1. 片撤换：一片只在替代它的片（拆分时 4 子片、合并时父片）**已绘制且已上传**后才撤；任何时刻不露雾盘（`DhGroundCover`，离线 COVER/COVERFAST 模拟）。请求先要“任何档都没有”的地方上一档代画片，再按航向排序（`askOrder`/`byWay`）。
2. 颜色贴图：每片领自己的贴图块、离开归还（`meshTextureSlots`）；UV 收在块内。
3. 水面与判水同源：`DhGroundColours.waterFace/water` 是唯一来源（服务端判水、客户端水面 y）；水面单独一张平面在海平面上 0.05，地面用真实海床；岸线只由几何定，贴图不分水陆。
4. 服务端取色高度 = 网格那张面（格角四格平均、每格两三角 a-d-e / e-b-a）。
5. 列缓存 `DhGroundColumnCache` 只包本模组持有的 mapAll 新树；前提是被包子树与 y 无关（启动逐节点自检，不满足不包；`verifyColumnCache` 逐列证明）。
6. 各档顶点在格角（档间边对边）+ 外缘 1/8 过渡带向粗档插值；明暗下限 0.55；雾盘近裁剪 1。
7. 客户端报来的镜头/速度是不可信输入（`DhGroundAhead.trusted`）。
无效试法：
- 按片坐标取模定贴图块 → 合并保留的细片/代画片超出 16 片窗口，后写覆盖仍在画的片（山坡上出现海色，60 次覆盖）。
- 只“近处先要” → 飞得比服务端出片快时前方新入环的地方任何档都没有，低空露雾盘（24–31% 画面）。
- 水面低于海平面数（63−0.05）→ 地面恰在海面的浅滩全露出来，整片画成沙滩；水格按海面计入角点平均 → 跨岸格成了贴水色的斜面（“海面起伏”）。
- 服务端按格心双线性判水 → 与网格岸线差半格，2–10% 红带。
- 格心做顶点 → 档间漏半个细格宽的缝（h8000 一条横线）。
- 容器里开航线预测 → 一颗 CPU 共用，“线程空闲”不是“核空闲”，ms/片 +30%、无收益。

## 回归保护
- `tools/ai/test_dh_settings.py`（17 项）：设值只走 `setApiValue`、不允许的项不碰、停服收回、数值夹在上下限内。
- `tools/ai/test_dh_ground.py`（93 项，含 FAR-MESH：RINGS/MESHMATH/COLOURS/MAJORITY/BIOMES/SEAM/COVER/COVERFAST/WATERFACE/AHEADKEYS/AHEADTRUST）：航道 52 个方向不漏不重、速度估计、额度（含起始一条航道）、片的几何、没有地面的格、“歇”规则（10 s 无回答歇 10 s）、10 s 速率。
- 容器台架：`tools/ai/vspeed2/dhground/README.md`。日志行：`[DhCompanion] looking after…`、`[DhGround] Distant Horizons found…`；命令 `/radar_dh`、`/radar_dhground`、`/radar_dhground_client`。

## 复发记录
- 2026-12-10：V2 R1 首修后的范围/容量复发，见 [专项证据](../../docs/ai/evidence/farmesh-v2-20261210/r1bc/README.md)。驻留父页的来源/revision 权威不随 draw radius 消失；只有实际退场证明才要求父页当前可画。所有唤醒入口须保留 CPU 已退但 GPU 仍留的等待项，不能筛掉后清空。新粗数据已接受而细 CPU 因容量拒绝时，须去掉旧细 CPU 并标脏，保留旧 VBO 到真实父提交后交接；否则旧细几何永远遮新父。范围切换、三个唤醒入口及真实预算反例分别保留；最终源码/实机状态以本轮任务卡为准。
- 2026-12-02：机场旧山、雾轮廓、高速近区与云闪烁；[根因/约束](../lessons/fm-dh-fog.md)、[任务](../../docs/ai/tasks/2026-12-02-farmesh-dh-cloud.md)。归属不等于像素深度/section 外框，raw near 不等于实际投影。高速放开两道名义近距禁画，真实列仍让位，原版编译槽核对绝对 origin。云需区分实测与缺测、统一历史足迹/平均年龄、用周期相位避免老世界 float 时间跳变，并在历史失效时完整恢复内部云图。近区/云 Java 与 GLSL 已隔离验证；opaque 海床误删水面等阻塞使整体仍重开，整包/实机未验。



- 2026-12-15 [空中地景二期](../../docs/ai/tasks/2026-12-15-dh-column.md)。DH 2.4.5-b Forge 的 getMaxHeight 返回世界总高，主世界为 384。匹配当前世界身份与 minY 后兼容总高和绝对上界，地形点坐标已为绝对 Y。api=public-api-ready 只表示反射成功，导入与未命中计数双零要查 dhLevel。近端渐隐会留无深度像素，不能仅按分区归属剔除整片。用正式着色器测已有深度、缺深度和远端保护。转换、建模与实飞分开计时。
