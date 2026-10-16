# G5 三个整合包当前 jar 身份核对

- 类型：**游戏实测**（运维核对，不改代码）｜优先：中｜状态：部分通过｜owner：Grok｜reviewer：Claude｜后续：结果写入 [C7](2026-10-14-cr-c7-workflow.md) 的 deploy-log

## 问题
文档对“三包现在装的是哪个 jar”有三种说法：
- `AGENTS_HANDOFF.md` 基线一节：`2923C574…`（10-12）
- [independent-eo](2026-10-13-independent-eo.md)：19:37 部署 `DAB03EC7…`
- [weapon-destruction](2026-10-13-weapon-destruction.md)：部署 `1BC157C8…`，替换掉的是“另一 agent 同期打的 `261A1092`”，该包无任何卡记录

## 本轮只做
1. 对三个整合包 mods 目录下的 radaraddon jar 各算 SHA256，记录路径、大小、修改时间。
2. 进游戏 F3 / 日志确认实际加载的版本与协议号（日志 `RadarAddonNetwork.register protocol …`）。
3. 尽量对应到源码提交（jar 内若无提交信息，按部署时间对 git log 推断并注明“推断”）。
4. 专用服若有部署，同样核对。

## 交付
- 表格：包名、路径、SHA256、加载协议、对应提交（确认/推断）。
- 与三份文档不一致之处列出，交给 C7 修正交接页。

## 审查结论（2026-10-14 Claude，静态审查，未运行）
**结论：驳回。**
- 提交 `338a202`（分支 `cr-half-g5-c7-c3-c10`，基线 `78bab59`）**编译不过**：`AiMissileDbg` 已删但 `ai/AiMissileShip.java:94-96,109,177,196,232`、`deadlystrike/DsMissileShipAirframe.java:66-72` 仍调用；`MunitionEvents.java:58` 引用分支内不存在的 `MunitionSalvoOps`。“compileJava 过/已部署”来自本机未提交工作区，不能作验收依据。
- 返修前先合 main（与 main 在 `MissileGuidanceSystem`/`DsFireGate`/`MunitionRuntime`/`CloseMissileCommand`/`GlideBombGuidance` 有代码冲突），每张卡单独提交，用提交本身构建再取证。
- 卡与 deploy-log 写“源码主 354”，分支 `RadarAddonNetwork.java:21` 为 353，二者矛盾。
- 第2项（F3/日志核协议）、第3项（jar 对应源码提交）、第4项（专用服）未做；“推断非本会话打包”不算对应。

## 返修（2026-10-14，未验收）
合入 `origin/main` 后读提交源码 `RadarAddonNetwork.PROTOCOL_VERSION` = **353**（G4 的 354 未进本树）。用最后一张代码卡 **C10 `b5f7778`** 打出的 jar 重算；对应提交写 **推断**。

| 包 | 路径 | 字节 | mtime | SHA256 | 协议 | 提交 |
|---|---|---|---|---|---|---|
| 海猴 | `大冒险海权论V2.3 海猴V1.0/mods/radar-standalone-1.5.5.jar` | 58021285 | 2026-10-14 20:11:08 | `4CA7711CB0F5863A4B201F0B83B9BDF58AD31FDAD6C6E0E632F555FC27B3DBB9` | 源码 **353** | **推断**：`b5f7778` |
| TAOV2 | `TAOV2 Sea Power/mods/radar-standalone-1.5.5.jar` | 同上 | 同上 | 同上 | 353 | 同上 |
| 2.3c | `2.3c/mods/radar-standalone-1.5.5.jar` | 同上 | 同上 | 同上 | 353 | 同上 |
| 专用服 | 未知 | — | — | — | — | **未同步** |

- F3 / 日志 `RadarAddonNetwork.register protocol`：**未做**。
- 本会话未进游戏核对加载身份。
- 旧文档 2923C574 / DAB03EC7 / 1BC157C8 均已被本次三包覆盖，不能再当当前身份。
- 不写已验收。双端同 jar，全退再进。

## 二次审查（2026-10-14 Claude，分支仍停 `dba501c`）
**部分通过。** jar↔提交仍是推断；F3/日志、专用服仍未做。

**G4 已回退（必须写明）：** 本分支不含 `dca0fef`（协议 354）。三包当前 353 jar（`4CA7711C…`，推断 C10 `b5f7778`）覆盖了 G4 在海猴已验过的修复。G4 源码仍在他会话 `g4-pr1-regression`，未合进本树。未把 G4 合进 main，也未重新打 354 包。
