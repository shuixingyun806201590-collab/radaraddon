# 补合旧 RPG 碰撞修复（PR17）

- 来源：2026-12-13 用户追加“帮忙合线一下，前面有几个会话好像没有合线”。
- 执行：root c18f53f938e7 统筹；blueprints 按固定旧增量移植；independent_review 独立复核。
- 整合目标：integrate-sead-dead-20261210；起点为PR53合并02020faa9f05054bdff6743b9b3af195ee242687。
- 原PR17头：a5286d78ca18ff6fd84f62cb51499e2355fc1c63；与原整合ed9a比较分支缺2提交。
- 状态：安全移植、回归与独立源码复审通过，已通过PR54合线；无发行jar/部署/实机结论。

## 审计发现

PR31–52相关近期合并均已在整合线祖先中。遗留草稿PR36（PAC/Tor）和PR37（飞行优先）提交头也是整合线祖先，已关闭遗留草稿并保留原未验说明。PR17为真正缺失：当前RPG仍调用挂架noclip/安全窗，缺首tick整段扫掠与真实枪口遮挡链。不能把今天PR52的末端声光效果视作碰撞已修。

## 合线方式

以当前完整远端树为底，移入原PR17的11个生产增量。VsPhysics仅追加mountedShip方法，保留seatedShip、craftAero、原生readback等后续实现。WorldShipRayClip只追加保留命中面的接口，8个现行DDA/loadedChunk相关方法字节保持。PR52的Terminal与HE/HEAT procedure保留当前原blob。原PR17历史加入合并父链，不能用局部快照的合成提交替代远端历史。

原台架123条断言与runner不改，仅补PR52之后FLASH、BreadCombatEffects、SingleUsePanel三个测试API边界。候选123/123通过；移植前实际ed9源码3/3原缺陷复现。证据见[结果](../evidence/rpg-collision-transplant-20261213/README.md)。这些是生产类与原方法在明示API doubles下的回归，不等于真实VS/DDA、原生装甲板或声光网络运行。

## 验收

- [x] 原始增量与当前代码三方比对，保留今天的效果与新VS查询。
- [x] 原123条回归及旧源3条缺陷反例。
- [x] 独立复审固定11生产指纹；原123断言及旧版3反例独立重跑通过，24个既有未改DDA方法保留，见[最终审查](../evidence/rpg-collision-transplant-20261213/review/FINAL.md)。
- [x] 源码1ee84ea7d041f9f8799b8a33335e8e36d12dba17，PR54合并cd6b549b687056e81a780a0c4aeb70702662ca8e；45路径blob一致，合并tree fcee4b97391130e94fd64f88e3d71a848fa72361与冻结候选一致；原PR17头为最终整合线祖先且遗留草稿已关闭。
- [ ] 原机完整reobfJar/sealCores和实际移动船体/近墙RPG验收。

## 收尾

最终合线后 N90M/Z90M 的29生产路径未被这次补合修改；原PR17、PR36、PR37提交头均再次核对为整合线祖先。见[远端回执](../evidence/rpg-collision-transplant-20261213/remote-attestation.json)。
