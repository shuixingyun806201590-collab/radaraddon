# 对地机第 1 轮好、后面打高 / 不开火：查盘旋→转入几何，不是状态没复位

- 状态：机动台已验（test_ga_multipass）；游戏待验
- 适用范围：`ai/tac/` GaPlanner ORBIT 分支、GaPilot、GaAgmStock；jh17 / jh17-s25；2026-10-29
- 检索词：jh17 多轮 第2轮打高 第3轮不开火 盘旋 转入 俯角 DIVE_MAX ORBIT_AGL 死区 AGM 补弹 JH-2
- 来源：[JH-2 卡](../../docs/ai/tasks/2026-10-29-jh2-multipass.md)；`tools/ai/test_ga_multipass.py`

## 事实与根因
- 第 1 轮从进场开始（1500 m、500 m AGL、机头正对，俯角 18°），第 2 轮起从 800 m 盘旋侧方 90° 转入，盘旋高度只有对机下地面的死区（390–570 m 不修），转入最近 480 m：俯角 25–50°，超过 DIVE_MAX 35° 后机头够不到瞄点，火箭 4° / 机炮 8° 门不开。
- 正反馈：越陡 → 拉起越高 → 脱离末端越高 → 下一轮更陡。机动台 S1（盘旋偏紧 + 脱离多爬）复现：俯角 18 → 37 → 38 → 38.5°，JH-1 前机炮沿机头 +36 / +72 m（"打高"），JH-1 后静默，第 4 轮起一发不打。
- 平地标称条件机动台不出问题；游戏里哪个因素推到边缘未定（目标低于四周、遮挡侧飞多爬、舵面气动）。GaMemory 字段逐个查过，不是复位问题。
- 玩家所用部署包 705981b7 早于 JH-1。

## 修复与无效尝试
- 盘旋高度对目标：水平距 × tan25°（≥ 机下 250 m，比例 0.004/m），转入门加俯角 ≤ 30°（80 s 兜底）；只改俯冲族非编队等待。开火门不放宽。
- AGM：GaAgmStock，脱离 / 盘旋 / 巡逻 / 进场每 20 s 补 1 发（`strike agm_refill`），上限 8。
- 无效（复现不出）：降转速、指令延迟 20 tick、加下沉、洼地 / 盆地 / 高楼地形——TAOV 律把扰动吃掉。

## 下次如何验证
`python tools/ai/test_ga_multipass.py`（`--old` 必须失败）；游戏里 `/radar_ai strike show <船号>` 看每轮"转入：高出目标 / 俯角"和"结束：火箭 / 炮弹数"。

## 定位入口
`GaPlanner.orbitHold`、ORBIT 分支 `entry`、`GaAgmStock`、`GaPilot.passLog`。
