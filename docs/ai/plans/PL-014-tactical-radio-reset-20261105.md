# PL-014 战术电台架构审查与重置升级（RADIO-R1）

- 类型：疑难决策 + 版本路线（子系统重构）
- 作者：RADIO-R1 会话（Claude Opus 5.5 / 高）｜拍板：用户｜复核：主会话
- 状态：R1 第 1–5 批已合整合线；D1–D8、E1–E8 用户 11-05 已拍板；R6 已实现待审（[R6 卡](../tasks/2026-11-05-r6-ai-wingman-support.md)，`feat/radio-r6-wingman`）
- 基线：`integrate-20261014@032ced36`｜分支：`feat/radio-reset`（只推分支，不合线、不开 PR、不部署）
- 上游：[PL-003 战术网](PL-003-tacnet-20261015.md)（1.1 方案二，N2–N6 未开）、[N0 IFF 持久化](../tasks/2026-10-15-n0-iff-persist.md)（已合：`IffRegistry.setByPlayer/adopt`）、[N1 改名](../tasks/2026-10-15-n1-radio-rename.md)、[ACM R3 联合任务](../tasks/2026-10-18-acm-r3-joint-tasks.md)
- 技术卡：已查 [索引](../../../工作经验/tech/INDEX.md)，无电台/标点卡；网络读 [网络容量](../../../工作经验/lessons/network-capacity.md)
- 用户原话（11-05）："我们有个战术电台，这一块的架构和重置升级你来做。"

范围：**战术电台（radionet）**。报务电台（频率电报/SVC，`RadioOpenPacket`…`RadioPresencePacket`）、公司电台（`company_hall`/GAL 教程）不在本卡，只在边界处列出。

---

## 1 现有架构（源码 @032ced36）

前缀 `src/main/java/com/yourname/radaraddon/`。

### 1.1 数据模型
| 概念 | 实体 | 权威所在 | 说明 |
|---|---|---|---|
| 网 | 无独立实体；**网 = 维度 + IFF 码**（1–9999） | `IffRegistry`（N0 已存档，`radaraddon_iff`） | 同码即同网；知道 4 位码就能入网（PL-003 风险 1） |
| 站点 | `TacticalRadioBlockEntity`（NBT `IffCode`/`Callsign`）＋ `AirborneFcrBlockEntity`（机载火控兼电台） | BE；内存索引 `RadioNetIndex`（每维 `pos→RadioStationSnap`，仅已加载） | 呼号同网唯一（仅查已加载站） |
| 标记 | `RadioMarkSnap`：owner/iff/code(11–99)/xyz/t/兵牌 aff·fn·src | `RadioNetSavedData.marks`（每维，`radaraddon_radio_net`） | 每人每网 3 个；15 分钟过期 |
| 呼叫（支援请求） | `RadioCallSnap`：from/to 电台、任务 FIRE/AIR/SPOT、预制语 csv、备注、标记码、status/phase、mto | `RadioNetSavedData.calls`（≤64） | 流程：呼叫→（回读）→收到/照办→MTO（象征报文） |
| 联合任务 | `RadioJointTask`（挂在呼叫上，server-only，`joint` 子标签 v1） | 同上 | AI（ACM R3）复用呼叫表；`fromRadio/toRadio=ZERO` |
| 远程支援 | `MiluStrikeJob`（内存 `JOBS`）、`MiluStrikeZone`（内存 `ZONES`） | 内存，不存档 | 付绿宝石券；挂起→地图/激光开火→30 s 来袭→逐轮扣券 |

### 1.2 存档
- `RadioNetSavedData`（`radionet/RadioNetSavedData.java:18`）：`next`、`marks[]{o,n,i,c,x,y,z,t,af,fn,src}`、`calls[]{id,i,f,fn,fc,fr,tr,tc,m,p,r,mc,s,t,ph,mto,joint?}`。无版本键；`prune()`（`:123`）在读路径调用。
- BE NBT：`IffCode`、`Callsign`（`TacticalRadioBlockEntity.java:120-121`）。
- Milu 任务/无破坏区：**不存档**。

### 1.3 同步（全部走主通道 `radaraddon:main`，协议 375，主通道 251 包）
| 包 | 方向 | 内容 | 触发 | 接收者 |
|---|---|---|---|---|
| `RadioNetActionPacket` | C→S | op(0–13)+radio+target+int+str(280)+xyz | 每次操作 | — |
| `RadioNetSyncPacket` | S→C | **全量**：self + 同网全部站点 + 同网全部标记 + 同网全部呼叫 | 每次操作后 `syncNearNet`；打开界面；对讲机 | 当前站在**任一同网电台 10 格内**的玩家 |
| `MiluStrikePacket`/`MiluStrikeFirePacket`/`MiluHoldSnapPacket` | C→S / S→C | 挂起呼叫 / 开火·取消 / 状态 | 轮盘/地图/激光 | 本人 |
| `SetIffCodePacket` | C→S | 雷达面板也能给 FCR 设码 | — | — |
单次全量包上界约：站点 N×~90 B + 标记 M×~70 B + 呼叫 64×~400 B ≈ 30 KB；一次操作对每个"在电台旁的同网玩家"各发一份。

### 1.4 权限与校验（现状）
- 物理接近模型：所有 op 要求玩家在电台/FCR 10 格内（`NetworkGuards.requireNearBlock`）；无主人/成员概念。
- 坐标：`isFiniteVec` + 距玩家 ≤2100（标记/移交），Milu ≤2500。
- 标记删改：只能删改自己的（owner UUID）。
- 呼叫回复：**只按 IFF 判同网，不判收件站**（见问题 S1）。

### 1.5 耦合
```
TacticalRadioBlock ─use→ RadioNetOps.openGui ─→ RadioNetSyncPacket → RadioNetClient(静态缓存)
   │                                                     ├→ TacticalRadioScreen / RadioCallsignPanel / RadioRemarkScreen
   │                                                     ├→ RadioWheelOverlay（轮盘：标记/呼叫/收到/Milu）
   │                                                     ├→ worldmap/RadioNetMarksOverlay + RadioNato*（标图）
   │                                                     └→ AirborneFcrScreen（嵌套打开）
TacticalRadioBlockEntity ─tick20→ IffRegistry.adopt + RadioNetIndex.put
AirborneFcrBlockEntity ─→ RadioStationPublish.fromFcr/bindFcrIff（FCR 兼站点）
RadioNetOps.handoff ─→ NavalFcSavedData.board.cuePoint（CIC）/ AirborneFcr.setGpsPoint（FCR）
DsJointTasks（ACM）─→ RadioNetSavedData.calls(+joint)、RadioNetIndex.sameIff + ExistingBlockEntities（通信链判定）
MiluStrikeOps.mayBreak/mayBreakAt ←─ WeaponDestruction(Service)、ClusterSubOps、HeavyBombOps、TrackCrushLevel、CampaignRaids、FarRocketOps
FiresupportcallermortarItem（对讲机）─→ findNear + sendSync；LaserPointerOps（激光标记、Milu 激光收束）
IffShipDevices / StationIff（IFF-1）读电台 IFF；ServerEvents 维度卸载清索引
```

### 1.6 客户端 UI 流程
右键战术电台 → 服务端 `openGui` → 同步包(openGui=true) → `TacticalRadioScreen`（IFF/呼号面板、站点列表、收件箱、回执按钮、MTO）；手持对讲机/按键 → `RadioWheelOverlay` 轮盘（标记、清除、呼叫+预制语、收到、Milu 呼叫/取消）；世界地图 → 网内标记/站点叠加、北约兵牌菜单 `RadioNatoMenu`（改兵牌、移交 FCR/CIC、Milu 开始打击）。

---

## 2 问题清单（证据：文件:行，@032ced36）

### Bug / 安全
| # | 级别 | 问题 | 证据 |
|---|---|---|---|
| B1 | 高 | 同步包解码只读前 64 个站点/标记/呼叫，**不消耗剩余字节**；服务端编码不设上限。同网 >64 站点或 >64 标记（≥22 人各 3 标记）时后续字段错位 → 解码异常/断线或乱数据 | `network/RadioNetSyncPacket.java:53-60`；编码 `:40-45`；`RadioNetOps.sendSync:132-142` |
| S1 | 高 | 回复/回读/MTO 只校验"同 IFF"，不校验收件站：同网任何站可替别人回"照办/收到"；`callId=0` 时回落到**同网任意一条**未回复呼叫（轮盘"收到"即走这条） | `radionet/RadioNetOps.java:635-655`（`findCall`）；调用 `:464`、`:493`、`:512`；`client/RadioWheelOverlay.java:615` |
| S2 | 高 | **Milu 免破坏区可白嫖**：选"不破坏"→开火→来袭前取消，券全额退回但无破坏区不撤销；区内**任何来源**的爆炸/破坏都不掉块（半径 64+散布，最长 600+200+6×120=1520 tick≈76 s），可反复刷成基地护盾 | 取消退款 `radionet/MiluStrikeOps.java:117-131`、登出退款 `:187-193`；建区 `:240-245`；区对全局生效 `WeaponDestructionService.java:537,606`、`TrackCrushLevel.java:76`、`MiluStrikeOps.onDetonate:197-224` |
| S3 | 中 | 改兵牌 `OP_PATCH` 可把来源改成"激光"（绕过激光指示器/IFF 校验），影响空援自动附"激光"预制语 | `RadioNetOps.java:398-399` vs `markAt:278-290`、`call:441-444` |
| S4 | 中 | 呼叫表满 64 时 `remove(0)` 直接删最旧一条——可能是 **AI 进行中的联合任务**，成员不经 `TacticalWing.release` 释放；任何同网玩家刷呼叫即可清空 AI 任务和全网收件箱，且无冷却 | `RadioNetOps.java:420-422`；对比 `DsJointTasks.java:123`（AI 自己"不挤人"） |
| B2 | 中 | 客户端缓存 `RadioNetClient` 退出/换存档不清：世界地图显示上一个存档/服务器的网内标记与站点；轮盘用旧 `radio` 坐标发包 | `client/RadioNetClient.java:14-18`；`ClientDisconnectGuard.java:35-67` 未清 |
| B3 | 低 | 地图标记离开电台后永不过期（客户端无 TTL）；服务端 15 分钟已删，地图仍显示 | `RadioNetMarksOverlay.java:46,65`；`RadioNetSavedData.TTL_TICKS:19` |
| B4 | 低 | 改 IFF 后不重查呼号唯一性 → 同网重名 | `RadioNetOps.setIff:176-194` vs `setCallsign:209` |
| B5 | 低 | 兵牌 aff/fn 字节不校验（客户端可塞任意值）；预制语不去重 | `RadioNetOps.java:275-277,396-397`；`sanitizePhrases:703-714` |
| B6 | 低 | Milu 任务、免破坏区只在内存：崩服丢已扣券（正常停服走登出退款） | `MiluStrikeOps.java:55-56` |

### 性能
| # | 问题 | 证据 |
|---|---|---|
| P1 | 每个操作 `syncNearNet`：对全服每个玩家 `findNear`（遍历全维站点 + 每站 `getBlockState`）再发全量包 → O(玩家×站点) + 全量序列化 | `RadioNetOps.java:168-174`、`findNear:76-93` |
| P2 | `RadioNetIndex.all/sameIff/get` 每次整表 copy | `RadioNetIndex.java:36-63` |
| P3 | AI 通信链判定每次遍历同 IFF 全部电台并逐个 `getBlockEntity`；按"单位×任务×站点"每 tick 调 | `DsJointTasks.java:79-101`（ACM owner 文件） |
| P4 | `sendSync` 与 `openGui` 两段完全重复的全量收集；读路径里 `prune` 写存档 | `RadioNetOps.java:126-166` |

### 耦合 / 重复 / 过时
- C1 站点发布两份实现：`TacticalRadioBlockEntity.publish:97-115` 与 `RadioStationPublish.put:22-40` 逐行重复。
- C2 网身份硬编码为 IFF 码，散落在每个 op 的 `self.iff`；后续 PL-003 N3"网实体"会全量返工。
- C3 Milu 免破坏判定被 7 个破坏模块直接调用（`MiluStrikeOps.mayBreak*`），支援子系统成了全局破坏闸门。
- C4 AI 联合任务寄生在玩家呼叫表（同 IFF 时玩家收件箱看到 `AI-<id>` 呼叫，可被玩家回复/挤掉）。
- C5 `status` 与 `phase` 双字段同义（协议 316 遗留）；`OP_MARK` 4 参重载、`ack(radio)` 无参重载、`mto` 为象征报文"无弹道"。
- C6 AI 链路只认 `TacticalRadioBlockEntity`，不认机载火控站点，与玩家网口径不一致（`DsJointTasks.java:93-95`）。

### 体验痛点
- U1 共享态势图只在"站在电台旁"时刷新；离开即冻结（B3）。PL-003 已指出"支援入口藏在电台界面里"。
- U2 呼叫只能发"自己的全部标记"，不能选点；收件箱无"已完成/取消"。
- U3 Milu 与玩家呼叫两套入口，叫了 NPC 又叫玩家可能重复打击（PL-003 风险 4）。

---

## 3 目标架构

```
radionet/
  core/ （纯逻辑，无 Forge 事件；可被 javac 替身直接测）
    RadioNetKey        网标识（现在 = 维度+IFF；N3 换成网实体时只改这里）
    RadioNetRules      权限/校验：谁能回哪条呼叫、兵牌合法性、限流、驱逐策略
    RadioNetView       为某玩家/站点构建有界视图（上限、排序、裁剪）——同步唯一出口
  store/  RadioNetSavedData（加 `v` 版本键，旧档无键=v0 原样读）
  index/  RadioNetIndex（+ 按网分组、按船查站、无拷贝只读视图）
  ops/    RadioNetOps（只编排：校验→改 store→通知 sync）
  sync/   RadioNetSync（脏网集合 + 每 tick 合并发送；R2 起独立通道 + 增量）
  support/ MiluStrike*（支援提供者；免破坏区改为"只免本任务弹药"，D2）
  joint/  RadioJoint*（AI 任务，R3 起与玩家收件箱分表，旧档迁入）
```
扩展点：`RadioNetKey`（网实体）、`RadioNetRules`（权限策略，D1）、"支援提供者"接口（玩家站/Milu/AI，PL-003 N4）、"态势图源"（地图/吊舱/潜望镜标点合流，PL-003 N2）。

同步模型（R2）：独立通道 `radaraddon:radionet`（自有协议号，主通道不再追加）；服务端按网维护版本号，操作只标脏，tick 末对"已订阅该网的玩家"发增量（标记/站点/呼叫 upsert+delete）；订阅 = 最近 N 分钟用过本网电台/对讲机（D5）。

## 4 保留 / 重做 / 删除
- **保留**：方块/物品/BE 注册 ID、BE NBT 键、`radaraddon_radio_net` 结构与键、op 编号与包字段（R1 内）、标记→呼叫→回读→回执流程、北约兵牌、Milu 玩法与价格、IFF 由 `IffRegistry` 权威。
- **重做**：同步出口（`RadioNetView`）、权限校验（`RadioNetRules`）、站点发布（单实现）、呼叫驱逐、Milu 免破坏区归属、客户端缓存生命周期；R2 同步通道；R3 联合任务分表。
- **删除（R2 后，需协议批次）**：`status/phase` 双写中的冗余、`OP_MARK` 无 meta 重载、`ack` 无参重载；主通道两个电台包在换通道时保留占位，不重排编号。

## 5 迁移与兼容
- 旧档：`radaraddon_radio_net` 无 `v` 键按 v0 读，字段原样；新增键只加不改。联合任务 v1 子标签不动。
- 旧方块/物品/ID 不变；BE NBT 键不变。
- R1 全部步骤**不改协议、不改存档结构**；R2 起新通道自带协议号，主通道 375 不动（只在需要删包时随批次升）。

## 6 分步实施卡（R1 = 本会话、无需拍板）
| 步 | 内容 | 协议/存档 | 依赖 |
|---|---|---|---|
| R1-1 | 同步视图 `RadioNetView`：编码上限 64 并优先级裁剪（自身站/最近站、自己标记/最新标记、发给本站/最新呼叫）；解码按声明数量全读、超额丢弃保持对齐；`sendSync/openGui` 合一 | 线格式不变 | — |
| R1-2 | `RadioNetRules`：回复/回读/MTO 只限收件站或同船站；AI 联合呼叫玩家不可回；`PATCH` 不得改成激光；兵牌 aff/fn 合法性；预制语去重；改 IFF 时呼号冲突则清空并提示 | 无 | R1-1 |
| R1-3 | 呼叫驱逐：满额先删最旧已结束/非联合呼叫，进行中联合任务不删；无可删则拒绝；每人呼叫冷却 1 s | 无 | R1-2 |
| R1-4 | Milu：免破坏区绑定任务，取消/登出退款时撤区 | 无 | — |
| R1-5 | 客户端：`RadioNetClient.clear()` 接 `ClientDisconnectGuard`；地图标记按 TTL 过期 | 无 | — |
| R1-6 | 去重与性能：站点发布单实现；`syncNearNet` 按网先取站点再找玩家；索引无拷贝查询 + 按船查站 API（供 ACM 后续用） | 无 | R1-1 |
| R2 | 独立通道 + 增量同步 + 网订阅（D5）——**已做**（任务卡第 11 段） | 新通道 `radaraddon:radionet` v1 | D5 |
| R3 | 联合任务与玩家收件箱分表（旧 `calls[].joint` 迁入） | 新键 | ACM owner 同意 |
| R4 | 权限（D1）、Milu 免破坏语义（D2/D3） | 可能新 NBT 键 | D1–D3 |
| R5 | UI：呼叫选点、收件箱完成/取消、地图"呼叫支援"入口（PL-003 N4 雏形）——**已做**（任务卡第 12 段） | `radaraddon:radionet` v2 | D7 |
| R6 | 召唤友方 AI 队友机（jh17 等 TAOV 蓝图）：盘旋待命、自动打报点附近敌方 AI、呼叫后进场一轮——**已做，待审**；R6-4/5：四机型（jh17、noxes-FOX2、noxes-jdam、rseji-AGM）、弹药无限、油尽飞远消失、闭环模拟台与 `/radar_support probe|selftest`（R6 卡第 6 段） | `radaraddon:radionet` v3；新 SavedData `radaraddon_air_support` | E1–E8 已拍板；`ai/tac` 改动已获同意 |

## 7 需要用户拍板（每项附推荐）
- **D1 谁能改电台 IFF/呼号**：现状任何人走到 10 格内即可改，而改电台 IFF 会改整船 IFF（敌人摸上船即可让你的近防打友军）。①维持；②**放置者/船主锁 + 可授权同网成员（推荐）**，旧电台无主人时首个改码者成为主人；③仅 OP。
- **D2 Milu"不破坏"区语义**：①维持"区内一切爆炸不掉块"（R1-4 已堵取消白嫖）；②**只免 Milu 自身弹药（已有 NBT 标签），删全局区（推荐）**；③保留区但只免无来源爆炸。
- **D3 是否允许玩家选择"破坏方块"的 Milu 支援**：①维持玩家自选；②**服务器配置开关，默认允许（推荐）**；③默认禁止。
- **D4 网身份**：①继续 IFF 码=网（R1 内部抽象 `RadioNetKey` 已为换底留口，**推荐，网实体等 PL-003 N3 架构**）；②本轮直接做网实体（网主/成员/码可换）。
- **D5 态势图推送范围**：①维持"在电台旁才更新"；②**最近 5 分钟用过本网电台/对讲机的玩家都收增量（推荐，需独立通道 R2）**；③全网玩家实时。
- **D6 呼叫限流数值**：R1-3 先用每人 1 s 冷却；是否再加"每人未结呼叫 ≤8"（推荐 8）。
- **D7 UI 重做范围**：①只修痛点（选点、完成/取消、地图入口，**推荐**）；②按 PL-003 N4 任务板整体重做。
- **D8 AI 通信链是否认机载火控站点**：**推荐认**（与玩家网口径一致）；需 ACM owner 改 `DsJointTasks`。

**用户拍板 2026-11-05**（经集成会话转达）：D1 维持现状（不加主人锁）；D2 删除全局免破坏区，"不破坏"只免 Milu 自身弹药；D3 "破坏方块"做成服务器配置开关、默认允许；D4–D8 全部按推荐（D4 IFF 码=网 + `RadioNetKey` 留口；D5 最近 5 分钟用过本网电台/对讲机的玩家收增量、独立通道 `radaraddon:radionet`；D6 每人未结呼叫 ≤8；D7 只修痛点；D8 AI 通信链认机载火控站点，改 `DsJointTasks` 须写清并跑 ACM/DS 回归）。

## 8 风险与验收
- 风险：R1-2 收紧回复权限会改变"在 FCR 上回复同船电台来报"的手感 → 允许同船站点回复以保留；R1-3 拒绝新呼叫的条件极端（64 条全是进行中 AI 任务）才触发。ACM 测试替身已漂移（基线即编译失败），R3 前需 ACM owner 修复。
- 每步离线测试：javac 编译**真实类**（`RadioNetView/Rules/SavedData/Ops 片段/MiluStrikeOps 区管理/RadioNetSyncPacket`）+ 替身，配旧代码失败反例/变异体；回归 `test_iff_registry`、`test_airborne_iff`、`test_iff_intercept`，对比基线不新增失败。
- 编译（gradle）与实机：本容器不可，均**待验**。游戏内验收：两人同网，A 呼叫 B 站，C 站点"收到"被拒；65 个标记/站点场景不掉线；Milu 不破坏→取消→区内 TNT 正常掉块；退出换档后地图无旧标记。

## 9 回顾
（实测后补）

## 10 R6 召唤友方 AI 队友机（用户 11-05 追加需求）

用户原话："研究 taov 和我们目前的 ai 机制……用 vs 实体 taov 的 ai（jh17 和 noxes 这些都是我们的 ai 蓝图）去实现新的支援方式，比如召唤一个 jh17 ai 作为队友（刷出来就是玩家那一方的，会攻击玩家报点附近的敌方 ai），jh17 在玩家召唤的位置盘旋，玩家标记目标后呼叫进入盘旋航线的 jh17 打击一次目标，jh17 就开始进场攻击一次目标。"

### 10.1 现有零件（源码 @776db986，研究记录见本节证据）
| 需要 | 现成 | 证据 |
|---|---|---|
| 蓝图 | jar 内 31 份；对地攻击 7 种 jh17 / jh17-s25 / jh17-jdam / noxes-jdam / jh17-bomb / noxes-bomb / jh17-nuke；生成池权重 0 不自然刷 | `resources/data/radaraddon/ai_schematics/index.txt`、`ai/tac/GaRoster.java:17-27`、`ai_vehicles/bundled.json:21-29` |
| 刷真 VS 实体 | `CampaignBodies.spawnable/find` 取模板（缺蓝图返回 null，防空壳）→ `TaovAiBridge.ensurePoolSlot` → `spawnChunksReady`（只认已加载区块）/`clearSpawn` → `TaovAISpawningUtils.spawnVehicleFromUnit`；`bind` 写 AI_INFO、姿态、初速 | `campaign/CampaignBodies.java:502-537,553-584,606-657`、`arena/TaovAiBridge.java:185-272`、`ai/ground/body/GroundTaovSpawn.java:44-70` |
| 谁来飞 | 对地攻击 AI `GaPilot`（PROGRAM 持杆），`GaDriver.adopt` 显式接管（带 ADOPTED，名单扫描不抢）；旧脑见 `TacRoster.flies` 自动让出 | `ai/tac/GaDriver.java:181-195,233-248`、`TacRoster.java:28-29`、`FighterAirPilot.java:330` |
| 盘旋待命 | 规划器"无目标巡逻"= 绕 `memory.anchor` 半径 700 m、离地 250–500 m | `ai/tac/GaPlanner.java:54,133,207-219`、`GaMemory.java:16` |
| 打一个指定点 | `GaPilot.strikeAt(Vec3)` 设 `fixed`，但只经 `GaDriver.nukeAt`（拒非核弹型）暴露，且 `fixed` 永不清→会反复打 | `GaPilot.java:312-334`、`GaDriver.java:167-175` |
| 一轮的边界 | `memory.passes` 每轮结束 +1（进场→俯冲→脱离→盘旋） | `GaPilot.java:298-303`、`GaPlanner.java:56-79,353-427` |
| 敌我 | 生成黑板 `team=TaovFactionBridge.teamKey(玩家)`、`isFriendly=true`；`IffRegistry.setTransient(船, 网 IFF)`（不存档，DroneStation 已这样用）；黑板需周期重写 | `compat/taov/TaovAllyIff.java:63-83,165-228`、`IffRegistry.java:79-106`、`CampaignBodies.java:500-505` |
| 选目标 | `GaSense.scan` 每 10 tick 取 5 km 内最近的贴地 VS 船/步行玩家，过 `AiMissileTargeting.isLegalBvr` | `ai/tac/GaSense.java:29,39-66`、`ai/AiMissileTargeting.java:338-366` |
| 付费/退款 | MiluStrikeOps 扣券→挂起→取消/下线退；生成类付款幂等日志 `DsSpawnQuote`（RESERVED/TAKEN/SETTLED/REFUND） | `radionet/MiluStrikeOps.java:58-130`、`deadlystrike/DsSpawnQuote.java:113-156`、`工作经验/lessons/ds-workbench-deployment.md:24` |

### 10.2 缺口（必须新做或改别人的模块）
1. **只打敌方 AI**：现有判定做不到"只打报点附近的敌方 AI、不打任何玩家"；需在 `GaSense.scan` 加支援分支（只收战役单位/敌方 TAOV AI，且在本网新鲜敌对标记 R 米内；永不收玩家与 isFriend/同队/玩家方 AI）。
2. **僚机目标不复核**（`GaPilot.java:323-330`）、**非战役编队 zone 一律 "free"**（`GaDriver.java:105-107`）→ 队友机可能被编进敌方 jh17 编队跟着打友军；支援机必须不入编队或 zone=`support:<iff>`。
3. **打一轮就回**：呼叫时设 `fixed`（点或标记附近的 VS 船）并记 `passes`；`passes` 增加即清 `fixed/target`→回到绕 anchor 巡逻。
4. **退场**：到时/弹药预算用完/召唤者下线/受损（TAOV massDeadline 0.75）→ `GaDriver.disown/drop` + `TaovAiBridge.purge`；开服 `AIPool.reset` 会收回所有 AI（不能拦），支援活不过重启→需退款规则。
5. **全程弹药上限**：对地 AI 用虚空弹（AGM 8 发、火箭/机炮无限，只有每轮上限）。
6. **入口与协议**：新操作走 R2 独立通道 `radaraddon:radionet`（不再给主通道加 op 语义）。

### 10.3 方案（推荐）
- 服务端新顶层类 `radionet/AirSupportOps`（下单/扣券/幂等日志/生命周期/退款）+ `radionet/AirSupportSortie`（单架记录：召唤者、网 IFF、船号+代次、anchor、到期、已用攻击轮、状态 SUMMONING→LOITER→INBOUND→LOITER…→RTB/GONE）；`ai/tac/GaSupport`（包内访问 `GaPilot`：设 anchor、发起一轮、轮末回巡逻、目标过滤）；`GaDriver.support(...)` 与 `adopt` 同规则、带 ADOPTED。
- 玩家流程：轮盘/地图"队友机"→选蓝图→在召唤点（≤2000 m、区块已加载）出现并盘旋；地图上显示为本网站点"JH17-1"；网内敌对标记 R 内的敌方 AI 自动打；玩家在地图选一个标记→"呼叫打击"→队友机下一轮进场打该点（标记附近有非友方 VS 船则锁船）→打完回盘旋并回报"完成一轮"。
- 不改 `GaPlanner`（GF-1/JH-1 规定只加输入），只用 anchor / fixed / hold 三个输入；不新增持杆者；判友链只读服务端数据。
- 任务卡草稿：[R6 卡](../tasks/2026-11-05-r6-ai-wingman-support.md)。分卡：R6-0 GA owner 审卡（动 `ai/tac` 的边界）→ R6-1 生成+阵营+盘旋+退场（命令 `/radar_ai support` 先跑通，不收费）→ R6-2 目标过滤+编队隔离+呼叫一轮 → R6-3 电台入口与付费（依赖 R2 通道）→ R6-4 实测。

### 10.4 需要用户拍板（E1–E8，各附推荐）
- **E1 可召唤的蓝图**：推荐 jh17（火箭+机炮+AGM）、jh17-s25、jh17-jdam、jh17-bomb、noxes-jdam、noxes-bomb；**不开放 jh17-nuke**。
- **E2 价格与时长**：推荐每架次 20 券（Milu 一轮 AGM 为 6–9 券，约等于 2–3 轮），盘旋 8 分钟；每人同时 1 架、每网同时 2 架；TAOV 全服 12 架上限照算。
- **E3 弹药**：①沿用对地 AI 的虚空弹（与现有 AI 一致，**推荐**），加全程上限：呼叫打击 3 轮 + 自主交战 3 轮，AGM 全程 4 发；②要求真实挂架弹药（与 BOUNDARIES"武器以挂架为准"一致，但蓝图默认无实物载荷，需另做装弹）。
- **E4 自主交战范围**：推荐只打"本网新鲜敌对标记 600 m 内"的敌方 AI；没有标记时只盘旋不开火。
- **E5 能不能打敌方玩家的载具**：推荐默认只打 AI（战役单位与敌方 TAOV AI），服务器配置可开 PvP；步行玩家任何情况都不打。
- **E6 重启/掉线**（11-05 修订：下线改为剩余时间与剩余轮次比例取小；另：玩家方防空按玩家飞机判队友机，见 R6 卡第 6 段）：推荐召唤者下线→队友机返航消失、按剩余时间比例退券；服务器重启（TAOV 收回全部 AI）→尚未完成任何一轮则全额退，否则不退。
- **E7 谁能呼叫它打击**：推荐召唤者 + 同网任何电台站点（经现有呼叫流程，收件人选"队友机"）。
- **E8 出现位置**：推荐在召唤点上空 300 m 生成（要求该处区块已加载，否则拒绝并提示"靠近一点再召唤"）；备选：从玩家身后 2 km 进场。
