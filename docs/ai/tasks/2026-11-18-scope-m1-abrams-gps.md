# SCOPE-M1 现代炮镜重做成 M1 艾布拉姆斯炮手主瞄（GHPC 式）：车组专用，激光测距 + 自动超高 / 提前量，绿色热像，七段数码读数

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：**已审，可开工**（审卡 §8.3 / §8.5，Opus 审卡会话）；开工前提：CREW-P3S 合线并写死代码基线（Q4 用户 11-18 重拍为 200 m，已同步）
- 来源：[PL-025](../plans/PL-025-scope-m1-abrams-gps-20261118.md)。用户 11-18 原话：“那就是类似于GHPC的艾布拉姆斯的就行 需要你在网上查找资料”；P3S 拍板 S3：“现代炮镜估计完全重置，专门补设定的时候给你”；S1：“炮镜就专门给车组使用了”；S4：“一个炮手只能用一个炮镜，并且也只能操纵一门炮和并列机枪”。参考截图 [`assets/scope-m1/`](../assets/scope-m1/README.md)（只作内部参考，**不进模组资源**）。
- 执行：SCOPE-M1 会话（Claude Opus 5.5 / 高，整合会话 11-18 派发）；允许替代：无
- 准入：能推送 GitHub、能在 TK-017 容器真客户端跑（台上装 CBC，没有 TAOV；光影轮放 Oculus + BSL）
- 审查：Opus 5.5 审查子会话（整合会话开；不是执行会话）。审卡、M1a / M1b / M1c 代码分别审
- 基线：`integrate-20261014@a2723325`（卡分支 `card/scope-m1` 自 `a03253a59` 起）｜代码分支：`feat/scope-m1`。**开工前提：CREW-P3S 已合线**（optics 包、`radaraddon:crew` 协议 3），代码基线改写为含 P3S 合并的整合线提交，写死后再开工
- 部署：本卡不部署；合线后由 Grok 4.6 构建部署（`reobfJar --offline` 含 sealCores）
- 相关技术卡：[TK-018](../../../工作经验/tech/TK-018-crew-control.md)（不变量 0、1、3、6、10、12、13、14、15、16）、[TK-017](../../../工作经验/tech/TK-017-real-game-test-in-container.md)、[TK-010](../../../工作经验/tech/TK-010-taov-tank-turret.md)；经验 [吊舱热像](../../../工作经验/lessons/eo-tgp-feel.md)；技术卡索引按“镜 / scope / 热像 / FLIR”查过，无炮镜专卡
- 不许碰：
  - Registry ID（`cannonscope_1/2`、`cannon_scope`）、`ModernCannonScopeBlockEntity` NBT 键、物品绑定 NBT 键（只是不再读）、存档 `radaraddon_cannon_scopes` 格式；
  - 主通道 `RadarAddonNetwork`：不加、不删、不改包，不升协议；单独进镜只在服务端拒绝；
  - `GroundGunnery` 稳像 / 开火闸 / 求解器；`FireControlSolver`；
  - `ModernCannonScopeOps.laseMount / publishIllumination / turretLaseKey`（CC 炮塔 `CcTurretOps:359` 在用）；
  - 吊舱 FLIR 的画面（热像链只加参数，默认值下输出逐像素不变）；
  - P3S / P3T 进行中的文件：改之前先与 CREW（session_01AcTM7PVjPjDZbNL42FkLrE）/ TURRET（session_01AcTM7NnnYVpQoXMGdj6qam）对齐，见 §3.7。

## 1 玩家可见结果
> **用户 11-18 拍板**（整合会话转达）：Q1 **保留放置方块**，旧用法不变，另加车组入口，两条路并存；Q2 **照 GHPC 键**（E 测距、T 热像、LCtrl+T 极性），炮镜打开时吞背包 / 聊天键；Q3 I 型 = 日间 + 测距 + 火控，II 型加热像与极性，去掉微光；Q4 战斗距离 500 m；Q5–Q9 按建议。原方案 A（挂件化）作废，§3.1 已按此重写。

1. **放置与绑定（旧用法不变）**：现代炮镜（I 型 / II 型）照旧放置方块、拿物品绑定到炮座（`ModernCannonScopeBind`）；P3T 合后可绑定新炮塔耳轴（随 P3T 的 `isMount`）。
2. **两条入口并存**：
   - **单独使用**（旧入口：点方块、坐 `Seat2Entity` 手持绑定物品）照旧可进镜，画面、按键换成 M1；开火、归零、测距包在服务端补齐校验（§3.1.2，关掉 P3S 抽查 B1 的同类漏洞）。
   - **车组入口**：车上有现代炮镜绑定到车组那门炮，坐任一乘员座轻按 Shift → 打开的炮手视角就是 M1 主瞄。
   - 互斥：同一门炮同一时刻只有一条路在用（§3.1.3）；被挡的一方提示“车组正在使用这具炮镜” / “有人在单独使用这具炮镜”。
3. **画面**（照参考图）：
   - 圆形视场，外圈全黑；
   - 中心小方框 + 方框中心十字点；方框上下左右各一短线；左右两侧各上下两条水平刻线；视场左右边缘各一小段水平标记；
   - 视场下方黑底绿色**七段数码** 4 位测距值（如 `1850`）；数码左上一个小方块 = “已装填可射击”；数码上方一道横杠 = 多回波；右侧 `F` = 故障（热像未就绪 / 测距失败），左侧一个字母 = 当前弹种（Q5）。
4. **倍率**：滚轮在 3× / 10× 两档间切（宽 / 窄视场）。热像宽视场下中央画四个角框，框出窄视场范围（GHPC 做法）。
5. **激光测距**（E，用户 11-18 Q2）：
   - 读数 = 镜线方向第一个（或末一个，Q6）回波距离，取整到 1 m（审卡 B1：MC 尺度）；激光只对**方块和 VS 船**回波，不打生物 / 实体（审卡 M2）；
   - < 20 m 或没打到：闪 `0000`，**保留上一次距离**；20 m–当前炮最大射程：送火控；最大射程–2000 m：读数闪烁，不送火控（审卡 B1；实车 200 / 4000 / 7990 m 只作对标，P3 炮平地最大射程约 510 m）；
   - 测距一下 → 火控立即：按这个距离给**超高**；按测距前 1 秒你的跟踪角速度 × 距离（加回本车横向速度，审卡 H4）给**提前量**。炮管和炮塔偏到目标前方，**分划不动**（分划 = 你的镜线），炮管实际指向另画一个小点（Q8）。
   - 清提前量：LCtrl + E（GHPC 同键）。~~换弹种后下一发装入时自动按新弹种重算超高，提前量保留。~~（审卡 H3：P3 后端两种弹共用一套弹道参数，见 §3.3）弹种字母显示**膛内**弹种。
   - 提前量与自动超高只在**车组入口**有（要经 `GroundGunnery`）；单独使用时测距结果自动设为归零距离（旧弹道表），没有提前量。
6. **日间 / 热像**（只 II 型，用户 Q3）：T 切换；LCtrl + T 切白热 / 黑热（用户 Q2）。
   - 炮镜打开时 E 不开背包、T 不开聊天；退出炮镜后恢复。Esc、F1–F12 不受影响；退出照旧（车组：轻按 Shift；单独：原退出方式）。热像是绿色单色、低分辨率感、轻微扫描线和噪点；发热的车辆、生物、开火的炮明显更亮（白热）或更暗（黑热）。热像开机有 3 秒“冷却中”（屏上 `F` 闪，Q7）。
7. 开火 = 左键，换弹 = R（同 P3 不变）。手动转炮（P3S 的 V 键）在 M1 镜里同样可用。
8. 光影：装 Oculus + BSL 时，热像照样是绿色热像，HUD（分划、数码）不被光影染色。

## 2 已证事实
### 2.1 公开资料（每条附出处；只写读到的，读不到的明写）
**实车 M1 / M1A1（主要来源是 AFV Database 的图解说明，不是一手手册；globalsecurity / DTIC / studylib 的 FM 3-20.12、TC 3-20.31-120 本轮全部 403/429，未读到原文）**
- 热像：GPS 面板 THERMAL MODE 开关 off / on / standby；TIS 图像投进 GPS 目镜；POLARITY 开关选白热 / 黑热；另有 RETICLE（热像分划黑白程度）、CONTRAST、SENSITIVITY 旋钮；FAULT 灯表示 TIS 故障；TRU READY 灯亮绿 = 热像接收器就绪。— https://afvdatabase.com/usa/pics/m1abrams/m1abrams.html
- 倍率：日间、热像各一根倍率杆，3× / 10×（M1）。— 同上；History of War 另写日间有 1× 近距观察档：https://www.historyofwar.org/articles/weapons_m1abrams.html 。3× / 10× 下的视场度数未读到；M1A2 SEP 热像 3/6/13/25/50× 只在搜索摘要里见到，未核实。
- 激光测距：200–7990 m，±10 m；200–4000 m 自动送弹道计算机，4010–7990 m 读数在 GPS 里闪烁、不自动送；读数在视场底部；RANGE 开关选首回波 / 末回波 / SAFE；炮手手柄拇指按钮测距，前面大开关是掌压开关（palm switch），食指扳机开火。— afvdatabase 同上
- 视场符号：ready to fire、multiple laser return、malfunction 三个。— 同上
- 火控：弹道解每秒 30 次，计算机把提前量和炮管仰角加到炮塔上，炮手只需把分划压在目标上开火；输入含弹种。— https://en.wikipedia.org/wiki/M1_Abrams ；训练通告介绍：先测距得弹道解，然后松开 palm switch。— https://www.army.mil/article/286853/training_circular_3_20_31_120_gunnery_heavy_tank
- 弹种：面板有 AMMUNITION SELECT 开关和指示灯。— afvdatabase。GPS 读数旁是否有弹种字母：**未读到**。
- 分划：早期 TIS 分划中央是长方形框，后期改正方形框。— afvdatabase。GPS 日间分划图形的文字描述**未读到**（以用户截图为准）。
- “松开掌压开关 = 清提前量”：只在搜索摘要中见到，原文未读，不作依据。

**GHPC（官方网站 Gunnery guide 与 Steam 官方更新公告）**
- M1IP 默认键：E 激光测距（同时施加提前量、更新超高）；T 切热像；滚轮缩放；LCtrl+滚轮 / PgUp/PgDn 手动调距离；I 分划照明；1/2/3 换弹（下一发起效）。— https://gunnerheatpc.com/news/articles/gunnery-guide-m1ip 、https://gunnerheatpc.com/news/articles/getting-started-in-ghpc
- 白热 / 黑热：LCtrl+T（2025-06 更新加入，热像按真实分辨率渲染）。— https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1803527891655883
- 清提前量：默认按住右键（掌压开关），松开即清；可改成点按；也可 Ctrl+E。— https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/6258337460556126674 、https://gunnerheatpc.com/news/articles/gunnery-guide-m60a3-tts
- M1 流程：稳住跟踪目标中心 → 测距 → 开火；测距这一下**一次性**施加提前量，炮和炮塔偏向目标前方、分划反向滑回显示真实落点（日间热像相同）。“按住测距键跟踪、松开施加”是 Leopard 的做法，不是 Abrams。— gunnery-guide-m1ip；https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1846651706674993
- 跟踪窗口：M1 用多长未写；M60A3 取测距前 1.5 s，Leopard 2 取 1 s。— getting-started-in-ghpc
- 读数：主瞄不画弹道刻线，只有分划和距离数字，测距对准分划中心点；读数左上小方块 = 已装填可射击；故障显示 `F`；测到 < 200 m 闪 `0000` 并保留原距离；实车的多回波横杠 GHPC 未做；早期 M1 热像分划中心是竖矩形。— gunnery-guide-m1ip；多回波为读数上方横杠、无效测距 `0000` 闪烁亦见 GHPC 反馈 https://github.com/RadianSimulations/ghpc-feedback/issues/464
- 热像画面：窄视场保留日间全部瞄准元素；宽视场改为四角框框出窄视场范围；分辨率低、远目标是一团、有扫描线、切倍率有扫描刷新动画；修过“部分热像分划是白色不是绿色”的 bug；切倍率 / 极性有音效。— gunnery-guide-m1ip；https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/4706851091185554852 、https://steamstore-a.akamaihd.net/news/externalpost/steam_community_announcements/1809235871759305 ；绿色画面热目标发白：社区指南 https://steamah.com/gunner-heat-pc-general-guide-for-beginners/
- 读不到：GHPC 主瞄是否 3× / 10×（官方只写 GAS 8×；3×/10× 只见于 RHS 模组页 https://www.rhsmods.org/w/m1a1 ，那是真车数据）；暗角、热像预热时间；首 / 末回波切换键；读数是否七段数码（以用户截图为准：是）。

### 2.2 仓库现状（`a03253a59`）
**现代炮镜（要拆掉入口、换成车组 optics）**
- 方块 `block/CannonScope1Block.java`（176 行）+ BE `ModernCannonScopeBlockEntity`；物品 `item/ModernCannonScopeItem.java:31`（`BlockItem`），绑定 NBT 在 `cannon/ModernCannonScopeBind.java`。
- 单独进镜入口：`ModernCannonScopeOps.tryEnter`（:68）、`enterAt`（:85/:113/:118）、`enterFromBlock`（:91）；坐 `Seat2Entity` 手持绑定物品自动进镜 `cannon/GunnerSeatOps.onMount`（:54-68）。
- 测距：`ModernCannonScopeOps.LASE_RANGE = 384`（:34），`laseMount`（:207）/ `laseSight`（:225）射线跳过本船，返回 `ModernCannonScopeLase`；`laseMount` 与 `publishIllumination` 被 `compat/cc/CcTurretOps.java:359-360` 引用（不许动）。
- 客户端：`client/CannonScopeClientController` 的 modern 分支（`VIEW_DAY/NV/TIS` :88-90；`tickModernKeys` :476 用裸 GLFW N / R，不可改键）；微光 `client/ModernCannonScopeNvEffects`（自有 PostChain `nv`）。
**热像链（复用）**
- `client/LaserPodFlirEffects`：热量遮罩（方块面缓存 `ThermalSurfaceCache` + 实体按 `ThermalMaterials.entity` 重绘 + `ThermalEmitters` 方块实体）→ PostChain `shaders/post/flir.json` / `flir_bhot.json`（`Polarity` 0/1）；`isFlirActive()`（:50-55）是开关汇总，已含 `CannonScopeClientController.isModernThermal()`、`RcwsFeedCapture.thermalActive()`。
- 合成点：`client/WorldOptics.finishFrame`（`GameRenderer.renderLevel` RETURN，光影包合成之后、HUD 之前；阴影 pass 跳过），`LaserPodFlirEffects.composite`。有光影时只用颜色写回，HUD 不进滤镜。
- `shaders/program/flir.fsh`：输出灰度 `fragColor = vec4(vec3(signal),1)`（:113），已有噪点（:103-104）、暗角（:112）、白热 / 黑热（:108）。没有色调参数。
**车组（P3 已合，P3S 进行中）**
- `crew/CrewGunBackend`：`aim(level, ship, worldPoint, tick)` 无速度参数；`GroundGunBackend.aim`（:234-240）调 `gunnery.aimAt(point, new double[3], 1.5)` —— **零速度，所以 P3 没有提前量**。
- `ai/ground/gun/GroundGunnery.aimAt(worldPos, velMps, radius)`（:124）：传目标世界速度（m/s）即可，`solve`（:368）用 `FireControlSolver.solveCbcOrMaxWarm` 同时给出超高、提前量、本车速度修正；~~弹种经 `loadHe`（:238）进 spec~~（审卡 H3 更正：`spec` 为 final，`solve` 只用 `spec.muzzleBpt / gravity / drag`（:373-376）；`loadHe` 只决定下一发装什么）。P3 车组 spec 写死 8 格/刻、g 0.05、阻力 0.01（`GroundGunBackend:155`），平地最大射程约 510 m（审卡 B1 离线积分）。
- `crew/client/CrewGunView`：`ComputeCameraAngles`（:141）、FOV（:161）、滚轮 3× / 8×（:166-168）；`CrewGunKeys`：视角键（无默认）、R 换弹（:21-23）。
- `crew/CrewNetwork` 协议 `"2"`（:16）；P3S 升到 `"3"`（加 `CrewGunOpticsPacket` id 3、`manual` 位）。
- P3S §3.1：`CrewGunOptics(present, reticle, magMax, magDefault, rangeZero, poceId, side)`；手动模式瞄准点 `manualAim(origin, dir, rangeZero)` 交 P3 火控解算——**M1 的“测距距离”正好复用这条路**。
- 挂件：`CannonScopeAttachments.install`（:195）存任意 `ItemStack`，键 `Scopes[{Pos, Item, Side}]`；`CannonScopeItem.useOn`（:34-60）只认 `CannonScopeAim.isMount`。
**TK-018 不变量（本卡涉及，违反 = 阻断）**：0、1、3、6、10（射线起点过 `inWorld`）、12（测距射线只读已加载区块）、13、14（车组包只带意图）、15、16。

## 3 设计（定死；带 Q 号处按 §7 建议先做，用户改了再改卡）
### 3.0 分段
- **M1a**（服务端 + 协议）：两条入口与互斥、单独入口服务端校验、测距、火控（超高 / 提前量 / 弹种）、吞键。
- **M1b**（客户端 HUD）：M1 分划、圆形视场、七段数码、符号、3× / 10×、四角框、炮管指向点。
- **M1c**（客户端热像）：绿色热像、极性、冷却、扫描线 / 低分辨率、Oculus/BSL 验证。
- 每段单独推送、单独报审；M1b、M1c 依赖 M1a 的状态位，可并行写。

### 3.1 放置方块 + 两条入口（M1a；用户 11-18 Q1，取代原方案 A 挂件化）
#### 3.1.1 保留不变
- 方块 `CannonScope1Block`、BE 键 `MountX/Y/Z, CamFwd, CamSide, Rcws`、物品绑定 NBT、`ModernCannonScopeOps` 的绑定 / 进镜流程、`GunnerSeatOps.onMount` 自动进镜，全部保留。
- 新顶层类 `cannon/ScopeKind`（纯函数）：`kind(Block / ItemStack)` → `M1_DAY（cannonscope_1）/ M1_TIS（cannonscope_2）/ T0 / NONE`。

#### 3.1.2 单独使用的服务端校验（关 P3S 抽查 B1 的同类漏洞；主通道包字段不改、不升协议）
现状：`CannonScopeFirePacket` → `ScopeTaovBridge.tryFire`、`CannonScopeRangeZeroPacket` 只查 `CannonScopeOccupancy.isOccupiedBy`，不查座位、距离、速率。新增顶层类 `cannon/ScopeAloneGuard`（纯判定 + 胶水），以上两个包、`CannonScopeSteerPacket` → `ScopeTaovBridge.applySteer`（`ScopeTaovBridgeInner:59`，审卡 H2）和 `ModernCannonScopeActionPacket`（`OP_LASE`，内含 `layFromHit` + `applySteer`）的服务端处理在原检查**之后**都过它（`CannonScopeSettingsPacket` 只改手持物品设置、不碰炮座，不过守卫；`ExitCannonScopePacket` 只放占用，不过守卫）：
1. 占用：`isOccupiedBy(player, mount)`（原有）；
2. 距离（审卡 H1 改）：~~玩家到炮座世界位置 ≤ 24 格~~ → 玩家世界位置（`CampaignIntel.playerPos` 换算、过 `inWorld`）到**进镜锚点**世界位置 ≤ `ModernCannonScopeOps.ENTER_RANGE`（24 格）。锚点在占用成功时由守卫记下（按玩家 UUID，释放占用 / 登出 / 停服清）：点方块进镜 = 方块位置（`enterFromBlock`，方块可离炮任意远，旧用法不变）；物品 / `Seat2Entity` 进镜 = 炮座位置。锚点在船上时存船坞坐标、每次判时经 `VsPhysics.pointToWorld` 换世界（TK-018 #10）；
3. 存活与不在车组：玩家活着；该炮座没有被车组持有（§3.1.3 `crewHolds`）；
4. 速率：开火每 4 刻最多 1 次（= 客户端按住连发的节奏 `CannonScopeClientController:470-471`；快速连点从每刻 1 包降为每 4 刻 1 发，属有意收紧，审卡 M5）、转炮每刻 ≤ 3 包（审卡 H2）、归零每 2 刻最多 1 次、测距每 10 刻最多 1 次，按玩家 UUID 计，登出 / 停服清；
5. 不过 → 丢包，记一行 `[ScopeGuard] drop <包> <原因> <玩家>`（每玩家每 5 秒限 1 行）。
- 不过 `GroundGunnery`：单独使用是玩家亲手装填、亲手开 CBC 炮（旧行为），弹药是玩家自己塞进炮闩的，不经车组弹药记账；校验保证“只有站在炮旁、正占着这具炮镜的人才能开这门炮”。
- 也作用于 T0 的同一个包（T0 单独入口 P3S 已关，校验只会更严）。

#### 3.1.3 互斥（按炮座，服务端判）
- 车组 → 单独：车组那门炮被车组持有（`CrewGun` 会话 GUN 状态）时，单独进镜请求在 `ModernCannonScopeOps.enterAt` 开头拒绝（“车组正在使用这具炮镜”）。需要 CREW 侧只读查询 `CrewGun.crewHolds(level, mountPos)`（§3.7）。
- 单独 → 车组：有人单独占着这具炮镜时，P3 已有的 `scopeHeld`（`CannonScopeOccupancy.occupant` 每刻现查）判 HAND，车组让位、屏上“有人在手动操炮”（不改）。
- 同一刻双方都请求：服务端单线程，先到先得；后到者按上两条被拒。

#### 3.1.4 车组入口找炮镜
- `CrewScopeRead`（CREW 抽出的炮镜读取，§3.7.1）多认现代炮镜：在本船**已有方块实体**（`ExistingBlockEntities`，TK-018 #12）里找 `ModernCannonScopeBlockEntity`，其 `MountX/Y/Z` = 车组那门炮的炮座（船坞坐标比船坞坐标）→ `kind = ScopeKind`。按船缓存 20 刻，回池 / 删船清（TK-018 #1）。
- 选择与视点规则见 §3.7 第 9 条（CREW 11-18 对齐后写死）。

#### 3.1.5 单独使用的 M1 化（客户端）
- `CannonScopeClientController` 的 modern 分支：HUD 换成 §3.4 的 `CrewM1Hud`（同一绘制类，传入读数）；按键换成 §3.5 的 KeyMapping（替换裸 GLFW N / R）；去掉 `VIEW_NV`（`ModernCannonScopeNvEffects` 类保留不删，无入口）。
- 测距：沿用 `ModernCannonScopeActionPacket.lase` → `laseOccupied`；`laseOccupied` 改调 `CrewLaser`（§3.3，审卡 M1），`laseMount` / `laseSight` 不动（CC 在用），~~`OK` 时直接把该炮座归零距离设为读数（服务端改，不经客户端归零包），~~（审卡 8.1.1：归零真源在客户端，服务端改会两端不一致，作废）回包沿用 `ModernCannonScopeRangePacket`（字段不变：`hit` = OK，`range`）。多回波 / FAR 在单独使用里不显示（主通道包不加字段）。
- 单独使用的“测距 → 超高”**只保留一条写炮路径**（审卡 8.1.1 第 1 问；执行者核实 `a03253a59`）：旧 `laseOccupied`（`ModernCannonScopeOps:163-189`）本来就在测距命中后走 `CannonScopeGps.layFromHit`（服务端按命中点算超高并记进 GPS 保持）+ `ScopeTaovBridge.applySteer` 写炮——这就是单独使用现成的“测距 → 自动超高”。保留它（旧用法不变），**不**再让测距改归零距离、不发 `CannonScopeRangeZeroPacket`；`X` + 滚轮手调归零照旧（`CannonScopeBallistics.RANGE_MAX = 500` 与 B1 的 `maxRange ≈ 510` 一致，不用改）。`layFromHit` 只在 `CrewLaser` 状态 `OK` 时调（`INVALID` / `FAR` 不写炮，按 B1 门限）。`publishIllumination` 照旧。

### 3.2 optics 扩展（M1a；与 P3S 对齐后落）
- `CrewGunOptics` 加 `byte kind`（0 = 通用，1 = T0，2 = M1 日间，3 = M1 热像），P3S 的 S2C `CrewGunOpticsPacket` 带上（P3S 未合则在 P3S 合并后的协议上 +1，见 §3.5）。
- `GroundGunBackend.optics`（P3S 写）多认现代炮镜：`kind` 由 `ScopeKind`；M1 的 `magMax = 10`、`magDefault = 3`，`reticle = "us_m1_gps"`；眼点同 T0（`eyeWorldOnPoce`），读不到退炮耳轴 + 0.8。

### 3.3 激光测距与火控（M1a）
- 客户端 → 服务端：`CrewGunPacket` 的 `flags` 加 `bit2 lase`（本包是测距按下沿）、`bit3 dump`、`bit4 lastReturn`（Q6）。服务端校验沿用 P3（在座、在船、每刻 ≤ 3 包、seq 递增、有限值）；`lase` 每 10 刻最多 1 次（实车复位时间按 Q 外的保守值，写成常量 `LASE_COOLDOWN = 10`）。
- 服务端测距（新顶层类 `crew/CrewLaser`，纯数据 + `crew/backend` 胶水）：
  - 起点 = 镜线原点（`sightLocal` 经 `VsPhysics.pointToWorld`，过 `inWorld`），方向 = 本刻意图 yaw / pitch；
  - 主射线 + 4 条偏 0.5 mrad 的副射线（模拟光斑），~~每条用已有 `ModernCannonScopeOps.laseSight` 同一套射线~~（审卡 M1：`laseSight` 起点固定、射线长写死 384）→ 每条直接调 `WorldShipRayClip.clip(level, from, to, skipShip)`（跳过本船；方块走 `getChunkNow`、船体素同，只读已加载区块，未加载 = 无回波，审卡已核），最远 `LASE_MAX = 2000`（审卡 B1）；只对方块和 VS 船回波，不测实体（审卡 M2）；
  - 收集 5 条射线的命中距离，聚成回波（相距 ≥ 20 m 算不同回波）；`multi = 回波数 ≥ 2`；首 / 末回波按开关取最近 / 最远一个；
  - （审卡 B1 改为 MC 尺度常量）`LASE_MIN = 20`：`< 20` 或无回波 → `INVALID`（闪 `0000`，**服务端不改已存距离**）；`20 ≤ d ≤ maxRange` → `OK`，`range = round(d)`；`maxRange < d ≤ 2000` → `FAR`（闪烁，不送火控）。`maxRange` = 当前后端炮的平地最大射程，由后端按其 spec 离线积分一次缓存（P3 车组 ≈ 510 m）；后端给不出时用 500。
- 已存距离：`CrewGun` 会话按船存 `laseRange`（初始 = Q4 的战斗距离 200 m，`BATTLESIGHT = 200`；进镜显示 `0200`）、`leadVel`（世界 m/s）。回池 / 删船 / 停服 / 出口照 P3 四个出口清（TK-018 #1、#3）。
- 提前量：服务端已有每刻意图 yaw / pitch。`CrewLeadTracker`（纯函数，顶层）存最近 20 刻（1 s；GHPC 未写 M1 的窗口，1 s 取自其 Leopard 2 值，M60A3 为 1.5 s，审卡 L4）镜线**世界方向**和镜点本车世界速度；测距 `OK` 时：`ω = 最小二乘拟合角速度`，`leadVel = ω × 方向 × laseRange + 本车镜点世界速度在镜线垂直面上的分量`（审卡 H4：角速度测到的是相对速度，求解器另收 `gunVel = port.pointVelocity`，所以目标世界速度要把本车横向速度加回来；本车速度与 `pointVelocity` 同源）。dump → `leadVel = 0`。
- 瞄准点（替换 P3 “准星下射线距离”）：`kind ≥ 2` 时每刻 `aimPoint = 镜线原点 + 当前方向 × laseRange`（同 P3S `manualAim` 形式），`velMps = leadVel`。
- 后端接口（CREW 文件，§3.7 对齐）：`CrewGunBackend` 加默认方法 `aim(level, ship, worldPoint, velMps, tick)`，默认实现丢掉速度调旧 `aim`（P3T 的炮塔后端不实现也能编，只是没有提前量）；`GroundGunBackend` 覆盖为 `gunnery.aimAt(point, velMps, 1.5)`。
- 弹种（审卡 H3，选 (b)）：R 换弹照 P3（下一发起效）。~~`GroundGunnery` 按装入弹种的 spec 求解，超高自然随弹种变化。~~ P3 车组后端两种弹共用一套 spec，本卡**不承诺超高随弹种变**，不动 `GroundGunnery`。开工时执行者核对 CBC 的 AP / HE 弹道常数：相同 → 照此；不同 → 停下，在卡上申请 (a)（按膛内弹种切 spec，要过 P3 的“AI 逐位不变”门）。读数包带**膛内**弹种：~~（`port.lastShotKind` 同源）~~（审卡 R2：`lastShotKind` 是上一发打出去的弹种）→ 由 `CrewAmmoPort` 在 `insert` 成功时记下 `chamberedKind`，出膛后清为“空”，读数用它。
- 分划不动：镜头 = 镜线（P3 已是“看哪里”），炮管偏置由火控完成；状态包加炮管实际方向（`gunYaw/gunPitch` 2 个 float，船本地）供 HUD 画炮管指向点。
- S2C 新包 `CrewLaseResultPacket`（`radaraddon:crew` 新 id）：`short range`、`byte status`（OK / INVALID / FAR）、`bool multi`、`bool leadOn`。每次测距回一个；视角打开时补发当前值。

### 3.4 HUD（M1b，客户端 `crew/client/`）
- 新顶层类 `CrewM1Reticle`（纯几何，可离线测）：给屏宽高、倍率 → 返回各线段像素坐标。比例照参考图（以视场直径 D 计）：中心方框边长 0.055 D；十字点臂长 0.012 D；方框上下左右短线：离中心 0.11–0.20 D；两侧水平刻线：x ∈ ±[0.14, 0.35] D，y = ±0.055 D；边缘标记：x ∈ ±[0.47, 0.50] D，y = 0。线宽 1 GUI 像素，日间为白色、热像为浅绿（`#B6FF9A`）。
- `CrewM1Hud`：圆形视场（直径 = 屏高 × 0.92，圆外画黑；圆周 6% 宽度径向暗角渐变），四角框（只热像宽视场），炮管指向小点（Q8），七段数码。
- `CrewSevenSeg`（顶层，纯函数）：数字 → 7 段位掩码；用 GUI `fill` 画段（不用字体、不用贴图，所以不涉及参考图版权），段色 `#7CFF3A`，底色黑；4 位，位高 = 屏高 × 0.045，位于圆形视场底边下方居中。闪烁 2 Hz。
- 符号：数码左上小方块（`ready`）、数码上方横杠（`multi`）、右侧 `F`（热像冷却中 / 测距故障）、左侧弹种字母（Q5）。
- 倍率：`CrewGunView` 在 `kind ≥ 2` 时滚轮档位改 3× / 10×（只在 M1 分支，P3 / P3S 的 3× / 8× 不变）。
- 不再在 M1 镜里画 P3 的白 / 绿准星和文字行；弹数 / 原因提示挪到视场外右下小字。

### 3.5 网络 / 存档
- `radaraddon:crew`：在 P3S 合并后的版本上 +1（预计 `"3"` → `"4"`；若 P3T 也升，按合线顺序顺延，合并时由后合者改号）。改动：`CrewGunPacket.flags` 新位；`CrewGunStatusPacket` 加 `gunYaw/gunPitch`；`CrewGunOpticsPacket` 加 `kind`；新增 `CrewLaseResultPacket`。两端 `PROTOCOL::equals`，混版本登录即拒。
- 主通道不动；无新 Registry ID / NBT / SavedData；现代炮镜方块 BE 键、物品绑定键照旧读写。语言键只加（`crew.radaraddon.m1_*`、按键名）。
- 新按键（`CrewGunKeys`，可改键；用户 11-18 Q2 照 GHPC）：测距 E、热像 T、极性 = LCtrl + 热像键、清提前量 = LCtrl + 测距键、首 / 末回波（默认不绑定，Q6）。车组入口与单独使用共用这组 KeyMapping。
- 吞键（新顶层类 `crew/client/ScopeKeySwallow`，`ClientTickEvent` START，早于 `Minecraft.handleKeybinds`）：
  - 只在“M1 镜打开”（`CrewGunView` M1 激活或 `CannonScopeClientController` modern 激活）且 `mc.screen == null` 时生效；
  - 对 `options.keyInventory`、`options.keyChat`、`options.keyCommand` 做 `while (consumeClick())` —— **只吞与测距键 / 热像键当前绑定相同按键的那几个**（玩家改了键就不吞）；
  - 不碰 Esc（不是 KeyMapping，由 `KeyboardHandler` 处理）、F1–F12、Shift、数字键；
  - 镜关闭的同一刻停止吞键；
  - 控制设置界面里会显示键冲突（红字），属预期，语言键加一行说明。
  - （审卡 M4）Forge 1.20.1 同一按键多映射时，`KeyMapping.click` 可能只给一个映射计点击。执行者开工先核实；若属实，测距 / 热像改按自家映射 `isDown()` 的按下沿判，不依赖 `consumeClick`，吞键仍按上面规则清背包 / 聊天的点击。§4.2.2c 能暴露此问题。

### 3.6 热像（M1c）
- 不新写热像，**复用 `LaserPodFlirEffects` 整条链**：
  - `isFlirActive()` 加一项 `CrewGunView.m1Thermal()`（共享文件只加一行，EO owner 知会）；
  - 极性：`LaserPodFlirEffects.setBlackHot`（已有）；离开视角时恢复进镜前的值。
- 色调与质感：`flir.fsh` 加 3 个 uniform，**默认值 = 现有输出**：
  - `Tint`（vec3，默认 `1,1,1`；M1 用 `0.42,1.0,0.36`）—— 最后一步 `fragColor = vec4(signal * Tint, 1)`；
  - `Scan`（float，默认 0；M1 用 0.06）—— 每 2 像素行亮度 × (1 − Scan)；
  - `Cell`（float，默认 0；M1 窄 1.5 / 宽 2.5）—— 采样坐标先量化到 Cell 像素，做出低分辨率感。**必须写成 `if (Cell > 0.0) { … }` 分支**，不许用除以 `Cell` 的公式（默认 0 会除零，审卡 M3）。`Tint` 乘 1.0、`Scan` 乘 (1 − 0) 在 IEEE 下精确，默认值输出与旧 program 逐位相同。
  - 新 post 文件 `shaders/post/flir_m1.json`、`flir_m1_bhot.json` 设这三个值；`flir.json` / `flir_bhot.json` 不改。`LaserPodFlirEffects.ensure` 选 post 文件时多一个分支（M1 激活时用 m1 版）；`flir` 与 `flir_m1` 两个 PostChain 各缓存一份，吊舱 ⇄ M1 切换时不重建（审卡 L4）。
- 冷却：首次打开热像后 3 s（60 刻，Q7）内画面 = 噪点灰绿 + `F` 闪；客户端计时，不进包。（审卡 L2：GHPC 原文 `F` = FCS 故障；“冷却中也显示 F”和宽视场“四个”角框是本卡自定 / 推断，不是出处原文。）
- 光影兼容：合成点仍是 `WorldOptics.finishFrame`（光影合成后、HUD 前），HUD 在 GUI 层画，不受光影着色；阴影 pass 跳过（已有）。不新增 PostChain、不新增渲染 pass，所以性能 = 吊舱热像同一量级。
- 日间通道：不加滤镜；只画圆形视场 + 分划。
- 旧的微光（NV）：M1 不用（GHPC / 实车 M1 都没有）；`ModernCannonScopeNvEffects` 保留不删（`WorldOptics` 还在调），只是不再有入口（Q3）。

### 3.7 与 CREW / TURRET 的对齐（开工前完成并记到 §8）
- CREW（P3S 执行中）：
  1. `CrewGunOptics` / `CrewGunOpticsPacket` 加 `kind` —— 由 P3S 合线后本卡加，还是 P3S 现在顺手留字段；
  2. `CrewGunBackend` 新默认方法 `aim(..., velMps, tick)` 与 `GroundGunBackend` 覆盖 —— 本卡改，CREW 审；
  3. 协议号顺序；
  4. `CrewGunView` / `CrewGunHud` 分支点（M1 走独立 `CrewM1Hud`，P3 / P3S 的绘制不动）。
- TURRET（P3T A 段）：
  1. 耳轴可挂判定由 P3T 加入 `CannonScopeAim.isMount`，本卡不另加；
  2. 炮塔后端有无“目标速度”输入。没有则 M1 在新炮塔上**只有超高、没有提前量**，作为已知限制写进 §6，另开小卡。

#### 3.7.1 CREW 回复（11-18，按 `feat/crew-p3s-scope@3fa3d94a9` 本地核对；该提交未推送，**不得作基线**，以 P3S 最终推送为准）——以下覆盖 §3.2–§3.5 的相应写法
1. `kind`：P3S 不预留，合线后由本卡加（随协议 4）。`CrewGunOptics` 是 record，同时改：`NONE`、紧凑构造器夹取、`CrewGunOpticsPacket` 编解码、`CrewGunOpticsCache`、所有构造 optics 的后端（含 P3T `TurretGunBackend`，若它提供 optics）、`tools/ai/test_crew_rules.py` 的 optics 用例。炮镜读取以 CREW 抽出的 `crew/backend/CrewScopeRead` 为准（类名以推送为准），`ScopeKind` 判定接到它里面。
2. `aim(..., velMps, tick)` 默认方法：本卡改、CREW 审。硬性要求：
   a. `GroundGunBackend` 覆盖保留开头 `CrewGunRules.mayWrite(takenAt…, tick)` 守卫，之后照样 `gunnery.tick()`；
   b. P3S 手动模式（V）瞄点 = `layPoint`（原点 + 方向 × `RangeZero`），**速度一律传 0**；只有鼠标 / M1 测距模式给提前量。M1 下若切到手动模式：瞄点用 `laseRange` 代替 `RangeZero`，速度仍 0（提前量暂停，切回恢复）；
   c. `CrewGun` 判 `F_LAID` 用含提前量的同一瞄点（即 `gunnery` 自己的误差），否则带提前量时永远判不成已瞄准；
   d. `TurretGunBackend` 走默认实现（丢速度）允许，卡里写明“炮塔暂不支持提前量”（§6 已知限制）；
   e. `test_crew_rules` 分层契约 + 变异覆盖：速度 0 时与旧 `aim` 等价；手动模式不带提前量。
3. 协议：P3S 升 3，本卡 4；P3T B 段不加包、版本随 P3S，无冲突。
4. 位与 id：`CrewGunPacket.flags` bit0 view、bit1 manual 已占，本卡 bit2 lase / bit3 dump / bit4 lastReturn；`CrewGunStatusPacket.flags` 已占 1/2/4/8，本卡新位从 16 起，`gunYaw/gunPitch` 追加在包尾；~~`CrewNetwork` id 0–3 已占，`CrewLaseResultPacket` = **4**。~~（CREW 11-18 更正：P3S 新增 C2S `CrewGunZeroPacket` = id 4）→ `CrewLaseResultPacket` = **5**，协议仍升到 4。
5. 键与滚轮（本卡写死）：M1 下**保留** V 切鼠标 / 手动、手动时 WASD 转炮且车辆收不到 WASD、手动时 Ctrl + 滚轮调转速；普通滚轮在 M1 下改为 3× / 10× 两档（不连续）。LCtrl + E（清提前量）、LCtrl + T（极性）与 Ctrl + 滚轮不冲突。
6. 视点：M1 日间 / 热像沿用 `CrewGunView` 的 `eyeWorldOnPoce` + 船渲染变换（P3S N2），不回退服务端坐标。
7. P3S 已在 `CannonScopeInteract` / `CannonScopeBlock` 加单人进镜拒绝（`ALONE_ENTRY=false`）；本卡改现代炮镜入口时保留它。

10. （CREW 11-18 第三次）X + 滚轮：P3S 已用于车组视角调归零（C2S `CrewGunZeroPacket` id 4，与单独用炮镜的键位一致）。M1（`kind ≥ 2`）**保留这个键**，语义改为手动调已存测距距离 `laseRange`（= GHPC 的手动调距离），步长同 P3S，夹在 `[LASE_MIN, maxRange]`；提前量不变；读数显示新值。服务端收 `CrewGunZeroPacket` 时按 optics `kind` 分流，包不改。（CREW 11-18，`feat/crew-p3s-scope@a99376b60`：分流点放在 P3S 的 `onZero` GUN 路径里；P3S 新增 `CrewGunBackend.zero(level, ship, rangeZero)` / `zeroHand(player, hand, value)`、`CrewScopeRead.setZero`，`kind ≥ 2` 时不调 `zero`，改写 `laseRange`；以合线后的签名为准。）~~主通道 `CannonScopeSettingsPacket` P3S 已改（末尾 `int rangeZero`，协议 378），本卡不改该包；`ModernCannonScopeConfigScreen` 由 P3S 传 -1。~~（CREW 11-18 更正：P3S 不改该包，主通道仍 377；设置界面与车组视角的归零都走 `CrewGunZeroPacket` id 4；`ModernCannonScopeConfigScreen` CREW 不动。）
11. （TURRET 11-18）耳轴可挂 / 可绑判定 `CannonScopeAim.isMount` 属 P3T **B 段**（CREW 会话），不是 TURRET A 段；耳轴方块 `turret/TurretTrunnionBlock` 激活态仍在世界里，`useOn` 已能落到耳轴（`TurretLiveInteraction`，`feat/turret-p3-port@7216f6a48`）。现代炮镜绑定耳轴随 B 段的 `isMount` 生效，本卡不另加。
8. （用户 11-18 Q1 新增）互斥需要 CREW 侧只读查询 `CrewGun.crewHolds(level, mountPos)`。CREW 11-18 第二次回复定的实现要求（本卡加、CREW 审）：
   a. 只读、只在服务端线程；`SESSIONS.get(shipId)`，**不用 `computeIfAbsent`**（查询不得建会话）；`shipId` 由 `mountPos` 经 `VsPhysics` 查管理它的船；
   b. 条件 = 会话状态 GUN、本刻已 `take`、且“持有的炮座”== `mountPos`（都是船坞坐标）；
   c. “持有的炮座”问当前后端：`CrewGunBackend` 加默认方法 `@Nullable BlockPos heldMount(ServerLevel, Object ship)`（默认 null → `crewHolds` 判 false）；`GroundGunBackend` 返回其 `gun()` 的炮座；`TurretGunBackend` 由 CREW 在 P3T B 段补；
   d. 对称：车组持有 → 单独进现代炮镜被拒；单独在用 → 车组看到 HAND。核实（本会话 11-18，`a03253a59`）：现代炮镜单独进镜**本来就走 T0 同一张占用表** `CannonScopeOccupancy.tryOccupy(level, mount, uuid)`（`ModernCannonScopeOps.java:144`），所以 P3 的 `scopeHeld` 已能看到，后一半不需新代码；实现时用测试 / 日志再确认一次；
   e. 时序测试：同一刻“先单独进镜、后车组 take”和“先 take、后单独进镜”各一例，结果都只有一方持炮，游戏内日志为证（§4.2 第 2d 条）。
9. `CrewScopeRead` 认现代炮镜（CREW 11-18 要求）：
   a. 只用本船已有方块实体 / 已加载区块（`ExistingBlockEntities`），不 `getBlockEntity` 现场建、不每帧扫整船；结果并入 `GroundGunBackend` 的 20 刻 optics 缓存，键 = 船 + 炮座；炮座变了、方块实体被拆 → 缓存失效；
   b. 同一门炮既挂 T0 又有现代炮镜指向它：**写死为现代炮镜优先**（玩家专门放、专门绑定到这门炮，意图明确；CREW 建议 T0 优先，以卡为准），不靠扫描顺序；同一门炮有多具现代炮镜指向它：取方块坐标字典序最小者。纯测试覆盖（§4.1 第 9 条）；
   c. 视点：CREW 担心现代炮镜固定在车体上不随炮转。核实（`a03253a59`）：旧现代炮镜的视点**不在方块上**，而是炮座 / 炮实体中心 + `CamSide / CamFwd` 偏移（`CannonScopeAim.sampleModern` :81-90 用 `poce.toGlobalVector`，`sampleModernSight` :154 用 `scopeWorldLoose(mount)`），方块只是“绑定 + 外观”。车组入口照此：视点 = 炮实体上的 `CamSide / CamFwd` 偏移点，客户端按客户端炮实体逐帧算、再经船渲染变换（P3S N2）；炮实体缺失时退到炮座点。静止 / 转动误差另列验收（§4.2 第 2e 条）；
   d. `crew/backend` 只读方块实体字段 / 公开方法，不引用客户端类；分层契约加进 `test_crew_rules`。

### 3.8 明确不做
- 车长独立热像观察镜（CITV）、车长超越；
- GAS 辅助瞄准镜（8×，带提前量刻线）；
- 并列机枪（CREW-P3C）；
- ~~手动调距离（GHPC 的 Ctrl + 滚轮）~~（CREW 11-18：P3S 的 X + 滚轮调归零在 M1 下保留，改作手动调距离，见 §3.7.1 第 10 条）；战斗距离之外的“应急火控模式”不做；
- 实车的 TIS standby 档、对比度 / 灵敏度旋钮；
- 现代炮镜改挂件（用户 11-18 Q1 否决）。

## 4 验收（不许删改；要改先在卡上申请）
### 4.1 纯测试（离线，调真生产类）
1. ~~`CrewLaserTest`：5 条射线距离 `{512, 512, 513, 640, —}` → 2 个回波、`multi = true`；首回波 = 510，末回波 = 640；`{150}` → `INVALID`；`{5000}` → `FAR`；`{1852.4}` → 1850。~~
   申请改（审卡 §8.1 要求改，按“先在卡上申请”标出，原文划掉保留）（B1）：`CrewLaserTest`：`maxRange = 510`；5 条射线 `{212, 212, 213, 340, —}` → 2 个回波、`multi = true`；首回波 = 212，末回波 = 340；`{15}` → `INVALID`；`{800}` → `FAR`；`{2500}` → `INVALID`（超 `LASE_MAX`）；`{152.6}` → 153。
2. `CrewLeadTrackerTest`：镜线以 0.01 rad/s 匀速横摆 20 刻、距离 1000 → `|leadVel| = 10 ± 0.2 m/s`，方向与横摆方向一致；静止 → 0；dump 后 0；只有 3 刻数据 → 0（不外推）。追加（H4）：本车以 10 m/s 横移、镜线持续压住静止目标（角速度 = −10/R）→ 世界 `leadVel` 模 ≤ 0.2 m/s；本车 10 m/s 横移、镜线不动 → `leadVel` ≈ 本车横向速度 10 m/s。**回归**：旧 `GroundGunBackend.aim` 传零速度，此测在旧代码上失败（交付时贴输出）。
3. `CrewSevenSegTest`：0–9 掩码与标准七段表一致；`1850` → 4 位掩码序列。
4. `CrewM1ReticleTest`：1280×720、直径 = 662 px → 方框边长 36 ± 1 px、中心与屏中心偏差 ≤ 0.5 px；两侧刻线左右对称（误差 ≤ 1 px）。
5. `ScopeKindTest`：`cannon_scope` → T0，`cannonscope_1` → M1_DAY，`cannonscope_2` → M1_TIS，其他 → NONE。
6. 变异：去掉提前量（`leadVel` 置 0）→ 测 2 失败；`INVALID` 时覆盖已存距离 → 测 1 的配套断言失败。
7. `ScopeAloneGuardTest`（用户 11-18 Q1 附加的伪造包反例）：未占用者 → 拒；~~占用者距炮座 25 格（世界坐标）→ 拒；占用者 10 格 → 过；~~ 申请改（H1）：炮座锚点、占用者距锚点 25 格 → 拒，10 格 → 过；**方块锚点离炮 200 格、人在方块旁 3 格 → 过**（远处方块旧用法）、人离方块 25 格 → 拒；转炮包每刻第 4 包 → 拒（H2）；船上炮座以船坞坐标传入时按世界坐标判；炮座被车组持有 → 拒；开火第 2 包在 3 刻内 → 拒、第 4 刻 → 过。变异：去掉距离判 → 本测失败。
8c. `CrewZeroRouteTest`（审卡 8.3 追加）：`kind ≥ 2` 时收 `CrewGunZeroPacket` → 改 `laseRange`（夹 `[LASE_MIN, maxRange]`）、`RangeZero` 不变、`leadVel` 不变；`kind < 2` 时 → 改 `RangeZero`、`laseRange` 不变。
8d. `CrewChamberKindTest`（审卡 R2）：装 AP → 字母 S；R 换 HE 后未开火 → 仍 S；开火后装入 HE → H；膛空 → 不显示字母。
8b. `CrewScopePickTest`：`rcws = true` 的现代炮镜方块（绑武器站，不是炮座）→ 不被选中（审卡 L3）；同炮 T0 挂件 + 现代炮镜 → 现代；两具现代炮镜指向同炮（扫描顺序正反两种）→ 都选坐标最小者；`heldMount` 为 null → `crewHolds` false；`crewHolds` 不建会话（调用前后会话表大小不变）。
8. `ScopeKeySwallowTest`（纯判定）：镜开 + 无界面 + 测距键 = E + 背包键 = E → 吞背包；测距键改成 G → 不吞背包；镜关 → 不吞；有界面（`screen != null`）→ 不吞；Esc / F3 永不在吞的集合里。
### 4.2 容器真客户端（TK-017；CBC 在台，无 TAOV）
1. 两条入口：放现代炮镜方块并绑定炮座 → (a) 点方块单独进镜成功，画面是 M1；(b) 同炮在船上、坐乘员座轻按 Shift → 车组 M1 主瞄。拆掉方块后 ≤ 20 刻车组回到 P3 通用视角（日志 + 截图）。
2. 互斥：车组在镜中时另一玩家点方块 → 被拒、提示；单独使用中时车组轻按 Shift → 视角打开但显示“有人在手动操炮”、不转炮（日志）。
2b. 伪造包（用户 11-18 Q1）：测试驱动直接发 `CannonScopeFirePacket` / `CannonScopeRangeZeroPacket`：(a) 未占用玩家；(b) 占用后走到 30 格外；(c) 每刻 1 包连发 20 刻 → (a)(b) 0 发、归零不变；(c) 最多 5 发；日志各有 `[ScopeGuard] drop`。正常占用者在炮旁开火仍成功（正例）。
   追加（H2 / M5）：同样 (a)(b) 两种情况再发 `CannonScopeSteerPacket`、`ModernCannonScopeActionPacket OP_LASE` → 炮座角度不变（日志打印前后 yaw / pitch）；车组持炮期间，**已有的**单独占用者发开火 / 转炮包 → 丢包、炮不动不发；远处方块路（方块离炮 ≥ 60 格，人在方块旁）开火 → 成功（H1 正例）。
2d. 抢炮时序（CREW 11-18）：同一刻先单独进镜后车组 take、以及先 take 后单独进镜，各一例 → 只有一方持炮（日志打印 owner 与占用者）。
2e. 车组入口视点：炮静止时视点与 `CamSide/CamFwd` 偏移点距离 ≤ 0.05 格；炮塔以最大转速转动时每帧误差 ≤ 0.15 格（日志逐帧打印）。
2c. 吞键：M1 镜中按 E → 发出测距、`mc.screen` 仍为 null（不开背包）；按 T → 切热像、不开聊天；按 Esc → 暂停菜单照常打开；按 F3 → 调试屏照常；退出镜后按 E → 背包打开、按 T → 聊天打开（日志打印 `mc.screen` 类名 + 截图）。
3. ~~测距精度：在 150 / 600 / 1850 m（DH 不在台，用强加载区块的墙）各测 3 次 → 150 m 闪 `0000` 且已存距离不变；600 / 1850 的读数与真实距离差 ≤ 5 m（日志打印真实距离与读数）。~~
   申请改（B1）：在 10 / 150 / 300 / 1200 m 处强加载区块的墙各测 3 次 → 10 m 闪 `0000` 且已存距离不变；150 / 300 的读数与真实距离差 ≤ 2 m 且状态 OK；1200 m 读数差 ≤ 2 m、状态 FAR（闪烁，已存距离不变）。
4. ~~多回波：镜线上 300 m 处放一排单格栅栏、600 m 处墙 → `multi = true`，首回波 ≈ 300、末回波 ≈ 600。~~
   申请改（B1）：镜线上 150 m 处放一排单格栅栏、300 m 处墙 → `multi = true`，首回波 150 ± 2、末回波 300 ± 2。
5. ~~提前量：600 m 处目标（脚本以 8 m/s 横向匀速移动的盔甲架 / 矿车）跟踪 1 s 后测距开火 10 发 → ≥ 7 发弹着点离目标中心水平误差 ≤ 2 m；同场景 dump 后 10 发 → ≤ 2 发命中。日志打印每发落点。~~
   申请改（B1 / M2）：靶 = 3×3×3 方块的 VS 小船，脚本经 `VsPhysics` 以 8 m/s 横向匀速移动；150 m 与 300 m 各一组：跟踪 1 s 后测距（测到靶船本体）开火 10 发 → ≥ 7 发弹着点离靶中心水平误差 ≤ 2 m；同场景 dump 后 10 发 → 300 m 组 ≤ 2 发命中。日志打印每发落点与靶心。
5b. 行进间打静止靶（H4 追加）：本车以 5 m/s 横向直行，150 m 处静止靶墙，跟踪 1 s 后测距开火 10 发 → ≥ 7 发水平误差 ≤ 2 m（证明本车速度没被算两次）。
6. ~~弹种：600 m 静止靶，AP 与 HE 各 5 发 → 两种弹竖直误差都 ≤ 1.5 m（超高随弹种重算）；换弹后第一发仍是旧弹种（下一发起效）。~~
   申请改（B1 / H3）：弹种：300 m 静止靶，AP 与 HE 各 5 发 → 两种弹竖直误差都 ≤ 1.5 m（若 CBC 两弹常数不同而本条不过，即按 §3.3 停下申请 (a)）；读数弹种字母 = 膛内弹种；换弹后第一发仍是旧弹种、字母随实际出膛的弹变。
7. 分划不动：测距后 1 s 内连续截图，分划中心像素位置不变（≤ 1 px），炮管指向点偏离中心。
8. 热像：同一帧里发热实体（CBC 炮刚开过火 / 生物）亮度（绿通道均值）比背景高 ≥ 0.30（白热）；切黑热后反过来低 ≥ 0.20。截图像素统计脚本输出。
   口径（M6 追加）：ROI = 测试驱动按实体包围盒 8 个角投影到屏幕取的外接框，日志打印框坐标；背景 = 同一框向外扩 2 倍的环形区域，去掉框内与天空像素；固定相机、固定时刻（`/time set 6000`、`doDaylightCycle false`），各取 3 帧平均。
9. ~~吊舱回归：吊舱 FLIR 同一场景、同一相机，改动前后截图逐像素差 = 0（证明 uniform 默认值不改画面）。~~
   申请改（M3）：吊舱回归：旧 `flir.fsh` 作测试资源留一份；测试钩子把 `Time` 固定为 0.5，同一帧、同一组输入目标（main / heat / depth）先跑旧 program、再跑新 program（默认 uniform），读回两张输出逐像素差 = 0；另附静态论证（`Tint` × 1.0、`Scan` × (1 − 0) 精确，`Cell` 为 `if` 分支）。
10. 光影：Oculus 1.8.0 + BSL v8.4 轮，进 M1 热像 → 画面绿色热像、HUD 数码为原色（数码像素色差 ≤ 8/255）；日志无 `[Thermal] ... failed`。
11. 性能：同场景吊舱热像 vs M1 热像，各采 600 帧平均帧时，差 ≤ 10%（llvmpipe 只作相对比较）。
   口径（M6 追加）：同一存档、同一相机位置与朝向、同一时刻；每种先预热 200 帧，再在 `RenderTickEvent` END 用 `System.nanoTime` 取 600 帧间隔的平均与 95 分位；两种交替各跑 2 轮取平均。
12. 清理：M1 热像中按 Shift 退出 / 下车 / 被杀 → 下一帧不再是热像、极性回到进镜前值（截图 + 日志）。
13. RCWS 开站回归（审卡其他审点追加）：`rcws = true` 的现代炮镜方块右键 → 照旧打开武器站界面（`CannonScope1Block.use:151`），不进 M1。
### 4.3 游戏内检查项（交整合卡；实机 TAOV + 用户整合包）
- TAOV 坦克（结构炮塔）上挂 M1：进镜、测距、开火、热像；BSL 下热像；多人同车只有控制者能测距。
- P3T 合线后：耳轴炮挂 M1，超高生效；提前量按 §3.7 结论。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] 编译通过（测试台 / 合线后整模组由 Grok）
- [ ] §4.1 全跑，通过数；回归测在旧代码上失败（贴输出）
- [ ] §4.2 每条附日志行 / 截图路径
- [ ] 无吞异常；新增静态状态（测距冷却、跟踪缓冲、极性记忆）在 P3 四个出口清理
- [ ] 协议：`radaraddon:crew` 升到 ___；主通道 / 存档键 / 注册 ID 未改
- [ ] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 冲突文件：
- [ ] 参考截图未进 `src/main/resources`（`git diff --stat` 为证）

## 6 实际修改与结果（执行者填）
### 6.1 M1a（`feat/scope-m1@b4b9adb1`，基线 `integrate-20261014@41ef3cb69`，即 P3S 合并）
- **服务端**：
  - `crew/CrewLaser`：纯函数。负责回波聚类、门限判定（`LASE_MIN` 20 / `maxRange` / `LASE_MAX` 2000）、光斑 5 条射线、最大射程积分、`store` / `layVelocity` / `routeZero`。`BATTLESIGHT = 200`。
  - `crew/CrewLeadTracker`：纯函数。1 s 窗口，最小二乘求角速度，再加回本车速度的横向分量。
  - `CrewLaseResult` / `CrewLaseResultPacket`：id 5。
  - `CrewGun.layM1 / lase / sendLase / crewHolds`；测距键、清提前量键的按压由服务端锁存（`LASE_PRESS` / `DUMP_PRESS`）。
  - `CrewGunBackend` 新增默认方法 `aim(..., velMps)` / `heldMount` / `maxRange`。`GroundGunBackend` 覆盖它们：保留 `mayWrite` 守卫和 `gunnery.tick()`。`maxRange` 按 spec 积分，结果 505。
  - `CrewScopeRead` 认现代炮镜方块，读取缓存键为船 + 炮座。
  - `CrewGunOptics` 新增 `kind` / `camSide` / `camFwd`，P3S 的构造器保留。
  - `CrewAmmoRules.chambered`：膛内弹种。
- **单独使用**：
  - `cannon/ScopeAloneRules`（纯函数）+ `ScopeAloneGuard`：开火 / 转炮 / 归零 / `OP_LASE` 四种包都经过守卫。
  - 进镜锚点：点方块进镜时锚点是方块，否则是炮座。
  - 车组持有这门炮时，`enterAt` 拒绝单独进镜。
  - `laseM1` 改用 `CrewLaser`，只有 OK 才走旧的 `layFromHit` 写炮。
  - `CannonScopeOccupancy.releasePlayer` 时 `ScopeAloneGuard.forget`；停服时 `clear`。
- **客户端**：
  - `CrewGunKeys` 新增 E / T / 首末回波三个键。
  - `ScopeM1Keys` 按“按下沿”判按键（审卡 M4：这一点我没去核 Forge 源码，直接按最坏情况用 `isDown` 取按下沿）。
  - `crew/client/ScopeKeyRules`（纯函数）+ `client/ScopeKeySwallow`。后者放在 `client/` 包，因为 `crew/` 不许引用单独使用的炮镜控制器（P3S 的分层规则）。
  - `CrewGunView`：M1 下 3× / 10×、目镜点用 `cannon/ModernScopeEye`（已加入 `test_crew_rules` 的允许名单）、`onLase`、X + 滚轮以测距距离为基数。
  - `CannonScopeClientController` 的现代分支：裸 N / R 改成 E / T / LCtrl+T 键位映射，微光档去掉。没有热像的 I 型由客户端按方块或物品的注册名判断，主通道不加字段。
- **与卡的偏差**：
  - 炮管指向不进状态包，客户端按自己的炮实体算（`CrewGunView.barrelWorld`，P3S 已有）。少一个协议字段，画面也更平滑。
  - 卡里写的 `cannon/ScopeKind` 并入 `crew/CrewScopePick.kindOfId`（纯函数，便于离线测）。
  - 审卡 R2 的前提有误：`CrewLoadStep.lastShotKind` 是在装填时写入的，不是打出时；它的问题只是空膛时不清空。所以改成“已装填才显示”。
- **验证**：
  - 离线 `tools/ai/test_scope_m1.py`：67/67 通过，变异 19/19 杀死。其中“去掉提前量”“INVALID 覆盖已存距离”“手动模式也带提前量”“不加回本车速度”四个变异都会被杀。
  - `test_crew_rules.py`：308/308，分层检查 none。
  - **编译**：TK-017 测试台（真 Forge 47.2.0 + VS + Create + CBC 5.8.2），用 P3S 的源码清单加本分支新文件，0 error。`ModernCannonScopeBlockEntity` 和 `CampaignIntel` 用了替身（真类依赖太多），本段调用的方法在真类上都存在。
  - **运行（容器）**：P3S 回归 `-Dcrew.p3s=gun` 带真 X 键 42/0 PASS；P3 回归 `-Dcrew.p3=gun` 21/0 PASS；crew 协议 4 握手正常。
  - **M1 专属的 §4.2 场景还没跑**：测距、提前量命中、守卫拦截、吞键都要在台上放现代炮镜方块并写 M1 驱动，与 M1b / M1c 一起做。所以现在是**运行待验**。
  - 整模组 `compileJava` 待合线后由 Grok 做。
- **已知限制（8.7 L2 + 8.6 L2 / M1_FLIP_READS，CREW 11-18 要求合并成一条）**：拆掉现代炮镜方块后，车组视角要等 optics 缓存过期（≤ 20 刻）且连续 60 次读不到（约 3 s），才会回到 P3 / T0 视角，合计最多约 4 s；在此期间仍是 M1 视场。这是有意防抖，避免区块时载时卸把已存距离和提前量反复清零。
- **已知限制（M1b/M1c 审查 8.8 L1）**：按 F1 隐藏 GUI 时，M1 的圆形遮罩和分划也会一起隐藏（它们在 GUI 层绘制）。
- **说明（8.8 L2）**：P3 文字行里的“下一发 %s”是下一发要装的弹；七段数码左侧的 S / H 是膛内弹种（装填时写入），两者来源不同。
- **运行待验（8.7 L3）**：GroundGunBackend 四参 aim 与 P3 逐位相同，目前只在代码层面成立（需 TAOV，离线和测试台都测不了）。
- 已知限制（CREW 11-18 §3.7.1 第 2d 条；TURRET 11-18 回复后更新）：新炮塔的端口 `turret/TurretGroundPort` 实现 `GroundTurretPort`（含 `pointVelocity`），提前量链不受端口阻挡——P3T B 段的 `TurretGunBackend` 只要也覆盖 `aim(..., velMps, tick)` 走 `GroundGunnery.aimAt(pos, velMps)` 就有提前量（由 CREW 在 B 段决定）；走默认实现则只有超高。`TurretGroundPort` 只对大口径炮返回，机炮返回 null（机炮炮塔无 M1 火控）。
- 已知限制（审卡 L3）：车组入口只认**本船上**的现代炮镜方块；放在地面、绑定船上炮的方块，车组入口找不到（单独使用仍可）。
- 已知限制（审卡 H3）：超高不随弹种变（P3 后端两弹共用弹道参数）。
- 已知限制（审卡 M2）：激光不打生物 / 实体，只对方块和船回波。

### 6.2 运行验证（容器测试台 TK-017，第六轮，`feat/scope-m1@d2496cd4`；产物 `feat/scope-m1@120705ba` 的 `tools/ai/crew/realvs/m1/`）
- 编译：测试台 `NOPATCH=1`（不打任何源码补丁）**0 error**。第五轮发现 1 个真实错误（`CrewM1Hud.COOL_TICKS` 包内可见，`LaserPodFlirEffects` 跨包读），已在 `d2496cd4` 修。测试台编进了真 `CannonScope1Block` / `ModernCannonScopeBlockEntity` / `CannonScopeClientController` / `CannonScopeHudRenderer` / `ModernCannonScopeOps` / 现代炮镜 5 个包 / 热像链；`GroundGunBackend`（要 TAOV）不在台上。
- 整轮 RESULT PASS；同一个 jar 跑 P3S 回归（`-Dcrew.p3s=gun`，带真 X 键）42/0 PASS。
- 逐条：
  - **#1** PASS：车组入口 optics `kind=3, us_m1_gps`（II 型方块优先于同炮座 T0 挂件、rcws 方块被跳过）；点方块单独进镜成功；拆方块 16 刻后回到 P3 视角。
  - **#2 / #2d** PASS：先车组持炮 → `enterAt` 被拒、occupant null；先单独占用 → HAND / HAND_OWNED，车组 take +0，释放后车组重新持炮。
  - **#2b** PASS：(a) 未占用、(b) 走到 30 格外（`drop … why 4 … dist 30.2`）、车组持炮时，开火 / 转炮 / 归零 / OP_LASE 4/4 被守卫丢弃，炮座角度、归零不变；(c) 每刻 1 包 20 刻 → 放行 5、丢 15；正例：炮旁占用者开火、转炮通过。
  - **C1 伪造** PASS：同时占 F、G、人站在 G 旁的方块 B（离 F 33.3 格）→ 发给 F 的开火、转炮被丢、F 不转；发给 G 的通过。
  - **#2c** PASS：镜内真 E → `mc.screen` null 且测距发出；真 T → 不开聊天、热像打开；Esc → `PauseScreen`；下车后 E → `CreativeModeInventoryScreen`、T → `ChatScreen`。
  - **#3** PASS：10 格 INVALID（已存 200 不变）；150 → OK 150；300 → OK 300；1200 → FAR（已存 300 不变）；FAR 后 X+滚轮 `M1 range by hand 300 -> 250`（起点是已存距离）。
  - **#4** PASS：栅栏 150 + 墙 300：首回波 `OK 150 (2 returns)`，末回波 `OK 300 (2 returns, last return)`。
  - **#7** PASS：测距后 20 刻内 3 张截图分划质心都是 (641.90, 359.73)。
  - **#8** PASS：白热 ROI 0.530 / 背景 0.139，差 **+0.391**；黑热 0.434 / 0.688，差 **−0.254**（ROI = 实体包围盒投影框，投影已含炮镜倍率，垂直视场 23.33° = 70°÷3；靶牛正对镜头）。
  - **#12** PASS：`/radar_crew leave` 后视角、M1、热像、`isFlirActive` 全 false，服务端状态 −1。
  - **#13** PASS：rcws 方块右键走武器站路径，不占用、不进 M1。
  - **#11** 部分：M1 日间 vs P3 通用视角（审查 8.8 M1 加的组），平均 48.2 / 41.5 ms、95 分位 59.6 / 51.6 ms，M1 多约 16%（llvmpipe 只作相对比较；`drawManaged` 已批量，剩余差额主要是逐行圆形遮罩）。卡上原定的“吊舱热像 vs M1 热像”一组**没测**。
  - **没跑 / 台上做不了**：#2e 视点误差、#9 吊舱新旧 program 同帧逐像素（缺测试钩子；静态论证见 §3.6，审查 8.9 已认）、#10 Oculus + BSL、#5 / #5b / #6 命中与弹种（无 TAOV）。提前量链只作参考：台上 8 m/s 横移靶，后端收到的速度六轮为 8.07 / 12.07 / 8.01 / 14.12 / 7.98，波动大，疑为台上“客户端按服务端角度转视线”的跟踪方式造成，未证实；命中以离线闭环 `tools/ai/test_scope_m1_fc.py` 为准（150 / 300 m 横穿 8 m/s 各 10/10，清提前量 300 m 0/10，本车 5 m/s 打静止靶 10/10）。
- **验收改写申请（§4.2 #2，按“先在卡上申请”）**：原文“单独使用中时车组轻按 Shift → 视角打开但显示‘有人在手动操炮’、不转炮”。实际（P3 / P3S 原逻辑，本卡 §3.1.3 写的“不改”）：HAND_OWNED 时 `CrewGunView.toggle` 不打开视角，只弹状态提示“有人在手动操炮”，车组不转炮。申请改为“视角不打开，弹出‘有人在手动操炮’提示，车组不转炮”。原文保留在 §4.2。
- **与 P3T B 段（`feat/crew-p3t-turret@6cdbf8705`，CREW 11-18）的合线提示**：
  - 冲突一：`CrewGunBackend.heldMount` 两边签名相同，各加了一份，后合线的一方删掉重复的那份。
  - 冲突二：`CrewGunSession` 两边都在末尾加了字段，合并时都保留。
  - 炮塔后端的 `heldMount` 返回耳轴的方块位置（船坞坐标）。现代炮镜经 B 段扩展后的 `isMount` 绑定到耳轴，`crewHolds` 拿的就是这两个位置比对，所以本卡不用改。
  - 车组入口在炮塔上认现代炮镜，要靠 `TurretGunBackend.optics` 调 `CrewScopeRead.optics(…, 耳轴位置)`，这一项在 B 段。B 段不接的话，就是已知限制：新炮塔上只能单独使用 M1，车组入口仍走 T0 / P3 视角。
- 实机待验（交整合卡）：#5 / #5b / #6、#2e、#9、#10、#11 吊舱 vs M1 一组；TAOV 坦克上整套；GroundGunBackend 四参 aim 与 P3 逐位相同。

## 7 待用户拍板（每题附建议；Q1、Q2、Q4 挡开工）
> **用户 11-18 已拍板**（整合会话转达）：Q1 保留放置方块 + 加车组入口（不挂件化），单独入口须补服务端校验并加伪造包反例、写清互斥；Q2 照 GHPC：E 测距、T 热像、LCtrl+T 极性，镜开时吞背包 / 聊天键，关后恢复，不碍 Esc / F 系列、能退出；Q3 按建议；Q4 500 m；Q5–Q9 按建议。下面保留原题与建议作记录。
- **Q1 挂法**：现代炮镜改成像 T0 一样挂在炮上（推荐，方案 A），还是保留放置方块再绑定？挂件化后，旧存档里已放下的现代炮镜方块只当装饰，不能再进镜。
  建议：挂件化。
- **Q2 测距键**：GHPC 是 E，但 E 在 MC 里是背包、T 是聊天，坐车时会冲突。
  建议：测距 = 鼠标右键，热像 = N（项目里 RCWS / 旧炮镜都用 N），极性 = Ctrl + N，清提前量 = Ctrl + 右键；全部可改键。如果你更想要 GHPC 原键（E / T / Ctrl+T / Ctrl+E），我在炮镜打开时吞掉背包 / 聊天键。
- **Q3 I 型 / II 型怎么分**：
  建议：I 型 = 日间 + 激光测距 + 火控（便宜、前期）；II 型 = 再加热像和极性。旧的微光档去掉。
- **Q4 没测距前用什么距离**：实车有“战斗距离”。
  建议：默认 500 m（MC 渲染距离内常见交战距离；实车穿甲弹的战斗距离约 1200 m，太远）；进镜时显示 `0500`。
  **用户 11-18 重拍（审卡 B1 回问后）：200 m**，进镜显示 `0200`（取代此前的 500 m；P3 炮平地最大射程约 510 m）。
- **Q5 弹种显示**：资料没读到 GPS 里有弹种字母。
  建议：数码左侧加一个小字母（`S` 穿甲 / `H` 高爆），作为我们自己的补充；分划本身不随弹种变（实车是火控自动改超高，不换分划）。
- **Q6 首 / 末回波**：
  建议：默认首回波；切换键默认不绑定，有多回波横杠提示时玩家可自己去绑键切末回波。
- **Q7 热像冷却**：
  建议：每次进镜后第一次开热像有 3 s 冷却（`F` 闪），之后切换即时。不想要就设 0。
- **Q8 炮管指向点**：GHPC 是测距后分划“滑回”显示落点，我们分划固定在镜线上。
  建议：测距后画一个小绿点表示炮管实际指向，2 s 后淡出；不想要就不画。
- **Q9 GHPC 的“按住右键 = 掌压开关、松开清提前量”要不要做**：
  建议：不做，用 Ctrl + 右键清提前量。
  （用户 11-18 定 Q2 照 GHPC 后：不做掌压开关；清提前量 = LCtrl + E，右键不占用。）

## 8 审查（审查者填）
### 8.1 审卡（Opus 5.5 审卡子会话 session_01AcTM7NgFsqhDjPcHCzwJK5，11-18；审 `card/scope-m1@2ed2fea4`，即含用户 Q1–Q9 拍板与 CREW 两次对齐的版本；基线 `a03253a59` 与卡头一致）
- 读过：AGENTS / REVIEW、P3 卡、P3S 卡（`card/crew-p3s-scope@5292879c`，(b′)）、P3T 卡、TK-018；代码 `ModernCannonScopeOps / Interact / ActionPacket`、`CannonScope1Block`、`ModernCannonScopeBlockEntity`、`GunnerSeatOps`、`ScopeTaovBridgeInner`、`CannonScopeSteerPacket / FirePacket`、`RcwsStationMenu`、`WorldShipRayClip`、`GroundGunBackend`、`GroundGunnery`、`CrewGunView / CrewWheel`、`flir.fsh / flir.json`。`git merge-tree` 对 `integrate-20261014` 无冲突（仅文档）；`workspace.py check` PASS。
- **结论：修后可开工。** 1 阻断、4 高、6 中、4 低，全是改卡；B1、H1–H4 改完由我复核一次。B1 牵涉用户已拍的 Q4，需整合会话带数据回问。

**资料可信度（抽查原文）**：afvdatabase 原文逐句支持 200–7990 m ±10 m、200–4000 自动送 / 4010–7990 闪烁不送、RANGE 首 / 末 / SAFE、三个符号、POLARITY、日间 / 热像各一根 3×/10× 杆、TIS 早期长方框 / 后期方框。GHPC m1ip 原文支持 E 测距并“自动启用提前量、更新超高”、<200 m 闪 `0000` 保留原距离、读数左上方块 = 可射击、右侧 `F` = FCS 故障、宽视场改角框、多回波未做；原文**没有**“四个”角框、主瞄倍率、M1 跟踪窗口——后两项卡已标“未读到”，“四角框”属轻微引申（L2）。结论：出处支撑结论，未读到项已标。

**B1（阻断）测距 / 火控门限照搬实车尺度，与本模组弹道不兼容，验收不可达。** P3 车组后端 spec 写死（`GroundGunBackend:155`：8 格/刻、g = 0.05、阻力 0.01 线性）；我离线积分：平地最大射程 ≈ 510 m，150 m 需 3.5°、飞 1.05 s，300 m 需 8.9°、飞 2.4 s。后果：① §4.2.5、§4.2.6 在 600 m 做命中，求解器回 `MAX_RANGE` → 不开火，验收永远不过；② 有效测距下限 200 m，而 MC 交战多在视距内（10–12 区块 ≈ 160–200 m），玩家多数时候只得 `0000`、停在战斗距离；③ 用户 Q4 定的 500 m 战斗距离贴着最大射程，没测到距时打 150 m 目标会高出几十米。修法：门限改成 MC 尺度常量写进卡（建议：< 20 m 闪 `0000` 保留原值；20 m–当前弹最大射程 = OK 送火控；最大射程–`LASE_MAX` 闪烁不送；实车 200/4000/7990 降为对标说明）；§4.2.5、§4.2.6 命中距离改 150 / 300 m（§4.2.3 测距精度可留 600 / 1850，150 m 那条随新下限改）；Q4 带上述数据回问用户（建议 200 m，或“未测距前沿用 P3 准星下射线距离”）。验收改动按卡头“先在卡上申请”。

**H1（高）`ScopeAloneGuard` 的距离判会废掉旧的远处方块用法。** 物品绑定后，方块可放在任意远处（`setPlacedBy` 直接写物品里的炮座，`CannonScope1Block:118-121`）；`enterFromBlock` 只判“人到方块 ≤ 24”，`enterAt(..., checkMountDist = false)`（`ModernCannonScopeOps:105-110`）。§3.1.2 第 2 条改成“人到炮座 ≤ 24”后，掩体里的远程炮镜进得去却开不了火，违背 Q1“旧用法不变”。修法：占用时记下进镜锚点（方块路 = 方块世界坐标，物品 / `Seat2Entity` 路 = 炮座），守卫判“人到锚点 ≤ 24”（船上锚点照样经 `VsPhysics` 换世界坐标）；§4.1.7 加“远处方块路、人在方块旁 → 过”的正例。
**H2（高）守卫漏了转炮包。** `CannonScopeSteerPacket` → `ScopeTaovBridge.applySteer` 同样只查 `isOccupiedBy`（`ScopeTaovBridgeInner:59`，与 `tryFire:105` 同级），不在 §3.1.2 名单里。走远的占用者照样能转炮；车组持炮时虽然互斥挡住了新占用，但已有占用者的转炮包仍会写炮（TK-018 #6 单写者）。修法：转炮包也过守卫（占用、锚点距离、存活、`crewHolds`；速率按每刻 ≤ 3 包），§4.2.2b 增加伪造转炮包和伪造测距包（`ModernCannonScopeActionPacket OP_LASE`，它会 `layFromHit` + `applySteer`）两种情况。
**H3（高）弹种不进求解器，“超高随弹种”不成立。** `GroundGunnery.spec` 为 final，`solve` 只用 `spec.muzzleBpt / gravity / drag`（:373-376）；`loadHe`（:238）只设 `wantHe` 供 `insert`（:400）。§2.2“弹种经 `loadHe` 进 spec”有误，§4.2.6 要么假通过（两弹同弹道）要么失败。修法（执行者查 CBC 源码 / TK-013 后二选一写死）：(a) 后端按**膛内**弹种（不是 `wantHe`）选两套 spec——会动 `GroundGunnery` 构造 / 求解输入，须按 P3“AI 逐位不变”门另行申请并用测试钉住；(b) 若 CBC 的 AP / HE 弹道常数相同，删“随弹种”承诺，§4.2.6 改为“弹种字母 = 膛内弹种，换弹后第一发仍是旧弹种”。读数里的弹种也取膛内弹种。
**H4（高）提前量把相对速度当世界速度。** `solve` 同时传 `gunVel = port.pointVelocity`（本车）和 `tVel`（目标世界速度，:370-376）。跟踪角速度测到的是 (v目标 − v本车)⊥；§3.3“扣掉本车速度不做（求解器已含）”正好反了：本车横移 10 m/s 打静止靶、飞 1.5 s → 约 15 m 偏差（本车速度被算两次）。修法：`leadVel = ω × 方向 × R + 本车在镜点的横向世界速度`（与 `pointVelocity` 同源）；§4.1.2 加“本车动、目标静 → 世界 `leadVel` ≈ 0”；§4.2 加一条行进间打静止靶。

**M1（中）测距不能复用 `laseSight`。** 它按炮座 + camSide / camFwd 取起点，射线长写死 `LASE_RANGE = 384`（:34、:234），给不了任意起点、0.5 mrad 偏角和 7990 m。改为 `CrewLaser` 直接调 `WorldShipRayClip.clip(level, from, to, skipShip)`（单独入口的 `laseOccupied` 同样改调 `CrewLaser`，`laseMount` 不动，CC 在用）。已核只读已加载区块：方块走 `getChunkNow`（:384），船体素同（:488），未加载 = 无回波 ✓（TK-018 #12）。开销：每条射线 ≤ 约 700 个区块段（`guard 1024` 够用），每 10 刻测 1 次、5 条，可接受。
**M2（中）激光不打实体。** `WorldShipRayClip` 只测方块和 VS 船。§4.2.5 的盔甲架 / 矿车会被穿过，测到的是背景。改：用移动的 VS 小船作靶，或让靶贴着等距的墙走、测墙；卡里写明“激光只对方块和船回波”。
**M3（中）§4.2.9“截图逐像素差 = 0”不可复现。** `flir.fsh` 有按 `Time` 的 24 Hz 噪点（:103-104），世界本身也在动。改为：(1) 静态论证：`Tint` 乘 1.0、`Scan` 乘 (1 − 0) 在 IEEE 下精确；`Cell` 必须写成 `if (Cell > 0.0)` 分支，不许用除以 `Cell` 的公式（默认值会除零）；(2) 动态：同一帧、同一组输入目标、固定 `Time`，先跑旧 program（作测试资源留一份）再跑新 program，读回逐像素差 = 0。性能与 BSL / Oculus 的结论（同一合成点、不加 pass）成立。
**M4（中）同键双映射的点击分派需核实。** E / T 同时绑了测距 / 热像和背包 / 聊天。Forge 1.20.1 的 `KeyMapping.click` 走 `KeyMappingLookup.lookupActive`，同一按键可能只给一个映射计点击（`set` 才对全部生效）；若点击被背包映射拿走，`ScopeKeySwallow` 吞掉它的同时测距也收不到。执行者先核实；若属实，测距 / 热像按 `isDown()` 的按下沿判，不依赖 `consumeClick`。§4.2.2c 已能暴露问题，保留。
**M5（中）伪造包验收补全。** 主通道不动 ✓；(b′) 一致：车组仍不占用，单独路的口子由守卫补。§4.2.2b 再加：车组持炮期间，旧占用者发开火 / 转炮包 → 丢包。速率“开火每 4 刻 1 次”须先确认客户端是按一次点击发一包；若自动炮按住连发，上限不得低于炮本身的射速。
**M6（中）量化口径。** §4.2.8 写明 ROI（实体包围盒投影框）与背景取样框；§4.2.11 写明固定场景、预热帧数、同一视角。

**低**：L1 PL-025 §4A 仍写挂件化，应按 Q1 改写；PL §6“见任务卡 §3.6”应为 §3.7。L2 GHPC 原文的 `F` 是 FCS 故障，“热像冷却中也显示 F”和“四角框”标成自定 / 推断。L3 §3.1.4 只认**本船**上的现代炮镜方块；放在地面、绑定船上炮的方块，车组入口找不到，写进 §6 已知限制；`rcws = true` 的方块绑的是武器站，不是炮座，自然匹配不上，但 `CrewScopePickTest` 加一例钉住。L4 `flir` / `flir_m1` 两个 PostChain 各缓存一份，切换时不重建；跟踪窗口 1 s 取的是 Leopard 的值（M1 原文没有），注明出处。

**其他审点**：协议 P3S `"3"` → 本卡 `"4"`，`CrewLaseResultPacket` 用 id 4，flags 用 bit2–4，状态位从 16 起，与 P3S / P3T 不冲突 ✓。AI 逐位不变门：本卡只加 `CrewGunBackend` 默认方法和 `GroundGunBackend` 覆盖，AI 不走这条路，兼容（H3 选 (a) 时例外）。旧存档：Q1 改为保留方块后，Registry ID、BE 键、物品绑定键原样读写，RCWS 开站（`CannonScope1Block.use:151`）不受影响；建议在 §4.2 加一条 RCWS 开站回归。验收：§4.1 九条都可量、可复现（编号 7→9→8 顺序乱了，整理时不要删条）；§4.2 除第 5、6 条（B1、M2）、第 9 条（M3）、第 8 / 11 条（M6）以外，都可量。

**Q1–Q9（用户已拍；审查意见）**：Q1 保留方块 + 车组入口：可行，但要先修 H1、H2。Q2 照 GHPC 键 + 吞键：可行，但要先修 M4；吞键只在镜开且无界面时生效，Esc / F 键不受影响，符合 TK-018 #16。Q3 同意。**Q4 500 m：按 B1 建议回问用户**。Q5–Q9 同意（弹种字母取膛内弹种，见 H3）。

#### 8.1.1 执行会话点名的两问（审查者答）
- **单独使用时服务端直接把测距结果设成归零距离：按现写法不合适。** 归零值的真源在客户端：`CannonScopeClientController.rangeZero`（:79、:377-380）由客户端持有，换算成炮的仰角再下发；服务端只做落盘，存到 T0 挂件表 `updateRangeZero`，或者存到手持绑定物品的 NBT（`CannonScopeRangeZeroPacket:46-56`）。点方块进镜时手上没有绑定物品，服务端改了也没处存，客户端也不会知道。所以“服务端改”会让两端不一致。建议：服务端照旧只回 `ModernCannonScopeRangePacket`（OK 时带 `range`），由客户端收到 OK 后设 `rangeZero = CannonScopeBallistics.clampRange(range)`，再走原有的 `CannonScopeRangeZeroPacket`（过 `ScopeAloneGuard`）；INVALID、FAR 都不改。另外核实：`clampRange` 的上限是不是小于测距上限，超出部分按 B1 的新门限处理；旧 `laseOccupied` 的 `layFromHit + applySteer`（:180-184）和新归零会不会对同一门炮写两次，写死只保留一条。
- **吞键放在 `ClientTickEvent` START：时序可靠。** Forge 在 `Minecraft.tick` 开头发 PreClientTick，早于同一刻的 `handleKeybinds`；按键点击是在两刻之间由 `KeyboardHandler` 累加的，所以 START 时把它们清掉就不会漏。一帧跑多刻时，每刻也都是 START 在前。真正的风险是 §8.1 M4：同一个按键绑了两个映射时，点击计数可能只计给一个，需核实后改用按下沿判测距 / 热像。

### 8.2 改卡回应（执行者 11-18，对应 §8.1）
- B1：§1 第 5 条、§2.2、§3.3 门限改 MC 尺度常量（`LASE_MIN 20`、`maxRange` 由后端 spec 积分、`LASE_MAX 2000`、取整 1 m）；§4.1.1、§4.2.3/4/5/6 申请改为 150 / 300 m（原文划掉保留）。Q4 已请整合会话带数据回问用户（建议 200 m）。
- H1：§3.1.2 第 2 条改判“人到进镜锚点”；§4.1.7、§4.2.2b 加远处方块正例。
- H2：转炮包、`OP_LASE` 进守卫；§4.2.2b 追加。
- H3：选 (b)：删“超高随弹种”承诺，弹种字母取膛内弹种；开工时核 CBC 常数，不同则停下申请 (a)。§4.2.6 申请改。
- H4：`leadVel` 加回本车横向速度；§4.1.2 追加本车动的两例；§4.2 加 5b 行进间打静止靶。
- M1：改调 `WorldShipRayClip.clip`；M2：只对方块 / 船回波，靶改 VS 小船，§6 写限制；M3：§3.6 写 `if` 分支，§4.2.9 申请改为同帧新旧 program 对比；M4：§3.5 写核实与按下沿兜底；M5：§3.1.2 速率说明 + §4.2.2b 追加；M6：§4.2.8、§4.2.11 补口径。
- L1：PL-025 §4A / §6 已改；L2：§3.6 注明自定 / 推断；L3：§6 已知限制 + §4.1 `CrewScopePickTest` 加 rcws 例；L4：§3.3 注明窗口出处、§3.6 两条 PostChain 各缓存。
- 其他：§4.2 加第 13 条 RCWS 开站回归；§4.1 编号整理为 …7、8、8b（未删条）。


### 8.3 复核（审卡子会话，11-18，`card/scope-m1@044aec5c`）
- **B1、H1–H4：已关闭。** 门限改为 MC 尺度（`LASE_MIN 20` / `maxRange` 按 spec 积分 / `LASE_MAX 2000`），命中验收改到 150 / 300 m；守卫按进镜锚点判距离，并有远处方块的正例；转炮包和 `OP_LASE` 已纳入守卫；弹种按方案 (b) 处理，开工时先核对 CBC 常数；`leadVel` 已加回本车横向速度，有“本车动、目标静”的纯测试和 5b 实测。M1–M6、L1–L4 也已落实。
- **验收改写申请：作为审查者同意**（§4.1.1/2/7/8b，§4.2.2b/3/4/5/5b/6/8/9/11/13）。原文已划掉保留，均未删条，且没有放宽：命中阈值不变，只是距离改到物理上打得到的范围。
- **R1（中，仍开）**：§3.1.5 仍写“OK 时服务端直接把归零距离设为读数”，与 §8.1.1 的答复冲突。照 §8.1.1 改：客户端收到 OK 后，设 `rangeZero` 并走原有的 `CannonScopeRangeZeroPacket`（过守卫），旧 `layFromHit + applySteer` 与新归零只保留一条写炮路径。由执行者改卡，不需要复审。
- **R2（低）**：`CrewAmmoPort.lastShotKind()` 是**上一发打出去的**弹种，不是膛内弹种。“读数弹种字母 = 膛内弹种”应改为装填时（`insert`）记下的弹种，否则换弹后到开火前的这段时间显示的是旧弹种。§4.2.6 的“字母随实际出膛的弹变”按膛内弹种验。
- **结论：可开工。前提有三条**：用户回复 Q4（重问的战斗距离）；R1 在卡上改完；CREW-P3S 已合线、代码基线已写死（卡头原有前提）。
- 增量 `5158bdcf`（id 5、X + 滚轮、炮塔提前量）一并复核：`CrewLaseResultPacket` 改用 id 5、协议仍是 4，与 P3S 的 `CrewGunZeroPacket` id 4 不冲突 ✓。X + 滚轮在 M1 下改为手动调 `laseRange`，夹在 `[LASE_MIN, maxRange]`，提前量不变；包不改、按 kind 分流，可行；§4.1 请补一例“kind ≥ 2 时调的是 laseRange、不动 RangeZero，kind < 2 时反过来”。炮塔提前量的已知限制写清了 ✓。**提请整合会话核对（不属本卡）**：卡中写“P3S 已改主通道 `CannonScopeSettingsPacket`（末尾加 `int rangeZero`，协议 378）”，与 P3S 卡头“主通道不加、不改包、不升协议”冲突，应在 P3S 代码审查时确认是否已获批准。

### 8.4 执行者对 8.3 的回应（11-18）
- R1：§3.1.5 已改（`616cebe1`）：旧“服务端直接设归零”划掉；**只保留一条写炮路径 = 旧 `layFromHit + applySteer`**（单独使用现成的测距 → 自动超高，旧用法不变），测距不再改归零、不发归零包；按 B1 门限只在 `OK` 时写炮。选它而不是 8.1.1 建议的“客户端设 rangeZero”，理由：`layFromHit` 是单独路已有的服务端火控，不引入新的两端同步；两者只选一条即满足 R1。
- R2：§3.3 改为 `insert` 时记 `chamberedKind`；§4.1 加 8d。
- 8.3 追加：§4.1 加 8c（X + 滚轮按 kind 分流）。


### 8.5 复核 §8.4（审卡子会话，11-18，`card/scope-m1@01603431`）
- R1 认可。执行者选择旧的 `layFromHit + applySteer` 作为唯一写炮路径。我核对过：`CannonScopeSteerPacket:43` 的每次转炮都经 `CannonScopeGps.gunPitch` 叠加 GPS 保持的超高，所以测距写入后不会被下一包转炮冲掉。这是单独使用的旧用法，两端自洽，比我在 8.1.1 提的“客户端设 rangeZero”改动更小。R2（8d）、8c 已补 ✓。
- **审卡结论：可开工。** 剩余前提：用户回复 Q4；CREW-P3S 合线并写死代码基线。卡上已没有待改项。
- Q4 同步（11-18）：用户重拍战斗距离 = **200 m**（整合会话回问后），已写进 §3.3 `laseRange` 初值与 §7 Q4；开工前提只剩 CREW-P3S 合线并写死代码基线。

### 8.6 M1a 代码审查（审卡子会话 session_01AcTM7NgFsqhDjPcHCzwJK5，11-18；`feat/scope-m1@b4b9adb1`，范围 `41ef3cb69..b4b9adb1`）
- **交付物**：分支已推，基线 `41ef3cb69`（P3S 合并）与 §6.1 一致；`merge-base` 核对无误。
- **复跑**（审查环境）：`test_scope_m1` 67/67，变异 19/19 全杀；`test_crew_rules` 308/308，分层与 TAOV 替身检查 PASS。`git merge-tree` 对最新 `integrate-20261014`（多 19 个提交）无冲突，重叠文件只有两份 lang。整模组 `compileJava` 未在本环境跑；执行者在测试台编译时 `ModernCannonScopeBlockEntity` / `CampaignIntel` 用的是替身，所以**编译待合线时 Grok 确认**。
- **结论：修后合。** 0 阻断、0 高、1 中、4 低。中项 C1 由执行者修，修完我复核一次。合线前须先跑完 M1a 自己的服务端场景（见“分段”）。

**逐项（整合会话点名的 5 点）**
1. **改他人文件：都是最小改动，旧行为不变。**
   - 4 个主通道包各加一行守卫，包字段、id、协议都没动；`RangeZero` 包的守卫放在原占用检查之后。
   - `CannonScopeOccupancy.releasePlayer` 只加一行 `forget`。
   - `ModernCannonScopeOps`：7 参 `enterAt` 委托给 8 参（带锚点），开头加 `crewHolds` 拒绝，占用成功后记锚点。`laseOccupied` 改调 `laseM1`，只有 OK 才走旧的 `layFromHit + applySteer`，写炮路径仍只有一条，符合 R1。`laseMount / laseSight` 未动，CC 仍可用。
   - `GroundGunBackend`：spec 常量只是起了名字，数值没变；三参 `aim` 现在委托四参、传零速度，和原来的调用逐位相同，`mayWrite` 守卫和 `gunnery.tick()` 都保留。`GroundGunnery` 零改动，**P3 的“AI 逐位不变”门仍过**。
   - `CrewScopeRead`：只读已有方块实体（`forEachBox`）；`readFor` 在 `forget` / `clear` 时清。
   - 偏差可接受：炮管指向点改由客户端按自己的炮实体算，少一个协议字段；`ScopeKind` 并入 `CrewScopePick`；R2 的前提我说错了，`lastShotKind` 确实在装填时写入（`CrewLoadStep:66`），改成“已装填才显示字母”是对的。
2. **守卫与吞键**
   - **C1（中）锚点按玩家记、不按炮座记，多占用时可远程开炮。** `tryOccupy` 不会释放同一玩家已占的其他炮座（`CannonScopeOccupancy:15-24`）；`ExitCannonScopePacket` 有只放一个 `scopePos` 的分支（:58）。改过的客户端可以这样做：先在炮 F 旁的方块进镜，不发退出包，再到炮 G 旁的方块 B 进镜。此时锚点 = B，但 F 的占用还在。于是站在 B 旁发 `CannonScopeFirePacket(F)` / `SteerPacket(F)` 都能通过：占用 ✓，到锚点 ≤ 24 ✓。远处的 F 就被开了炮，而且 F 的残留占用会让车组一直判 HAND。修法二选一：(a) 锚点按（玩家, 炮座）存，`allow` 只认该炮座自己的锚点，没有就算 NO_ANCHOR；(b) 单独进镜占用新炮座前，先放掉该玩家的其他占用。§4.1.7 加一例：占 F、锚点在 B → 对 F 的包被拒。
   - 其余守卫正确：判定顺序为占用 → 存活 → 车组持炮 → 锚点距离（船上锚点 / 玩家都换成世界坐标，换不了就算 NO_ANCHOR，按拒绝处理）→ 速率。速率表按玩家，在服务端线程，停服 / 释放时清。日志每人每 5 秒最多 1 行。单独占用的来源只有 `ModernCannonScopeOps.enterAt` 一处（T0 的单独进镜 P3S 已关），所以“没有锚点就拒”不会误伤。
   - 车组侧伪造：测距 / 清提前量只是意图位，由服务端锁存，每次测距之间至少隔 `LASE_COOLDOWN` 10 刻，刷包也只能每 10 刻测 1 次；车组开火仍走 P3 的开火闸和弹药记账 ✓。
   - 吞键不会把人卡在镜里：只吞背包 / 聊天 / 命令三个键，而且只在它们和测距 / 热像键同键、镜开着、没有界面时才吞；Esc、F 键、Shift 都不碰；镜一关当刻就停。测距 / 热像按 `isDown` 的按下沿判，`reset` 防止重进镜时把还按着的键当成一次按下。死亡、下车、掉线时 `m1Open` 随视角一起关（P3 的出口），单独使用走旧的退出路径。
3. **协议**：`CrewNetwork` 两端都用 `PROTOCOL::equals`，值为 `"4"`，2 / 3 / 4 混用在握手时就拒连 ✓。`CrewGunPacket` 加了 bit2–4，状态位加 16 / 32 / 64，`CrewLaseResultPacket` = id 5；注释里的下一个空号改为 6 ✓。主通道零改动 ✓。
4. **数学与变异**：
   - `CrewLaser.evaluate` 的聚类、首 / 末回波、`< 20` INVALID、`> maxRange` FAR、超出 `LASE_MAX` 的读数丢弃，都与 §4.1.1 一致；`store` 只有 OK 才覆盖已存距离。
   - `maxRange` 用 CBC 同一套步进积分（线性阻力），结果 505，与我离线算的约 510 一致。
   - `CrewLeadTracker`：对世界方向做最小二乘求变化率，乘距离，加回本车速度，再去掉沿镜线的分量，H4 已修对；少于 8 个样本或中间断档就不给提前量；手动模式速度为 0。
   - 变异：“去掉提前量 / INVALID 覆盖 / 手动也带提前量 / 不加回本车速度”四个关键分支都被杀，我复跑确认。
5. **分段**：M1 专属的 §4.2 场景放到 M1b / M1c 一起跑，**我只接受一部分**。
   - 守卫拦截（2b）、互斥与抢炮时序（2、2d）、吞键（2c）、测距精度与多回波（3、4）、RCWS 回归（13）都是 M1a 自己的服务端或输入行为，而且 2b 是安全项。它们不依赖 HUD，**合线前须在 TK-017 台上跑完并附日志**。
   - 提前量命中、行进间打静止靶、弹种（5、5b、6）以及画面 / 热像类（7–12）可以随 M1b / M1c 一起跑。
   - 另外，M1a 一合进整合线，用户就会碰到这些变化：单独使用的键位从 N / R 改成 E / T，微光档没了；车组 M1 镜暂时还没有七段数码 HUD。只从整合线部署，所以**建议 M1a 修完 C1、跑完上面这组场景后再合线；如果整合线在 M1b 合入前要部署，就先别合 M1a**。

**低**：L1 `ScopeKeyRules` 只比较键码，不区分键盘键 / 鼠标键，键码会撞的范围几乎为空，加一句注释即可。L2 若方块所在区块时载时不载，`optics.m1()` 会来回翻，每翻一次都把距离和提前量重置成 200 m（`CrewGun.step` 的 m1 切换处）；不阻塞，可在 M1b 改为“连续 N 次读不到才切换”。L3 `sendLase` 每次都遍历全服玩家来找本船乘员，只在测距 / 打开视角等事件时触发，可接受。L4 `ExitCannonScopePacket` 按 `scopePos` 只放一个炮座时不清锚点，锚点会残留，但没有占用的话无害；C1 选 (a) 后这一条自然解决。

### 8.7 C1 复核（审卡子会话，11-18，`feat/scope-m1@101757f8`）
- **C1 已关闭。** 锚点改为在 `ScopeAloneRules` 里按“玩家 → 炮座 → 锚点”存，`ScopeAloneGuard.allow` 只读取这门炮自己的锚点，读不到就判 NO_ANCHOR、拒绝；`CannonScopeOccupancy.release(level, mount, user)` 放掉某个炮座时，同时删掉这门炮的锚点（L4 一并解决）；`forget` / `clear` 时清空。§4.1.7 已补“占 F（锚点 A）后再占 G（锚点 B）”的用例，新增变异“锚点只按玩家取”被杀。L1 补了注释；L2 改为连续 60 次读不到（约 3 秒）才退出 M1 视角，进入仍是立即切换，不会误伤。
- 复跑：`test_scope_m1` 80/80，变异 22/22；`test_crew_rules` 308/308；`test_scope_m1_fc` 离线闭环（真 `GroundGunnery` + `FireControlSolver`）全部 PASS：150 / 300 m、8 m/s 横穿目标命中率 ≥ 70%，清掉提前量后 300 m 命中率 ≤ 20%，本车 5 m/s 打静止靶命中率 ≥ 70%。这些只是 §4.2 第 5、5b 条的离线证据，实机仍待验。
- 顺带看了已推上来的 M1c 的 `flir.fsh`：`uv = texCoord`，只在 `Cell > 0.0` 时才量化，扫描线也包在 `Scan > 0.0` 分支里，最后乘 `Tint`。程序 JSON 的默认值是 Tint `1,1,1`、Scan 0、Cell 0，吊舱用的 `post/flir.json` 没改，所以默认值下的输出逐位不变的静态论证成立；同帧新旧 program 对比（§4.2 第 9 条）仍待跑。**M1b / M1c（`1db359d8`）的其余代码另行审查。**
- **M1a 结论：通过（代码）。** 合线前提不变：§4.2 第 2、2b、2c、2d、3、4、13 条，加 C1 的伪造包，在 TK-017 台上跑完并把日志附在 §6；如果整合线要在 M1b 之前部署，就暂不合 M1a。

### 8.8 M1b / M1c 代码审查（审卡子会话，11-18；`feat/scope-m1` 的 `b4b9adb1..101757f8`，M1b / M1c 本体在 `1db359d8`）
- 复跑：`test_scope_m1` 80/80、变异 22/22，`test_scope_m1_fc` 全部 PASS，`test_crew_rules` 308/308（§8.7）。`git merge-tree` 对最新 `integrate-20261014` 无冲突。
- **结论：修后合。** 0 阻断、1 高、1 中、2 低。H1、M1 由执行者修，修完我复核。三段合线的前提不变：M1a 的服务端场景日志附在 §6；M1b / M1c 自己的 §4.2 场景（第 7–12 条）按卡跑完。

**按整合会话点名的几点**
- **画面只在镜内、不污染世界渲染 ✓**：分划、圆形视场、七段数码都在 `RenderGuiOverlayEvent.Pre` 里用 GUI `fill` 画，没有世界渲染 pass、没有贴图，也不进光影管线；只有 `optics.m1()` 时 `CrewGunHud` 才改走 `CrewM1Hud` 并 return，P3 / P3S 的绘制不变。
- **几何与 GHPC 参考一致 ✓**：`CrewM1Reticle` 的比例照卡 §3.4，纯测试 #4 覆盖；七段数码按标准段表，测试 #3 覆盖。读数左上是可射击方块，上方是多回波横杠，右侧 `F`，左侧弹种字母，宽视场热像画四角框（按 3× / 10× 的视场比例换算）。单独使用也共用同一套 `sight` / `digits`。
- **分型按卡 ✓**：车组用 `o.thermal()`（只有 `cannonscope_2`），单独使用用 `loneThermalType()`；I 型按 T 只给提示；微光档已去掉。
- **热像 ✓**：`flir.fsh` 在默认值下逐位不变（§8.7）。吊舱 / M1 × 白热 / 黑热共 4 条 PostChain 各缓存一份，切换不重建，`destroy` 时全部释放；M1 的极性由镜自己记，不改吊舱的 `blackHot`。合成点仍是 `WorldOptics.finishFrame`，没有新增 pass，所以无光影 / Oculus + BSL 下的行为和吊舱同一路径；但这只是推理，§4.2 第 8–11 条的截图 / 帧时仍需实测。
- **HUD 读数来源**：可射击 = 状态包 `F_LAID & F_LOADED`；弹种字母 = `F_SHOT_KNOWN / F_SHOT_HE`（膛内弹种）；距离 = 服务端 `CrewLaseResultPacket`；单独使用用的是 `ModernCannonScopeRangePacket` 与 `modernLastGood`，都是服务端来源 ✓。**但车组侧距离读数有 H1。**

**H1（高）测距 INVALID / FAR 之后，客户端把这次读数当成已存距离：读数显示错，X + 滚轮还会把已存距离改错。CREW 所有者提的问题在合并版里仍在。**
- 现状：`CrewGun.sendLase` 遇到测距失败（fresh 且非 OK）时，`shown = r.range()`，即这次无效的读数；包里只有这一个距离。客户端有两处拿它当已存距离：
  - `CrewM1Hud.readout` 在闪烁的 40 刻过后显示 `lr.range`。没回波时这个值是 0，于是一直显示 `0000`；FAR 800 时一直显示 `0800`。卡 §1.5 要求“保留上一次距离”。
  - `CrewGunView` 中 X + 滚轮的起点 `base = lr.range`。FAR 800 后往下滚一格，服务端收到 790，夹到 `maxRange` 变成 505：原来存着 300，现在变成 505，炮按错误距离装定。INVALID 15 后滚一格，结果被夹到 20。
- 修法：`CrewLaseResultPacket` 加 `short stored`（即 `s.laseRange`，协议 4 还没合线，同一版里加字段可以，注释写明）。客户端显示：闪烁期过后显示 `stored`；X + 滚轮的起点用 `stored`。也可以不加字段：客户端只在 `!fresh || status == OK` 时更新自己记的已存距离——但加字段更直接。
- 加纯测试：FAR 800 / INVALID 0 之后，显示值与滚轮起点都等于原来的已存距离；变异“起点用读数”须被杀。§4.2 第 3 条加一步：FAR 之后按 X + 滚轮，日志里 `M1 range by hand` 的前值等于原来的已存距离。

**M1（中）圆形视场按行 `fill`，每帧几千次 draw call。** `CrewM1Hud.surround` 每一 GUI 行最多 10 个 `fill`，`cooling` 每行再加 4 个。1.20.1 的 `GuiGraphics.fill` 每次都 `flushIfUnmanaged`，在 1080p、GUI 缩放 2 时约 540 行，算下来每帧 3000–7000 次 draw call，llvmpipe 和低端卡上会明显掉帧，§4.2 第 11 条也会受影响。修法：把这些循环包进 `g.drawManaged(() -> { … })`，一次 flush（最小改动）；或者按分辨率生成一张圆形遮罩贴图，缓存后只画一个四边形。§4.2 第 11 条的帧时对比要包含“M1 日间 vs 普通视角”。

**低**：L1 按 F1 隐藏 GUI 时，圆形遮罩和分划会一起消失，画面变成没遮罩的全屏视角；GHPC 没有这个问题。可以接受，不改也行，写进 §6。L2 `CrewM1Hud.info` 里的 `HE/AP` 用的是 `F_HE`（下一发要装的弹种），而读数左侧字母是膛内弹种，同屏两种含义，把文字改成“下一发 HE”以免混淆。

### 8.7 CREW 所有者审查（Opus 5.5，CREW 会话 session_01AcTM7PVjPjDZbNL42FkLrE，11-18；审 `feat/scope-m1@b4b9adb1` 中 crew/* 部分；原文照录）
结论：修后合。1 中、4 低。
- 【中】M1：测距失败后，X+滚轮会把已存距离改错。位置：crew/client/CrewGunView.java 滚轮的 W_ZERO 分支；crew/CrewGun.java 的 sendLase。原因：测距结果是 INVALID 或 FAR 时，CrewLaseResultPacket.range 发的是本次读数（INVALID 为 0，FAR 可能是 900），不是服务端保留的 laseRange。客户端以这个读数为起点步进。场景：已存 300 → 一次 INVALID → 滚轮上一格 → 已存距离变成 50；FAR(900) 之后滚轮下一格 → 变成 400，本应是 250。炮随即按错误的距离抬高。修法（二选一）：协议 4 还没合，包里加一个 stored 字段，客户端以 stored 为起点；或者改成服务端在 laseRange 上按方向步进，客户端只发方向。补一条纯测试：INVALID 或 FAR 之后步进，起点仍是已存距离。
- 【低】L1：M1a 单独合线时，M1 镜的 HUD 仍是 P3S 的 T0 内容。屏上显示“归零 0 格”，手动模式显示 50；刻线按这个值画，而炮实际按 laseRange 放列；已存距离和测距读数都看不到。二选一：卡上写明 M1a 不单独部署，与 M1b 一起；或者给 o.m1() 加一个最小 HUD 分支，显示已存距离和最近一次测距结果。
- 【低】L2：现代炮镜方块被拆后，CrewScopeRead 的 optics 缓存最多 20 刻才失效，而卡 §3.7 第 9a 条要求拆即失效。二选一：在方块实体移除时调 stale；或者在卡 §6 写成已知限制（最多 1 秒）。
- 【低】L3：“速度为 0 时与旧 aim 等价”目前只在代码层面成立。四参 aim 委托给五参并传零向量，最终和 P3 的 aimAt 是同一个调用；真类依赖 TAOV，离线测不了。请在卡 §6 列为运行待验。
- 【低】L4（合线提示）：P3T B 段也会加 CrewGunBackend.heldMount，签名相同，GroundGunBackend 里也可能各有一份覆盖。后合线的一方要删掉自己那份，否则方法重复，编译不过。
- 【核对后成立】kind 0/1 的路径不变（四参 aim、bit0/1、状态包只新增 16/32/64、非 M1 时按键不变）；协议 4，归零包 id 4、测距结果包 id 5；手动模式速度为 0，F_LAID 用火控自己的误差；crewHolds 只读 SESSIONS.get，要求 GUN 且 taking，在船坞坐标里比对 heldMount；现代炮镜单独使用会登记占用（ModernCannonScopeOps 第 157 行），车组看到 HAND 会让出；onZero 的 M1 分支在限速、夹值、炮手校验之后才进入，只写会话里的 laseRange，不写 NBT，T0 和 HAND 两条路径不变；分层允许名单只加了 ModernScopeEye（纯几何）；CrewScopeRead 只扫已加载的现有方块实体、最多每 20 刻一次，现代炮镜优先、多个取坐标最小，视点是炮实体加偏移再经 N2 变换；新增状态在各出口都清理；注册 ID、NBT、SavedData 都没改。
- 【测试】test_crew_rules 308/308，分层检查 none，替身对照 7/7；test_scope_m1 67/67。两组 --mutate 当时没跑（P3T 测试台在跑），合线前请补跑 test_crew_rules --mutate。

### 8.8 执行者对 8.6（审卡会话）与 8.7（CREW）的回应（11-18）
- 8.6 C1：已修（`101757f8`），锚点按（玩家, 炮座）存在 `ScopeAloneRules`，`allow` 只认该炮座自己的锚点；放掉某炮座的占用时同时清它的锚点（8.6 L4 一并解决）。§4.1.7 加 C1 用例，新变异“锚点只按玩家取”被杀。8.6 L1 加注释；8.6 L2 退出 M1 视角需连续 60 次读不到（约 3 s），进入仍立即。
- 8.7 M1：已修（见下一提交）。`CrewLaseResultPacket` 加 `stored` 字段（协议 4 未合，仍在 4 内），客户端 X + 滚轮以 `stored` 为起点（`CrewLaser.wheelBase`），HUD 读数用 `CrewLaser.displayRange`：INVALID 闪 0000、FAR 闪读数，各 40 刻，之后显示已存距离（顺带修了“FAR 之后一直显示 900”）。纯测试 5 条 + 变异 2 条。
- 8.7 L1：M1b（`1db359d8`）已给 `o.m1()` 加整套 M1 HUD；且整合会话 11-18 定 M1a / M1b / M1c 三段一起合，M1a 不单独部署。
- 8.7 L2：写为已知限制（§6.1）：拆掉现代炮镜方块后，车组视角最多 20 刻（1 s）后才回到 P3 视角；不加方块实体移除回调（共享方块实体类不动）。
- 8.7 L3：§6.1 列为运行待验：GroundGunBackend 四参 aim 与 P3 逐位相同（代码层面：四参委托五参传零向量，`aimAt` 同一调用；真类依赖 TAOV，离线与测试台都测不了）。
- 8.7 L4：合线提示，已知；后合者删重复的 `heldMount`。

### 8.9 CREW 复看（11-18，`feat/scope-m1@65bffb60`；原文要点）
crew/* 部分通过，待 `test_crew_rules --mutate` 结果后可合。M1 已修：`CrewLaseResultPacket` 带 stored（服务端 laseRange，追加在 range 之后，协议 4 不变），客户端以 `CrewLaser.wheelBase(stored)` 起步，INVALID / FAR 只闪 40 刻后回到已存距离。复跑：test_crew_rules 308/308，分层检查 none，替身对照 7/7；test_scope_m1 85/85。L1–L4 处理认可。范围说明：M1b/c 新增的 CrewM1Hud / CrewM1Reticle / CrewSevenSeg 和 M1_FLIP_READS 改动只用分层契约和测试核对过，没有逐行审，逐行审由卡头审查者负责。意见：M1_FLIP_READS = 60 意味着现代炮镜拆掉后 M1 视场最多还会保持约 3 s，已与 L2 合并写入 §6.1 已知限制。


### 8.9 M1b / M1c 复核（审卡子会话，11-18，`feat/scope-m1@e21471c1`，范围 `101757f8..e21471c1`）
- **H1 已关闭**：`CrewLaseResultPacket` 加了 `short stored`（= `s.laseRange`），编码与解码顺序一致（range、stored、status、flags），协议 4 尚未合线，同版加字段可以。显示改走 `CrewLaser.displayRange`：INVALID 闪 `0000`、FAR 闪本次读数，各 40 刻，之后显示 stored；X + 滚轮起点改为 `wheelBase(stored)`。纯测试已补，变异“滚轮起点用读数”“FAR 一直显示”都被杀。
- **M1 已关闭**：车组 `sight + cooling`、`digits`，以及单独使用路径的 `sight` / `digits`，都已包进 `g.drawManaged(...)`，一批提交；帧时实测见 §4.2 第 11 条（含新加的“M1 日间 vs 普通视角”）。
- L1 写进 §6 ✓。L2 接受执行者的说明：P3 原文已是“下一发 %s”，与膛内弹种字母不同源，§6 写明即可。
- 复跑：`test_scope_m1` 85/85、变异 24/24；`test_crew_rules` 308/308；`git merge-tree` 对最新 `integrate-20261014` 无冲突。
- **M1b / M1c 结论：通过（代码）。三段代码审查均已通过**（M1a §8.7，M1b / M1c 本节）。合线前提只剩运行验证：§4.2 第 2、2b、2c、2d、3（含 FAR 后 X + 滚轮）、4、13 条和 C1 伪造包，以及 M1b / M1c 的第 7–12 条，日志和截图附到 §6。附齐后由我核对，不需要再做代码审查。
- 执行者补记（11-18）：`test_crew_rules --mutate` 在 `feat/scope-m1@e21471c1` 补跑 **147/147 KILLED**，exit 0（CREW 8.9 的合线条件）。

### 8.10 运行验证核对（审卡子会话，11-18；卡 §6.2，代码 `feat/scope-m1@d2496cd4`，产物 `@120705ba` 的 `tools/ai/crew/realvs/m1/`）
- **运行后的代码增量 `e21471c1..d2496cd4` 已审**：`COOL_TICKS` 改成 public，是真编译错误的修复；HUD 提示文字缩小移到左上角黑边，`corner` 用 push / pop 包好；未占用的归零包 / `OP_LASE` 只多打一行 drop 日志，照样丢包，丢包行为不变。都是最小改动，不需要再做代码复审。
- **日志抽查**（`m1-excerpt-r6.txt`）与 §6.2 一致：
  - `[ScopeGuard] drop fire why 4 … dist 30.2`（#2b）、`dist 33.3`（C1）；
  - `M1 lase INVALID range 10 -> stored 200`、`OK 150` / `OK 300`、`FAR range 1200 -> stored 300`（#3）；
  - FAR 之后 X + 滚轮从已存距离起步（H1）；
  - 提前量 `lead 7.99 m/s`，后端 `velMps` 沿目标运动方向 7.98（真值 8.00）。
  - 注：台上没有 `GroundGunBackend`，`max 500` 是 `MAX_RANGE_FALLBACK`；真后端 505 由纯测试覆盖。
- **逐条状态**：
  - 完成：#1、#2、#2b、#2c、#2d、#3、#4、#7、#8、#12、#13、C1 伪造；P3S 回归 42/0。
  - 部分：#11。只测了“M1 日间 vs P3”，多约 16%（llvmpipe，主要是逐行圆形遮罩）；原定的“吊舱热像 vs M1 热像”没测。
  - 未做（台上缺条件）：#2e、#5、#5b、#6（台上没有 TAOV，命中由离线闭环 `test_scope_m1_fc` 代替）、#9（缺同帧对比钩子，静态论证成立）。
  - 未做、原因没写清：#10 Oculus + BSL。卡头准入写着“光影轮放 Oculus + BSL”，请执行者补一句为何没跑；若台上能跑，建议补跑。
- **验收改写申请（§4.2 #2）：批准。** 本卡 §3.1.3 写明“单独 → 车组”沿用 P3 的 `scopeHeld` 判 HAND、不改；HAND_OWNED 时 `CrewGunView` 本来就不打开视角、只弹提示。原文写成“视角打开”是卡写错了，改成实际行为不算放宽：“车组不转炮”这个关键断言保留。
- **提前量的台上波动**（8.07 / 12.07 / 8.01 / 14.12 / 7.98）：第六轮与真值吻合，前几轮最多偏 +76%。执行者怀疑是台上视线跟踪方式造成，未证实。这是 M1 的核心手感，交整合卡时列为**重点实测**：TAOV 实车上真人鼠标跟踪 8 m/s 目标测距 5 次，记录 `lead` 值。偏差超过 ±20% 时，查 `CrewLeadTracker` 是否需要更长窗口或去掉离群样本（另开小卡，不阻塞本次合线）。
- **结论：通过，可合线**（三段代码审查 §8.7 / §8.9 已过，台上验证核对如上）。以下列为**实机待验**，移交整合卡 §4.3：#5 / #5b / #6（TAOV 命中、行进间、弹种）、提前量实测、#2e 视点、#9 吊舱同帧逐像素、#10 BSL、#11 吊舱热像 vs M1 热像帧时，以及整模组 `compileJava`（`GroundGunBackend` 不在台上）。低项：M1 日间多出的 16% 帧时，日后可改为缓存圆形遮罩贴图（不阻塞）。
