# G5 三个整合包当前 jar 身份核对

- 类型：**游戏实测**（运维核对，不改代码）｜优先：中｜owner：待指定｜后续：结果写入 [C7](2026-10-14-cr-c7-workflow.md) 的 deploy-log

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
