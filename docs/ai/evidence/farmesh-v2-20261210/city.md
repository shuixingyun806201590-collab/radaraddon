# 远处城市：真实施工与邻块依赖

## 改动

`CampaignCityBuild` 在城市完整快照范围落入订阅圈且服务器有余量时，使用 `CampaignCityFarWork` 提前准备同一个真实城市。原来的 `CityHeights`、规划器、KEEP 分类、道路归属例外、持久化计划、日志与撤销仍走原实现。没有制造一份只供远景显示的假城市，也没有改世界生成规则。

远程快照和虚拟校验只持有当前区块；每次最多 256 列/计划块，协作时间片 0.5 ms。施工保持原有写入额度。远程伐树避免 UPDATE_NEIGHBORS 引出同步加载。城市完成前，窗、墙和楼梯按实际方块做最后连接计算：只借当前区块及真正需要的四向邻块，最多 5 个 FULL 非 ticking 租约；生成并发仍由全服队列控制。铁路曲线依次准备两个实际端点，二者都就绪后写入原曲线数据。

池塘依赖的独立实现与测试由本任务采集分工补充。完整岩浆池检查与分片填土继续使用既有保护、先封岩浆、持久化完整清单的规则；不能把缺块当作安全水池。

## 本轮通过

`run_city_checks.py`：370 条，运行实际 `CityFarWindow`、`CampaignCityFarWork`、完整 `CampaignCityBuild` 入口、`CampaignCityWork` 和 `CampaignCityFellLevel`，编译/执行使用官方 MC 1.20.1 Mojmap 服务端类。断言覆盖：

- 负坐标、未对齐矩形、世界边界、溢出拒绝，每一列恰好一次；每个片最多 256 列。
- 实际 `CampaignCityBuild.tick` 经提前快照、后台规划、虚拟校验进入持久化 BUILDING 状态，原整片票据请求为 0（规划器和存档服务为边界夹具）。
- 缺块不读取、不前进；无需玩家移动的逐块推进；水/岩浆深度与干地分别保存。
- 原 KEEP 保护及已归属道路的例外；换世界释放原 Level 的租约；停服无当前 Level 时也能释放。
- 双端点缺失、队列繁忙、超时释放、重试间隔、成功后两块都失效更新。
- **实际 `Block.updateFromNeighbourShapes`** 在跨区块玻璃窗连接上的行为；缺邻居时不能触发读取；远程伐树不触发邻居更新，近端保留原行为。

`CityHeights` 与 `CityTerrain` 使用基线 `46068567` 的真实源文件。稀疏环境将这两份未改文件放在单独参考目录，完整仓库运行时直接使用 `src/main/java`。

回归：原池算法 **12,112 条**，原持久化填土 **190 条**通过；旧断言未删减。测试边界只新增远程字段/构造签名和外部服务声明。

## 范围限制

这些城市状态机测试的 Level、租约服务、道路分类和规划器是显式边界夹具；没有替换任何 `net.minecraft` 类。它们不等于实际 Forge 整合包城市建成、Create 铁路运转、玩家世界撤销或运行性能验收。玻璃窗测试执行的是真实 Minecraft 形状算法；受控测试中的道路保护结果不能扩大表述为“识别并保护所有玩家方块”，其语义仍由项目原有 `CampaignRoadGround` 决定。

完整包尝试见 `full-build.txt`：`bash gradlew reobfJar --offline` 首次因稀疏目录缺 wrapper 退出 1；补齐并核验远端原始 wrapper 后，在获取 Gradle 8.1.1 分发时因网络不可达退出 1，仍未走到编译或 sealCores，未产出/部署新 jar。

## 重现

```bash
python3 tools/ai/farmesh_v2_city/run_city_checks.py --runtime /path/to/official-mc-runtime --output /tmp/farmesh-city-checks
python3 tools/ai/city_pond_review/run.py --runtime /path/to/official-mc-runtime --output /tmp/pond-checks
python3 tools/ai/city_pond_review/run_persistence.py --runtime /path/to/official-mc-runtime --output /tmp/pond-persistence
```

官方运行时的 `classpath.txt` 指向 Mojmap MC 1.20.1 与它的原版依赖。测试源码中的 Unsafe 仅用于构造明确标注的 Level 边界，不进入产品代码。

## 首审后的完成状态与实时依赖返修

B 首审发现普通近城可能在缺邻块时跳过窗墙连接，却提前标为建成。现在近城也使用有界最终连接游标，仅读已加载区块，不申请远距票据，待连接完整后才完成；重置/关闭/转远程清理旧游标。预扫描与实际连接分处不同 tick，因此应用时也重新核对当前方块依赖；中途变成边界窗格不会触发同步加载或丢掉待办。

最终专项为原城市 370、近端完成 18、分片间编辑 214 次断言（214 中含 200 次逐 tick 等待）。同一新增测试在 B 生产源编译成功后真实失败，返修版通过。过程、原始失败与最终输出见 [R2/R2b 返修记录](revision-r2-r3.md)。这些结果仍不代替真实 Forge 城市建造验收。
