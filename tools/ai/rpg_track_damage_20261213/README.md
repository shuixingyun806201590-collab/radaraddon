# RPG 直击接入原生履带损伤

基线：`9cb522697f991731edfbb631b792a9d679ee3e13`。本目录只验证 RPG 履带修改与 RPG 关键部位接触回调，不替代组合改动的 ForgeGradle 构建或游戏验证。

## 问题与生产修改

旧 `BreadRpgBlockBreak.apply` 对每个选中的格直接 `destroyBlock(pos, false)`。RPG 的这条独立破坏路径不产生 `ExplosionEvent`，也不在 CBC 的 `TrackShellScope` 内，所以绕过了履带保护、`TrackBlockEntity.applyHit`、履带板耐久和断带/铺链流程。

生产修改限于以下三个文件：

- `bread/rpg/BreadRpgBlockBreak.java`：实际直击的履带格，先通过原有表面保护分类，再调用一次原生履带弹头入口；已断/已甩的履带支持方块也不再被 RPG 直接删除。HE 邻接格的履带仍免疫。HEAT 只有实际被 4 格/24 抗性预算选中的后续格才接入原生损伤。普通方块仍按原预算、无掉落拆除。
- `vehicle/wheel/TrackArmor.java`：新增 `rpgImpact`，与既有 `heat` 共用一个私有 `warhead`。普通履带沿用 `BELT` 部位及原生 HEAT 伤害量 120，通过完整 `TrackBlockEntity.applyHit` 损伤真实板耐久。HE 直击是本次用户授权的扩展，`heat=false` 保留非 HEAT 命中效果；不改变 CBC 高爆弹或普通爆炸规则。
- `vehicle/wheel/GiantArmor.java`：同样共用既有弹头路径，转入巨型履带主块原生 `applyHit`，保留其部位、耐久倍率和同发去重。没有把巨型履带改成固定一击断带。

原点的直接弹头作用不受“拆支持方块需要多少抗性预算”的门槛限制，但仍受表面保护。高抗性支持块继续阻止 HEAT 的后续拆块。后续选中的履带格仍占用原预算，不是免费穿透。

`BreadRpgBlockBreak` 另接根任务确认的 `GroundGuardCasualties.hit(ServerLevel, BlockPos)`：实际原点在分类允许受损后、预算前一次；受保护、不可破坏和已经为空气的原点不回调。非原点仅对实际选中的受损格调用。此套件观察该接口的调用位置和次数，**不模拟或证明灾难性死亡处理的内部效果**。ERA/格栅后的未选中格、空气爆炸和假 Level 不会收到多余回调。

## 行为回归：完整原生履带链

运行：

```sh
python tools/ai/rpg_track_damage_20261213/check.py
```

本套件编译完整生产 `BreadRpgBlockBreak`、`TrackArmor`、`GiantArmor`、`TrackBlockEntity`、`TrackDamage`、`TrackPlates`、`TrackUnwind`、`TrackLoop`、`TrackRowWatch`、`TrackArmorBridge`、`TrackShellScope`、`TrackExplosionGuard` 及其纯 Java 几何依赖。没有抽取、复制、替换履带伤害或断带方法。

最终结果：**23 个场景、720 条断言全部通过**。

| 覆盖内容 | 验证结果 |
| --- | --- |
| 轻/重普通履带 × HE/HEAT 直击 | 真实板 HP 到零，支持方块及 BE 保留，实际原生 tick 进入 `BROKEN` |
| 原生断带、铺链与甩带 | 受控平地和 VS 位移下，真实 `TrackUnwind` 完成；轻型 61 tick/41 板、重型 67 tick/45 板，`finishThrow` 各注册一次残骸 |
| 再次命中已甩履带 | 支持块保留，无重复履带残骸，无物品掉落 |
| 存档 | 真实 MC `CompoundTag` 保存/恢复受损板及展开中的原生链条状态 |
| 巨型履带 | 真实 `GiantArmor` 向主块边界传递原生伤害量、正确 HE/HEAT 标志及 VS 本地点；未模拟完整巨型运动学 |
| HE 波及、表面保护、缺失 BE | HE 邻接履带不扣血，保护格不受损，缺失 BE 不退回删方块 |
| HEAT、ERA、格栅和普通块 | 后续选中履带受损；ERA/格栅仍截断；普通铁块最多拆 4 格/24 抗性，黑曜石不拆 |
| VS 坐标 | 世界命中点转换后，与直接调用原生本地点产生完全相同的受损板；对照点能区分错误的中心回退 |
| 旧 CBC 和爆炸行为 | CBC HE 仍免疫；AP 仍损伤；CBC 对已断履带的下一击原规则保留；真实爆炸过滤器仍剔除履带 |
| 核心命中回调 | 原点一次、后续实际选中格一次；未选中格/ERA 后方/空气爆炸/假世界无越界回调 |

甩出的链条不包含原生 `TrackUnwind.GAP` 对应的断口板。测试按原生 `ringPlate` 映射逐板核对剩余板耐久，没有错误地要求已被移除的断口板出现在残骸中。

### 明确的测试边界

真实 Minecraft 几何、`BlockPos`、`Vec3`、`BlockHitResult` 和 NBT 来自实际 1.20.1 jar。世界方块/BE 查询、注册表、Create 基类提供的轮子状态、VS 刚体位姿、平地高度、效果发射和残骸实体注册是确定性边界。完整生产履带 BE 决定何时扣血、变成 `BROKEN`/`OFF`、保存状态和注册残骸；测试没有代替它作这些决定。

本套件未运行游戏、VS 力求解器、实体网络同步、客户端渲染/音效，也不声称验证真实弹道视觉、地形全场景或残骸实体自身的游戏 tick。巨型履带只覆盖真实适配器到主块入口，巨型主块内部受损/运动仍由原代码负责。

## 旧源码负对照

将本次三个生产文件替换为已校验的基线原文，保持全部测试、其余原生履带代码及边界相同：

```sh
python tools/ai/rpg_track_damage_20261213/check.py \
  --baseline-dir /path/to/pinned/originals
```

`pinned/originals` 下保留 `bread/rpg/...` 和 `vehicle/wheel/...` 相对路径。会话原文位置及每份 Git blob/SHA-256 在 `evidence/downloaded-baseline.json`。

旧代码编译成功，**17/23 场景失败、6 个既有规则场景通过**。失败直接观测到 RPG 删除普通履带格（HE 还删除邻接履带）、高抗性履带完全不受原生损伤、缺失主块保护失效、巨型入口未调用，以及新增关键部位回调缺失。ERA、格栅、表面保护、普通拆块预算、既有 HEAT 和 CBC/爆炸规则对照仍通过。

## 真实 Minecraft / Forge API 编译

```sh
python tools/ai/rpg_track_damage_20261213/compile_api.py
```

三份修改文件及 `BreadRpgCell`、`WheelKind` 编译通过。使用真实 Minecraft 1.20.1、Forge 47.2 API 和 JDK 17；**没有生成任何 Minecraft/Forge 替代类**。未提供的项目兄弟类型是声明边界，`javax.annotation.Nullable` 仅为注解元数据。兄弟源签名的钉定原文清单见 `evidence/api-sibling-sources.json`。

此结果检查源代码的引擎接口兼容性；不等同于完整 ForgeGradle、reobf、seal、模组装载或游戏实测。

## 证据

- `evidence/result.json`：正向套件、生产源码/边界哈希、编译与运行结果。
- `evidence/baseline.json`：三个文件替换为原文的负对照。
- `evidence/api-result.json`：真实 API 编译、所有依赖 jar 哈希、生产源码哈希。
- `evidence/downloaded-baseline.json`：来自固定基线的原始源码 Git blob/SHA-256 清单，不把这些只读依赖当作生产修改。
- `evidence/api-sibling-sources.json`：为验证接口而读取的兄弟源码，未混入当前工作树。
- `evidence/production.patch`：仅本任务三份生产文件相对原文的补丁。

本任务没有提交或推送 git，也没有修改其他代理负责的 RPG 碰撞、终止、ERA、死亡或炮塔文件。
