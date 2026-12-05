# radaraddon AI 性能修复独立审查

**结论：交回原会话修复，暂缓在含真人或既有战役存档的环境中验收。** 删除重试可以越过存档边界，玩家占船也有漏判路径。已有受控飞行记录仍可保留为特定配置下的功能证据。

比较基线 `cf9c5b88b`，生产候选 `a9a5d912b`，交接与证据快照 `ed1f39547`。独立工作树从生产候选建立，审查范围登记为本报告。核对 61 个差异路径的清单，沿 15 个生产文件（含 Mixin 配置）的相关入口，追到 VS 保护提供方、战役调度、池、座椅、渲染器与探针。候选至交接提交未再改动 `src/`。审查未启动 Minecraft、构建或部署，未修改生产源码或 20 km 工作。现有已通过专项未重跑，另做了下述有区别的反例。[生产差异](https://github.com/shuixingyun806201590-collab/radaraddon/compare/cf9c5b88b...a9a5d912be7e7868dd581199490377fbfe860a20) · [2026-12-03-ai-runtime-perf-review.md](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/docs/ai/tasks/2026-12-03-ai-runtime-perf-review.md)

## 阻断

### 1. A 存档的待删记录会删除 B 存档的同号船

`PURGE` 是 JVM 共用的 `shipId → 战役时钟` 表。原单位回到虚拟层后丢掉船号，战役存档没有保存待删意图。**离线复现**：A 在时钟 100 把大船 7 排队，120 删除失败；同一 JVM 打开 B，时钟 140，B 中 7 是空闲池船，B 未排过删除。生产排队、裁决与清理方法在 VS/TAOV 替身上实际输出 `deleteCalls=1, hullPresent=false, poolRecord=false, slot=false`。完全重启则丢掉 A 的重试。另一个确定的丢单入口是已有 65 项时再入队，代码会清空整表。队列设计早于本批，本批删除失败后的重试继续依赖它。[CampaignBodies.java L91–135](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L91-L135) · [CampaignBodies.java L401–406](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L401-L406) · [CampaignSavedData.java L75–87](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignSavedData.java#L75-L87) · [CampaignRuntime.java L83–85](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignRuntime.java#L83-L85)

**修复与回归。** 在所属战役 SavedData 内持久化待删记录，记录所属维度与能区分再次领用的标识。在执行删除前复核当前持有者；超限分批处理或明确拒绝新记录。分别测试 A→B 同号、退出重开 A、66 条入队，核对原船、池槽和待办三者。

### 2. 删除重试可能漏认坐在船上的真人

战役调度只遍历传入维度的玩家，用玩家脚下方块查所属船。VS 正常解析时，普通世界坐标会在船坞坐标预检直接返回空。坐在 Create/TAOV 座椅上的真人恰可处在世界坐标；若船在另一维度，检查的玩家列表也可能错误。大船仍被池列为空闲、玩家在删除失败后的间隔登船时，下一轮可进入删除。项目已有座椅链、VS 骑乘关系及站立甲板的判定可参考。真人被压掉视距票与这里的漏判是两个不同入口。[CampaignBodies.java L114–130](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L114-L130) · [BlueprintIO.java L106–117](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/blueprint/BlueprintIO.java#L106-L117) · [VS2ReflectionHelper.java L1336–1345](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VS2ReflectionHelper.java#L1336-L1345) · [CampaignPlayerShip.java L39–55](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignPlayerShip.java#L39-L55)

**修复与回归。** 先核准船体当前 `ServerLevel`，在该维度核对真人座椅链、骑乘关系和甲板占用，无法确认时延迟删除。在首次删除失败后分别加入世界坐标乘员、异维度乘员和空船，断言前两例删除调用为 0，空船仍可回收。

## 高

### 3. VS 表中读不出船号也可能被判定为已删除

完整表扫描调用的 `getShipId` 遇到缺少反射方法或某行调用异常会返回 `-1`。外层未区分不可读行与已排除的行，遍历结束可返回 `ABSENT`；新清理路径随后移除池记录、可用槽并标脏。目标行不可读时，这个确认并不可靠。正常已知的 `PRESENT` 和 `UNKNOWN` 两条返回路径会保留身份。[VS2ShipOps.java L148–167](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VS2ShipOps.java#L148-L167) · [VS2ReflectionHelper.java L2220–2227](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VS2ReflectionHelper.java#L2220-L2227) · [TaovAiBridge.java L548–565](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java#L548-L565)

**修复与回归。** 优先用可信的按 ID 查询，或在完整遍历中保留“有不可读行”状态。明确命中优先返回 `PRESENT`，无命中但有不可读行返回 `UNKNOWN`。新增单行抛错、后续行能命中、完整空表三个用例，检查两个池容器及脏标志。

### 4. 正常战局结算仍能在回池失败时丢失船体身份

结算进入 `aiRelease`，先解绑阵营，再无条件把参赛者船号清零。TAOV 管理器缺失时桥接直接返回；`discard` 抛错时，旧回退尝试卸标并删除两个池容器里的 ID，未确认船已消失，也没有在该分支标脏。船可能仍然存在，调用者却已失去重试依据。原生验收直接调 `purge`，没有走正常结算。[ArenaOps.java L792–802](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/ArenaOps.java#L792-L802) · [ArenaOps.java L1381–1396](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/ArenaOps.java#L1381-L1396) · [TaovAiBridge.java L575–598](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java#L575-L598)

**修复与回归。** 允许为归还临时解绑阵营，同时保留独立待办；桥接返回已回池、确认删除或待重试，核对池归属后再清参赛关联并落盘。覆盖结算时管理器缺失、`discard` 抛错后重启，以及正常成功回池。管理员硬清理另有“先 release 再直接删 VS 船”的入口，应按其实际删除意图统一处理池记录。[ArenaOps.java L1183–1195](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/ArenaOps.java#L1183-L1195)

### 5. 归属会沿用到野生 AI 的同号船

`CLAIMED` 和 `OURS` 仅以船号为键，释放和卸载时未清除；全新存档时钟较小时，负的认领年龄也被接受。**离线复现**：在时钟 90000 认领 6 号船，释放后交给无阵营标识的 TAOV 管理器；同存档 90001 或另一个存档时钟 10，两个反例均得到 `managerKeep=true, expireDistance=8000.0, holdsChunksFor=true`。旧基线也复现；本次新增的生物群系门继续信任该归属，野生假驾驶员的视距也可被压制。正常真人会在精确类匹配处退出。[AiFarKeep.java L88–108](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java#L88-L108) · [AiFarKeep.java L182–218](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java#L182-L218) · [AiFarKeep.java L222–246](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java#L222-L246) · [AiPilotTickets.java L32–50](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiPilotTickets.java#L32-L50) · [AiShipBiomeReads.java L17–26](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/world/AiShipBiomeReads.java#L17-L26)

静态壳还有独立入口。停用战役时，即使占船或拆除待定使 `reconcile` 失败，仍可禁用调度。之后 TAOV 回收并把同号船给野生 AI，旧单位的 `shell` 标志可继续通过 `isShell`。此路径由代码追踪确认，现有飞行日志未覆盖。[CampaignCommands.java L45–50](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignCommands.java#L45-L50) · [CampaignBodies.java L70–83](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L70-L83) · [CampaignBodies.java L498–508](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L498-L508) · [CampaignShell.java L102–105](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignShell.java#L102-L105) · [CampaignRuntime.java L19–30](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignRuntime.java#L19-L30)

**修复与回归。** 按存档实例、维度与当前领用关系记录身份，区分暂时放开物理票和最终交还船体；最终交还及卸载时失效，年龄限定为 `0 ≤ age ≤ TTL`。静态壳判断同时核实当前船仍属该单位。用同号再领、跨存档、停用后再分配三条路径，同时检查假驾驶员票和生物群系门。

### 6. 高速仍在，但地形代理失效时，两条回退路径可能同时关闭

保护提供方先按速度刷新 `lastTooFast`，之后才检查包围盒；列任务失败会退避 200 tick，预算不足时也可没有可用列。`carries` 只检查开关、世界状态和最近 40 tick 的高速时间戳。持续高速且当前船体列明确失败时，`AiFarKeep` 仍暂停跟随、前瞻及地形票，战役同时释放 LIVE 飞机的表示租约。减速成功的既有记录未覆盖“速度保持而保护失效”。[VsTerrainAhead.java L246–250](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VsTerrainAhead.java#L246-L250) · [VsTerrainAhead.java L150–156](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VsTerrainAhead.java#L150-L156) · [VsTerrainAhead.java L299–315](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VsTerrainAhead.java#L299-L315) · [VsTerrainAhead.java L526–529](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VsTerrainAhead.java#L526-L529) · [AiFarKeep.java L267–290](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java#L267-L290) · [CampaignBodies.java L664–675](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L664-L675)

**修复与回归。** 用现有非阻塞状态确认当前船体所需列及碰撞高度已由 VS 或已提交的代理覆盖，明确失效后恢复有界回退。保持正常高速下沿途零新增加载。保持速度不变，分别使当前列失败、配额用尽、包围盒无效，再恢复代理，断言两种租约随真实覆盖状态切换。

### 7. 跨维池船传送失败仍会上报部署成功

同维度没有可用槽时，生成允许选择任意维度的槽，再强制传送。桥接查不到池船会直接返回，传送被拒绝或抛错也不向上返回失败；外层仍返回正 ID。竞技场接着登记阵营、冻结并完成部署。可能在错误维度或高度登记一架飞机。统一 VS 姿态接口修正了调用方式，调用方的旧成功判据仍在。[TaovAiBridge.java L205–242](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java#L205-L242) · [TaovAiBridge.java L389–405](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java#L389-L405) · [ArenaOps.java L637–658](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/ArenaOps.java#L637-L658) · [ArenaOps.java L660–676](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/ArenaOps.java#L660-L676)

**修复与回归。** 传播结果，给刚注册而暂不可查的船有限的就绪等待，核对目标维度、位置及需要的姿态，再登记参赛。操作部分成功时先读回实际位姿。以异维度池槽分别注入查不到船、传送拒绝及延迟成功，核对阵营、船号与池身份。

## 中

### 8. 高速船释放或减速会撤掉慢船仍在使用的跟随票

高速 A 飞到 X 时只把 X 写入逻辑 `TICKETS`。慢速 B 独自给 X 加的物理票使用相同的区块键。A 随后释放，或在另一个区块首次减速，会删除 B 的票。**两个新增离线反例**均观察到 `BfollowBefore=true, BfollowAfter=false`。影响可以持续到 B 再次续票；该反例只证明票被误撤，未观察到游戏中船一定停住。键共享问题在比较基线中也存在。[AiFarKeep.java L182–191](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java#L182-L191) · [AiFarKeep.java L261–290](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiFarKeep.java#L261-L290) · [CampaignShell.java L107–113](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignShell.java#L107-L113)

**修复与回归。** 分开记录逻辑归属和实际提交的物理票。相同物理票按维度、票类型和区块维护持有者，最后一个持有者离开才撤票，或让共享票按 TTL 到期。复用两个反例，同时检查前瞻、地形票；断言 B 的键在 A 离开前后连续存在。

### 9. 冻结失败后，静态壳仍会撤票并停止重试

`setStatic(true)` 先写静态锁，后执行可能失败的 VS 写入。`CampaignShell.enter` 忽略返回值，立刻置 `shell=true`、释放物理票；下一轮通过锁是否存在决定要不要重冻。新假驾驶员判断又会按壳标志屏蔽视距。退出方向同样先清壳标志，再尝试解冻。[VsPhysics.java L328–346](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VsPhysics.java#L328-L346) · [VsPhysics.java L395–419](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/vs2/VsPhysics.java#L395-L419) · [CampaignShell.java L107–139](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignShell.java#L107-L139) · [AiPilotTickets.java L42–50](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/ai/AiPilotTickets.java#L42-L50)

**修复与回归。** 冻结或解冻确认成功再提交壳标志及租约变更，失败保留上一种状态并有限重试。覆盖第一次 VS 写入拒绝、第二次成功的进壳和出壳。

### 10. 一次池查询故障足以永久丢弃删除重试

`availableNow` 对管理器缺失、反射异常和确实没有空槽都返回空集合。下一轮调度看到 `parked=false`，可能直接移除待办。这样可以保住 VS 船体，却让大船留在池中消耗物理资源。[TaovAiBridge.java L304–317](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/arena/TaovAiBridge.java#L304-L317) · [CampaignBodies.java L114–126](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L114-L126) · [CampaignPoolPurge.java L35–43](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignPoolPurge.java#L35-L43)

**修复与回归。** 池查询返回可区分的“未知”，等待或在原有时限内重试；确证已交给新持有者才放弃。覆盖删除失败→池查询异常→恢复可用，以及中途确实被别人领走。

### 11. 已就绪的 BIOMES 数据可能被生成器结果覆盖

`getChunkNow` 只探测 FULL 的 `LevelChunk`；一个已完成 BIOMES、尚未 FULL 的 holder 可以立即给出已有生物群系。候选却直接返回 null，导致原版调用者采生成器值。如果已有调色板与生成器不同，船上天气等读取会得到不同结果。已用 Minecraft 1.20.1 客户端内置服务端类字节码核对：`ServerChunkCache.getChunkNow` 读取 FULL future；`LevelReader.getNoiseBiome` 先读 BIOMES，只有 null 才走生成器。新增 helper 反例用两个不同值模拟该状态，实际走了生成器分支。[AiShipBiomeReads.java L33–37](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/world/AiShipBiomeReads.java#L33-L37) · [MixinAiShipBiomeNoWait.java L15–21](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/mixin/perf/MixinAiShipBiomeNoWait.java#L15-L21)

**修复与回归。** 在已有 holder 上非阻塞读取已完成、按原版票等级可访问的 BIOMES 结果；没有可用结果才回退，不触发排程或等待。测试“BIOMES 已好、FULL 未好、已有值与生成器不同”，保留 `create=true` 原行为。

### 12. 同维度无关回调也能命中 AI 生物群系绕过

作用域覆盖整个 `ServerLevel.tickChunk`。线程局部状态只存 `ServerLevel`；范围内的随机刻或同步回调若为同维度另一个位置读 `BIOMES/create=false`，即使与 VS Addition 的船体世界坐标查询无关，也会被改写。新增 helper 反例在已认领船体作用域中用无关坐标调用，返回 `true`。这是可触发的作用域越界；没有据此认定某个第三方 mod 已发生故障。嵌套的非目标区块会挂起上层作用域，正常退出及异常通过 `finally` 恢复，线程间不共享。[MixinAiShipBiomeScope.java L15–20](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/mixin/perf/MixinAiShipBiomeScope.java#L15-L20) · [AiShipBiomeReads.java L17–36](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/world/AiShipBiomeReads.java#L17-L36) · [vs-addition-biome-bytecode.txt L61–102](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/docs/ai/evidence/2026-12-03-ai-flight-diagnostic/vs-addition-biome-bytecode.txt#L61-L102)

**修复与回归。** 把标记缩小到船体天气查询转换后的那一次世界坐标生物群系读取（包含原版采样所需的邻近 quart），用 `finally` 恢复。让同线程、同维度的无关回调读取另一坐标，只有目标调用允许回退。

### 13. 飞行探针可在部分飞机没有恢复时判全组通过

减速判据只要求整维度三类票之和大于零；位移取八船最大值。每船 loaded/static 会记日志，但没有作为该探针高速通过的逐船断言。某些船恢复、其他船没恢复时仍可能产出 `complete=true`。本次成功日志确实观察到八个加载中的非静态物理体；共享票计数也不能用来倒推哪架丢票。真实驾驶员来自每艘船 AI 网络的 `fp` 并核对 ownerId，票计数读的也是真实 DistanceManager。[AiFlightProbe.java.txt L42–68](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/tools/ai/ai_perf_live/AiFlightProbe.java.txt#L42-L68) · [AiFlightProbe.java.txt L126–165](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/tools/ai/ai_perf_live/AiFlightProbe.java.txt#L126-L165)

**修复与回归。** 按船验证实际起点、位移、loaded/static，减速时核对每艘船所在位置被所需票覆盖，允许几艘共享同一键。只禁用一架的恢复，其余七架正常，探针必须准确指出那一架。战役调度和正常结算另走各自入口。

## 低

### 14. 无法识别 Oculus/Iris 阴影阶段时仍会执行裁剪

阴影查询成功并返回 true 时有绘制回退。已装光影管线但 API 对象、方法缺失或反射调用失败时，`shadowPass()` 返回 false，与确定的主视图相同。此时新的 BER 钩子仍可以取消绘制；若该次实际为阴影通道，存在漏画投影的条件。现有测试用布尔值代替阴影探测，未证明特定 BSL 组合已出现可见闪烁。[ShaderPipelineCompat.java L70–79](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/client/ShaderPipelineCompat.java#L70-L79) · [ShaderPipelineCompat.java L250–265](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/client/ShaderPipelineCompat.java#L250-L265) · [ShipPartCull.java L24–47](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/client/embeddium/ShipPartCull.java#L24-L47)

**修复与回归。** 为部件裁剪区分主视图、阴影和未知；光影启用且阶段未知时让渲染器正常绘制。注入方法缺失和调用异常，对离开主相机视野但可投下阴影的部件核对提交次数。

## 已核实的范围与实机边界

- **出生与常规恢复。** `MATERIALIZING` 保留原有小范围租约；结构中心或目标标签引用的起始块未就绪时按受保护处理，每维度每 tick 最多 2 个新请求、最多 32 个待处理、票 TTL 200。中心和引用都已 FULL 才交回原判定。关掉代理或速度降低并超过保护滞留期后，常规续票路径仍在。单次 TAOV 装配分段不属本审查。[MixinTaovAvoidedStructureNoBlock.java L39–90](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/mixin/taov/MixinTaovAvoidedStructureNoBlock.java#L39-L90) · [CampaignBodies.java L664–675](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/campaign/CampaignBodies.java#L664-L675)
- **可见部件几何。** 代码使用当前 projection、model-view 和部件 PoseStack；以同一齐次平面判定整个包围体，接触边界时保留。核对了 Control Craft 标注 2.25.6 的上游源码，喷焰最长 6.8 格，另有 1 格起点偏移，候选半径 10；襟翼两种绘制路径都使用宽度和偏移。普通主视图没有找到由这些尺寸或船坞坐标导致的确定误裁。8 GiB 固定正反视图支持背面减少 218,944 次提交；连续掠过屏幕边缘的逐帧画面、光影通道和 15 GiB FPS 均未验。[PartClipBounds.java L9–24](https://github.com/shuixingyun806201590-collab/radaraddon/blob/a9a5d912be7e7868dd581199490377fbfe860a20/src/main/java/com/yourname/radaraddon/client/embeddium/PartClipBounds.java#L9-L24) · [manifest.json](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/docs/ai/evidence/2026-12-03-ai-cull-8g/manifest.json) · [上游喷口](https://github.com/Rew1nd-dev/Control-Craft/blob/1aed9ccc8a5ebec2940e970324f35df9e8953d34/src/main/java/com/verr1/controlcraft/render/JetRudderRenderer.java#L89-L131) · [上游襟翼](https://github.com/Rew1nd-dev/Control-Craft/blob/1aed9ccc8a5ebec2940e970324f35df9e8953d34/src/main/java/com/verr1/controlcraft/render/CompactFlapRenderer.java#L39-L131)
- **已有原生对照。** 默认 VS 1500/1600 米记录仅 4 个合格高速样本，最大位移 2703.86 米，持续飞行判定失败。隔离 8000/8500 米、10547 MiB 堆的记录有 23 个高速和 18 个满足全局减速条件的样本，最大位移 4507.63 米。高速样本实记八船 loaded、零 static、三类票和八名受管假驾驶员的视距登记均为零，生物群系回退计数为 7513；末段直接 purge 八船并退出成功。数据支持这次受控巡航，不提供 15 GiB FPS 提升、默认配置下远距离持续战役或 20 km 空战结论。原始大 JFR 未上传，本审查只读仓库内计数、日志、摘要及字节码。[manifest.json](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/docs/ai/evidence/2026-12-03-ai-flight-default-range/manifest.json) · [verified-summary.json](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/docs/ai/evidence/2026-12-03-ai-flight-8k-range/verified-summary.json) · [probe-events.txt L91–102](https://github.com/shuixingyun806201590-collab/radaraddon/blob/ed1f39547f9bb4ba0f85cd48893f1efbb8b0ee93/docs/ai/evidence/2026-12-03-ai-flight-8k-range/probe-events.txt#L91-L102)
- **交回原会话。** 先用一次性隔离存档回归上述删除与归属反例，修复后再进入含玩家的战役验收。其余必要实机项目为真实调度下进出静态壳、玩家及野生 AI 混场、单船保护失效、镜头掠过部件边缘与阴影，以及原计划的同配置帧时对照。本交付仅含独立审查报告。
