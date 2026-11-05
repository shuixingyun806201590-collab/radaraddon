# RADIO-R1 战术电台重置：第一批（同步有界、回复权限、驱逐、Milu 白嫖、客户端缓存）+ 第二批（D2/D3/D6）

> 给审查者：第 3 段是本批实际改法；第 4 段验收照跑。方案与待拍板项见 [PL-014](../plans/PL-014-tactical-radio-reset-20261105.md)。

- 状态：待审（编译/实机待验）
- 来源：用户 11-05"我们有个战术电台，这一块的架构和重置升级你来做"；[PL-014](../plans/PL-014-tactical-radio-reset-20261105.md) R1-1…R1-6（不需拍板的部分）
- 执行：RADIO-R1 会话（Claude Opus 5.5 / 高）；构建负责人：未安排（本容器无 gradle）
- 审查：主会话 Claude 或卡头另定；实现者不填审查通过
- 基线：`integrate-20261014@032ced36`｜分支：`feat/radio-reset`（只推分支；不合线、不开 PR、不部署）
- 源码提交：`2a58b3a0`（R1-1/2/3/6）、`125a8405`（R1-4）、`e460d4c3`（R1-5）、`ad43d592`（测试）
- 部署：本卡不部署
- 相关技术卡：已查，无
- 不许碰（已遵守）：Registry ID、BE NBT 键、`radaraddon_radio_net` 结构、包字段与编号、主通道协议号（仍 375，251 包）、`DsJointTasks`（ACM owner）

## 1 目标与玩家可见结果
- 同网站点/标记很多时打开电台不再断线或乱数据。
- 只有被呼叫的电台（或同一艘船上的站点）能回"收到/照办/回读/MTO"；轮盘"收到"不再替别人回。
- 玩家刷呼叫不能挤掉 AI 进行中的联合任务；每人呼叫 1 秒冷却。
- Milu"不破坏"支援：开火后取消退款时，免破坏窗口一起撤销。
- 退出/换档后世界地图不再显示上个存档的网内标记；离开电台后地图标记按 15 分钟过期。

## 2 已证事实
见 PL-014 第 2 段 B1、S1–S4、B2–B5、P1、C1（文件:行 @032ced36）。

## 3 实际改法
| 步 | 文件 | 改动 |
|---|---|---|
| R1-1 | 新 `radionet/RadioNetView`；`network/RadioNetSyncPacket`；`RadioNetOps.send` | 同步唯一出口；每类 ≤64，超额按优先级（本站/最近站、看的人自己的标记/最新、涉及本台/最新呼叫）挑选并保持原序；编码 ≤64；解码读完全部声明条目、只留 64，声明 >4096 视为坏包 |
| R1-2 | 新 `radionet/RadioNetRules`；`RadioNetOps.findCall/answerable/mark/markAt/patch/setIff/sanitizePhrases` | `canAnswer`：同网、非 AI 联合任务、本站=收件站或与收件站同船；callId=0 只找发给本台/同船站点的；`patch` 不改来源；准星标记来源固定对讲机；aff 0–3、fn 须在北约目录；预制语去重；改 IFF 进新网若代号重名则清空并提示 |
| R1-3 | `RadioNetRules.evictIndex/tryCallSlot`；`RadioNetOps.call` | 满 64：先删最旧已收到玩家呼叫→最旧玩家呼叫→最旧已结束 AI 任务；进行中 AI 任务不删，全是则拒绝；每人 20 tick 冷却（登出清） |
| R1-4 | 新 `radionet/MiluStrikeZones`；`MiluStrikeOps`、`MiluStrikeJob.zone` | 窗口归属任务；`cancel` 与 `onLogout` 两条退款路径先 `revoke(job)`；区语义不变（待 D2） |
| R1-5 | `client/RadioNetClient.clear/pruneExpired/liveMarks`；`ClientDisconnectGuard`；`RadioNetMarksOverlay` | 退出清缓存（反射调用，不硬引）；地图按服务端 TTL 裁标记，允许 200 tick 时钟差 |
| R1-6 | `TacticalRadioBlockEntity.publish`；`RadioNetOps.syncNearNet` | 发布改调 `RadioStationPublish.put`（删重复实现）；全维站点每次通知只拷贝一次 |
协议/存档：**均未改**（线格式、op 编号、NBT 键、SavedData 键不变）。

## 4 验收
1. `python tools/ai/test_radio_r1.py` → `PASS radio_r1 37 assertions`；变异体 5 个（canAnswer 只判同网、驱逐不分任务、解码停在 64、revoke 空操作、patch 采用请求来源）与基线 `RadioNetSyncPacket`/`RadioNetOps` 均按预期失败；Milu 两条退款路径撤区为源码契约检查（`MiluStrikeOps` 本身未进替身编译）。
2. 相关回归（本分支 vs 基线 worktree `032ced36`，同一 Linux JDK 替身脚本）：返回码完全一致。通过：`campaign_capture` 113、`contest_mlrs`、`iff_registry` 9、`rack_launch_seat`、`track_crush` 154/154、`airborne_iff` 12、`iff_intercept` 56。基线即失败（替身漂移/Windows 路径，非本卡引入）：`acm_r3_joint_tasks`、`campaign_aa_damage`、`cluster_sub_ops`、`ds_joint_ops`、`weapon_destruction_{backlog,commit,queue,rays,settle,wedge}`。
3. 编译：本容器不能 gradle，**编译待验**（构建负责人跑 `compileJava --offline` 贴输出）。
4. 游戏内（运行待验）：
   - a 两人同网三台电台 A/B/C：A 呼叫 B；C 点"收到/回读/MTO"被拒（"不是发给本台的"）；B 或 B 同船火控可回。
   - b 同网 ≥65 台电台或 ≥22 人各 3 标记：打开电台不掉线，自己的标记和本台都在列表里。
   - c 64 条 AI 联合任务在跑时玩家呼叫被拒、AI 任务继续；连点呼叫提示"太快"。
   - d Milu 选"不破坏"→地图开始打击→来袭前取消：退券，区内 TNT 正常掉块。
   - e 进 A 存档看地图标记→退出进 B 存档：地图无 A 的标记；离开电台 15 分钟后标记消失。
   - f 世界地图兵牌改型照常；激光指示器标记仍为"激光"。

## 5 自检
- [x] 已推送 `feat/radio-reset@ad43d592`
- [ ] 编译通过（待构建负责人）
- [x] 新测试 37 项 + 5 变异体 + 2 基线反例
- [x] 回归与基线一致，无新增失败
- [x] 未改协议/存档/注册 ID；无吞异常
- [x] 只读服务端数据判权限（索引快照、存档），客户端字段只作请求

## 6 结果
见第 4 段。待用户拍板项 D1–D8 见 PL-014 第 7 段；R2 起的独立通道、R3 联合任务分表、R6 队友机支援见 PL-014 第 6 段。

## 7 风险与未知
- 收紧回复权限：原先在任意同网站点都能回别人的呼叫，现在只能收件站/同船站点回——属有意改动，实测确认手感。
- 驱逐顺序变化：满 64 时不再无条件删最旧一条。
- 地图标记客户端过期依赖客户端时钟与服务端同步（允许 200 tick 差）。

## 9 第二批（用户 11-05 拍板 D2/D3/D6）
- 基线：`integrate-20261014@776db986`（第一批已合）｜分支同上
- **D2 删除全局免破坏区**：删 `MiluStrikeZones`/`MiluStrikeZone`/`MiluStrikeJob.zone`（第一批的撤区修复随之失效、被取代）。新顶层 `radionet/MiluNoGrief`：弹体带 `radaraddon_milu_nogrief` 才免；无来源效果（无爆炸者的爆炸、燃烧/毒气铺面）只在**创建那一刻 8 格内有活着的米露"不破坏"弹体**时免。`MiluStrikeOps.mayBreakAt` 保留签名、恒为 true（破坏服务/履带调用方不改）；`onDetonate` 删坐标窗口分支；`munitions/BreadSpreadFields`：`igniteSphere` 与铺面场创建时判归属（`BreadSpreadSnap.noGrief`），铺开时跳过改方块。
- **D3 服务器开关**：新 `radionet/RadioServerConfig`（SERVER 配置 `serverconfig/radaraddon-radio-server.toml`，`miluStrike.allowGrief`，默认 true），`RadarAddonMod` 注册；为 false 时下单自动改为不破坏并提示。
- **D6**：`RadioNetRules.MAX_OPEN_CALLS_PER_PLAYER = 8`（同网未被"收到"的玩家呼叫），第 9 条拒绝。
- 协议/存档：未改。新增配置文件（每存档一份，缺省自动生成）。
- 测试：`test_radio_r1.py` 42 项通过；反例共 8 个（新增：MiluNoGrief 忽略标签、上限关闭）+ 基线 2 个均失败；`MiluStrikeOps`/`BreadSpreadFields`/`RadarAddonMod` 接线为源码契约检查。17 项相关回归 + 4 项抽查与基线 worktree 返回码一致。编译/实机待验。
- 游戏内（待验）：g 选"不破坏"米露炮击 → 落点方块不掉；同时间同地点别人扔 TNT/炸弹 → 正常掉块（旧版不掉）；h 米露燃烧弹"不破坏"→不点火、不改地表；i `serverconfig/radaraddon-radio-server.toml` 设 `allowGrief=false` → 选"破坏方块"下单提示已改为不破坏、落点不掉块；j 连发 9 条呼叫无人回复 → 第 9 条被拒。
- 风险：无来源效果靠"8 格内有米露弹体"归属，与旧 `onDetonate` 兜底一致；米露弹体已消失后才生效的远端效果（若有）不再受保护——这是 D2 的预期。

## 10 第三批（D8：AI 通信链认机载火控站点）
- 改动：`radionet/RadioStationPublish.isLiveStation(level,pos,iff)`——索引坐标此刻确有本网战术电台或机载火控（只读已存在 BE，不加载区块）。`deadlystrike/DsJointTasks.linked`（ACM owner 文件，仅改电台判定这一段）改用它，并**先按两船船号过滤再查 BE**、两端都找到即返回（原先对同 IFF 每台电台都查 BE）。目标/鲜度/IFF/视距规则不变。
- 测试：`test_acm_r3_joint_tasks.py` 修替身漂移（补真实 `fleet/FleetRackKinds`），新增 D8 断言（无站点无视距→不通；本网机载火控→通）与 `pre_d8` 反例（`032ced36` 版 `DsJointTasks` 失败）；Linux 下 37 项 + 1 变异 + 3 个修复前反例全按预期。`test_radio_r1.py` 47 项（新增真实 `isLiveStation` 5 项 + 变异"忽略 FCR"）。`test_ds_joint_ops` 的 J7"ARM no cue"为基线既有失败，与本批无关。编译/实机待验。
- 游戏内（待验）：k 两架同 IFF 的 AI 机只装机载火控（无战术电台）、相距 >200 m 或无视线 → 联合任务仍能互通（集结/护航照常）；拆掉火控后 100 tick 内掉线。

## 11 第四批（R2 / D5：独立通道 + 按网增量 + 5 分钟订阅）
- **新通道** `radaraddon:radionet` 协议 **1**（`network/RadioNetChannel`，`RadarAddonMod` 通用初始化里注册；构建标识与 `workspace.py` 协议清单加 `radionet=1`）。主通道仍 375 / 251 包，未追加。双端必须同 jar（缺此通道的旧客户端握手被拒，与其他独立通道一致）。
- **包** `network/RadioNetDeltaPacket`（S2C）：iff、reset、站点 upsert（≤64）/删除键（坐标 asLong）、标记 upsert（≤64）/删除代号；解码读完声明条目，声明 >4096 视为坏包。
- **服务端** `radionet/RadioNetFeed` + 顶层状态 `RadioNetFeedSub` + 事件 `RadioNetFeedEvents`（每 10 tick 对在线玩家 `flush`；登出/停服清理）。订阅在每次全量同步（`RadioNetOps.send`：开电台、操作、对讲机、电台旁通知）时建立/续期，并以那次全量内容为基准；最近 5 分钟没用过本网电台即失效；换维度失效。差异按指纹（站点按整格坐标/呼号/船；标记按全部字段），无变化不发包。
- **客户端** `RadioNetClient.applyDelta`：只套用到当前网；按键删除/替换，上限 64；配合第一批的 TTL 裁剪。
- 测试：`test_radio_r1.py` 61 项；新增反例"无变化也重发""订阅永不过期"均失败；共 11 个反例 + 2 个基线反例。`test_build_identity`（JAVA_HOME 指向替身）6 项通过。编译/实机待验。
- 游戏内（待验）：l A、B 同网，B 开过电台后走开 >10 格（5 分钟内），A 在电台标点/删点/改兵牌 → B 的世界地图 0.5 s 内出现/消失/变化；B 5 分钟不碰电台后不再更新；m 两个网的玩家互相看不到对方的标点；n 网内站点所在船移动，B 地图上的站点位置跟着动。

## 12 第五批（D7：UI 痛点——选点呼叫、收件箱完成/撤销、地图"呼叫支援"）
- **协议**：`radaraddon:radionet` **1→2**，新 C2S `network/RadioNetOpPacket`（op 0 选点呼叫 / 1 完成 / 2 撤销；标记 ≤3）。主通道 `RadioNetActionPacket` 编号与字段不变，主协议仍 375。
- **服务端** `RadioNetOps.callMarks`（带指定的网内标记，任何人标的都可，去重、最多 3 个、不存在的丢弃；激光来源按所选标记）、`complete`（收件站或同船站点标"已完成"）、`cancel`（只能撤销自己发的）；与旧 `call` 共用 `placeCall`（冷却、≤8 未结、驱逐规则照旧）。`RadioCallSnap` 新状态值 `DONE=3`/`CANCELLED=4` 与 `closed()`；已结束的呼叫不能再回复/回读/MTO、轮盘"收到"跳过、不占未结名额、驱逐优先。存档键不变（`s`/`ph` 只多了两个取值；旧 jar 读到显示"待收"）。
- **客户端**：世界地图/电台地图上右键**标记** → 新"呼叫支援…" → 选同网站点 → 选火力/空中/发现敌方；电台收件箱选中一条：收件站多一个"完成"、发起人多一个"撤销"（同一位置二选一，窄屏不溢出）；已结束的呼叫灰显。
- 测试：`test_radio_r1.py` 73 项；新增反例"完成不查收件站"；修复前 `RadioNetOps` 反例跑法剔除 D7 段（旧代码没有这些入口）。`test_acm_r3_joint_tasks` 37 项照过。回归与基线一致（`cluster_sub_ops` 两边都因仓库补全历史而转为通过，非代码变化）。对本分支 25 个改动 Java 文件做 javac 语法检查 + 源码树解析：无语法错误，自有 API 无对不上的成员。编译/实机待验。
- 游戏内（待验）：o 地图上右键队友的标记 → 呼叫支援 → 选 B 站 → 空中支援：B 收件箱出现、点位=该标记；p B 点"完成"→ 双方显示"已完成"、不能再回执；q 发起人点"撤销"→"已撤销"；r 第三台电台看不到"完成"按钮，强发包也被拒。

## 8 审查结论（审查者填）
