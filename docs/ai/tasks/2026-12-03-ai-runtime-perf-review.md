# AI 性能修复独立审查（供另一会话接手）

GitHub 接手入口：仓库 https://github.com/shuixingyun806201590-collab/radaraddon ，分支 `fix/ai-runtime-perf-20261203`。先读取该分支仓库根目录的 `AGENTS.md`、`AGENTS_HANDOFF.md` 及本任务卡；另建自己的工作分支。下文历史本地路径仅用于原台架定位，不是接手前提；已提交的证据使用仓库内 `docs/ai/evidence/`，未上传的原始 JFR/游戏环境由原会话保管，缺失时明确标注，不能假称已读取。

- 状态：planned；owner/reviewer：由用户转交的独立会话认领；构建负责人：原 AI 性能会话，审查方不重复打包。
- 源码：fix/ai-runtime-perf-20261203 @ a9a5d912b；目录 D:/CodexBuilds/radar-ai-perf-1203；比较基线 cf9c5b88b。
- 主卡：2026-12-03-ai-runtime-perf-four.md。先读仓库根目录 AGENTS.md、AGENTS_HANDOFF.md 和本卡；不加载全部历史。
- 原会话负责最终整合与实机；受控flight-check已通过，15GB性能对照和完整战役仍待验。此任务不启动 Minecraft，不占实测环境，不替换任何正式 jar。

## 本轮目标
独立审查实际代码差异及已有证据，优先找会导致误剔除、误删船、失去所有权、同步加载回归或假通过的缺陷。实现者不能自行签审查通过，因此本项确有独立价值。

## 范围与重点
1. f539542e9：AiPilotTickets 静态壳/维度边界；保护结构中心和引用起点的就绪判定、限流/超时及未知不能当安全。
2. e7719392f、ad93f398b：CampaignBodies 的 LIVE 飞机表示租约与 AiFarKeep 高速门；出生保留、减速恢复、共享票 TTL 不误撤、逻辑归属不能因无物理票丢失。
3. eb43c35eb：PartClipBounds、ShipPartCull、BER Mixin 的真实矩阵空间、尾焰/襟翼包围体、虚拟世界/阴影回退。不能用船坞坐标直接剔除。
4. c486b387b、dc05c1ede：统一 VsPhysics 传送、池删除失败保留身份与重试；UNKNOWN 不等于 ABSENT；玩家/野生 AI/新持有者保护；SavedData 落盘顺序。
5. 1a8ecd4da 的 AiFlightProbe：判据是否非空、真实票表/假驾驶员来源、受控巡航与真实战役调度边界。不要把探针直接 purge 当完整生命周期验收。

6. a9a5d912b新增 AiShipBiomeReads 与两处Mixin：只限我方AI船体tickChunk内的BIOMES/create=false，null回退须与原版语义一致；不得影响必需读取/玩家/野生船，scope异常与跨线程不能泄露。新实机诊断见 docs/ai/evidence/2026-12-03-ai-flight-diagnostic；含内存与双控制器混杂，不能据此宣称全部卡顿根因已定。

若已审完1a8ecd4da，只增量审查后续变化，不重复前面的已确认项。

## 执行约束
- 只读原会话工作树；如要写报告，在自己从上述提交建立的隔离 worktree 中写，先登记自己的范围。不要改原会话正在打包的树。
- 读取对应差异和相关真实入口，不全仓扫描。已有专项通过，除非发现新问题/改动，不重跑。主卡中失败尝试不重复。
- 当前已有8GB原生计数/裁剪接线证据，但8GB存在分配停顿，FPS收益无效；15GB及新版飞行仍待验。无运行证据不得填通过。
- 发现缺陷给源码行、触发条件、影响、建议最小修复和必要回归；不要为凑问题提出无证据的大改。
- 仅在自己的隔离分支做明确的审查修复；任何重叠实现先交回原会话，避免同时修改桥接/票/渲染类。

## 交付
在 docs/ai/reviews/2026-12-03-ai-runtime-perf-independent.md 写审查结果：审查提交、范围、缺陷、未决实机项、是否具备进入实机的条件。给用户报告路径与提交号；不声称已部署或全面验收。若暂无缺陷，明确实际查过的边界及证据限制即可。
