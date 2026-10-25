# HB-2 重型航弹接入机载雷达 HUD + 支线战区炸了没反应

> 第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；javac 语法检查 + 全量 tools/ai 对照；接线待 Grok 全量编译；运行待验）
- 来源：用户 10-25 "新做的3000 9000的航弹没有适配进机载雷达hud里面"；拍板“不升协议”；"这个支线任务是怎么完成的 我炸了没反应"（截图：支线·摧毁轰炸战区，战区 1 0.1 km）
- 执行：Claude（本会话）；审查：Claude Fable / 最高
- 基线：`feat/arm-seeker@31f69d83` → `integrate-20261014`；前置卡 [HB-1](2026-10-25-heavy-bombs-ingame.md)
- 部署：Grok 4.6；**协议不变（364）**、存档键/Registry 不变；战役快照只加可选键 `side[].hp`

## 1 根因
- 机上所有系统（雷达 HUD 挂点栏、FCR、激光吊舱、CCRP、扳手、装填计时）都靠 `LaserPodRackScan.classify` 认挂架，它对 `HeavyBombRackBlock` 返回 null；`fire` / `fireDirect` 也没有分支。
- `BombAero` 没给 `HeavyBombEntity` 阻力档（HB-1 注释说有，实际没生效）；`MissileGuidanceSystem` GPS 跳过、`ShipAimContact.isArmorPiercing`、`LaserSpotGuidance.isLaserCapable` 按类名只认 earthpenetrator。
- 支线战区：`StrikeZoneOps.nearestZone` 在独立打击战区关闭（默认 `EN` 缺省 = 关）时对**所有**战区返回 null，`applyExplosion` / `noteWeapon` 里“战役战区不受开关影响”的判断永远走不到 → 战役战区（支线、打击节点）不吃任何爆炸。战区 HP 只有 50、每发 ≥4 才算，开关开着时几发就毁。

## 2 做法
- 不新增种类：GBU-57 → kind 6（钻地弹：GPS / 吊舱照射激光，HUD 标 PEN），FAB-3000/9000 → kind 23（航空炸弹：不需锁定、CCRP，HUD 标 BOMB）；投放 `HeavyBombDrop.execute`（与红石同一路）。
- `BombAero.drag` LOW、`guided` 仅 GBU-57；三处类名补 `heavybombentity`（激光只认 GBU-57）。
- `nearestZone` 关着时只跳过非战役战区；`campaignZoneHp` → 快照 `side[].hp` → 支线卡每个战区显示剩余 %。
- 扳手微调本来就按位置存在 `RackTuneStorage`，投后不丢；只更正 `HeavyBombDrop.emptyRack` 的错误注释。

- 追加（用户 10-25）：据点波次 20 分钟 → 12 分钟（`CampaignSiege.waveTicks`；半程运输机随之 6 分钟；进行中的波次读档后被夹到 12 分钟）。

## 4 验收（不许删改）
1. 飞机挂 FAB-3000 / FAB-9000 / GBU-57：机载雷达 HUD 挂点栏出现（BOMB / PEN），逗号 / N 能选中，X 能投。
2. FAB 不需锁定，CCRP 提示可用；GBU-57 能按 GPS 点或吊舱激光命中；激光吊舱选中 GBU-57 能投。
3. 独立打击战区关着时（默认），支线“摧毁轰炸战区”：在战区圈内投弹，卡片上该战区 % 下降，归零后打勾，全部打掉支线完成。
4. 战役打击节点同样能被炸掉。

## 7 风险
- FAB 在 HUD 上与普通航弹同标 BOMB、GBU-57 同钻地弹 PEN（不升协议的代价）。
- CCRP 不分弹种阻力（`BombReleaseSolver` 原样），重弹落点可能略近。
- 战区内方块受保护（原设计），投弹看不到弹坑；以 % 为准。
