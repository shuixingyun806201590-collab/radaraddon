# TAOV AI 敌人蓝图打进 jar（技术说明 / Grok 操作手册）

目的：AI 敌人蓝图随本模组 jar 发布，玩家**不用**在整合包 `ai_schematics/` 文件夹放任何文件。

## 原理（一句话一层）
- TAOV 在开服或 `/cai reload-schematics` 时加载 AI 蓝图。本机 TAOV 0.7.21 除磁盘目录外也原生加载数据资源；其他版本需分别核对。
- 本模组 Mixin `mixin/taov/MixinAIServerSchematics` 在它读完后调用 `deadlystrike/DsBundledAiSchematics.inject`，把 jar 内蓝图塞进同一张表。
- jar 内蓝图在 `src/main/resources/data/radaraddon/ai_schematics/`，清单是同目录 `index.txt`（一行一个文件名，`#` 注释）。
- 生成池（自然刷新/AI 刷怪笼用）在 `src/main/resources/data/radaraddon/ai_vehicles/bundled.json`，TAOV 当数据包读。
- **磁盘优先**：玩家文件夹里已有同键（namespace:name）蓝图时，jar 版本跳过（日志 `skipExisting`）。所以想让 jar 版本生效，测试实例里不能留同键文件。
- 构建时 `checkAiSchematicIndex`（processResources 前）校验 `index.txt` 与目录里的 `.nbt` 一一对应，不一致直接构建失败——防止蓝图被静默漏打。
- 预览（DS 库 / 思索课程 3D）也会退到 jar 内蓝图，不再要求文件夹。

## 蓝图从哪来
只接受 **TAOV AI 蓝图原格式**：gzip NBT，根含 `schematicsKey{namespace,name}` 与 `schematicsContent{block_data,…}`。
就是在游戏里用 TAOV/本模组 AI 编辑流程保存后，出现在实例 `ai_schematics/` 下的 `<namespace>-<name>.nbt`。
`.radarship`、`.dsai`、`ds-ai-v2/blobs/*.bin` **不是**这个格式，工具会拒收。

## 一键同步本机整合包（用户 10-19：别人装 jar 就能直接用）
在源码仓库根目录运行，`--game` 指向用户在用的整合包实例目录（含 `ai_schematics/` 与 `saves/`）：
```
python tools/ai/jar_ai_blueprint.py sync --game "<实例目录>" --world "<训练用的存档名>" --dry-run   # 先看会改什么
python tools/ai/jar_ai_blueprint.py sync --game "<实例目录>" --world "<训练用的存档名>"
```
- jar 里已有的蓝图（`index.txt` 所列）按实例文件夹同名文件更新（字节不同才写），输出新旧 SHA-256 前 8 位。
- 文件夹里其余非 `taov_core` 蓝图只列出；确认是我们的机型后用 `--add <文件名>`（或 `--all`）加入，船用 `--ship <名称>`。新增行 `weight=0`。
- 训练出的 ACM 难度档：存档 `radaraddon/acm/train-current.tiers.json`（训练自动导出的冠军），没有则 `tiers.json`，复制为 jar 内 `data/radaraddon/acm/tiers.json`（`AcmTierFiles` 在没有存档档案时读它）。不给 `--world` 时取所有存档里最新的一份。
- 之后照下面第 2–5 步检查、提交、打包。提交说明写同步了哪些文件及指纹。

## Grok 操作步骤
在源码仓库根目录（Windows 是 `D:/5`）、自己的工作分支上：

1. 拿到用户给的 `.nbt`（或从实例 `ai_schematics/` 复制），加入 jar：
   ```
   python tools/ai/jar_ai_blueprint.py add "<路径>/default-foo.nbt" --type aircraft --strength 80 --weight 0
   ```
   - `--type aircraft|ship`：飞机还是船（决定生成池 vehicleType）。
   - `--weight`：0 = 不自然刷新，只供 `/cai spawn`、竞技场、编制调用；>0 才进随机刷新，需用户明确要求。
   - `--strength` / `--distance` / `--profession`：生成池参数，默认 80 / 400 / `taov_core:normal`。
   - 想避免和玩家文件夹里同名蓝图冲突，用 `--namespace radaraddon --name foo`（会改写 NBT 内的键，方块数据不动）。命名空间不能含 `-`。
   - 已有同名要覆盖时加 `--replace`；不要生成池行加 `--no-pool`。
2. 检查：`python tools/ai/jar_ai_blueprint.py check`（必须 PASS；WARN 可读一下）。`list` 看全部。
3. 回归：`python tools/ai/test_jar_ai_blueprint.py`（必须 PASS）。
4. 提交三样：新 `.nbt`、`index.txt`、`bundled.json`。提交说明写清键名、类型、weight。
5. 打包：照 `AGENTS_DEV_ENV.md` 跑 `reobfJar --offline`（含 sealCores）。构建日志应有 `jar AI 蓝图 N 份`。
   - 验 jar：`unzip -l build/libs/early-warning-*.jar | grep ai_schematics`（或 7z/jar tf），新文件和 index.txt 都在。
   - sealCores 只加密三个内核类，不碰 `.nbt`；它失败与本功能无关，按环境说明处理。
6. 运行验证（隔离/复制实例，不碰三个整合包）：
   - 先把实例 `ai_schematics/` 里同键的文件移走（否则磁盘优先，测不到 jar 版）。
   - 开服检查资源加载和 `[radaraddon] bundled AI schematics added=N skipExisting=M`。TAOV 0.7.21 可能已原生加载 jar 资源，此时 `added=0 skipExisting=10` 正常；不能仅要求 N=10。
   - 空 AI 池先 `/cai join <namespace> <name>`，再 `/cai spawn <namespace> <name> ~ ~20 ~40`（TAOV 0.7.21 要求坐标）。确认实际船体和 AI 网络，不能只看命令返回值；DS 库预览另外验证。
   - 报告分：编译通过 / 运行已验 / 运行待验。
7. 部署照常：合入 `integrate-*` 后由 Grok 4.6 从 integrate 部署。部署后玩家实例**不需要**任何 `ai_schematics` 文件。

移除：`python tools/ai/jar_ai_blueprint.py remove default-foo`（文件、清单、生成池行一起删；`--keep-pool` 保留池行）。

## 已知事项
- [2026-10-16 本机交接结果](tasks/2026-10-16-jar-ai-blueprints-local.md)：编译封存和隔离运行证据；用户已要求停止后续测试，仅上传 GitHub。
- `default-rseji-AGM.nbt` 内部键是 `default:rsAGM`（文件名与键不一致，`check` 会 WARN）。生成池行 `default:rseji-AGM` 只有玩家文件夹自带该键才生效。
  旧文件按约定不改；要修就由用户决定：`add` 一份 `--name rseji-AGM --replace` 改写键。
  2026-10-24 起 `DsBundledAiSchematics.inject` 对内部键与文件名不一致的文件另按文件名登记一份（FOX2-2/FOX3-2 配对除外），`default:rseji-AGM` 与 `default:rsAGM` 都可用。原因：战役直升机 `HELI_BLUEPRINT=default:rseji-AGM` 找得到池行却没有蓝图，TAOV 生成到一半 "Failed to repair … Abort spawn"，把池里一格的 blank 空壳当成飞机全推力推走（日志 `excessive force … mass 100 kg`），其 AI 假玩家一路生成区块，TPS 1 后内存崩溃。战役生成前另查 `TaovAiBridge.schematicMissing`，缺蓝图走回退机型；失败生成若仍返回船号则删掉。
- TAOV 不在本仓库编译依赖里可见源码；格式结论来自现有 10 份内置蓝图与 `DsBundledAiSchematics` 的反序列化调用（`SchematicKey/AISchematic.deserialize`）。
- 蓝图是纯资源，不改 Registry ID / SavedData；不涉及网络协议。
- 机体朝向约定（2026-10-24 由 noxes/il-28/rseji 归纳）：机身沿 Z、机头 +Z；ai_flight/ai_air/ai_weapon 与推进 jet 朝南（朝机头），ai_manager/ai_schematic 朝北。
  不合约定的蓝图会侧飞（ch53 原沿 X、jet 朝北）。`python tools/ai/rotate_ai_blueprint.py IN OUT [--face 方块=朝向]` 顺时针转 90°（方块、方块实体坐标、KineticPos、
  facing/axis、copycat 半层/台阶正负侧及多态材质随之转），四次旋转逐字节还原。转好的 ch53 另存为新键 `default:ch53-2`（`default-ch53-2.nbt`，jet 朝南，
  ai_schematic 方块内名同改；用户 10-24：新名字免得实例文件夹里的旧 ch53 盖过 jar），原 `default-ch53.nbt` 保持不变；战役运输机用 ch53-2，缺时退回 ch53。
- `default:FV-80`（用户 10-25 提供的王牌战斗机，weight 0 不自然刷新）：核对通过——机身沿 Z（Z -17..8、X -4..4），机头 +Z；ai_flight/ai_air/ai_weapon 与 6 台推进 jet 朝南，6 台升力 jet 朝上，jet_rudder 在尾部朝北，ai_manager/ai_schematic 朝北；机炮 (2,1,-4) 链接弹药箱 (0,1,-6)（偏移 -2,0,-2），弹药箱空由王牌飞控补弹。战役据点第 5 波的王牌与 `/cai spawn default FV-80` 召唤的都由 `AcePilot` 飞特技机动。
- `default:jh17`（用户 10-25 提供的对地攻击机，weight 0 不自然刷新）：核对通过——机身沿 Z（Z -13..14、X -9..9），机头 +Z；ai_flight/ai_air/ai_weapon 与推进 jet 朝南，jet_rudder 朝北，ai_manager/ai_schematic 朝北；挂架、火箭巢、干扰弹发射器为装饰；6 个 ControlCraft 舵面从用户 `JF-17_Block2.vschem` 提取到 `ai_contraptions/default-jh17.nbt`（网格→TAOV (0,3,0)，实体→网格 (1,1,1)）。生成后由对地攻击 AI（[GA-1](tasks/2026-10-25-ga1-ground-attack-ai.md)，`GaRoster.DEFAULT_BLUEPRINTS`）驾驶，虚空 AGM/火箭弹/机炮。
- `default:jh17-s25`（用户 10-25 要的 S-25O 变体，weight 0）：`default-jh17.nbt` 改键复制（ai_schematic 方块内名也改为 jh17-s25），舵面文件同 jh17；对地攻击 AI 按蓝图名换 S-25O 挂载（每轮 4 发）。生成：`/cai spawn default jh17-s25 …`。
- `default:jh17-jdam` / `default:noxes-jdam`（用户 10-25 要的 JDAM 抛投型，weight 0）：jh17（含 6 片舵面）/ noxes 机体改键复制（ai_schematic 内名同改）；对地攻击 AI 按蓝图名换 JDAM 抛投飞法（[GA-1](tasks/2026-10-25-ga1-ground-attack-ai.md) 第 7 轮）。名字不含 il-28jdam，不会被 `DsBomberAirframe` 当轰炸机。
- `default:jh17-bomb` / `default:noxes-bomb`（用户 10-25 要的低空通场高阻炸弹型，weight 0）：jh17（含 6 片舵面）/ noxes 机体改键复制（ai_schematic 内名同改）；对地攻击 AI 按蓝图名换 80 m 通场投 6 颗高阻弹 + 加速音爆（[GA-1](tasks/2026-10-25-ga1-ground-attack-ai.md) 第 9 轮）。名字不含 il-28 / bomber，不会被 `DsBomberAirframe` 当轰炸机。
- `default:jh17-cbu`（用户 11-05 要的集束轰炸型，weight 0，主要给电台队友机用）：`default-jh17-bomb.nbt` 改键复制（ai_schematic 内名同改，舵面同 jh17）；对地攻击 AI 按蓝图名飞 jh17-bomb 的 80 m 低空通场，投 8 枚 500kg 集束罐成约 160 m 一字（[GA-8](tasks/2026-11-05-ga8-jh17-cbu.md)）；电台/对讲机"队友机"第 5 种。
- `default:jh17-nuke`（用户 10-25 要的核弹过肩抛投型，一发，weight 0）：jh17（含 6 片舵面）改键复制（ai_schematic 内名同改）；对地攻击 AI 按蓝图名换过肩抛投飞法，投完撤离后删除（[GA-1](tasks/2026-10-25-ga1-ground-attack-ai.md) 第 10 轮）；`/radar_ai strike nuke <ship> x y z` 改打固定点（战役节点接口 `GaDriver.nukeAt`）。
- `default:rseji-aa` / `default:rseji-rk`（用户 10-25 要的直升机型号，weight 0）：`default-rseji.nbt` 改键复制（ai_schematic 内名同改），机体不变；攻击直升机 AI（[HA-1](tasks/2026-10-25-ha1-attack-helicopter-ai.md)）按蓝图名给近距空空导弹 4 发 / 火箭巢（玩家优先）。rseji、rsAGM 自 HA-1 起也默认由攻击直升机 AI 运动学驾驶（`/radar_ai heli off all` 交还旧 AI）。
