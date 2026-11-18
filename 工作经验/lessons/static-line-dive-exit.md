# 静力绳：俯冲出门不解锁（PC-7 NPC、PC-6 玩家，11-18）

## 现象
- PA-2 实测（`feat/para-p2-jump`，`tools/ai/para/logs/pa2-jump-descend-dive-on-exit.txt`）：伞兵出门那一刻飞机开始俯冲，静力绳一直不解锁，伞兵摔死。
- 容器真 VS 复现：`tools/ai/pc7/realvs/` 的 `pc7-dive-before-log.txt`，落地伤害 51.8。

## 根因
- 解锁条件里的"门槛下方多少"（`belowDeck`）按钢索所在船的本地坐标量。
- 飞机比人掉得快时，按本地坐标他一直在门槛上方，`belowDeck ≤ 0.5`，静力绳不解锁。
- 他离开钢索超过 FAR 后摘钩，伞不开。

## 修法（PC-7 `feat/pc7-dive-exit`；PC-6 `feat/pc6-dive-exit`）
- 记出门高度 `StaticLineRef.exitY`：出门后第一个 tick 记下；玩家路径要求脚下 `EXIT_CLEAR` 格内没有方块（含 VS 船）才记。站到甲板上清掉。
- `NpcJumpRules.belowAfterExit(本地值, exitY, y)`：取本地坐标下的值和出门后在世界里掉的高度，两者中的大值。没出门时只用本地值。
- 平飞、爬升时，两个值里本地值不小，所以行为不变。离线测试 `test_pc7_dive_exit.py`、`test_pc6_dive_exit.py` 都核对了解锁 tick 不变。

## 关键事实（真 VS 测出）
- **VS 会把最近站过船的实体随船拖 20 tick**（VS 2.3.0-beta.10 的 `EntityDraggingInformation.TICKS_TO_DRAG_ENTITIES`）。
  - 玩家在门槛上站过再出门，会跟着俯冲的机舱往下走。按本地坐标他照常下掉，旧规则也会解锁：真 VS 实测，修复前后都在第 10 tick。
  - 没在船上站过一 tick 的实体不被拖，比如 NPC 被放上门槛后同 tick 送出门，或从载体上下来。这时旧规则失败。
  - 离线仿真没有拖带。用它的结论推断真游戏之前，先确认实体有没有被拖。
- VS 的 `feature.clip_replace.MixinLevel` 把 `Level.clip` 换成 `clipIncludeShips`，所以普通射线也看得到船上的方块。
  - 舱内起跳时脚下能看到舱内地板，不会误记出门高度。真 VS 实测：俯冲中起跳 3 次，一次都没记。

## 误区（别再踩）
- 玩家对照第一轮"修复前摔死"是测试驱动造出来的：挂钩后同 tick 就被传送出门，服务端没看到他站在甲板上，`ref.deck == null`，`belowDeck` 恒为 0。
  - 那一轮失败的原因是甲板没记下，不是俯冲。
  - 先打日志确认 `ref.deck` 已记下，再下结论：驱动的 `refState`。
- 坠落伤害不能当判据。同一场景下，第一轮摔死，第二轮落地没扣血。判据用"解锁、开伞"。

## 验证
- 离线：`test_pc7_dive_exit` 13/13，`test_pc6_dive_exit` 16/16，旧测试原样通过。
- 真 VS 全部组别的结果见 `tools/ai/pc7/realvs/README.md`：
  - NPC 俯冲：修复前摔死，修复后开伞；
  - 玩家甲板已记下：修复前后都开伞；
  - 玩家甲板没记下：修复前不开伞，修复后开伞；
  - 俯冲中舱内起跳：修复后不误记。
- 运行待验：多人、高延迟下的玩家；真 `WorldShipRayClip`。

## 续：空中失去静力绳（11-18，`fix/pc7-line-lost`）
- 现象：CREW 在 PA-3 实测里飞行中删掉飞机（K4），钢索随船消失。还挂在绳上的伞兵被 `tickHooked` 当成"钢索没了"摘钩，伞包没上保险，无伞坠落 70 格（TK-019 7c）。
- 修法：人在空中，并且已经出门、或脚下 `EXIT_CLEAR` 格内没东西，这时失去静力绳就上保险（`NpcJumpRules.armsOnLostLine`）。"失去"指钢索所在区块不在、钢索方块实体没了、或钢索的船没了。人在地板上、骑着东西、伞包不能开时，照旧只摘钩。
- 要点：上保险前必须先 `forget`，否则同一刻 `tickHooked` 摘钩时会把 `ARMED` 一起清掉。删船后舱里的人"没出门"，但脚下已经空了，所以判定要看脚下有没有东西，不能只看 `exited`。
- 验证：真 VS 删船。修复前出门的 A 和舱里的 C 都摔死，修复后两人都开伞落地。反例"在地板上拆钢索"只摘钩，不上保险。

