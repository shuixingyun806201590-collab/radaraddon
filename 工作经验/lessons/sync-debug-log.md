# 发行热路径禁止写死盘符同步日志

- 状态：源码已删 / 游戏 kind3+滑翔弹 **运行待验**
- 适用范围：`DsNdjson`、同类主线程 `Files.writeString(APPEND)`；2026-10-14
- 检索词：`DsNdjson` `debug-7be50b` `D:/5` 主线程卡顿 日志无限增长
- 来源：[C1](../../docs/ai/tasks/archive/2026-10-14-cr-c1-debug-log.md)；提交 5f796a6 带入

## 事实与根因
`DsNdjson` 写死 `D:/5/debug-7be50b.log`，在调用线程（弹药 tick / 制导 / 手办 bake）同步 `CREATE+APPEND`，吞掉全部异常。kind3 约每秒一次，穿透/引爆每次一次。本机文件无限涨；其他机器路径不存在则每次抛再吞，污染性能数据。

## 修复与无效尝试
删除全部 `DsNdjson.log` 调用与类；无调用的 `IngameProbeDbg`/`AiMissileDbg`（写死 `debug-0d9172.log`）一并删。不要把热路径探针迁到 `AgentDebugLog`（仍会刷游戏目录）。不要用屏蔽日志代替删除调用。

## 下次如何验证
发行源码 `DsNdjson` / `debug-7be50b` 为 0。放 kind3 与滑翔弹后 `D:/5/debug-7be50b.log` 不再增长。`AgentDebugLog` 分类开关默认关、不写死盘符。
