# 城市岩浆景观池修复 — 2026-12-09

## 根因与范围

真实基线 `0d2afa2a68483f0a8768df924c93a751f4087068` 的 `CampaignCityBuild` 快照将任何非空 `FluidState` 记入 water；`CityNature` 的荷叶/水草/芦苇及 `CityShores` 的围岸只读 wet/水位，没有实际水类型检查。因此岩浆也会被围为水景。新代码仍允许 WATER/LAVA 作为景观候选，但 LAVA 必须先在实际写入阶段处理；未知液体列记 blocked。没有声称快照已给岩浆新增独立存档字段。

只处理城市实际计划的 nature、树木、围岸、水生植物附近的已有液体。先去重计划列，再每列扩展三格邻域；整个 chunk 的第一笔写入前进行检查，避免先种树、等最后荷叶操作才清池。不会扫描全世界，不会自动巡视已建成城市。

## 实际行为

- 完整六邻接连通池预检涵盖池底、侧洞和流动岩浆；只读已加载区块，尊重村庄/组件/船坞保护，只限城市半径加原有自然景观外缘24格，以及种子32格范围、向下16格/向上4格，最多1024岩浆块。
- 自动小池最多64岩浆块。先将整池临时填土隔断，再整池替换水源，两遍必须同时容纳于当前剩余和配置的 tick 写入预算。真实默认 `city_blocks_tick=128`，不会用“随后扣账”超支。
- 合格大池（65..1024，或配置预算不足以两遍一次完成的小池）按剩余预算分期填成土地，按 y 从低到高处理，不在岩浆尚存时混入水。首次填土前，将**完整最初连通池**持久化到每城一个小 sidefile；重启继续这份清单，不从可见剩余小池重新判断转水。每一笔实际方块修改仍沿已有城市 journal。更深/更大的地底熔岩体不扩大处理。
- 永久拒绝（保护、越界、未知液体、超上限等）会省略这个 chunk 的危险水景和自然装饰，继续普通房屋、道路建造；不无限阻塞城市，也不每 tick 重扫相同拒绝。未加载可暂缓；不强载。
- 实际放置荷叶、水草等时再次检查真实 WATER 和原版 `canSurvive`；甘蔗可能读取的相邻 chunk 先经 `getChunkNow` 检查。清池写入的水/土可继续接受本计划的铺装或水草，原有 written-once 约束仍防止重放已挖掉的成品。
- 实际成功写入后才更新原城市 journal，避免注水写失败时把仍为 DIRT 的格记成 WATER，导致原 undo 匹配规则跳过。显式 repair 发生部分失败时仍请求保存已完成的修改。
- pending 只阻挡其所属/涉及的 chunk；其它已加载 chunk 可继续施工，第二个大池不能覆盖第一个 pending。永久拒绝终结该任务并保留景观省略，不堵住无关施工。

## 跨 tick / 重启与取消

独立审查复现了原先“只靠原快照再找可见岩浆”的漏洞：两个 5×5×3 池由底层七格细渠连接，共157格；先按预算57填掉底层与细渠后，重启只从原景观种子找到主池剩50格，便将它转水，旁支50格岩浆遗留。这一反例否定了初稿的重启保证，原12,112项基础断言没有覆盖它。

最终新增 `CityPondIdentity`、`CityPondPending`、`CityPondIntentState` 三个顶层数据类型与 `CityPondIntentStore`。位置清单位于 `data/radaraddon_city_ponds/city-N.bin`，包含世界 seed、城市 seed/编号/中心/半径/planner 身份、所属 chunk、完整原池最多1024位置；另有最多4096个 chunk ID 保存填土后的景观省略。文件上限约45KB，含版本、长度检查与 CRC；临时文件写入并 force 后原子替换，没有非原子覆盖降级。

sidefile 保存必须先于首次填土。读失败、身份不符或首次保存失败时保留文件、停止该城自动液体改造并省略景观，普通道路房屋仍可继续。恢复仅一次读取这份有界清单；不每tick扫整城 journal 或全世界。续填从清单起点检查，已为土或被玩家改变的格不重放；剩余原池即使断开，也继续 fill-only。完成时持久化景观省略，避免 chunk 计划尚未完成便重启，又将填土当回水景。

`undo` / `drop` 先写入当前城市身份的取消墓碑，再清除内存工作；墓碑禁止同身份在部分undo后的重启中重新自动选择池塘。新址 `forced` 在更新城市坐标前明确退休旧工作并允许新计划，旧址已取消的墓碑或显式退休的空记录不阻挡不同的新城市身份。普通服务器 `clear` 保留 active sidefile 以便续建。城市快照 schema、CityPlanner.VERSION 与原 journal 格式没有修改。

取消/退休文件写失败不会从自动选址tick抛异常：`drop` / `forced` 返回失败，调用者保留原site与旧计划并延期。城镇重选只执行一次所选slot的退休；首都先只读选择slot，并把所有相关意图退休成功后，才改变Work、FORCED标志及原site/新site坐标。原有日志保留。此处的文件先行控制流经过源码审查；未冒充完整城市控制器实机执行。

首都涉及的多个 sidefile 分别原子替换，整体不构成多文件事务。后续文件保存失败时，前面已成功的退休记录可能已经写入；相关 slot 均为仅选址、尚未开建的 SITED 状态，城市坐标、Work 与旧计划仍保留。不保证失败后所有文件都未变化。

## 截图中已建成的池塘

安装本版本后，由主世界 OP 先用 `/campaign cities status` 查城市编号，站在12格内瞄准岩浆池（也可瞄准其荷叶），运行：

```text
/campaign cities pond <城市编号>
```

该显式操作只转换所指的一处符合上述边界的连通池，最多1024岩浆块。它可以一次完成两遍转换，不属于自动 city tick 预算；预检失败不半转换。射线路径涉及的 chunk 在 `player.pick` 前先检查 loaded；存在已记录的 pending fill 时不允许命令把其残池改为水。发生写入失败时，已处理部分保持土地/水，并在报告失败前请求保存已有 journal。已有 burned/missing trees 不会被这个命令重新生成；它只处理池塘。`mend` 的原有用途是重放爆炸损坏记录，不能代替此入口。

## 验证与界限

运行：

```text
python tools/ai/city_pond_review/run.py --runtime <official-1.20.1-runtime> --output <scratch-output>
```

基础阶段结果：[city-pond-checks.txt](city-pond-checks.txt)、[city-pond-compile.txt](city-pond-compile.txt)。12,112项断言通过（其中包括逐格两阶段与分期排序不变量），该数不覆盖后来新增的持久化/取消行为。测试实际生产连通池算法、预算决策、永久拒绝与 journal 后续写入判定，并使用官方 Minecraft 1.20.1 的真实 `BlockState`、`FluidState`、fluid tags、block IDs。

覆盖：三层池底与低位流动侧入口、远处独立岩浆保留、未知液体、未加载邻边、保护、越界、容量/搜索上限、预检后变化、填土失败不注水、注水失败无残留岩浆、64池精确128预算、剩余127延期、65池分期、低配置预算不永等、永久拒绝仍允许建筑、80格池在17预算下五步填完、底部先于表层、计划铺装可接在填土后、已挖成品不重放。

新增恢复专项单独运行：

```text
python tools/ai/city_pond_review/run_persistence.py --runtime <official-1.20.1-runtime> --output <scratch-output>
```

最终新增190项通过，结果 [city-pond-persistence-checks.txt](city-pond-persistence-checks.txt) / [city-pond-persistence-compile.txt](city-pond-persistence-compile.txt)：原157格，首次57格后丢弃全部内存任务，从实际文件读回完整清单，6个不超过17写的slice填完余100；孤立遗留岩浆0、水写0、无关池未动。覆盖完成后的景观标记、取消墓碑/禁止同身份重新begin、新址解除旧墓碑、更新坐标前的空记录退休、不同世界/城市身份拒绝、CRC损坏、写失败以及临时文件清理。这里实际执行了新sidefile的磁盘读写与原子替换，并重新用真实MC API编译生产 adapter / Work。

收尾新增的 empty retirement 身份读回断言先保存旧身份的显式退休空记录，再以随后分配的新城市身份读取，确认这条先退休、后更新坐标的入口不会误拒绝新址；190项及所附日志包含此断言。

测试的 campaign 服务/数据边界是明确的编译 fixture，**没有替换任何 Minecraft 类**。重启通过丢弃job/cursor并从真实文件恢复模拟，未运行真实 `ServerLevel` 写块、Forge 命令派发/启动、实际流体 tick、原 journal 磁盘往返、完整 CampaignCityBuild 依赖编译或整包构建；Build 生命周期钩子由独立源码审查核对。三处既有 city 原文件以本地稀疏基线 commit `65b7a5b` 导入，完整仓库审查应与真实远端 `0d2afa2a` 比较，不能将该本地基线当作远端功能提交。
