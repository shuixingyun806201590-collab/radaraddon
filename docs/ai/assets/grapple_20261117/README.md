# GRP-1 钩锁炮美术迭代（2026-11-17）

六版预览与用户意见，按顺序：

| 版 | 图 | 用户意见 |
|---|---|---|
| v1 | [每节一圈箍、炮闩五层](v1_collars.png) | 感觉分成太多段了 |
| v2 | [方块炮闩 + 木色绞盘](v2_box_drum.png) | 一坨 很难看 |
| v3 | [光滑八角管](v3_plain_round.png) | 不行，看美术建模卡或面包军火库的参考 |
| v4 | [面包机炮画法](v4_bread_modern.png) | 感觉太现代化了 |
| v5 | [铸铁 + 黄铜，车钟拉杆](v5_iron_brass.png) | 配色不要金色 换成冷灰色系；冷灰后：还是很简陋 |
| v6 | [冷灰，八角炮管 + 钢丝绳，绞盘盖摇把，尾钮铭牌](v6_cool_grey.png) | 贴图模型有点问题 整体没问题了 |

v6 之后的细节修正与实机截图见任务卡 `docs/ai/tasks/2026-11-17-grp1-grapple-cannon.md` §6。经验见[共用建模卡](../../reference/munition-modeling.md)末节。生成：`python tools/ai/gen_grapple_art.py`（`--preview-only --out DIR` 不写模组），对照页 `tools/ai/build_grapple_preview.py`。浏览器预览，不是游戏渲染。
