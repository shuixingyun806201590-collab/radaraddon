# G5 三个整合包当前 jar 身份核对

- 类型：**游戏实测**（运维核对，不改代码）｜优先：中｜状态：待返修｜owner：Grok（本会话 g5+c7+c3+c10）｜构建负责人：Grok｜reviewer：非作者｜后续：结果写入 [C7](2026-10-14-cr-c7-workflow.md) 的 [deploy-log](../deploy-log.md)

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

## 本轮核对（2026-10-14 19:40 复核，不进游戏）

三包路径均在 `C:/Users/3k9s/Desktop/mcmc/.minecraft/versions/<包名>/mods/radar-standalone-1.5.5.jar`。三份字节级一致。

| 包名 | 字节 | mtime | SHA256 | 加载协议 | 提交 |
|---|---|---|---|---|---|
| 大冒险海权论V2.3 海猴V1.0 | 57,776,406 | 2026-10-14 19:13:45 | `98707EBCD1C74690ABD4B43D35EC628BC98F6023633291B49D3E21AFBC094451` | 源码主 354。海猴 `latest.log` 19:17 已启动，无 `protocol` 行，**运行待验** | **推断**：jar 不是 HEAD `78bab59`。G4 交接写过同一前缀 |
| TAOV2 Sea Power | 同上 | 同上 | 同上 | 同上。该包日志停在 08-27 | 三包一致 |
| 2.3c | 同上 | 同上 | 同上 | 同上。该包日志停在 09-16 | 三包一致 |
| 专用服 | — | — | — | — | **未同步** |

18:57 的 `89C6A382…` / 57,774,316 已被这次 19:13 的包覆盖。更早的 `261A1092`、`9343424A`、`4402732F`、`DAB03EC7`、`1BC157C8` 都已过期。以本表和 [deploy-log](../deploy-log.md) 为准。

本轮不 `reobfJar`、不覆盖 mods。状态待返修。
