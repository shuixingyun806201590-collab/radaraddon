# WX-PERF-1 独立审查

审查者：`/root/weather_perf_independent`；只读子审查：`perf_tools_readonly`。日期：2026-12-10（Asia/Shanghai）。审查者未参与实现，未推送或合并。

## 结论

**文档、复现工具、实验补丁与证据归档准入；本轮性能优化没有通过，全部生产候选撤回的决定正确。** 未发现需要修改生产代码或新工具的具体阻断问题。本结论不批准任何实验 patch 进入生产，不代表完整构建、实机或 FPS 验证通过。

审查对象为已推 `ff9bc3282e4c63a32ffb8293a671774fa640bcdc`，tree `721580f1e38b298a1a9e47619c23aacd7120e3e0`，[PR #33](https://github.com/shuixingyun806201590-collab/radaraddon/pull/33)。基线为 `013489afba8ce2a3cdba4e2b4b80539472e3eecc`，tree `a980a847ca423f424f4b46da928482759353bd71`。

卡头、§5和交接的发布状态由执行者收尾；正常PR合并、最终整合线及收尾提交范围由根节点核对。本报告不把这些后续动作写成已完成。收尾须保留已审实验文件原字节，不增加生产差异。

## 身份与固定验收

独立读取GitHub提交、比较、树及文件元数据：候选唯一父提交就是冻结基线，ahead 1 / behind 0；全部39个变更文件的远端Git blob与冻结本地字节匹配。没有 `src/` 或既有夹具变更。候选和基线完整 `src` tree同为 `d17db11be7573d0cba38c4f02da5ef2a0769730a`。固定§4为1678字节，SHA256仍为 `dce12c4b3ac8ff7889c44724884610a25efd34171d7acc0f40d5b2b0d1b1ef49`。[identity.json](identity.json)记录的是已审ff9快照；后续任务卡回填不改写该历史身份。

| 固定项 | 状态与证据边界 |
| --- | --- |
| 1. 缓存尺寸、容量、样本、刷新和所有权 | 完成（最终交付）：完整正式源码/资源树相同，实验仅保留patch。 |
| 2. GLSL质量与覆盖 | 部分：独立真实资源18项通过，阈值未变；最初282项受控报告缺精确harness快照，不能宣称其全部独立复现或完整覆盖。 |
| 3. 双缓冲反馈、平衡计时及撤回 | 完成（证据和撤回规则）；稳定收益未成立。所有不利批次保留，生产候选全部撤回。 |
| 4. GL契约、生命周期与draw绑定 | 部分：已归档owner297、draw26、入口32项结果可追溯；审查代码及边界，没有重跑Java或将recorder说成Forge。正式owner/夹具无差异。 |
| 5. 原断言、对照和近似说明 | 完成：既有夹具恢复，实验patch可重放；不强造旧版画质失败；精确顶层与有界光学截断区分；首次夹具失败保留。 |
| 6. 已推身份、独立审查和发布边界 | 部分：已推身份/独立审查完成；最终发布与合线由根节点收尾。Forge离线缓存阻塞及实机限制未关闭。 |

上述“部分”没有被转换为生产优化通过。经济、存档、协议、VS坐标、tick IO和静态生命周期本次均无生产差异。

## 独立完成的验证

从远端额外核对36个基线生产/既有工具文件。随后在独立目录重放baseline、cache_only、final_atlas、candidate_3d和bind_dedup五个变体；六份patch先 `git apply --check` 再应用，各变体15个shader及涉及owner/夹具的SHA均与记录匹配。正式工作副本未应用实验patch。命令与身份见 [patch-replay.json](patch-replay.json)。

共享GPU锁下固定 `LP_NUM_THREADS=4`，使用已推 `gpu/shadow_compare.py`、上述重放目录与实际WeatherNoise/Shape128，执行一次 `--real-only`；未传 `--timing` 或 `--quality-report`。**18/18通过，0失败**，每项指标与正式报告一致。输入字节SHA与正式记录相同。

| 最大误差 | 实际值 | 固定门槛 |
| --- | ---: | ---: |
| R16F缓存 | 2.7418136596679688e-6 | ≤3e-6 |
| RGBA32 alpha | 2.980232238769531e-7 | ≤2e-6 |
| 云RGB | 0 | 0 |
| 顶层透射与1的差 | 0 | 0 |

输出见 [quality-only.json](quality-only.json)。后端为llvmpipe LLVM19.1.7 / Mesa25.0.7 OpenGL4.5；仅复验高/斜/低太阳真实资源与顶层检查，没有游戏或硬件结论。

主审亲自重算高/低太阳两组六排列的全部中位耗时、配对比值和胜出次数，以及最后24个配对轮次、96个小批。顺序、均值、比值、完整发布/front均一致：每个total小批两次完整发布，控制项没有缓存生成。

| 最终atlas记录 | 高太阳 | 低太阳 |
| --- | ---: | ---: |
| 完整阶段配对中位比值 | 0.9935705248 | 0.9817543581 |
| 完整阶段更快轮次 | 3/6 | 5/6 |
| 未改合成控制中位比值 | 1.0074129672 | 1.0097764938 |
| 未改合成控制更快轮次 | 2/6 | 0/6 |

高太阳控制项的不利比值1.1927707617仍保留。低太阳缓存局部6/6更快不能替代完整阶段门槛；3D缓存高/低太阳均0/6更快；Java准备阶段绑定去重不在GL计量中。统计重算见 [data-check.json](data-check.json)。**新增性能测量为0次。** 子审也独立重算了96小批，主审未仅转述其结论。

## 工具审查与限制

`gpu/shadow_compare.py:86/114/143/166`实际使用两个R16F目标、完整第7层后发布并在composite draw消费front；`:334`计量循环不在帧内增加readback/finish。`gpu/drift_compare.py:84/99/105`记录完整发布数、交错控制与全部原始小批。脚本、依赖和所引用质量报告SHA匹配。

`java/draw_bindings.py`实际编译四个完整owner/guard类并执行原样composite/repair方法；`:122`在真正draw时捕获绑定，GL/程序/客户端/配置/计时器边界明确。归档 `variants/draw_bindings_3d.py`匹配26项通过报告；当前包装器的回滚后路径修正只声明语法检查。首次guard恢复误计数失败仍在 [失败记录](../evidence/java-draw-bindings-fixture-counter-error.json)。初始受控GPU报告缺精确脚本的限制已披露；正式高/低太阳和ABBA报告具有精确脚本身份。

未发现具体新工具缺陷。未重复旧Java/GL整套、协作编译或已知相同Forge失败命令。综合workspace检查仍为FAIL：基线交接15031字节超过10240预算，稀疏副本缺234个原有文档目标及旧脚本/DH jar；新增链接通过不等于完整checkout通过，见 [document-check.json](../evidence/document-check.json)。未修改检查器或删除其他owner内容。

完整Forge/reobf/seal、发行jar、部署、Minecraft/BSL/听感及硬件FPS均没有新增通过证据。没有在稀疏本地仓库伪称执行完整正式树merge-tree。审查产物见 [manifest.json](manifest.json)。
