# AR-1 机载雷达：垂直扫描 + 2 秒光栅、锁定自动跟踪、光电头瞄替代 500 格强制点亮

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（AR-1 + AR-1b 已合 integrate，未部署）
- 来源：用户 10-26 原话（父会话转达）「机载雷达的扫描索敌有点问题 他目前没有垂直的向下向上扫描调节 只有水平左右调节 需要改一下 加一个垂直方向的调节 并且是自动的扫描可调节范围内的方向 但是需要时间 不是一瞬间完成的 大概2秒能看完可调节范围的空域 其次当玩家视角准星或者alt键唤出鼠标操控雷达选择锁定了一个目标后 雷达会自动持续跟踪自动调节扫描角度跟踪目标（除非敌方长时间脱锁了才会回到自动扫描模式全扫）还有就挂载了光电吊舱的那个能让机载雷达hud500m内强制雷达点亮的那个需要调整一下 改成头瞄模式 大概是自动检测玩家准星瞄准了400m内能光电锁定（但是不是在光电吊舱内 而是在机载雷达的HUD上显示绿色锁定框）当然这个得新加一个键位或者找一个已有的键位做一个按钮去切换到准星头瞄模式（大概就是玩家准星从十字变成 四角正方形 框 按F光电锁定时还有闪烁）」
- 执行：Claude（云会话 AR-1，Opus 5.5 / 高）；允许替代：无
- 准入：推送 GitHub；本机无 `libs/`、无 JDK 17 与 Forge 缓存，**不能 compileJava / 进游戏**（javac 只编纯逻辑与 sensor 内核）
- 审查：Claude Opus 5.5 / 最高（父会话，不是执行会话；网络协议 + 存档键 → B 档最高强度）；专责验收：无（不碰制导律）
- 基线：`integrate-20261014@feec4b60` ｜ 分支名：`feat/airborne-radar-scan`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 构建 `reobfJar --offline`（含 sealCores）并部署
- 相关技术卡：已查技术卡索引，无（雷达/AESA/HMS/头瞄/光电无命中）；经验：[机载本机与探测距离](../../../工作经验/lessons/airborne-own-airframe.md)（本机排除走 `ScanContext.isOwn`/`ownIds`）、[光电观测与发射边界](../../../工作经验/lessons/eo-observation-authority.md)（锁定必须源于服务器真实可见观测；失锁只按最后位置/速度外推；读档不恢复有效锁）、[网络容量](../../../工作经验/lessons/network-capacity.md)
- 不许碰：Registry ID、已有 NBT 键语义、SavedData、主通道包编号/注册顺序（不新增包）、EO 吊舱 F（`EoKeys.TRACK`）、他卡文件（ECS-2 aps/ecs、OBS-03 observer、GP-1 rcws、VW-0 轮子）

## 1 目标与玩家可见结果
- HUD 雷达图（C 显示=方位×俯仰）画出扫描框和移动的波束格；PgUp/PgDn 上下调扫描空域，Home/End 循环方位宽度/俯仰高度（也可 Alt 点 HUD 上 `AZ±` `EL±` 字、`^` `v` 按钮，面板上点同名字或按同一键）。全空域（±60°×±20°）一帧约 2 s；目标只在波束扫过时出现/刷新，扫过后按速度外推并渐隐。
- 准星 F 或 Alt 点选锁定后，扫描中心自动跟目标（框变黄、`TRK`）；目标 4.5 s 没被照到才拆锁，扫描回玩家空域。
- 本机有光电吊舱时按 `;`（或 HUD `HA` 钮）开光电头瞄：准星变四角方框，400 格内准星下目标被方框吸附，按 F 方框闪烁约 0.7 s 后光电锁定，HUD 上出绿色 `EO LCK` 框；可按现有锁发射，对方 RWR 不响。旧「500 格内强制点亮」删除。

## 2 已证事实（基线 `feec4b60` 文件:行号）
- `AirborneRadarBlockEntity`：`EO_FORCE_RANGE=500`（:106）+ `addEoContacts`（:549-582）把吊舱 500 格内非友方直接塞进搜索结果——用户说的强制点亮。`performScan`（:470-546）AESA 10 tick / 绑普通天线块 20 tick 一次查整个扇区（:423-426），`searchResults.clear()` 后只留本次结果。
- 俯仰：`setScrScan` 只对 AESA 夹 `GIMBAL_MAX=25`（:1273-1282）。机载雷达控制台有两种射频块：AESA 阵面（`aesaBound=true`）或绑一块普通雷达天线块 `RadarAntennaBlockEntity`（`aesaBound=false`，代码里叫 `forAirborneMechanical`/`MECH_SCAN_INTERVAL`/“机械 PD”，指的就是这条路径，不是舰船/地面的旋转搜索雷达系统）。后一种下控制台在 TWS 给所绑天线块下 `commandSpin`、SCR 下 `commandSector(±20)`（:280-284），没有俯仰；`ScanContext.forAirborneMechanical` SCR 波束俯仰 = 天线面俯仰（:389-396），`scrScanEl` 对它无效。机载雷达本身的 TWS 探测扇区从来不是 360°（AESA ±60°）。
- 锁定跟踪：`scanAuto` 默认 false（:143），只在开 AUTO 时 `tickScanCue`（:1316-1350）把 `scrScanAngle` 改到目标；`updateTracking`（:744-919）点名锁“只认超距/干扰/诱饵”，不因没回波拆锁。
- 头瞄：`HMS` 模式 `lockHms`（:1090-1102）500 格、准星锥 ~12°，走 `applyLock`（雷达锁，进 `RadarRegistry.syncLocks` + `applyRWR` lockon 效果）。客户端 `pickHmsShip`（AirborneHmdHud:1031）、HMS 四角门 `drawBox`（:91-97）。
- F：`KeyBindings.HUD_CUE_LOCK`（F）在 `HeadTrackRenderer.tickRadarKeys`（:364-375）按下沿调 `HudRadarScope.cueOrLock`；吊舱/潜望镜/炮镜/武器视角/任何 Screen 打开时 `onClientTick`（:209-229）先把 HUD 键全吞掉 return，吊舱自己的 F 是 `EoKeys.TRACK`。所以「头瞄接管 F」只会在没有其他镜头/界面时发生。
- 键位默认（radaraddon 全部 `*Key*.java`+`KeyBindings`）：A B C D F G H I J K L M N O P R S T U V W X Y Z 1 6 [ ] , . F8 已占；`;` PgUp PgDn Home End 未占，原版也不绑定。
- RWR：机载雷达不写 `ScanExposureRegistry`（只有搜索雷达 `SensorScanOps.fillSearch:64` 与 `SearchRadarBlockEntity:421` 写）；被照射方告警来自内核 `raw.illuminates` → `SensorIlluminateIndex`（TTL 40 tick）。
- 主协议 365（`RadarAddonNetwork:21`），`workspace.py context` 提示 251 个顺序包。

## 3 设计（定死）
- 新纯逻辑顶层类（`radar/`，无 MC 类型，可 javac 单测）：
  - `AirborneScanRaster`：空域 ±azHalf×±elHalf（10–60 / 5–30°，默认 60/20），bar 半高 5°，bar 数 `ceil(elHalf/5)`；**AR-1b：每 `DWELL_TICKS=10` tick 一次内核查询**，一次查询覆盖这 10 tick 波束扫过的整条区域（全宽一条 bar）；一帧 = bar 数 ×10 tick（全空域 4 次查询 = 40 tick ≈2 s，±20×±10 = 2 次 = 1 s，下限 10 tick）；`dwell(tick)` 给本次查询格，`beamAt(t)` 给客户端连续扫描线（带帧插值）；读档默认 `loadAzHalf/loadElHalf/loadFollow`。
  - `AirborneTrackFile`+`AirborneTrackSlot`：波束照到才 `paint`；两次照射间按最后速度外推（≤3 s），记忆 100 tick（5 s，比最慢一帧 3 s 长）后删。
  - `AirborneScanCue`：有雷达锁就跟目标方位/俯仰（照不到用航迹档外推）；`LOST_LOCK_TICKS=90`（4.5 s）没照到 → 调用方拆锁，扫描回玩家空域；`hold()`=MAN。
  - `EoHeadAimRules`：RANGE 400 / HOLD 440 / 客户端锥 4° / 服务端锥 8° / 闪烁 700 ms / 视线遮挡 20 tick；`acquire`/`hold` 结果码与中文提示；`radiated()`（只雷达锁）/`fireControl()`（雷达锁优先，否则 EO 锁）。
- 服务端 `AirborneRadarBlockEntity`：
  - TWS/SCR 每 10 tick（按方块坐标错峰）`performScan`：`rasterContext` 取空域（锁定跟踪时缩到 ±15°×±10° 钉在目标上；SCR 缩到 ±20°×±10°），AESA `ScanContext.steer(阵面, yaw, pitch)`、绑普通天线块时相对机头 `dirFromHeadingPitch`；`ScanContext.withBeam` 生成查询格上下文 → `SensorScanOps.fillAirborneDwell` 返回 {raw, shown}；raw 刷新航迹档，`searchResults` 由航迹档重建（带记忆龄）。STT 保持原节奏（AESA 10 / 普通天线块 20 tick），HMS 不扫。**控制台给所绑天线块的指令与 AR-1 前完全相同**（TWS `commandSpin`、SCR `commandSector(±20)`），俯仰与光栅只在机载控制台逻辑里模拟，天线块、舰船/地面搜索雷达、`TrackingRadar` 行为不变。
  - `tickLockFollow` 每 tick：锁被照到（或是被动虚拟航迹）刷新计时；`scanAuto`（AUTO）时扫描中心跟目标；超时 `unlock`。`scrScanAngle/scrScanEl` 永远是玩家中心（锁定不改它）。
  - 光电：`setEoAim`（无吊舱拒开并提示）、`lockEo`（服务端用玩家眼睛/视线复核距离、锥角、`WorldShipRayClip.clip` 视线（未加载区块当空气、不加载）、友方、本机件、吊舱）、`tickEoLock` 每 5 tick 从吊舱位置复核（不看准星锥）；EO 锁与雷达锁互斥（一个主目标）。`getLockedShipIds/getPrimaryLockedShipId` = `fireControl`（导弹/火控照旧取）；`publishLocks`/`applyRWR`/`publishLink`/STT 聚焦用 `radiated`（EO 锁不进）。
  - 存档：只加可选键 `scan_follow`/`scan_az_half`/`scan_el_half`/`eo_aim`；旧键语义不变（`scan_auto` 仍写“锁定跟踪开关”，`scan_manual_*` 写玩家中心给旧 jar）。旧档：没有 `scan_follow` → 跟踪开（旧 false 只是旧默认）；没有空域键 → 60/20；旧 jar 跟踪时改过 `scr_angle` 的，用 `scan_manual_*` 还原玩家中心。EO 锁不存档。
- 网络（主通道 365 → **367**（合并时 ECS-2 已占 366），不新增包）：`AirborneRadarDataPacket` 在 `scanAuto` 后追加顶层 `AirborneScanWire`（有效空域中心/大小、玩家空域、错峰、跟踪、头瞄、EO 锁 id、每个写出目标的记忆龄字节）；`SetAirborneModePacket` 新码 6/7 = `EO_AIM_ON/OFF`、8 = `VOL`（两个 float 当方位半宽/俯仰半高，非有限值丢弃）；`LockAirborneTargetPacket` 尾部加 1 字节 source（0 雷达 / 1 光电）。
- 客户端：`KeyBindings` 新键 `HUD_SCAN_UP`(PgUp)/`HUD_SCAN_DOWN`(PgDn)/`HUD_SCAN_WIDTH`(Home)/`HUD_SCAN_HEIGHT`(End)/`HUD_HEAD_AIM`(`;`)+中英文 lang；`EoHeadAimClient`（`client/hmd`，顶层）吸附/闪烁/发包/画四角框与绿框；`AirborneHmdHud` 头瞄时用四角框代替十字、不画 HMS 门、EO 锁不画成雷达 TD 框；`HudRadarScope.drawRaster` 按本地游戏 tick 用同一张光栅表画扫描框和波束、记忆点渐隐、`AZ±/EL±` 可点、`HA ^ v` 按钮；`AirborneRadarScreen` 显示/点 `AZ±` `EL±`、同键调；`AirborneScopeMarks.eo` 改为“是否 EO 锁目标”。
- 与 HMS 模式：**并存但不打架**——头瞄开着时它优先（准星、F、门都归头瞄），HMS 门不画；HMS 模式本身仍是雷达锁（会照射，原行为不变）。不合并的理由：HMS 是雷达近距格斗模式（有射频），头瞄是光电（无射频），火控/RWR 语义不同。
- 明确不做：不改 `RadarAntennaBlockEntity`（无俯仰指令，避免改天线 NBT/同步）；不写 `ScanExposureRegistry`（机载原本不写）；不改内核；不改墙屏 PPI 画法（`AirbornePpiPainter` 只换 EO 判定）；不做 EO 锁的数据链共享。

## 4 验收（不许删改；要改先在卡上申请）
1. 全空域 ±60×±20 一帧 40 tick（2 s），小空域更快、下限 10 tick；一帧内所有驻留格覆盖整个空域，单格不是整空域 → `test_airborne_radar_scan.py`「full frame 2 s」「frame covers the whole volume」「one dwell is not the whole volume」。
2. 真实内核：目标只在波束格（含内核波束软边 3°）内被发现，一帧只发现 ≤3 次；旧一次性整扇区查询立刻看到（复现旧行为）→「found only inside the beam cell」「reproduced: the old one-shot…」。
3. 被照射方 RWR 照射脉冲只在波束扫过时出现、一帧至少一次（不常亮不失效）→「RWR paint only when the beam passes」「not dead」「not omni」。
4. 航迹外推、老化、重照刷新 →「extrapolated 1 s」「aged out after MEMORY_TICKS」「a new paint refreshes」。
5. 锁定后扫描中心跟目标、短暂丢失外推续跟、>4.5 s 拆锁回玩家空域、MAN 也会拆 →「centre follows」「coasts」「long loss」「back to the player's scan volume」「MAN still drops」。
6. 头瞄 400 格 / 锥角 / 视线 / 友方 / 无吊舱 / 本机件 / 未开头瞄拒绝；已锁宽容 440 格与短遮挡 → 对应断言。
7. EO 锁不进照射集合、是火控目标、雷达锁优先 →「EO lock never radiated」「fire-control target」「radar lock wins」；BE 接线（registry/RWR/STT 聚焦/数据链用 radiated）为源码契约 `[src]`，运行待验。
8. 旧档默认：无新键 → 60/20、跟踪开；新档 MAN 保留；越界值夹紧 →「old save…」。
9. 新键默认不与本模组其他默认键冲突 →「[src] default … unique」。
10. 全量 `tools/ai/test_*.py` 改前改后对比只允许预期变化。
- 游戏内检查项（交整合卡清单）：AESA 战机 TWS，HUD 切 C 显示，看扫描框和波束走之字、PgUp/PgDn 框上下移、Home/End 框变宽变窄；一架目标在框边上约 2 s 闪一次、框外看不到；锁定后框缩小跟目标（TRK），目标钻到山后 4–5 s 掉锁、框回原处；绑普通雷达天线块的机载控制台同样能上下调（天线块自己照旧转）；装吊舱按 `;`，准星变四角框，400 格内对准敌机方框吸附，F 闪烁后绿框 `EO LCK`，对方 RWR 不响；用 EO 锁发射中距半主动弹（kind 20）能命中，对方 RWR 无锁定/照射告警；没吊舱按 `;` 提示；进吊舱后 F 仍是吊舱锁定；双端同 jar 全退再进（协议 367）。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见第 6 段
- [ ] 编译通过：**未做**（无 `libs/`、JDK 17、Forge 缓存；gradle 8.1.1 只能起 JDK 21）。纯逻辑类 + sensor 包 javac 通过（测试内）
- [x] 相关测试全跑，各自通过数；失败照实写（第 6 段）
- [x] 回归测试在旧代码上失败：旧树没有 `radar/AirborneScanRaster.java` 等生产类，测试 `FileNotFoundError`；源码契约 `EO_FORCE_RANGE` 在旧树仍在
- [x] 无吞异常（`performScan` 沿用原 `LOGGER.warn(..., t)`）；无新增静态状态（`EoHeadAimClient` 客户端静态在 `HeadTrackRenderer.deactivate` 清）
- [x] 协议 / 存档键 / 注册 ID：协议 365→367（ECS-2 已占 366）；存档只加 4 个可选键；注册 ID 未改；包编号未改
- [x] 与整合线冲突文件：`AGENTS_HANDOFF.md`（最近结果）、`RadarAddonNetwork` 协议行（366→367），已在合并提交解决
- [x] 没有违反相关经验的不变量（本机排除仍走 `ctx.isOwn`/`ownIds`；EO 锁只来自服务端复核，失锁外推只用最后测量，读档不恢复锁）

## 6 结果（执行者填）
- 提交：`3337273d`（实现）+ 合并 `a4980888`（带入 integrate `54c3998a`：ECS-2/OBS-03；主协议冲突 ECS-2 已占 366 → AR-1 改 **367**；`test_ecs2_net` 的 `pv == 366` 改为 `pv >= 366`，这是协议再升的预期变化）+ 本卡收尾提交；分支 `feat/airborne-radar-scan` 快进合入 `integrate-20261014` 并推送。
- **编译：未做**（无 `libs/`、无 JDK 17/Forge 缓存）。新纯逻辑类与 sensor 包在测试里 javac 通过；MC 相关改动只做了人工逐段复读。Grok 构建先 `compileJava --offline`。
- **测试通过（AR-1 首版）**：实测数字见 AR-1b 段（查询节拍已改 10 tick）。
- 全量 `tools/ai/test_*.py`：改前（integrate `54c3998a`）失败 75 个，改后失败 75 个，同一批（本机缺 Windows JDK 路径/本机文件等旧问题）；唯一差别是新增的本卡测试通过。首轮基线 `feec4b60` 时 `test_munition_terrain` 一次失败一次通过，基线上重跑也通过，判为偶发，与本卡无关。
- 回归测试在旧代码上失败：旧树无 `radar/AirborneScanRaster.java` 等生产类（`FileNotFoundError`），源码契约 `EO_FORCE_RANGE`/`addEoContacts` 在旧树仍在。
- 新键位默认：光电头瞄 `;`（`key.radaraddon.hud_head_aim`）、扫描上抬 PgUp、下压 PgDn、方位宽度循环 Home、俯仰高度循环 End；F 沿用（头瞄开时 = 光电锁定）。
- **游戏待验**：第 4 段游戏内检查项全部；双端同 jar 全退再进（主协议 367）。不需要重新入库蓝图；旧存档可直接读（新键可选）。

### AR-1b 修正（用户 10-26 回复：「光电锁能发射半主动雷达弹。机械雷达是什么？他没有分清楚吧 机载雷达和机械雷达不是同一个东西 而且机载雷达本来就不是360度一直转的扫的 还是改成10tick不要2tick」）
- 半主动雷达弹：允许用 EO 头瞄锁发射并正常制导。制导依据：机载控制台持有 EO 锁时每 5 tick 向 `guidance/EoGuidanceSupport` 登记「本机整架飞机（含附属船挂架）→ 目标」的光电跟踪（TTL 20 tick，解锁/改雷达锁/关机立即撤销）；`AamSeekerLogic.isStillIlluminated(level, ship, missile)` 在没有雷达照射时认这条光电跟踪 + 数据链为制导源（同一架飞机发射的弹，或发射舰未知的弹；别的飞机的半主动弹不能借）。`MissileGuidanceSystem` 日志与 `OrdinanceGuidance` 非 SeekerBrain 分支同样改用带弹的判断。停服 `EoGuidanceSupportEvents` 清空。对方告警：EO 锁和这条支援都不进 `RadarRegistry`/`SensorIlluminateIndex`/数据链，被锁方 RWR 不报锁定/照射；导弹本身被探测时的来袭告警照旧。
- 术语与范围：卡/经验里“机械雷达”改为“绑普通雷达天线块的机载控制台（`aesaBound=false`）”。撤回 AR-1 对所绑天线块的指令改动：`driveAntenna` 恢复 AR-1 前原样（TWS `commandSpin`、SCR `commandSector(scrScanAngle, ±20)`、STT 用 `scrScanAngle`）。AR-1 期间对共享文件的其他改动只在机载路径：`ScanContext.forAirborneAesa/Mechanical` 的 STT 改取雷达锁（不取 EO 锁）、新增 `withBeam`；`SensorScanOps.fillAirborne*`。`RadarAntennaBlockEntity`、`TrackingRadarBlockEntity`、`SearchRadarBlockEntity`、ECS 均未改。
- 查询节拍：内核查询改回每 10 tick（`DWELL_TICKS=10`）；一次查询覆盖这 10 tick 扫过的整条 bar，全空域 4 次 = 2 s；客户端扫描线用 `beamAt` 按帧插值连续移动。STT 节拍不变。
- 测试（AR-1b）：`test_airborne_radar_scan.py` PASS（Java 392 项 + 26 项源码契约）。新增：10 tick 一次、全空域 4 次查询、±20×±10 两次、10 tick 之间无查询、一次查询盖住整条 bar、扫描线子 tick 连续；真实内核下俯仰 +16° 目标 4 次查询里只被扫过它那一条 bar 的查询（第 0 tick）发现，RWR 照射也只这一次；`EoGuidanceSupport`：本机半主动弹受支援、他机不行、跨维度/他目标不行、TTL 到期与解锁撤销、EO 跟踪不进照射集合；源码契约：天线指令与 AR-1 前一致、导引头接入、EO 锁发布/撤销。

- 全量 `tools/ai/test_*.py`（AR-1b，单独串行跑）：失败 69 个，全部在 AR-1 前基线里也失败；比上一轮少的 6 个（`test_ai_legacy_restore`、`test_ew09_c10_old`、`test_far_trail_polish`、`test_kh38_network`、`test_krunch_lifetime`、`test_original_rotors`）是上一轮两套全量并行跑时的资源争用失败，与本卡无关；没有新失败。
- 协议：AR-1b 没改任何包字段，主协议仍 367。编译仍未做；游戏待验同第 4 段（加：EO 锁发半主动弹命中、对方 RWR 无锁定/照射告警；绑普通天线块时天线照旧转）。

### AR-2 机载雷达 IFF 检查（用户 10-26：「正好你再检查一下机载雷达的IFF有没有架构或者bug 有人反应这一块有bug」）
架构：船码是唯一权威（N0 `IffRegistry`+`IffSavedData`，一船一码）；方块 `iff_code` 只是缓存，读档/每 80 tick `adopt`。机载雷达认友军 = 同码或 TAOV 友军；友军不经雷达波束、8 km 内全向上图（协同 IFF/数据链，设计如此）；内核快照按船码标 `friend`。查到并修了 4 处：
1. **改码没生效（专服/船上）**：`SetIffCodePacket` 用 `sl.getBlockEntity(pkt.pos)` 裸查。机载面板在 VS 船上常用世界坐标作 key（`PICTURE_KEYS` 注释），查不到 BE 就**静默不写**。改为同其他机载包：`ExistingBlockEntities.radarAction` + `heldFor` 兜底 + `radarActionNear` 距离校验，船号取雷达方块自己的；查不到给提示。
2. **改完面板跳回旧码**：面板每帧用客户端方块缓存的 `getIffCode()` 回填输入框；船坞方块（>10 万坐标）`broadcastBlock` 不发方块更新，缓存永远是旧值，按 SET 后框一失焦就变回旧码，看起来像没设上。本机船码改为随雷达画面包尾下发（`AirborneScanWire.ownIff`，**主协议 367→368**），面板优先用它。
3. **敌我判定用旧码**：`ownIff` 以前方块缓存码优先，别的设备（搜索雷达/近防/电台）改了船码后，机载雷达最多 80 tick 仍按旧码认敌我，而内核快照已按新船码——同一目标在列表里时敌时友。改为在船上一律用船码。
4. **能锁友军**：友军过滤只在客户端 HUD；服务端 `applyLock`/`forceLockId` 不拒友军（武器官移交、标辐射源、旧黄框、AI 路径都能锁同码船，导弹随后打友军），锁定后对方改成同码也不掉锁。服务端拒锁友军并提示，跟踪循环里变友军的锁拆掉。EO 头瞄锁本来就拒友军。
- 未修、只记录：搜索/火控/近防/机载火控（`AirborneFcrBlockEntity`）走 `SetIffCodePacket` 时也是裸坐标查找，船上用世界坐标打开面板时可能同样静默失败；不在本卡范围，未改。
- 测试：全量 test_*.py 串行 69 失败与上轮同一批、无新失败；`tools/ai/test_airborne_iff.py` 12 项源码契约（需要 MC/VS 类型，无游戏，**只是源码契约**），旧代码 11 项失败；`test_iff_registry.py` 仍过。编译未做；游戏待验：专服 VS 战机上打开机载雷达面板改 IFF→提示已绑定、框不跳回、同码友机显示 FND、对同码船 F 锁提示“友军不锁定”、锁住后把对方改成同码锁自动掉；搜索雷达改船码后机载雷达立即按新码认友军。双端同 jar（协议 368）。

## 7 风险与未知
- **编译未验**：BE/包/HUD 改动没有任何 Gradle 编译；Grok 构建时先 `compileJava --offline`。
- 绑普通雷达天线块（非 AESA）时，俯仰与光栅是机载控制台的逻辑模拟，天线块的转动动画（TWS 照旧 `commandSpin`）与模拟波束不同步。
- 服务端负荷：AR-1b 起 TWS/SCR 每部机载雷达每 10 tick 一次内核查询（与原 AESA 同），绑普通天线块的从 20 tick 变 10 tick。
- `SensorDisplayField.merge` 每次驻留衰减杂波（×0.82），杂波余晖会比以前淡得快（只影响画面）。
- 光电锁服务端用 `player.getLookAngle()` 复核（同旧 `lockHms`）；ControlCraft 相机下服务端视线可能偏，服务端锥放宽到 8°；仍偏就会报“不在准星框内”。
- 点名锁过去永不因无回波拆，现在 4.5 s 没照到就拆（用户要求）；AI（`AcmRadar`）用同一 BE，AI 锁也受影响，被动虚拟辐射源锁豁免。
- 3 s 一帧（±60×±30）时被照射方 RWR TTL 40 tick 会有约 1 s 空档（搜索照射本来就是间歇的）。
- 半主动雷达弹在 EO 锁下：AR-1b 已按用户定允许并制导（见 AR-1b 段）；被锁方 RWR 无锁定/照射告警，只有导弹本身被探测时的来袭告警。
- 锁定跟踪时扫描缩到 ±15°×±10° 跟踪空域，空域外的其他航迹 5 s 后老化消失（用户要求“锁定后跟踪、脱锁回全扫”）。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
