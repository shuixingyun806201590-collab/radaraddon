# Radar Probe（纯服务端探针，PR-1；1.1.0 起含 HF-1 热补丁；1.1.1 修 TAOV 识别 taov_core、加 CIWS_KILLED；1.1.2 加 HF-2 失导防空弹自毁热补丁；1.1.3 加 fuze_watch 近炸观察；1.1.4 修 shipsNear 永远为空（TAOV 血量没采到）、命中瞬间的分类；1.1.5 修 TAOV 血条读取并记本模组扣血账；1.1.6 近炸观察加红外导引头状态、全程 aim_watch；1.1.7 延迟 1～2 tick 写 end（同 tick 起爆不再漏记）、CAMPAIGN_TRANSFER、campaign_shot 跟踪战役逻辑弹）

独立小 mod，**只装在服务端**（客户端不用装也能进）。它只记录、不改任何游戏行为，用来查"投射物到了没效果 / 事件被取消 / 伤害为 0 / AI 不掉血"。

## 构建（Windows 主机，和主工程同一套 Forge 缓存，离线）
```
cd D:\5
.\gradlew.bat -p tools\probe\radarprobe reobfJar --offline
```
产物：`tools/probe/radarprobe/build/libs/radar-probe-1.1.7.jar` → 放进**服务端** `mods/`。不需要 sealCores，不进 Early Warning 主 jar，不改任何协议。

## 输出
- `<服务端目录>/radar/probe-<启动时间>.jsonl`，一行一个事件；超过 64 MB 自动换文件（最多 8 个）。写盘在后台线程，tick 里只排队。
- `<服务端目录>/radar/probe.properties`：首次启动自动生成。可改 `enabled`、`namespaces`（默认 radaraddon,createbigcannons,taov,taov_core,cbcmoreshells,cbc_nukes）、`allProjectiles`、`trackEvery`、`nearRadius`、`hpAfterTicks`、`tapLog`。改完重启服务端。
- 命令（OP 2 级）：`/radarprobe status`；`/radarprobe mark 现在打AI飞机`——在文件里留一个时间标记，方便对照。

## fuze_watch 近炸观察（1.1.3）
有 VS 目标船的弹（`target_ship` / `ai_target_ship` / 红外引信船 / 红外提示船），进入目标船世界框 `fuzeWatchRadius`（默认 64）格内后：
- 每 tick 记录到目标框的距离；两 tick 之间的航段按船体坐标系扫掠，避免一 tick 飞 10～15 格时漏掉最近点；
- 离船 24 格内另记到真实船体的距离（用本模组的 ShipHullRange）。
弹被移除时写一行 `fuze_watch`：最近距离及出现时间、起爆时间和起爆点离船多远、最后 30 tick 的样本，以及分类：
- `NEVER_CLOSE`：没进 24 格；
- `PASS_NO_BURST`：擦过 12 格内却没炸；
- `BURST_AFTER_PASS`：过了最近点、离开后才炸；
- `BURST_FAR`：起爆点离船超过 8 格；
- `BURST_OFF_HULL`：在船框内或贴着船框起爆，但离真实船体方块超过 8 格；
- `BURST_CLOSE`：在船体附近起爆。
只记录，不改弹；开关 `fuzeWatch`。

1.1.6 的新增内容：
- **红外弹目标优先取导引头当前在追的船**：目标取自 `radaraddon_irs_key` 里的 `ship:N`，没有时才用发射时的提示船。
- **每个样本附导引头状态**（`seeker` 字段），每行为 `[age, out, 引信船, key, 引信最近距离]`：
  - `out`：0 搜索 / 1 跟踪 / 2 记忆 / 3 丢失；
  - `key`：`ship:N` 船，`flare:N` 热焰弹，`ent:` 生物，`sun` 太阳。
- **`fuze_watch` 行新增字段**：`seekerKeys`（追过的热源）、`decoyTicks`（被诱饵牵走的 tick 数）、`cueShip`（发射提示船）。
- **`aim_watch`（全程）**：凡是有过目标的弹，消失时写一行：
  - 发射时离目标多远、全程最近多近、什么时候；
  - 目标丢失 / 重新获得的时刻、导引关闭的时刻；
  - 目标点被清成 y=-64 的时刻和坐标。
  - 分类：
    - `REACHED`：进 8 格；
    - `TARGET_POINT_RESET`：目标点被清空；
    - `TARGET_LOST`：丢了目标没再找回；
    - `NEVER_CLOSED`：全程没飞近；
    - `NEAR_MISS`：24 格内擦过；
    - `MISSED`：其他。

## 1.1.7
- **`end` 行延迟 2 tick 写**：本模组常常先删掉导弹、同一 tick 再起爆（`radar_blew=1b`），以前这种起爆漏记，被当成 SILENT_END / PASS_NO_BURST。
- **`CAMPAIGN_TRANSFER`**：打战役虚拟单位的导弹被 `CampaignCombat.adopt` 接管成逻辑弹，实体本身被删掉。不再记成"无声消失"。
- **`campaign_shot`**：每 tick 跟踪 `CampaignCombat.shots`，逻辑弹结束时写一行：离目标单位的发射时距离、最近距离、结束距离，以及目标单位血量的前后变化。结果分类：
  - `HIT`：目标单位血量下降，或已被摧毁；
  - `NEAR`：进 20 格；
  - `TARGET_GONE`：目标单位没了；
  - `BLIND`：失去制导；
  - `MISSED_PASS`：过头；
  - `NEVER_CLOSED`：全程没飞近；
  - `GONE`：其他。
  开关 `campaignWatch`。
- **AI 血量读取**：VS 的 `getLoadedShips().getById` 找不到船时，改用本模组的 `VsPhysics.shipById`。

## HF-2 热补丁（1.1.2）：失导舰载红外防空弹自毁
主 jar 还没有 SL-1（`fix/sam-lost-guidance`）时，Mixin 注入到 `AntiairmissiletrailProcedure.execute` 的开头，读取上一 tick 导引头存下的状态 `radaraddon_irs_out`（TRACK/MEMORY 算有制导）：
- 从没锁上的弹 40 tick 后，锁丢的弹 20 tick 后，调用本模组原来的爆炸过程自毁，记 `hotfix_ir_blind`；
- 双模弹、哑弹、自由落体的弹不处理；
- 主 jar 已经带 SL-1 时自动关闭，不会叠加。
开关是 `hotfixIrSamBlind`。雷达同步刷屏要改客户端，探针不处理。

## HF-1 热补丁（1.1.0）
服务端还跑没有 WP-1 修复的 Early Warning 时，探针在运行时给 `BlastWorldPoint.worldOrNull` 打补丁：爆点不在被点名那艘船的船坞盒内（世界坐标点被世界盒兜底误认成船）就原样返回，防空弹空爆不再被甩到 2.7e7 格外。每次拦下写 `hotfix_blast_point` 行；`/radarprobe status` 显示 checked/caught。`probe.properties` 里 `hotfixBlastPoint=false` 可关（重启生效）。Early Warning 部署了 WP-1 后补丁不再触发（无害），可以关掉。只改这一个方法，别的都不动；Mixin 是 `required=false`，没有 Early Warning 时什么也不织。

## 每发弹记录什么
| ev | 含义 |
|---|---|
| `spawn` / `rejoin` | 生成（或从区块重新载入）：类型、位置、速度、所在船 |
| `launch_ship` | 发射船记录变化（含 late 标志） |
| `track` | 每 `trackEvery` tick 一次位置/速度/目标船 |
| `impact` | 命中：方块/实体、所在 VS 船、是否 TAOV AI、**是否被取消、被谁取消**（`a_listener` = 某个监听者在中途取消） |
| `terminal_flag` | 本模组 `beginTerminal` 盖章的那一 tick |
| `explosion_start` | 爆炸开始事件：**是否被取消**、爆心所在船、附近船与其 TAOV 血条 |
| `detonate` | 爆炸实际拆块数 / 波及实体数 |
| `hurt` / `damage_final` | 附近爆炸或本弹造成的伤害（是否被取消、最终数值） |
| `taov_hp` | 命中前与 `hpAfterTicks` 后的 TAOV 血条（看"扣没扣血"）；1.1.5 起同时记本模组扣血账 `ewDebitBefore/After` 与血条总量 `ewSpan`（扣血占比 = 账的增量 ÷ ewSpan） |
| `taov_hp_diag` | 读不到 TAOV 血条的原因，每种原因写一次 |
| `end` | 移除：原因（DISCARDED/KILLED/UNLOADED…）、**结论 verdict**、命中/爆炸计数、本模组 NBT 标记 |
| `log` | Early Warning 自己的诊断行（`[terminal]`、`[weapon-destruction]`、`[fleet-burst]`、`ai-combat-mass`…），按时间混排 |

verdict：`BURST` 起爆且见到效果；`BURST_EW_SERVICE` 本模组爆炸（拆块由它自己的破坏服务结算，看 `log` 里的 `[weapon-destruction] … ->`）；`BURST_NO_EFFECT_SEEN` 起爆但没见拆块/受伤；`START_CANCELLED` 爆炸被取消；`TERMINAL_NO_START` 进了终端但没发爆炸事件；`IMPACTS_IGNORED` 命中全被忽略；`IMPACT_NO_BURST` 命中了但没爆；`SILENT_END` 什么都没发生就被删；`CIWS_KILLED` 带本模组近防命中计数 `radar_ciws_hits` 后未起爆就消失（被近防打掉）；`KILLED` 被击落；`UNLOADED` 区块卸载。

## 分析
把文件发回来，或自己跑：`python tools/ai/probe_summary.py radar/probe-xxxx.jsonl`。

## 已知局限
- CBC 自己的碰撞/爆炸未必走 Forge 的 ProjectileImpactEvent / ExplosionEvent；CBC 炮弹至少有 spawn/track/end，爆炸靠 `log` 行和 `taov_hp` 补。
- 本模组的破坏服务拆块不走原版 Detonate 列表，拆块结果看 `log` 里的 `[weapon-destruction] blast … -> 结论`。
