# UI-001 I 键挂架导引头小窗（SKR 角窗）

> 给实现者：第 3 段是用户选定的视觉规格，照着画；迭代时每轮只改 1–3 处，写进第 4 段。
> 一轮就被用户认可 +10；改动越界（碰到第 3 段"不许改"或非本卡文件）按返工 −5。

- 设计：Claude Opus 5.5 / 高｜实现与迭代：Grok 4.7 / xhigh｜拍板：用户｜代码审查：Claude Opus 5.5 / 高（成品后一次）
- 基线：`integrate-20261014@b1008b4`｜分支名：`ui001-skr-tile`｜状态：已定稿；首版 `09c7af8` 已合入整合线（用户 2026-10-15 要求），迭代继续
- 部署：迭代期可本机试玩；正式部署只走整合线（Grok 4.6）
- 相关技术卡：已查，无
- 只许改：`client/eo/RackSeekerTile.java` 的 `draw`/`onRenderGui`，`client/eo/EoTgpHud.java`（只许新增画图小方法）；新增纯函数类可以
- 不许碰：`onClientTick` 的控制/锁定/开火逻辑、`RackSeekerMath`、任何网络包、`MissileChaseFeedCapture`

## 1 用户不满意什么 / 想要什么
用户：吊舱"I 键能改导引头的那个 GUI，实现和美术都不满意"。看完三套方案后："主要是 A，加点 B 的信息（武器型号、模式、数量，导引头指向，距离）"。

## 2 方案
效果图画布：https://claude.ai/artifact/Xr6C4BzD2QFNWZPnjTzVDN（私有，需用户分享给实现者或截图转交）
- A Maverick 电视画面（选为底子）｜B 多功能显示器页（取信息）｜C 圆形视场（未选）
- **定稿草案 "A + B 信息"**：画布最上方那张，即本卡第 3 段。
- **定稿效果图 PNG（实现者看这张）**：[skr-tile-final.png](../designs/ui001/skr-tile-final.png)（仓库路径 `docs/ai/designs/ui001/skr-tile-final.png`，`docs-agent-workflow` 分支）

## 3 视觉规格（用户 2026-10-15 确认，已写死）
**位置尺寸**：沿用现有 `size = min(112, h/3)`、右上 `x = w - size - 10, y = 46`（GUI 缩放像素）。画面外**不再**画上方 `SKR <名>` 行和下方两行字——信息全进画面四角。
**颜色**：符号白 `EoTgpHud.SYM`；次要白 `SYM_DIM`；橙 `EoTgpHud.CAUTION`。文字一律用 `EoTgpHud.text`（带黑描边）。反白 = 白底 `SYM` 实心 + 黑字 `0xFF111111`。
**画面**：`MissileChaseFeedCapture.poseFrame()` 有画面就满幅贴图（现有 blit 不变）；没画面填 `0xC0060B0D` 并居中 `NO VIDEO`（`SYM_DIM`）。
**中心十字线**：四段，中心留空 `size*0.08`，每段长到距边 `size*0.06`（即贯穿到四边附近，像 A），线宽 1，**每段两侧各描 1 像素半透明黑** `0x8C000000` 保证亮背景可读。上段从 `size*0.14` 起（给左上/右上文字让位）、下段止于 `size*0.84`。
**捕获窗**（SRCH，未锁定且已接管）：中心虚线矩形，宽 `size*0.22`、高 `size*0.16`，虚线 3 亮 2 空。
**跟踪框**（code 为 PT/AREA/MEM 且能投影）：在投影点画**实线矩形**，宽 `size*0.34`、高 `size*0.20`，替代现有小括号；MEM 用橙色；激光弹（见下）也用橙色。
**四角**（内边距 3 px）：
| 角 | 内容 | 来源 |
|---|---|---|
| 左上 | `AGM-65D 2/4`：型号 + 剩余/满载 | `pylon.label()` 取型号短名；`count()`/`tubeMax()`，`tubeMax<=0` 只写型号。吊舱随动时用 `zhName` 现有逻辑 |
| 右上 | 模式 `CAGE` / `SRCH` / `TRK` / `SLAVE`；TRK 时加 1 px 白框 | TRK = code 为 PT/AREA；MEM 显示 `MEM`（橙）|
| 左下 | 导引头指向小方格：宽 `size*0.17`、高 `size*0.12`，细十字分中，白色 4×4 点 | 点位 = `yaw/LIMIT`、`pitch/LIMIT` 映射到方格（pitch 正向朝下）；点贴边 = 到 ±60° 极限 |
| 右下 | 两行：上行距离 `5.9 km`（无锁定 `— km`）；下行状态 | 距离 = `s.aim.distanceTo(eye)/1000`，一位小数；<1 km 写 `850 m` |
**右下状态**：CAGE → `I 接管`；SRCH → `F 锁定`；`weaponState` 含"可发射" → `RDY` 反白；激光弹 → `NO LCH` 橙底黑字；吊舱随动 → `POD`。
**激光弹提示**：选中挂架 `LaserPodRackScan.isLaserSeekerKind(kind)` 且已锁定 → 画面中下部橙框（1 px `CAUTION` 边，底 `0xCC140E00`）两行字：`激光弹 · 需吊舱照射` / `此视角不能发射`；跟踪框变橙。
**按键提示**：画面下方只留一行 `SYM_DIM` 小字，右对齐：CAGE `I 接管`；接管 `F 锁定 · 开火 发射 · I 释放`；随动 `吊舱锁定 / 发射`。
**不许改**（迭代中保留）：中心留空十字线贯穿四边；实线跟踪框 + RDY 反白表达"能打"；四角分工；中间不加文字。

## 4 迭代记录（Grok 每轮一行）
轮次｜改了什么（1–3 处）｜提交号｜前后截图｜用户意见

## 5 成品
用户确认日期｜代码审查结论｜合并提交

## 6 验收（不许删改）
1. 四个状态（CAGE / SRCH / RDY / 激光 NO LCH）各截一张游戏内图，和画布定稿草案并排给用户。
2. GUI 缩放 2、3、4 与窗口 854×480 各截一张：四角文字不重叠、不出画面。
3. 吊舱内随动时角窗照常显示且不抢吊舱按键。
4. `compileJava --offline` 通过；`onClientTick` 与网络代码 diff 为空。
