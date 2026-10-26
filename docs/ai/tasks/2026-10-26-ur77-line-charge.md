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
