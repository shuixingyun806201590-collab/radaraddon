# GPT 代码验收：不通过，退回返修

2026-10-13；审查对象为未提交工作区。设计 base `54e47927c82e66816addb07a8c42cae3aa34f8a6`，现场 HEAD `7419db684e49d2ee3f417a64004e87b1e05201f4`，不能把 HEAD 当本次交付 SHA。新 V2 文件尚未跟踪；逐文件 SHA256 见 [复现日志](gpt-regressions.log)。审查以真实 diff、新增源码、生产调用检索及测试为依据，不按截图总结放行。

本轮只增加审查脚本/报告并更新任务卡、短交接；未改游戏源码、未打包、未部署、未进游戏。不需要重启或重新入库。实现仍由 Grok 负责。

## 实际验证

- 亲自运行 `python tools/ai/test_ds_v2_model.py`：PASS 44，退出 0。
- 亲自运行 `python tools/ai/test_ds_workbench_g0.py`：PASS 92，退出 0。仅证明各脚本已覆盖的逻辑，不等于阶段放行。
- 新增并运行 `python docs/ai/reviews/ds-ai-workbench-v2/gpt-regressions.py`：9 个契约断言均 FAIL，退出 1；脚本直接编译/调用 `deadlystrike/v2/*.java`，没有重写生产模型。[脚本](gpt-regressions.py)、[完整输出/版本/源文件哈希](gpt-regressions.log)。它是保留给返修的红测试，修好后应退出 0。
- `compileJava`：实现者报告成功；本轮未复跑。现有 kernel 证据仍写 PASS 35，与当前44项不一致。`reobfJar/sealCores`：NOT_RUN，不满足 G6。已有确定失败，无需为拒绝结论重复构建。
- 网络 handler、实际飞控、NBT、返航为静态调用链审查；没有声称跑过 Forge、真实 host round-trip 或游戏行为。

以下路径均相对 `src/main/java/com/yourname/radaraddon/`，行号为审查时工作区。

## 阻塞问题与返修依据

### 1. P0：新网络入口允许未授权跨船修改（A09 FAIL）

`deadlystrike/DsAssetCommandPacket.java:61–75,102–109` 只核对 sender 非空，直接信任包内 shipId、pos、nosePresent。既不检查所有权/grant/维度/host 世代，也不验证坐标所属船。已连接客户端可对任意船号排队换脑，并把同份数据写到另一坐标的 host；错误坐标不妨碍已经 queue 的修改。先核验权威目标与授权，再创建草稿及提交；武器存在性由服务端解析，拒绝请求必须零副作用。补实际 handler 的假船号、跨船坐标、过期授权测试。

### 2. P1：实际飞行链没有真实态势输入，也没有消费提案目标（R03/R09/R12 FAIL）

`ai/FighterAirPilot.java:2851–2885` 读取 `DsV2Bindings.situation`；对生产源码定向检索仅发现读取，没有任何 setter 调用。因此进入 V2 后每拍走 `DsSituationSnapshot.cruise`，无空中目标、无投弹阶段。随后直接 return，跳过旧 `refreshAim/refreshGraph`。适配器的 FLIGHT_MANEUVER 只设置 PURE 再调用旧 drive，未消费 proposal.targetId/speed；BOMB_RELEASE 仍用全局 targetShipId。不能称“轰炸+机炮主场景接通”。需真实目标/挂载快照与明确飞控/投弹适配，测试实际 tick 接缝。

### 3. P1：保存/返航编码丢参数、武器绑定和依赖；缓存误复用旧配置（M04/M07/L04/A06 FAIL）

`deadlystrike/v2/DsAssetCodec.java:15–39,119–125` 未编码 params、weapon、dependencies；decode 清空参数和依赖，仅按 instanceId 恰为 gun_attack 补默认枪。原轰炸武器绑定及复制枪实例绑定都会消失。`DsModuleCompiler.java:59–64` 使用同一不完整编码作缓存键，只改参数会取回旧 spec。红测试分别证明四项失败。编码必须保留所有语义字段及锁定依赖，缓存键覆盖完整语义；不能用实例名字恢复提供器。

### 4. P1：完整保存/导入成功却没有持久化船体（A06/U02 FAIL）

`deadlystrike/v2/DsBlueprintService.java:47–59` 只算 hullHash 再保存 manifest；仓库没有 hull blob。`importPackage:85–100` 验证外部 hull.bin 后也只保存 manifest。红测试证明 saveFull 返回 OK 后仓库找不到传入船体字节。现有44项以 `{1,2,3,4}` 充当 hull，测试只查模块存在/hash；不能证明移除源包后仍可使用。保存和导入须原子提交船体及依赖闭包，并从目标仓库独立重导/解析。当前 UI 只有添加、保存方案、应用、返回；FULL 只是 handler 返回 PLAN_ONLY 的分支，并无完整保存按钮。

### 5. P1：首次保存之后无法再保存；重试甚至无需重启就失去幂等（A03/A04/A20/U04 FAIL）

`DsAssetCommandPacket.java:81–83` 每次 new repository、固定 revision=1；`DsBlueprintService.java:40` 固定 expectedRevision=0。`DsAssetRepository.java:15,31–47` 请求记录仅存在对象内存；第二次保存/ACK丢失重试都得到 CONFLICT。`DsAiWorkbenchScreen.java:50` 所有船和玩家均用名字 bomber，竞争同一文件。红测试证明“重建仓库后重试”和“添加能力后再保存”失败。使用独立资产ID、真实CAS版本、持久请求结果及 actor 隔离。仓库只有 current.txt，也未保留固定历史 revision。

### 6. P1：热更重置运行状态；普通应用与返航生命周期混淆（R05/L02/R15 FAIL）

`DsV2Bindings.java:53` 每次 poll 都 new DsBrainRuntime；构造器将 generation 固定1，武器cooldown=0，模块状态重新创建。红测试证明完全不变的方案重新应用也清空运行时冷却。这里证明的是V2冷却丢失，未声称真实 AiNoseGun 射速已被绕过。需对未改实例映射状态、对共享武器保留余量/冷却，世代真正单调变化；普通应用不得按补给处理。

### 7. P1：缺枪仍暂停主任务，导致无人控制（R02/R04/U01 FAIL）

`DsBrainRuntime.java:113–132` 轰炸模块发现威胁即停，但缺枪模块立即 BLOCKED、不产提案；没有枪模块时也一样。红测试证明这一拍没有轰炸飞控。应该在可执行自卫提案赢得资源时暂停主任务；不可用/禁用模块不能抢占。另需保证 chaseTicks 按实际获准时间推进，不能在 propose 阶段无条件增长。

### 8. P1：NBT只存字符串，没有重载绑定与世界清理（L01/L03/L08 FAIL）

`block/entity/BvrAirBrainBlockEntity.java:192–205`、`DsConsoleBlockEntity.java:104` 只取字符串，未解码/编译/绑定；运行时仅由网络 APPLY 和 RTB adopt 创建。全新进程读档后没有 V2 runtime，会走 V1；损坏非空字段也未阻止 V1。`DsV2Bindings.clear/unbind` 在生产中仅返航有 unbind，无世界关闭/host移除清理。静态 Map 仅按 shipId；`DsWorkbenchHost` 的 SESSIONS 也无清理。切世界相同船号有继承旧状态的风险。需真实 host load/save/claim/卸载入口测试，且保留未知原始NBT类型和值。

### 9. P0：V2返航继承按距离认船及先删后生，可能覆盖旁船或丢船（L04/L09/A13 FAIL）

`deadlystrike/DsRtbRefresh.java:78–81` 内存 JOBS 入队后立刻删旧船；`findNewShip:136–159` 在80格内按平面距离找任意船，不检查请求标记、创建时间、名称或回调；新增 `adopt:178–188` 将V2脑直接绑定这个猜出的船号。旁边已有船或spawn失败时会错绑；删除后重启会丢内存任务。旧算法本已如此，但本次把V2接到此路径不能算完成新契约。需持久pending、精确marker/回调、隔离生成后交换，未READY禁止各AI运行；失败保留旧单位。

### 10. P1：工坊打开的不是所选蓝图草稿（M01/U01/U07 FAIL）

`client/screen/DsLibraryScreen.java:203` 只传宿主 pos/shipId，不传选中资产ref；`DsWorkbenchHost.java:25` 无V2 runtime时直接新建默认 bomber，既不读取选中蓝图，也不迁移当前V1机体/任务。点击应用会替换成默认48m/s方案，无法承诺保留原机体。SESSIONS 按船号共享，两个编辑者会操作同一草稿且没有文档CAS。需按明确资产/场上主机初始化、会话隔离、权威草稿版本及真实提供器解析。

### 11. P1：ACK不能关联请求，且换脑未提交便提示成功（U04/L02 FAIL）

`DsAssetResultPacket.java:12–30` 只有 shipId/code/note；`DsAiWorkbenchScreen.java:54–63` 只比船号，按当前pending解释返回，旧窗口/旧请求ACK可清掉新请求。APPLY 在 queue/remember后立即 OK，不确认 host有效、tick提交或世代；shipId=0 时 queue直接忽略仍报成功。需 requestId/session/docVersion/generation 回执与提交点；错误保留草稿、断线可重试，补真实包编码往返及延迟ACK测试。

## 阶段结论与后续顺序

G0：已覆盖纯逻辑92项PASS，生产权限/保存接缝未全面放行。G1–G5：上述核心契约FAIL；G6：FAIL（必需用例失败、封存构建未跑）。未逐项运行的矩阵项均 NOT_RUN，不能把未覆盖项记PASS。已声明但运行器不执行的 tail_gun/fox2/bvr/agm/countermeasure/heli_gun、自建模块编辑、10份蓝图迁移、分片/导入事务/准确生成、完整UI都仍需补齐，不只是像素美化。

返修先关闭未授权跨船入口及错误返航认领，再完成真实态势/执行/读档生命周期、完整codec与保存事务，然后补剩余G阶段。先让本报告9条生产红测试转绿，再补handler/host/tick/RTB实际接缝测试；不准以mock一个理想调度器代替接线。返修沿用原任务卡，不自动派发、不部署。
