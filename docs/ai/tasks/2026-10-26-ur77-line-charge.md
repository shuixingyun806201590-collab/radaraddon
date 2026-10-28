# UR77-1 排雷索发射仓接入游戏

- 状态：待审
- 来源：用户 2026-10-26 拍板（起爆效果全选、走廊 8 格、红石+火控、装药物品重装；数值用默认值）；美术 [UR77 美术卡](2026-10-25-ur77-art.md)
- 执行：本会话 Claude（Opus）；准入：推送 GitHub ✓；本机 Gradle 全量构建 ✗（`libs/` 本地 jar 缺，见第 5 段）
- 审查：未指定；需非执行会话按 [REVIEW](../REVIEW.md)
- 基线：`integrate-20261014@5aea2d02`，合并后 `@7fbe3e03`｜分支 `feat/ur77-line-charge`
- 部署：用户指定不部署；不动 main、不开 PR
- 相关技术卡：已查，TK-001（爆心世界坐标，本卡破坏只用世界格、船走 VsPhysics），其余无
- 不许碰：既有 Registry ID / NBT / SavedData；主通道；FCR-W1 的 60–77

## 1 目标与玩家可见结果
长 2×宽 1×高 1 单发仓：红石上升沿或舰载/机载火控武器栏（无锁）发射；0–2.2 s 开盖，2.6 s 出火箭，13 s 索端到 200 m，18 s 起 0.55 s 内 25→200 m 连续起爆。走廊内地雷清除、人/载具受伤、VS 船一次冲量、沿索炸出浅沟（铁丝网/矮墙）。发射后空仓模型；手持「排雷索装药」右键重装。

## 2 已证事实
- `WeaponSpectacle.broadcast` → `WariumBlastFx.trigger` 含伤害/击退（[冲击波经验](../../../工作经验/lessons/conventional-shockwave.md)）：长索特效不得逐点调用。
- 破坏统一入口 `WeaponDestructionService.damageCell`（世界格，已加载、保护区/战区/CBC grief 规则在服务内）。
- 幽灵雷 `GhostMineSavedData.byChunk`；面包地雷是方块 `BreadMineBlock`（`BreadMineBoom.forceDetonate`）；水雷 `NavalMineEntity.hurt` 武装则起爆、未武装则移除。`GhostMineBoom.detonate` 对无方块幽灵雷实际不出效果（既有行为，未改）。
- 种类码：0–48 面包/旧，50–52 DsWeaponSlot，60–77 FCR-W1（已在 integrate）。78 未用。
- 主通道包数未改；新增独立通道。

## 3 设计（已实现）
- 包 `linecharge/`（全部顶层类）。纯逻辑：`LineChargeGeometry`（数值/走廊）、`LineChargeLine`（持久记录）、`LineChargeRun`（每 tick 状态机）、`LineChargeBudget`（全局预算）、`LineChargeWorld`/`LineChargeTarget`（世界接口）。MC 适配：`LineChargeLevelWorld`、`LineChargeServer`（ServerTick，快照同步）、`LineChargeSavedData`（键 `radaraddon_line_charge_v1`）、`LineChargeLineNbt`（v1）。
- 状态：展开 DEPLOYING → 就绪 READY → 起爆 DETONATING → 结算 SETTLING → 完成 DONE；截断为标志（`cut`=墙/未知区块），截断在 25 m 内则 ABORTED 不起爆。完成后 5 分钟删记录（保留牵引段显示）。
- 展开：沿朝向每 1 m 探测地面（只读 `getChunkNow`；未加载等 60 s 后在最后验证处截断）；相邻升高 ≥3 格截断，≤2 格披挂；每 3 探测合成 1 点（索高=窗口最大，接地=最小），≤96 点。
- 起爆：船（同船一次，跳过发射船）与幽灵雷一次；实体按 16 m 段随起爆前沿（11 tick）查询，去重集合持久；然后逐方块列结算（游标持久）：地面上 ≤2 格障碍剂量 120、地表 1 层剂量 60 → `damageCell`；面包地雷引爆；水下不挖。
- 方块：`ur77_launcher`（PART back/front，LOADED，FACING），BE `ur77_launcher`（只存发射 tick/红石沿）；物品 `ur77_launcher`、`ur77_line_charge`（堆叠 4）。无实体类型。
- 火控：`LaserPodRackScan.KIND_LINE_CHARGE=78`，classify 只列根格；`fire` → `LineChargeLauncherBlock.fire`；`isLineChargeKind`（经 `FleetRackKinds.base`）进 FCR/机载包、跟踪雷达屏、`EoOptics` 无锁名单；`MunitionLoad.hud` 装填即可发。
- 网络：独立通道 `radaraddon:line_charge` v1：`LineChargeSyncPacket`（快照/删除，400 m 内玩家，登录/换维度重发）、`LineChargeBlastPacket`（纯显示：控制点+种子+tick，512 m 内一次）。主通道、Fleet 通道不变。
- 客户端：`Ur77Model`/`Ur77Node` 读 `tools/ai/import_ur77.py` 生成的 `assets/radaraddon/ur77/ur77.json`（glTF TRS 原样、无负缩放）；BER 按朝向只绕 Y 旋转；索用自有 buffer，16 m 段自身包围盒视锥裁剪；FX 45 采样，全局 360 火球/540 破片/24 环，近爆+远响各一次。
- 不做：仓体在 Create/CBC 组装体上随动发射；船上发射时 0 m 处与移动船的系绳（离仓即存世界坐标）；AI 使用排雷索。

## 4 验收（不许删改）
- 走廊 8 格、25–200 m、40→15 线性 → `test_ur77_line_charge.py` harness「40 at the rope…」「3.9 blocks out…」「4.2 blocks out…」。
- 同一目标一次（跨段/重复上报）→「same target in two buckets / reported twice: hit once」。
- 截断：3 格墙截断仍起爆，墙后不伤；2 格披挂；25 m 内截断不起爆 → 对应三条。
- 未知区块等待后续/超时截断；结算段未加载只等一次 →「unknown chunk…」「never loaded…」「unloaded trench stretch…」（后者在修前代码上失败）。
- 预算排队：3 索同 tick 共 128 探测 →「3 lines share 128 probes…」；全程每 tick 读格 ≤256。
- 存档续算不重放 →「save/load mid-blast…」「save/load mid-settlement…」。
- 地雷清除：幽灵雷只清走廊内、水雷清除不当目标；面包地雷引爆（源码契约）。
- 种类码 78 唯一、不在 0–48/50–52/60–77 → 源码段。
- `--old`（5aea2d02）必须失败。
- 游戏内检查项见第 6 段。

## 5 自检
- [x] 已推送：`feat/ur77-line-charge`；合 integrate 后快进推 `integrate-20261014`（提交号见交接）。
- [ ] 全量编译/`reobfJar --offline`+sealCores：**编译待验**（本环境无 `libs/` 本地 jar）。替代证据：`linecharge` 包 30 个类连同项目内依赖的签名桩，用 ForgeGradle 6 + Forge 1.20.1-47.2.0（official 映射）`compileJava` 通过（合并前后各一次）；改动的既有类（`LaserPodRackScan` 等 8 个）未经编译器。
- [x] `test_ur77_line_charge.py` 74/0；`--old` 37/35（失败）；`test_fcr_weapon_split.py` 95/0。
- [x] 全量对比：见第 6 段。
- [x] 无吞异常：单条记录异常打堆栈后丢弃该记录（防每 tick 重复伤害），停服清理静态表。
- [x] 新增：注册 4 项（方块 + BE `ur77_launcher`，物品 `ur77_launcher`/`ur77_line_charge`）、SavedData 键、独立通道 v1；未改任何既有 ID/NBT/SavedData/主协议。

## 6 结果
- 编译：新包 Forge 实编通过；整项目编译待验。测试：见上；全量 `tools/ai/test_*.py` 与同一 integrate 基线对比无新增失败（数字写在交接/汇报）。
- 游戏待验（全部未运行）：放置/拆除/掉落；红石与火控武器栏发射；开盖/出弹/空仓/重装；平地 200 m、坡地、墙截断、未加载区块；多索同爆粒子与帧率；只见索尾的玩家、登录/换维度补快照；VS 船上发射与移动船；地雷/水雷/面包雷清除；生物/载具伤害与同一目标一次；浅沟与保护区拒绝；重启中断续算不重放；专用服。
- 需双端同 jar 全退再进（新独立通道 + 新注册）；无存档迁移、无需入库。

## 7 风险与未知
- 剂量 60/120 对 CBC 材料是否刚好“浅沟”未实测；可调 `LineChargeGeometry.SURFACE_DOSE/OBSTACLE_DOSE`。
- 火箭飞行弧线为显示近似（7 m 高）；索在 25 m 内被截断时火箭落点会跳回地面。
- 幽灵雷清除时 `GhostMineBoom.detonate` 无效果（既有行为）：清除可见，但没有殉爆显示。

## 9 UR77-2 返修（用户 10-26，同执行者）
用户原话："这个飞行抛物线有问题 绳子很怪 … 反复迭代几次 … 发射方块挖掘后这个线还在 要么定时消除慢慢消失 … 爆炸判定也有点问题怎么只炸一边啊 … 要注意和VS实体的适配"（附图：索浮空、分段、一条直线连到火箭；走廊只一侧被炸）。

根因（读码确认）与改法：
- 索浮空/怪弯：每 3 个探测点合成一个控制点、取窗口**最高**地面当索高 → 低洼处索悬空。改为每米一个控制点（`PROBES_PER_POINT=1, MAX_POINTS=208`，包内点数用无符号字节读，≤255）。
- 分段：每段单独画一个方盒，拐弯处断开。改为一根连续方管（相邻截面共用四角，截面垂直于局部切线）；近处 0.5 m 一节，远处 2/4 m。
- 飞行：原为 7 m 正弦小跳 + 火箭到地面一条直悬线。改为抛物线（顶高 = 飞行长度 14%，5–28 m，发射点到落点连线之上），火箭机头沿切线；已放出的索从放出时火箭所在高度以 3.5 m/s² 下沉到地面（迭代：7 太快像短尾巴，1.5 太慢；3.5 与实拍"索沿弹道拖行再落下"接近，侧视草图见本会话记录）。所有索段在起爆前 ≥40 tick 落地（替身验证）。
- 挖掉发射方块后索还在：记录新存发射根格 `launcher`；根格 `onRemove` → `LineChargeRun.orphan`：未起爆的解除（ABORTED，不起爆），已起爆在结算中的照常完成，已结束的立即淡出。正常结束后保留 60 s（原 300 s），再 5 s 半透明淡出后删除。新 NBT 键 `launcher`/`fade`（旧存档无键照常读）。
- 只炸一边：结算每列都用**索中心**的地面 g，坡地上低侧在 g-1…g-3 扫描之下、永远打不到，高侧只在 g 高度切进土坡。改为每列自己找地表（g+1 向下到 g-6 第一个非空气格）：高于索地面的格按障碍剂量（最多 2 格），其下第一格按地表剂量；低于索地面的地表直接按地表剂量；水面不挖。
- VS：地形探测把 VS 船甲板当地面（`WorldShipRayClip.clipShip`，跳过发射船；船体高出 2 格同墙截断）；结算列再取该列 VS 船格（`worldPosToShipyard` → `damageCell`，首格障碍剂量、次格地表剂量，每列 ≤6 格，跳过发射船）。列预算 `COLUMN_COST` 16→18。
- 协议：独立通道 `radaraddon:line_charge` v1→**v2**（同步包加淡出 tick）；主通道未动。

验收（新增，不改第 4 段）：
1. `test_ur77_line_charge.py`：每米一点、平地索高 = 地面；探测跳过发射船；收尾 60 s 后淡出、淡出 5 s 后删；孤儿：已就绪→解除不起爆、飞行中→解除、起爆中→照常完成、已结束→立即淡出；存读 launcher/fade、旧档无键；抛物线顶点/起落角/全部落地早于起爆；源码契约：每列自找地表、VS 船格、甲板当地面、无缝管、半透明淡出、无 lambda、通道 v2。
2. 游戏内（待验）：a 坡地/侧坡走廊两侧都出浅沟；b 挖掉发射仓：未起爆的索不炸并 5 s 内淡出，已炸完的索立即淡出；c 飞行弧线与下落的索观感（索不再浮空、无断节、无直线）；d 索压过 VS 船甲板，船上格被炸，发射船自身不受影响；e 双端同 jar（通道 v2）。

自检：
- [x] 编译：`linecharge` 全包 + 项目外部依赖签名桩，临时 ForgeGradle（Forge 1.20.1-47.2.0）`compileJava` 通过；整包 `reobfJar` 交 Grok。
- [x] 测试：`test_ur77_line_charge.py` 87/0（替身 51/0）；顺带修了测试自身的缺口（"结算中存档"原阈值 2000 列从未达到，实际存的是已结束记录，现断言确在结算中）。
- 风险：每列多一次船索引查询（走廊约 1600 列）；`orphan` 让"开火后立刻拆仓"等于放弃这一发；高侧 3 格以上土坡只切出 2 格高的槽。

## 10 UR77-3 VS 适配返修（用户 10-28，Claude Opus 本会话）
用户原话："排雷索有点问题 他没有和vs实体适配 vs实体带有角度的时候他还是按照地面的发射角度 其次他的绳索在动画发射后会悬停在空中（vs实体上发射 当vs实体走开后）"。
基线 `integrate-20261014@f8d0a948`，分支 `fix/ur77-vs`。

**根因（读码确认）**
- 发射角度：`LineChargeServer.fire` 把船上的朝向转成世界坐标后只取水平分量，丢掉了俯仰和横滚。射程固定 200 m，显示弧线固定按水平地面算（顶高为长度的 14%，起飞约 29°）。
- 绳子悬空：绳子第 0 点是发射那一刻船上出口的世界坐标，之后不再更新（第 3 段"不做：系绳"）。船开走后，绳头仍挂在原甲板高度。

**改法**
- 发射轴：仓体自身的"前方 + NOMINAL_CLIMB（0.56，约 29°）向上"，随船旋转到世界坐标。
  - 平面方向取这根轴的水平投影，所以横滚也会使方向偏转；
  - 仰角取 `climb`（升/米）；
  - 射程按弹道算：`range(climb, 出口离地高)`，取 `v²/g` 使水平地面发射恰好 200 m，绳长封顶 200 m；
  - 机头压低时射程变短，不足 25 m 则不起爆（已有规则）；
  - 轴的仰角超过约 72° 拒绝发射。
- 记录新增 `climb`、`range`、`detached`（NBT 可选键，旧档按水平、200 m、未脱开读）。探测与收尾以 `line.range` 代替 `RANGE`。
- 显示弧线：`LineChargeGeometry.flight`，从出口以 `climb` 起飞、落在落点的抛物线，不再固定 14% 顶高（水平 200 m 时形状与 UR77-2 相同）。火箭机头按 `flightSlope` 指向。
- 绳头脱开：船上发射的记录每 5 tick 检查一次（`LineChargeServer.tether`），只读已加载区块。仓的出口离发射点超过 1 m，或者船、仓所在区块不在了，第 0 点就落到下方地面（`LineChargeRun.detach`，地面未知则下次再试）。客户端第一米从第 0 点画起。
- 独立通道 `radaraddon:line_charge` v2 → **v3**（同步包加 `climb`）；主通道未动。

**验证**
- Forge classpath 编译：改动的 9 个类 0 错误。
- `test_ur77_line_charge.py` 91/0（`--old` 38/51 失败）。新增：
  - 水平地面仍 200 m；
  - 机头下压 15°约 120 m，上抬 15°仍 200 m（绳长）；70°短射；水平 1 m 高落在 25 m 内，不起爆；高甲板射得更远；
  - 短射程实跑：铺到射程处、不截断、走廊到此为止；
  - 弧线：起飞角 = climb、落在落点、水平 200 m 顶高约 28 m、全部落地早于起爆、陡射弧更高；
  - 脱开：地面未知不动；脱开后第 0 点落地；存读保留；旧档默认值；
  - 源码契约：发射轴、tether、通道 v3、客户端第一米。

**游戏内（待验）**
1. 在倾斜的船或车上发射：火箭沿仓体实际朝向飞出，机头压低时落得近。
2. 船上发射后把船开走：绳头落到地面，不再悬空。
3. 平地发射与以前一样，200 m。
4. 双端同 jar（通道 v3）。

## 11 UR77-4 发射/飞行动画重做与音效（用户 10-28，Claude Opus 本会话）
用户原话："射程随角变吧 顺便重置一下发射动画和飞行动画 它现在没发射音效"。射程随角变已在第 10 段实现，本段不改。
基线 `integrate-20261014@c9bf6424`，分支 `fix/ur77-vs`。

**问题（读码确认）**
- 仓体抬升动画把导轨抬到 40°，而火箭按约 29° 飞出；出口在仓体正中 0.9 m 高，和轨上火箭的位置对不上。2.6 s 时火箭从轨上消失，在另一处换个角度出现。
- 飞行全程匀速 19 m/s，没有加速、没有尾焰和烟迹。
- 唯一的声音是开火时的活塞声；点火、飞行都没有声音。

**改法**
- 抬升：美术轨道只播到发射仰角（`atan(NOMINAL_CLIMB)`，约在 1.45 s 处），在 2.2 s 内缓停（`Ur77Model.raise`）。支架、盖板与火箭同一条时间轴，彼此一致。
- 上轨：2.5 s 点火（`IGNITE_TICKS=50`，与模型尾焰关键帧一致），火箭沿导轨加速滑出 0.89 m（`Ur77Model.slide`）。2.6 s 离轨时火箭尾部正好在出口上。
- 出口 `EXIT_Y` 0.9 → 1.33：在抬起后导轨的轴线上（测试从 `ur77.json` 算出并核对）。世界里的火箭画成"尾部在绳头"，从出口按 `climb` 接着飞，位置和角度都连续；船上倾斜时仓体和发射轴一起倾斜。
- 速度曲线（`laid`/`paidOut`，后者用二分求逆）：离轨约 16 m/s，1 s 内到约 26 m/s，之后因拖绳逐渐减到约 11 m/s。2.6 s 起飞、13 s 到 200 m 不变；绳子仍从火箭经过处下落。
- 客户端效果（`LineChargeLaunchFx`，只显示）：
  - 点火：导轨后方喷出尾焰、烟锥，仓体周围扬尘；
  - 飞行：尾部火焰，加上沿弧线的烟迹（前 40 m 每 1.2 m 一团，之后每 2.4 m），全局上限 480 团；
  - 粒子与 S-25 火箭、发射扬尘同一套。
- 声音：点火时播 `rocket_launcher` 发射声；`LineChargeRocketSound`（顶层类）播 `missile_launcher` 发动机声，并跟着火箭移动。晚到超过 10 tick 的客户端不补播。开火时的活塞声（盖板抬起）保留。
- 协议、NBT 和注册 ID 都没动，通道仍为 v3。

**验证**
- Forge classpath 编译：`linecharge/` 与 `linecharge/client/` 全部类 0 错误。
- `test_ur77_line_charge.py` 104/0（`--old` 61 项失败）。新增检查：
  - 出口在导轨轴线上；火箭尾部偏移 0.75；
  - 抬升只到发射仰角，上轨加速；
  - 速度：离轨约 16、最高约 26、落地约 11 m/s；`laid` 单调，`paidOut` 是它的逆；
  - 源码契约：音效在点火时播、晚到不播，发动机声随火箭走、所属记录消失即停，烟迹有预算，效果全在客户端。

**游戏内（待验）**
1. 仓体抬到约 29° 停稳；2.5 s 点火时有发射声、尾焰和烟；火箭顺着导轨冲出，离轨时位置和角度不跳。
2. 飞行中先快后慢，有尾焰和烟迹，发动机声跟着火箭远去。
3. 在倾斜的船上发射：仓体、火箭、飞行方向一致。
4. 多发同时发射时帧率正常（烟迹上限 480 团）。
