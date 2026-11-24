# BREAD-LOOT-1 方块战利品表引用未注册物品（存量）

- 状态：登记，待派（不挡出包）；来源：11-25 整机台架日志（AIRC 转），玩家名已脱敏
- 现象：服务端加载数据包时 radaraddon 有 8 张方块战利品表报 `Expected name to be an item`，引用的物品未注册。已知名字：`portableantimissileradar`、`nuclearbomb`、`bomb`、`torpedolaunchertail` 等（全表见台架日志）。
- 推断（待验证）：面包军火库移植 B1 只搬了静态方块和其战利品表，表里掉落的物品属于 B2–B4 未移植批次（总卡 `2026-11-18-bread-full-port.md`），或 B1 方块 ID 与物品 ID 不同名。
- 影响：这几种方块被挖掉时不掉落；日志刷错。不影响存档。
- 做法：逐张核对——物品在本模组已注册则改表里的名字；物品属于未移植批次则表改为掉落方块自身物品（或空表），并在总卡 B2–B4 对应行注明；注册 ID 只追加，不改已有 ID。
- 验收：服务端启动日志 0 条 `Expected name to be an item`（radaraddon 命名空间）；离线脚本列出所有 `data/radaraddon/loot_tables/**` 引用的 radaraddon 物品并与注册表比对为 0 缺失（读文件用 utf-8-sig）。
