# 当前交接（短索引，禁止追加长流水）

更新时间：2026-10-18；维护本页前先重读，只修改自己的条目。
旧会话长指令可能仍在上下文：请重新读根 AGENTS。

## 当前任务与范围
- 整合 / 本会话：ACM R2/R3、PBK-500、爱国者与舰载阵面、ECS 控制台与交战簿、冲击波 V4 已合入 `integrate-20261014` `79c1a414`。海猴已装整包 `955F6A7E…`；无 TAOV2/2.3c；专服未同步。须全退再进。画面运行待验。
- **收口状态（2026-10-16 Opus，用户"直接做完、不测试了"）**：全部代码卡已合整合线 `e3956777`（K3、VS-01、EW-10、W1、EW-14、N1、EW-11、FX-01 A/B、FX-02、FX-03、GPT 舰队弹药整合、EW-07、N0、W4、OP-01、W5、W3、EW-08、W2，及 BACKLOG：船坞删船失败不再一船两份、鱼雷写发射舰、武器站标题；10-16 晚：GPT 舰队目录、`/radarsight` 对齐 K2、武器站 R2 服务端稳像（rcws 协议 3）与 R4/UI-002 界面手感、B2 混淆默认关，用法见 [TK-002](工作经验/tech/TK-002-core-obfuscation.md)；GPT 导弹调参命令与原创旋翼；AI 蓝图随 jar 发布）。本轮无一项整树编译、无一项游戏实测。
- **GT-01 第 0 步 / 本会话**：三包磁盘现为 `1112a9fa04c9` 59359236 SHA `25705A9B…` 主357 fleet=11 obf=off（J 审查修：扇面仅鱼雷、原版 xgetl 走 VLS、控制台 V2 替换自动脚本、ARM/GPS 不钉船）。覆盖 `.542d17cd.bak`。无 java 进程。**须全退再进**；专服未同步；**运行待验**。卡 [GT-01](docs/ai/tasks/2026-10-16-gt-pass-01.md)。
- 实测：全部停（TEST-01/02、EW-04/05、EO-T1、GT-01 第 1–6 段），转随玩反馈，各卡保持"运行未验"。可选：Fable 合后复看 EW-07/W4，Astra 定 W2 包线与 W5/W3 占位数、复看 OP-01。
- 策划 / Fable（10-16）：[PL-006](docs/ai/plans/PL-006-joint-ops-20261016.md) **用户拍板方案二**；J0–J3 已合 `22fbfbed`，J7/J8/J5/J2 已合 `542d17cd`，审查修 `1112a9fa`。设计敌人机/舰前读[手册](docs/ai/designs/ai-joint-ops/00-handbook.md)。 [PL-007](docs/ai/plans/PL-007-dogfight-variety-learning-20261017.md)（10-17）：表演队根因 + 学习脑无模型 + 推荐性格/错拍/接通死相位 + 样本驱动参数进化，待拍板。
- 未立卡待办见 [BACKLOG](docs/ai/BACKLOG.md)。10-12～10-14 旧卡已移到 `docs/ai/tasks/archive/`；本节旧条目原文：[归档](docs/ai/archive/2026-10-16-handoff-completed.md)。
- 动共享文件前核对变化；不以旧职责表当实时锁。

## 运行/发布基线
- 三包身份与协议：[deploy-log](docs/ai/deploy-log.md)，核对 [G5](docs/ai/tasks/archive/2026-10-14-cr-g5-deployed-jar.md)。
- 构建/双端：[环境说明](AGENTS_DEV_ENV.md)。**必须双端同 jar 全退再进**。
- `D:/5-hot352` 禁放主线升协议包；见 [边界约定](docs/ai/BOUNDARIES.md)。

## 共享文件
`RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer`。
任务卡写明 owner/基线/文件范围；文件交接不是互斥锁。

## 最近结果（最多 3 条）
- 2026-10-17：Opus 修复 `4814c0bf` 本地树覆盖造成的回退（J7–J2、复审修复、W4 感知；ARM 改回 RWR 选源），合入 ACM 训练管线，整合线 `031426d9`；未整树编译、未进游戏。**禁止整份覆盖提交，见语义合并经验。**
- 2026-10-17：PL-008 ACM 空战大脑 A0–A4 合入 `9e499e21`（默认关，`/radar_acm`）；巨炮修复、J1 公平、J7 复审修复已合；均未整树编译、未进游戏。
- 2026-10-17：三包 `1112a9fa04c9` 59359236 SHA `25705A9B…` 主357 fleet=11；J 审查修；须全退再进；运行待验。

## 去哪里查
- 经验：[索引](工作经验/INDEX.md)。旧交接：[归档说明](docs/ai/ARCHIVE.md)。
