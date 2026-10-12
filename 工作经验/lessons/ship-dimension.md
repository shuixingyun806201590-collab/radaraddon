# 工业维清理误删全服船：必须检查 claim 维度

- 状态：历史事故经验，本轮未复测。
- 检索词：industry dropShips deleteShip 所有船消失 physics frame does not exist。
- 来源：[机载FCR-世界图-性能与GUI §3](../机载FCR-世界图-性能与GUI.md)。

## 关键结论
`getAllShips(level)` / VS ShipWorld 不能假定仅返回当前维度的船。历史 `IndustryOps.dropShips` 缺少维度过滤，可能删掉主世界物理体。
删除前核对 `getChunkClaimDimension`：不属于目标维度或无法判断都不删。修复代码不会恢复已被删的船，恢复依赖备份。

## 验证
在测试存档分别放目标维度和其他维度的船，执行清理，确认只影响目标；模拟查维度失败确保不删。避免拿玩家正式存档做删除实验。
入口：`IndustryOps`、`VS2ShipOps`、`ArenaOps`；不要顺手改变清理频率，先保持原玩法语义。
