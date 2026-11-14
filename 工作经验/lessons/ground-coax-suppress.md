# 坦克对人要有压迫感：并列机枪 + 向藏身的墙打高爆（GV-21）

- 状态：离线已验（`test_ground_tac`）；T-72 默认开，步战车关；游戏内待验
- 适用范围：`ai/ground/tac/GroundCoax / GroundPlanner / GroundTactician / GroundLos.blockedAt`、`ai/ground/GroundCoaxFire`、`gun/GroundGunLoader`；2026-11-13
- 检索词：并列机枪 coax PKT 压制 打墙 高爆 he_shell impact_fuze Fuze BlockEntityTag 压迫感 战术小队
- 现象：对人只有 7.5 s 一发的主炮，装的是穿甲弹。人一躲到墙后，坦克就只能等。
- 做法：
  1. 并列机枪（纯类 `GroundCoax`）：
     - 每次连射 8 发，间隔 2 拍；两次连射之间停 16 拍；一条弹链 250 发，换弹 8 s。
     - 只在主炮瞄准误差 ≤ 3° 时射击（与主炮同轴）。
     - 只打人；只打亲眼看见的目标；本方车道清空才开。
     - 游戏端照搬 RCWS 机枪的射线：跳过本车，不打本城士兵，软方块会崩，有曳光和枪声。
  2. 对人装高爆：`GroundGunLoader` 塞 `he_shell`。
     - 物品 NBT `BlockEntityTag.Fuze` 必须放一个 `impact_fuze` 物品，否则不炸。
     - 缺这个物品时退回穿甲弹。
  3. 打墙压制：
     - 对象：亲眼看见过、刚消失不到 8 s 的人。
     - 瞄准点：最后定位，沿速度方向提前不超过 6 m。
     - 开炮条件：炮口到瞄准点的地形线在离该点 ≤ 8 m 处入地。
     - 结果：炮弹落在墙上，高爆炸掉掩体（用户已接受）。
     - 每次消失最多打 2 发；报告来的、听到的人都不打。
- 不变量：
  - 只朝亲眼见过的点压制，GV-14 的 `blindShots` 不变。
  - 搜索态会清掉开火指令，压制弹要保留：`o.fire = o.suppress`。
  - 台架统计：压制弹不计入 `blockedShots`、`staleShots`。
- 无效试法：用 `t.predict` 当压制点。人在走，预测点越过墙尾，地形线不再入地，于是不开炮。
- 证据：见 [GV-21 卡](../../docs/ai/tasks/2026-11-12-gv21-wot-ai.md) 第 5 节"并列机枪 / 打墙压制"。
