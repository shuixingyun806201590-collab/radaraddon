# 地面 AI：寻路认可碾障碍、打掉后不打残骸、窄街转向卡死（GV-13）

- 状态：离线台架已验；游戏内未验
- 适用范围：`GroundTerrainLevel.crushColumn`、`GroundCell.CRUSH`、`GroundNavRules.crushNeedMax/crushCost`、`GroundLocal.crushOutline/canPivotTo`、`GroundTacNav`、`GroundTrack.visible`、`GroundSense`（vanish）、`GroundPlanner`（烟里开火、装填掩蔽）；2026-11-03
- 检索词：碾压 crush 篱笆 栅栏 矮墙 窄街 可碾 CRUSH 冲撞速度 残骸 打残骸 鬼影 vanish 烟里开火 斜置 卡墙角 转向 pivot 装填 掩蔽 peek 对射 duel
- 来源：[GV-13 卡](../../docs/ai/tasks/2026-11-03-gv13-crush-nav-duels.md)

## 事实与根因
- 导航高度图把单层篱笆 / 矮墙读成 1.5–2 格悬崖（或 SOLID），T-72 宽 5 m、净空 3.75 m，街边有篱笆就"没路"；TR-6 G 的碾压规则游戏里早就有，寻路不知道。
- 可碾不等于可蹭：单层要 > 0.5 m/s 朝墙速度才碎；慢慢倒车、原地转进篱笆会被挡住卡死。
- 候选目标是全知的（范围内每个感知拍都有定位），只有被摧毁 / 出范围才停；"视线通到它的旧位置"不等于看见它 → 打掉后还往残骸开炮，再开去"搜索"残骸。往烟里打的"刚进烟"按定位年龄算，也就永远成立。
- 斜置车体在窄街里原地转向会把车角转进房子；`face` 执行时没查四角。
- GV-20（11-06 新城镇 v37/38）：坡街上的一排下半砖台阶两侧低 1 格，被读成 0.5 m 高、要 5.1 m/s 的矮墙，主街被夹成 7 格、广场里把坦克围住 → 一格高且碰撞顶 ≤ 半格的算台阶（`HALF_STEP`，游戏侧与离线 `WorldClassify` 同改，`ClassifyCheck street-slab-step`）。

## 修复与无效尝试
- 有效：CRUSH 格（高度 = 旁边地面，depth = 需要速度），规划代价 4/m、需要 ≤ 3 m/s；局部层轮廓点踩进 CRUSH 要够速度；台架按轮廓点速度判碾。
- 有效：`visible` 要定位新鲜；最后定位时就在视线里、之后没定位且视线仍通 → 直接丢（山后消失的照样搜）。
- 有效：转向前 `canPivotTo` 查四角；装填时倒进看不到炮塔顶的地方。
- 无效：碾压只判车头（车侧蹭不碎，和游戏不符）；篱笆 8 m 间距（场景分不出）。

## 下次如何验证
`python tools/ai/test_ground_tac.py --only=tac_urban_crush,tac_duel_open_s1,tac_hard_urban_s1 --replay=DIR`（事件 `crushed N`、`reload cover`、`target 1 destroyed`）；单元 `crush_*`。

## 定位入口
`GroundTerrainLevel.crushColumn`；`GroundNavRules.hardBlocked`；`GroundLocal.crushOutline`；`GroundSense.tick`（vanish）；`GroundPlanner.plan`（inSmokeLately、reload cover / peekSpot）；台架 `SynthTerrain.crushWall`、`GroundTacBench`（crushPrev、duel）。
