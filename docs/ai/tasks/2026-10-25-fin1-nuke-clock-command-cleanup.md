# FIN-1 核弹倒计时对准落地 + 发布前清理测试指令/探针

> 给执行者：这张卡就是你的提示词。第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（已推；javac 语法检查 + 全部 tools/ai 测试与改前基线对照；接线待 Grok 全量编译；运行待验）
- 来源：用户 10-25 "核弹下落倒计时大概差了7秒 需要调整要么提早7秒开始计时要么缩减7秒"、"做最后的一次调整 删除测试的指令和探针和其他繁杂无用的指令"、"你觉的没有用的就删了"；拍板：删指令留底层、删 /radartech、航母录制指令连按键一起删、/carrier 权限不变
- 执行：Claude（本会话）；允许替代：无
- 审查：Claude Fable / 最高
- 基线：`feat/arm-seeker@45c57085` ｜分支：`feat/arm-seeker` → `integrate-20261014`
- 部署：Grok 4.6 构建部署；**不改网络包、不升协议号、不改存档键/Registry**；双端同 jar 全退再进
- 不许碰：网络包注册顺序（`CarrierMocapActionPacket`、`AamConeDebugPacket`、`RadarDiagChunkPacket` 保留注册）、Mixin 列表、bench 包（AI 开火判定依赖）、`/vsphys`（OP3 管理台，含蓝图上传审查 `imports`）

## 1 目标与玩家可见结果
1. 第 4 波核弹投下后，倒计时归零与核爆同时（±1 s）。
2. 正式包里不再有测试/演示/诊断/探针指令；按键设置里没有航母录制键；正常游戏不写弹药库诊断日志。

## 2 已证事实
- latest.log 10-25：`20:47:30.415 nuke away (live toss)` → `20:47:48.857 AI nuke went off`；spark 37Nvso2YpU 同时段 TPS≈16 → 约 295 tick。旧 `NukeMission.TOF = 22×20`，爆时屏上剩 (440−295)/20 ≈ 7 s。
- `CampaignFront.nukeSide` 每秒才看一次 AWAY；真实投弹 tick 在 `GaPilot.nukeAt`。
- 指令盘点：45 个根指令，约 1/3 为测试/调试/探针（盘点记录见本会话，结论在第 3 段）。

## 3 做法
- 倒计时：`TOF = 15×20`；`GaDriver.nukeReleasedAt(sid)`；AWAY 时 `nukeImpact = clock + TOF − (now − 投弹 tick)`；客户端 `NukeIntercept.TOF = 15`，表盘每秒一格。滴答规则不变。
- 删除（整条）：`/nukehud`（含 NukeIntercept 演示时间线）、`/contesthud`（`ContestHudDemo` → 新 `ContestHudTick` 只负责 `ContestHud.tick()`）、`/hitch`（`client/HitchClient` + `diag/hitch/*` + `test_hitch_report.py`）、`/gpuprobe`（只删 `GpuProbeClient`）、`/sonicboom`、`/radar_bench`（只删 `BenchCommands`）、`/radardiag` `/radar_diag`、`/radar_destruction`、`/landingpod`、`/vs2lock` `/vs2unlock`、`/fclog` `/apslog` `/maglog`（日志类保留；`MagazineDiagLog` 默认关、关着不建文件；APS 同）、`/radaraddon_eo`、`/radartech`、`/aamcone`。
- 删除（子指令）：`/campaign inspect`、`/campaign capture start|fast|next`；`/radar_ai strike nuke`、`/radar_ai pilot log`；`/radar_munition status|reset_metrics|salvo|savecheck`（留 `prototype_on/off`）；`/arena devmode`、`/arena dev *`（同功能在 `/vsphys arena devmode` 与大厅 DEV 按钮）；`/carrier test|debug|probe|yaw|rec|ghostlog|mocap|studio` 与按键 `MOCAP_TAG/MARK/STUDIO`（含 lang 键、各处 F 键吞键）。
- 探针：`AiFarKeep` 的 `[AiTerrain] slow`（10-25 日志几十行几乎全是 `ticket=no`、多机同刻同速 = 转弯/编队，不是缺地形）。
- 杂项：`nuke` / `nukedynamite` 的 blockstate、方块/物品模型、掉落表（从未注册，每次加载报 `Couldn't parse element loot_tables:radaraddon:blocks/nuke`）。
- **保留**（判断为有用）：`/radar_acm train`（另一会话的 ACM 训练任务在用）、`/radarmissile`（倍率存档，需保留改回入口）、`/campaign debug` 与 `expand`（管理员排查/操作）、`/vsphys` 全部、`/radarsight`、`/carrier` 玩法部分（deck/launch/recall/strike/clear/status）及航母 mocap 回放。

## 4 验收（不许删改）
1. 第 4 波核弹投下：聊天提示秒数 ≈ 15；HUD 倒计时归零时核爆（±1 s）；最后 10 s 半秒一响。
2. Tab 补全看不到第 3 段删除的根指令/子指令；保留的指令能用。
3. 按键设置里没有 Mocap 三个键；F 键在吊舱/雷达/追踪镜头里照常（锁定不失灵）。
4. 正常游戏后 `logs/radaraddon/` 里不再新增 `magazine_*.log`；`latest.log` 无 `loot_tables:radaraddon:blocks/nuke` 报错、无 `[AiTerrain] slow`。
5. 据点争夺 HUD 的运输机提示音/警报音仍响（ContestHudTick）。

## 5 自检
- [x] 已推送（提交号见第 6 段）
- [ ] 编译通过：本机无 MC 依赖，只做 javac 语法检查 + 删除类引用全文搜索；**全量编译待 Grok**
- [x] 全部 tools/ai 测试与改前基线逐项对照，只改了断言目标是被删指令的测试
- [x] 不改包/协议/存档键/Registry；顶层类

## 6 结果（执行者填）
- 见提交说明与交接；运行待验：第 4 段 1–5。

## 7 风险与未知
- 只有一个实测样本（295 tick）；抛投高度/速度不同会有 ±1 s 级差异。若仍有偏差，可改成按炸弹实体弹道实时预测。
- 无 MC 类路径，语义级编译错误（如漏删的调用）要等全量编译。
