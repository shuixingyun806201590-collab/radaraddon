# xgetl 邻船误标会齐射/抛烟

- 状态：已验证
- 适用范围：CAI 水面导弹船 `DsMissileShipAirframe`；2026-10-14 实机
- 检索词：xgetl 烟雾弹 所有AI 邻船 蓝图方块 saveloads
- 来源：`debug-0d9172.log` `hit:2` 样本 `3141:xgetl;3142:xgetl`

## 事实与根因
认船时扫船坞 AABB+2 的全部 BE 字符串，并把 `xgetl` 写进 `DsPolicyStore.hostName`。邻船或目录字段一旦命中，就会当导弹船打弹/抛烟。

## 修复与无效尝试
只认本船 `getShipManagingPos` 对上的 schematic BE，且只走 `saveloads/name/value`。不要用 `contains("xgetl")`，也不要无条件 `rememberSchematic` 到邻船。

## 下次如何验证
附近留一艘非 xgetl AI，`/aiprobe smoke` 与 `/aiprobe dump`：只有 xgetl 带 M 并抛烟。

## 定位入口
`DsMissileShipAirframe`、`AiMissileShip`
