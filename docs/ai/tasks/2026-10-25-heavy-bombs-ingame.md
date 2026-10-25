# FAB-3000 / FAB-9000 / GBU-57 接入游戏

- owner：Claude（会话 determined-merkle-30c4cf）；分支 `feat/heavy-bombs-ingame-20261025`，基于 `integrate/all-prs-20261025` + 合入 `art/heavy-bombs-20261025`（GPT 模型，84c23791）。
- 用户 10-25：填数值和重量接进游戏；爆炸流程用本模组钻地弹的等比放大版；做 3D 演示。只上 GitHub，不部署。
- 范围：新包 `munitions/heavy/`（+`client/`），`EarthPenetratorOps`（起爆转交 + `hurtLiving` 可调参数）、`RackBlock.use`（装弹钩子）、`RadarAddonMod`（注册一行）；资源与 `tools/ai/test_heavy_bombs.py`。

## 设计
- 挂架：沿用 `radaraddon:rack`。手持弹右键空挂架 → `fab3000_rack`/`fab9000_rack`/`gbu57_rack`（方块模型就是原挂架，弹体由 BER 画 GPT 的 SamModels 网格）；红石投放后回到空挂架，挂架 Forge 数据（调俯仰/PGM 目标）原样保留。
- 弹体：一个实体 `radaraddon:heavy_bomb`（同步弹种），飞行/钻穿完全走钻地弹：`BombAero`、`EarthPenetratorOps.tick/onBlockHit/onStuck`；铁当量预算按弹种。GBU-57 在第一格入土前用钻地弹的激光/MITL/坐标导引，FAB 自由落体。
- 起爆（`HeavyBombOps`）：钻地弹同一套（自船保护、`beginTerminal`、AI 质量/船冲量 `sphereBlast`、人员伤害遮挡衰减），威力/伤害/半径乘 `s=∛(装药/306)`。破坏服务单事件上限 p40，所以中心 p40 + 外圈 n 发子事件（各自 UUID、无 source，逐格保护照旧），外圈距离 `d=(32s−p外)/3`（坑半径≈p/3 石头）。每发都有绝对破坏区（5.5）。
- 重量：VS 质量数据包 `data/radaraddon/vs_mass/heavy_bombs.json`，装弹挂架 = 弹重 + 100 kg。

| 弹种 | 全重 kg | 装药 kg | s | 威力 | 破坏事件 | 外圈 d | 钻穿（铁当量） | 伤害/半径 |
|---|---|---|---|---|---|---|---|---|
| 钻地弹（原） | — | 306 | 1 | 32 | p32 | — | 7 | 140 / 28 m |
| FAB-3000 M54 | 3,067 | 1,387 | 1.655 | 53.0 | p40 + 4×p32 | 7.0 | 2 | 232 / 46 m |
| FAB-9000 M54 | 9,407 | 4,297 | 2.413 | 77.2 | p40 + 6×p40 | 12.4 | 3 | 338 / 68 m |
| GBU-57A/B | 13,608 | 2,404 | 1.988 | 63.6 | p40 + 5×p36 | 9.2 | 14 | 278 / 56 m |

## 验证
- `python tools/ai/test_heavy_bombs.py` PASS 87：GPT `_loaded` 网格里的挂架部分按 BER 变换换算后与原 `gua_jia_` 模型像素范围一致（三款），弹体长度、弹头朝向、投放出生点 = 画出的弹体中心；倍率/外圈覆盖；资源、VS 质量、语言、实体标签齐全。
- `compileJava` + `reobfJar --offline` + `sealCores` 成功（`build/abs/build-hb.log`），f/r/p.dat 在、Work 类不在；jar 67,212,792 字节，SHA256 `fb5e0978…f253`。
- 3D 演示：https://claude.ai/artifact/EXCyDdSEht7DUtnpuNEnxw（源 `art/heavy_bombs/range_demo.template.html`，GLB 以 base64 注入）。本地浏览器跑过 FAB-9000 投放：无控制台错误，钻穿、中心+外圈起爆、弹坑与掩体剖面正常。演示坑形是近似，不是游戏结算。

## 运行待验 / 已知缺口
- 未进游戏：朝向、贴图、BER 视距、投放不跳、红石投放、VS 船上投放与挂架质量、外圈子爆的服务排队时长（同区域任务串行，FAB-9000 共 7 个 p40/p36 级任务，坑会分几秒长出来）、MSPT。
- 激光吊舱/FCR 自动投放不认这三种挂架（`LaserPodRackScan` 是共享文件，未改）；扳手微调不对它们开放。目前只能红石投放。
  - → 已由 [HB-2](2026-10-25-hb2-heavy-bombs-hud-side-zone.md) 接入（雷达 HUD / FCR / 吊舱 / 扳手；GBU-57 按 kind 6、FAB 按 kind 23，不升协议），并补上 BombAero 阻力。
- 无合成配方（创造栏“重型航弹”可取）；无逻辑弹远距续飞适配（远离玩家区块卸载时不会续算）。
