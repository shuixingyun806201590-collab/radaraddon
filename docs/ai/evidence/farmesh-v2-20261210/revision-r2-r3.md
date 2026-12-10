# 首审 R2 / R3 返修证据

保留 [B 首审驳回及原始失败](independent-review.md)。本文件记录返修，不把首审日志覆盖为成功，也不替代正式复审。

## R2：近城缺邻区块后不能永久跳过连接

B 的 `CampaignCityWork.reshape` 为避免同步加载而跳过缺邻居的窗墙，但 `CampaignCityBuild` 的普通近城路径仍立即标记 `BUILT`，后续 tick 不再处理。修复后，普通近城也有有界的最后连接游标：仅读取已加载区块，不申请背景生成，不发邻居更新；需要的区块缺失时保持 `BUILDING`，正常加载后继续，完成再标记 `BUILT`。远程准备仍沿原有受限票据路径。重置、关闭及转入远程路径会清理近城游标。

新增 `NearShapeCompletionChecks` 使用真实 `CampaignCityBuild.tick` → `CampaignCityWork.write` → 连接收尾流程，以及官方 MC 1.20.1 的 `Block.updateFromNeighbourShapes`。显式边界为 Level、玩家位置和无池塘工作的 ready 状态；测试没有调用新游标的内部实现，也没有替换 `net.minecraft` 类。

- 缺邻居 8 tick、随后加载并等待 20 tick：先保持施工状态，随后窗格连接正确并完成。
- 缺邻居 240 tick、随后加载并等待 120 tick：跨过退避窗口后仍能恢复。
- 两种场景的区块准备调用均为 0；任何读取未加载区块会立即使夹具抛出断言；实际完成后通知 FarMesh 重采集。
- 18 条新行为断言通过；原远程城市 370 条通过；受影响 `CampaignCityWork` 的旧池塘专项 12,112 条通过。断言数量不等于独立实机场景数量。

同一份新测试、同一 Level 边界，以已发布 B 的三个城市生产源重新编译（成功）后运行，在“缺邻居时必须保持待完成”断言上真实失败。新旧测试没有放宽条件。B 来源是发布 payload 中与远端 blob 已核对的原始内容，其辅助边界来自首审的 B 编译产物。

原始输出：`revision-r2-city-compile.txt`、`revision-r2-city-checks.txt`、`revision-r2-near-shapes.txt`、`revision-r2-baseline-compile.log`、`revision-r2-baseline-failure.log`、`revision-r2-pond-legacy.txt`。当前生产/测试文件校验见 `revision-root-sha256.txt`。

### R2b：分片期间的编辑会使预扫描依赖失效

R2 准备复审进一步发现：依赖预扫描和最终应用分处不同 tick，已扫的石头可能被其他服务器逻辑改成边界窗格。旧依赖集合没有东邻块，真正调用原版形状算法时会读取未加载区块。独立主审原始失败已保留为 `revision-r2b-independent-failure.log`，不是通过编译检查推断出的风险。

最终实现每次应用连接前重新登记当前方块的四向依赖，并用 `getChunkNow` 核实。缺失时不推进当前计划下标，保留此前已做修改的失效通知；近端继续等待正常加载，远程在下一次受限步骤准备新增依赖。集合最多仍为当前块加四个邻块，不做全城重扫。

`ShapeEditBetweenSlicesChecks` 在真实预扫描完成第一段、尚未应用时修改首个已扫方块；分别运行近端与远程两条路径。缺邻 100 tick 始终待办，随后加载邻区块，两条路径都在 220 tick 以内正确接上窗格、释放租约并使旧捕获失效。214 次断言通过，其中 200 次是逐 tick 等待断言。使用已发布 B 的生产类重新编译同一测试后，在原版形状算法的缺块读取上失败。

最终 R2/R2b 输出：`revision-r2b-city-compile.txt`、`revision-r2b-city-checks.txt`、`revision-r2b-near-shapes.txt`、`revision-r2b-shape-edits.txt`；370 原城市与 18 近端完成断言重新通过。旧实现的编译/失败见 `revision-r2b-baseline-compile.log`、`revision-r2b-baseline-failure.log`。前一轮 R2 输出保留其原身份，不倒填成最终版本。

## R3：旧 capture runner 的真实依赖缺失

`tools/ai/farmesh_objects_capture/run_capture_checks.py` 的生产源清单补入 `DhGroundObjectEdit`。B 首审的失败是编译缺少这个依赖；本次修复后，使用官方 MC 运行时编译并运行 195 条旧捕获断言成功，没有改旧断言。后续 R4 若更改公共捕获语义，须以其最终输出再次核对，不以本条较早结果覆盖最终测试。

首次返修输出保留为 `revision-r3-compile.log` 和 `revision-r3-checks.log`；R4 后的最终输出及版本变化另见 R4 证据。

## 边界

上述检查不是完整 Forge 启动、整合包城市施工或玩家世界验收。完整构建与部署仍以 [交付说明](README.md) 中实际结果为准；没有新游戏 jar，也没有实机帧时间对照。
