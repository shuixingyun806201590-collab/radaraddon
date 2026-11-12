# 坦克对射像 WoT：看得见打不着、退掩体被当击毁、炮线跨过路缘（GV-21）

- 状态：离线已验（`test_ground_tac` / `wot_scorecard.py`）；P2 规则默认关，游戏内待验
- 适用范围：`ai/ground/tac/GroundPlanner / GroundSense / GroundFirePos / GroundLos`、`ai/ground/gun/GroundGunnery`；2026-11-12
- 检索词：俯角 below depression limit 看得见打不着 装填掩蔽 回看 rePeek 当成击毁 shotKillTicks 路缘 炮线采样 共享视野 步兵报告
- 现象：城镇遭遇战 T-72 0 胜 4 负；首见 17 s 才开第一炮；挨 4 发只打 1 发。
- 根因与修法：
  1. 山城陡街上，车体抬头加上下坡，炮相对车体的俯角超过 T-72 俯角表，看得见打不着。战术层只看视线、射程、友车、地形炮线。
     - 修：`GroundGunPort.limited()` → `GroundPicture.gunLimited`；选射击位时按落脚处的坡度算俯仰（`depressCheck`）。
  2. 刹车滑过墙角 0.4 m 就丢了视线，然后原地等 3 s。
     - 修：`rePeek`，在确认视线的那一拍记下车的位置，丢失后倒回去，至少倒 1.5 m。
  3. GV-18 的 `shotKillTicks` 规则：开炮后 3 s 内目标消失就算击毁。自己退进墙后时也会触发，结果去巡逻。
     - 修（默认生效）：只有地形视线仍通时才算。
  4. 炮线检查每 2 m 采样一次，会跨过 1 格宽的路缘，炮弹打进 7 m 外的台阶。
     - 修：开火门的检查改为 0.5 m 采样，起点用炮控给的真实炮口（`muzzleWorld`）。
- 不变量：
  - 判断"打不打得着"必须包含炮的俯仰限位。
  - 视线保持（`losHold`）只是为了防闪烁，不代表炮线还通。
  - 用"目标消失"推断击毁时，必须排除"是我自己挡住了视线"。
- 无效试法：
  - 开炮前 8 拍内必须确认过视线（`fireLosAge`）：受射线配额限制，对战从 54-0 掉到 39-15。
  - 空地中弹且已装填就先还击（`returnFire`）：单独开时变差。
- 共享视野：`campaign/siege/SiegeSightings`，按城镇维护目击板。
  - 步兵目击的玩家在 2 s 内给同城坦克当报告，坦克转炮塔、接敌，亲眼看见才开炮。
  - 坦克看见的玩家写入步兵的搜索记忆。
- 遗留：满血也用装填掩蔽（`peekHp 1.01`）时，首都遭遇战会退步（落地弹），待查。见 [GV-21 卡](../../docs/ai/tasks/2026-11-12-gv21-wot-ai.md)。
