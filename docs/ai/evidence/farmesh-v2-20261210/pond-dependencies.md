# 远距城市池塘的逐块依赖

执行：`/root/v2_capture`，2026-12-10；与 root 城市入口、sources 全局 FULL 准备队列共同集成。未改真实存档、原池塘连通算法、undo 日志格式或 intent 格式。

## 问题与修复

原城市池塘检查只允许读已经加载的区块。新增远距城市每次只持有一个施工区块以后，一个跨边界的岩浆池会反复返回 `UNLOADED`，既不能完整预检，也不能完成该施工区块。旧的“大池填土”完整 intent 在重启后还可能属于后面的施工区块；若先处理其他区块并等待它，就会形成另一种顺序等待。

`CampaignCityWork.remoteWriting` 只由新增远距施工入口设置。该标记为 false 时，近端检查仍保持只读已加载区块，不新申请票据。远距检查经 `CampaignCityPondLevel.loaded` 遇到实际缺块后，才交给独立 UUID owner 的 `CityPondDependencies`，使用同一个全服异步 FULL、非 ticking 准备队列。没有预先加载整个池塘矩形或城市。

一次完整池塘检查最多保留 4 个额外区块；原施工区块由原 owner 保留。生成并发为 1 时，准备队列仍允许已经 FULL 的依赖等待后续一个区块生成。依赖全部齐全后仍调用原 `CityPondSafety.inspect/apply`，先完整检查、全池隔离岩浆，再同步转水。没有“只转换已加载部分”的路径。

需要第五个额外驻留区块，或连续 200 tick 没有准备进展时，明确记录日志、释放这次检查的依赖，并用原 `omitScenery` 语义省略当前区块的树、植被、水景等景观。普通道路/建筑继续施工，未知池塘保持原状。不会跳过岩浆安全检查后照常种树。订阅范围外的目标不会为了这个功能扩大生成授权。

已经持久化的完整填土 intent 使用不同处理：在施工任意区块之前优先恢复它，不要求“当前区块正好是 intent owner”。继续原按 Y 从底到顶的填土 cursor，遇到缺块只持有下一块，释放上一块依赖；因此既有六块或更多跨度的 intent 不需要同时驻留整个连通体。未加载状态保持 pending，完成后才保存 `finish`；不能以检查容量限制丢弃旧 intent。暂停、撤销、清理、换世界由 `releasePondDependencies()` 释放独立 owner，且底层票据仍有租约过期/世界卸载回收。完整 intent 本身按既有规则保留，直到完成或显式撤销。

跨区块池塘写入会通知每个实际修改区块的 FarMesh 数据失效，避免仅更新当前施工区块。原保护检查、两阶段转水、填土预算、玩家后来改动的保留及 undo 记录保持原路径。

## 行为验证

新增测试直接运行生产 `CityPondSafety`、`CityPondDependencies`、`CityPondIntentStore`、`CampaignCityPondFill` 与生产 `DhGroundObjectPrepareQueue`。使用官方 Minecraft BlockState/FluidState。FULL 完成由明确的异步夹具提供；没有把夹具记为真实 ServerLevel 或 Forge worldgen。

| 场景 | 结果 |
|---|---|
| 原 loaded-only 检查，同一负坐标四区块池塘 | 连续 30 次 `UNLOADED`，不偷偷加载，也不写入 |
| 新依赖、生成并发 1 | 仅请求实际遇到的 3 个邻块，完整 32 格池塘按 64 次写入转水 |
| 第五个额外依赖 | 有限拒绝，零岩浆写入；景观被省略，普通建筑石材仍允许 |
| 超出允许范围/无进展 | 200 tick 后拒绝；未扩大生成范围 |
| 六区块已持久化池塘，重启 | 总共 66 格，重启前 17 格，恢复后 49 格；额外持有最多 1 块；不转水、不重写旧前缀、不丢 intent |
| 取消/换世界/负坐标 | 仅释放自己的 pending/held，不释放原施工 owner |

新增组合台架 **566 项断言通过**，见 [pond-remote-checks.txt](pond-remote-checks.txt)，编译见 [pond-remote-compile.txt](pond-remote-compile.txt)。原池塘回归 **12,112 项断言通过**，见 [pond-legacy-checks.txt](pond-legacy-checks.txt)；原真实 intent 文件 I/O/157 格分裂池重启回归 **190 项通过**，见 [pond-persistence-checks.txt](pond-persistence-checks.txt)。原验收断言未删减。远距城市入口和形状/伐木改动由 root 单独验证，本文件不替其声明实际整城 ServerLevel 施工通过。

## 文件与重跑

生产变化：`CampaignCityPonds`、`CampaignCityPondLevel`、新 `CampaignCityPondAccess`、新 `city/CityPondDependencies` 和 `city/CityPondDependencyAccess`。共享 `CampaignCityWork` 仅新增本任务的 `remoteWriting`、释放接口与 `clearPondWork` 释放；同文件其余远距施工/形状更新由 root 负责。

```bash
python tools/ai/farmesh_v2_pond/run_remote.py --runtime /path/to/official-mc-runtime --output /tmp/pond-v2-remote
python tools/ai/city_pond_review/run.py --runtime /path/to/official-mc-runtime --output /tmp/pond-v2-old
python tools/ai/city_pond_review/run_persistence.py --runtime /path/to/official-mc-runtime --output /tmp/pond-v2-persist-fresh
```

旧 persistence runner 的输出目录须为独立新目录，因为该测试开头验证“尚不存在 intent”；不能复用它上次故意留下的已完成/损坏状态文件。
