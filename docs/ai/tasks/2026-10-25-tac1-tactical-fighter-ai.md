# TAC-1 新战术空战 AI（写死规则 + 3D 机动台演示；战斗机、虚空武器、默认关）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；编译口径同 AI-LR1；运行待验）
- 来源：用户 10-25"开始做新的移动攻击逻辑"；拍板：形式"先写死一套新的战术ai 且加3D机动台演示"、机型"战斗机"、开关"默认关，按指令/名单开"、武器"只用虚空武器"
- 执行：Claude Opus 5.5 / 高（写卡人兼执行）；允许替代：无
- 准入：AI-S0 已推（持杆者 `TaovPilotOwner.PROGRAM`）
- 审查：Claude Fable 5.1 / 最高；专责验收：无
- 基线：`feat/arm-seeker@59d9f714` ｜分支名：`feat/arm-seeker` → `integrate-20261014`
- 部署：合并整合线后由 Grok 4.6 构建部署；双端同 jar 全退再进
- 相关技术卡：[TK-006](../../../工作经验/tech/TK-006-taov-ai-flight-control.md)；底座 [AI-S0](2026-10-25-ai-s0-pilot-authority.md) 第 6b 段
- 不许碰：旧 AI 行为（除"名单内的船旧脑停手"两行）、实体武器路径、战役单位、Registry ID / NBT / SavedData、TAOV 选敌

## 1 目标与玩家可见结果
- `/radar_ai tac on <船号>`、`/radar_ai tac near <蓝图> [半径]` 或 `/radar_ai tac blueprint add <蓝图>` 后，那些战斗机改由新战术 AI 驾驶；`off <船号>` / `off all` / `blueprint remove` 交还旧 AI。默认全关，重启后全关。
- 新 AI 会：无目标时盘旋巡逻；远距按碰撞航线拦截并抢高度；800–2200 m 机头 25° 内打雷达弹，打完偏置 50° 6 秒；85–800 m 机头 18° 内对飞机打红外弹；320 m 内提前量对准 6° 内开炮，并保持约 120 m 跟随；接近过快时高摇防冲前；目标偏离机头太多时滞后追；太近时侧向拉开；被咬尾急转，5 秒甩不掉加速拉开到 1000 m；导弹 6 秒内到达时横切并下滑，4 秒内投干扰弹；离地不足或 4 秒内会撞地时拉起。
- 武器只用虚空：雷达弹 4、红外弹 4（30 秒无目标补满）、机炮无限、干扰弹为虚空诱饵云；从不用挂架/发射器/炮塔。
- `/radar_ai tac show <船号>`：当前模式与原因、目标、弹数、累计开火、最近 24 条决策。
- [机动台](../../../tools/ai/tac_viewer.html)：5 种开局 × 4 种对手（直飞靶机 / 盘旋 / 旧 AI 提前追 / 战术 AI 对战术 AI）+ 来袭导弹，双方由同一套 TAOV 飞控方程驾驶，蓝方决策与游戏同一份规则。

## 2 已证事实
- 【反编译】TAOV 转速上限 = `TaovFlightEnvelope.caps`，且随（前向速度 / 0.75 × 指令速度）² 降；桥接每次写入把 idealSpeed 设为指令速度 → 转弯时指令速度不超过 前向速度/0.75 才有满额转速（规则内置）。
- 【我们代码】旧 AI 虚空导弹实体/标签见 `FighterAirPilot.launchLegacy`；机炮 `AiNoseGun.fireCounted`（虚空模式无限弹、友机在线不打）；诱饵云 `DecoyCloudIndex.spawn`；选敌合法性 `AiMissileTargeting.stillLegalBvr`（含 IFF、同队、仇恨、干扰）。
- 【机动台闭环，示意导弹】迎头直飞靶机 6.8 s 首发、6 次命中；被咬尾 0 s 内急转；低空俯冲最低 87 m；来袭导弹 20 局全部横切+投弹。

## 3 做法（定死）
1. 纯规则核心 `ai/tac/`：`TacV`、`TacMode`、`TacPicture`、`TacMemory`、`TacCommand`、`TacPlanner`（无 Minecraft 类型、无随机）。
2. 游戏侧：`TacSense`（自身/地形/目标/来弹）、`TacWeapons`（虚空导弹/机炮/诱饵）、`TacPilot`（每架一份，PROGRAM 持杆、补弹、日志、保持区块票）、`TacDriver`（每拍驾驶、每 2 秒按名单接管/交还；战役、轰炸突袭、无 ai_flight 拒绝）、`TacRoster`、`TacCommands`。
3. 旧脑停手：`FighterAirPilot.tick` 与 `AcePilot` 本机循环各一行 `TacRoster.flies(...)`。
4. 机动台 `tools/ai/tac_viewer.html`：块 `taov_flight_model`（与 ace_viewer 同文）、`tac_planner`（Java 逐行镜像）、`tac_sim`（闭环）。

## 4 验收（不许删改）
- `tools/ai/test_tac_planner.py` 全过：Java 与机动台在 626 个局面上模式/方向/速度/开火/记忆一致；13 种模式全出现；26 个定向局面按第 1 段；闭环 40 局不撞地、无 NaN、迎头能首发并命中、被咬尾即急转、甩不掉会拉开、来弹横切投弹、低空拉起；接线检查。
- 变异演示：机动台 `FAR_MIN` 改 700 → 对拍 FAIL。
- 回归：`test_taov_pilot_authority`、`test_taov_flight_model`、`test_ai_legacy_restore`、`test_ai_feud`、`test_campaign_ace`、`test_campaign_capture`、`test_campaign_threat_hud`、`test_acm_*` 全过。
- 编译：改动文件只剩缺 MC/Forge/TAOV 依赖的错误。
- 运行（Grok）：①`/radar_ai tac near noxes2` 后 `/radar_ai pilot` 显示"新移动攻击逻辑"，`tac show` 有模式与原因；②对玩家驾驶的 VS 飞机：能拦截、发雷达弹后偏置、近距开炮、被咬尾急转；③向它发导弹：横切并放诱饵；④低空不撞地；⑤`tac off all` 后 5 秒内旧 AI 接手、无"无人驾驶"；⑥战役单位 `tac on` 被拒并说明原因。

## 5 自检
- [x] 已推送，提交号：见第 6 段
- [x] 新测试 48/48，变异演示 FAIL
- [x] 回归同第 4 段
- [ ] 运行验收（Grok）

## 6 结果（执行者填）
- Opus 10-25：按第 3 段实现。编译通过（口径同上）；`test_tac_planner` 48/48；回归全过；机动台截图无报错。运行待验。
- Opus 10-25 第 2 轮（12:18 实测，[报告](../reports/2026-10-25-taov-ai-control.md)§10）：池船拒绝；间距改按机身间隙（机炮保持 80 m、间隙 25–150 m 开炮、接近时按接近率提前拉开、邻船避让）；仇恨默认 300 s；王牌同步（保持 80 m、< 40 m 拉开、不对停放对手做机动）。`test_tac_planner` 60/60，回归全过。运行待验。
- Opus 10-25 第 3 轮（王牌，[报告](../reports/2026-10-25-taov-ai-control.md)§10 末条）：近距虚空红外弹 8 枚；眼镜蛇中机头对准机炮提前量点。`test_campaign_ace` 40/40，回归全过。运行待验：feud 后 `ace_*.ndjson` 有 "FOX2 at ship"（≤ 8 条/30 s 补满），眼镜蛇时机头转向对手并开炮。

## 7 风险与未知
- 机动台里的导弹/诱饵只是示意（比例导引、横切 60–120° 投弹即骗走），命中率不代表游戏。
- 地形只按脚下与 4 秒航迹点的高度图；高山侧面、峡谷未处理。
- 名单只在内存：重启全关（符合"默认关"）；要持久需另开卡。
- 同性能对手长时间咬尾时，拉开靠指令速度 +25 m/s，TAOV 实际可达速度要实测；`/radar_ai pilot <船>` 可看真实转速上限。

## 8 审查结论
（Fable 填）
