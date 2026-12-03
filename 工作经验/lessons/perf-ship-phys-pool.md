# 战役舰掉物理帧：SRG 反射让 AiFarKeep 失效，TAOV 回池循环堆整船

- 状态（2026-12-03补正）：旧 SRG 修复已在安装包6419ada3469d；本轮回收重试专项/真实依赖局部编译通过，未打包，运行待验。
- 适用范围：MC 1.20.1 Forge 生产 jar（SRG 运行名）、TAOV 池、VS 2.3；2026-11-06
- 检索词：PhysTPS 掉帧 xgetl OUT_OF_RANGE 回池 换船号 watched ships 反射 getLevel m_58904_ AiFarKeep keepFromManager
- 来源：[任务卡](../../docs/ai/tasks/2026-11-06-perf-ship-phys.md)；`AiFarKeep.levelOf`、`CampaignBodies.blocksPoolDiscard`、`TaovAiBridge.purge`

## 事实与根因
- 织进 TAOV 的回调里用 `be.getClass().getMethod("getLevel")` 取 level。开发环境能跑，生产 jar 里 Minecraft 方法是 SRG 名（`m_58904_`），反射字符串 reobf 不改 → 恒 null。`keepFromManager` 因此认不出战役船；飞机靠我们驾驶员的 `touch(ours=true)` 幸免，舰船没有 → 1800 格刷出后被 OUT_OF_RANGE 收回。
- TAOV 回池保留整艘船体；每轮回池+重刷多留一艘 7753 块船（1 小时 5 个船号，159 回池后仍在 watched ships）。
- 物理 HUD 的 `voxels` 是全世界已加载体素区块数，不是单船方块数。
- 未知：池位船体是否 static / 是否在加载地形中（下次看日志 `suspects` 的 `POOL static y`）。

## 修复与无效尝试
- 有效（待验）：`instanceof BlockEntity` 直接调用（编译后 reobf 映射），回退 `SrgInvoke.first(be,"getLevel","m_58904_")`；战役单位每秒 `keepCampaign` 直接 bump AIManager；回池的 ≥2000 块战役船体经 `TaovAiBridge.purge` 删除（只限仍在空闲表、无人持有、无玩家）。
- 无效/禁止：拦下全部回池（池船占满活槽，441ff95a）；降 VS lodDetail（大船互卡）；猜"Trackwork 每物理步射线"——VS 2.3 没有物理线程射线 API。
- 不能泛化：其他用裸 `getMethod("<MC 方法名>")` 的地方（ArenaAiTargeting、AiGasBlind、TurtleLaunchGuard）同样会在生产 jar 失效，需各自改。

## 下次如何验证
1. 战役刷出 xgetl，10 分钟内 latest.log 无 `TAOV pooled hull`；若有，行内 `farKeep` 不应是 `no_level`。
2. 回池后约 1 s 出现 `taken out of TAOV's pool and deleted`；新版只在确认删除后输出成功。
3. 掉帧时 latest.log 有 `[vsphys] PhysTPS … suspects #id 蓝图 …`，报告事件下有船号。
4. 记录修后 PhysTPS 实测值。

## 定位入口
`ai/AiFarKeep`、`ai/SrgInvoke`、`campaign/CampaignPoolPurge`、`campaign/CampaignBodies`（purgePooled/keepFromTaov）、`vs2/PhysLowTpsSuspects`、`vs2/PhysSuspectRank`；测试 `tools/ai/test_perf_ship_phys.py`。

## 删除失败的遗留船（2026-12-03）
生产路径原先在调用 purge 前就丢弃重试队列，purge 又在 VS 删除前移除 available/persistent。VS 删除失败时，船体还在但已失去池身份和重试机会。不是“每秒尝试删除”本身的问题。

修复先解析池记录访问，再通过 VsPhysics 删除；以 VS 全部船表的 ABSENT 确认，缓存缺失、API 返回成功或 UNKNOWN 都不代替确认。确认后才移除池记录并 setDirty。失败保留原池身份及队列，按既有每秒调度重查空闲、持有者和玩家上船；队列原1200 tick期限不续期，到期仍有池船会告警。物理船已经消失但池记录仍在时，重试只补清记录。实际 TAOV unMarkAI 仅修改活船附件/名字，船消失后调用只会报 absent-id，因此删除确认后不再调用它。

test_campaign_purge_retry.py 用实际桥接/调度方法体验证66项，旧 c486b387b 复现失败即遗弃；覆盖删除拒绝、假成功、假失败、异常前后、回执未知、池/战役重新认领、玩家上船、过期、元数据访问失败。test_perf_ship_phys 回归及变异全部通过。真实编译依赖四类 javac 通过；这些不是物理线程、10分钟 xgetl 或 FPS 实机验收。见[当前四项卡](../../docs/ai/tasks/2026-12-03-ai-runtime-perf-four.md)。
