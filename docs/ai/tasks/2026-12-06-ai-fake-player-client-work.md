# TAOV假玩家客户端工作裁剪

- owner/构建/实机：原AI性能会话；分支perf/ai-fake-player-client-work-20261206；基线9b71c8450，生产包eaa915bc4c7e。用户要求多AI掉帧优化、已过不重跑、不每步打包。
- 范围：AiPilotClientWork、MixinAiPilotClientTracking、AiPilotCommands的只读fake_work命令、Mixin登记及专项。无存档/协议变化，不改其他会话树。
- 证据：实际Forge1.20.1 ChunkMap.move先遍历所有TrackedEntity，后完成section/DistanceManager/PlayerMap更新，最后按viewDistance+1枚举区块发送。TAOV0.7.21 MixinChunkMap.doNotSendUpdate已经在内层取消AiBoundFakePlayer发送；外层扫描与对象分配仍发生。
- 实现：仅精确TAOV AiBoundFakePlayer（且是Forge FakePlayer），首处发送循环半径读取改-1，使半径+1=0、最多旧新中心各一次；后续isChunkInRange使用的原视距不改。保留完整move尾部和VS/C2ME钩子。实体候选只保留假人自身TrackedEntity，使真人观察假人自身的分支不丢，省去其他实体向假客户端的更新。
- 不动：寿命、归属、每拍位置、玩家登记、加载票状态变化、VS独立forceWatchingShips、野生AI回收。普通玩家、其他FakePlayer和控制学CameraBoundFakePlayer不匹配。
- 新诊断：/radar_ai fake_work，只读累计命中，不作为FPS收益。
- 当前结论：源码b04ef09496e3、正式海猴7CFC382C已部署；专项/封存/8架功能与可见性已过，严格FPS前后对照及20km自主对抗仍待验。测试进程正常退出。

- 新专项tools/ai/test_ai_pilot_client_work.py：实际helper21项通过；old-radius和lose-own-tracker两个反例均检出。实际Forge ChunkMap.move字节码验证DistanceManager/PlayerMap更新在首处发送半径读取之前；实际TAOV内层取消发送验证通过。首轮测试方法范围提取误包含后续方法已纠正，无生产代码回退。
- 本批开始一次reobf/seal构建，尚未部署/实测；不将候选2000→自身1个的离线结果描述为FPS提升。

- 审查新增发现：仅缩小move实体候选会让其他入口建立的假人seenBy配对滞留。增加TrackedEntity.updatePlayer接收者门，调用原版removePlayer清理已有配对后取消；真人观察AI仍保留，VS独立观察者不变。首包9b6a34499已编译封存但不部署，待此保护与用户新改名一起完成。
- 用户追加6雷达去真实代号/名字：中英文方块/物品名与AirborneRadarProfile控制台显示一致改名；注册ID、参数和模型不变。名称为机载雷达、倒卡雷达、机械扫描雷达、无源相控阵雷达、高性能无源相控阵雷达、有源相控阵雷达。
- 新观察关系专项tools/ai/test_ai_pilot_audience.py：实际Mixin回调2005项通过（其中2000个旧配对清理且保留真人），移除removePlayer反例检出；不重复原21项。两种语言各12项显示名及6个控制台名称已检查仅字符串变化。

- 最终候选首次编译发现私有内部类 updatePlayer 无注解处理器映射，未部署失败产物。改用已核对实际 SRG 的双方法名与私有字段别名，保持原版 seenBy.remove + ServerEntity.removePairing 清理路径。仅重跑受改动影响的观察关系专项：2005 项及泄漏反例通过。

- 隔离启动候选0768/2EF1378C失败：项目正式包不含refmap，MixinAiPilotClientTracking的Mojmap move目标未解析。改为已核对1.20.1正式SRG m_140184_/f_140126_，require=1继续保留。失败仅隔离实例，正式eaa/1FF0未动。前次dirty=true仅构建时新增测试工具（随后5b9c17909提交），游戏源码无差异；本次干净提交重建。

- 第二次隔离启动越过ChunkMap注入，加载世界时发现TrackedEntity字段被整合包访问变换器开放，Mixin禁止非private目标的aliases。不再依赖字段别名，Shadow直接采用正式SRG字段名；清理算法不变，不重跑其2005逻辑检查。候选5771仍未部署。

- CCA1E772候选实际0/1/4/8完整END、正常退出，8架客户端登记、两项裁剪累计15999。但截图看不见机体，不能判显示/FPS通过。日志每架ArenaAI.forceTeleport均destLevel=null；实际基线仍使用旧维度字符串，而d0321ec2c已修此处。仅带入forceTeleportTo→现有VsPhysics.teleportPose，不带入旧分支其余20km或雷达差异。下一轮仅直接8架功能/显示复核；一次暂停菜单污染1架前视采样已标无效。

## 最终验收与交付

- 2026-12-06：最终b04ef09496e3 clean，reobfJar + sealCores通过。仅更改受实机失败影响的目标，不重跑已通过的21/2005逻辑检查。
- 直接8架功能专项完整END stages=2、客户端8架、正常退出0；截图放大确认前后两排各4架完整显示。两项无效客户端遍历裁剪计数1259→3787。
- 更正前述“不可见”推测：原尺寸截图中灰色机体被误看成远处地形，放大后可分辨，不应将它写作代码缺陷。传送路径destLevel=null是独立日志实证，旧分支已有修正已移植，最终轮不再出现该错误。
- 10GB功能测试不等于常用15GB帧率对照；第一轮1架前视有暂停/最小化干扰，不引用其FPS。固定姿态机体验收不等于高速自主作战或20km验收。
- 证据：[summary](../evidence/ai-pilot-client-work-20261206/summary.json)、[原生记录](../evidence/ai-pilot-client-work-20261206/probe.log)、[八机截图](../evidence/ai-pilot-client-work-20261206/eight-visible.png)。
- 海猴正式SHA256：7cfc382c24a64ea9c6d6ff9f924541486bbe1e8b0756a684d3cbec9bb6015ef2。部署前确认无游戏进程、正式基线仍1FF0A3A6，旧jar备份并核对；替换后hash一致。备份build/deployment-backups/20261206-ai-fake-player-radar-names。其他包/专用服未同步；玩家存档/配置未动。
- 六雷达方块/物品/控制台显示名：机载雷达、倒卡雷达、机械扫描雷达、无源相控阵雷达、高性能无源相控阵雷达、有源相控阵雷达。注册ID/参数不变。
- 手动观察指令：/radar_ai fake_work（累计命中，不是FPS成绩）；/cai spawn default noxes-FOX3 沿用原召唤方式。
- 后续：在足够内存时，以相同场景/堆大小比较保留传送修复的旧版与优化版，分析客户端帧时间、服务器CPU和渲染。不要用暂停/看不到机体/堆不同的样本比较，也不要重跑已通过专项。
