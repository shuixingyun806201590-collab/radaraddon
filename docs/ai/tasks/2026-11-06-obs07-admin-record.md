# OBS-07 管理员服务器录制战局（全服玩家载具，最长 2 小时）

- 状态：待审（【未编译】：本容器无 Forge 类路径；离线替身测试通过；游戏待验）
- 来源：用户 11-06："然后你做一下那个GPT做的那个管理观战 需要有个管理能用的指令 直接开始录制战局（差不多就是全服玩家的VS载具都得确保被录到 然后指令停下 最多能保存2小时的回放"
- 执行：Claude Opus 5.5（云会话）；审查：GPT 或 Fable（不是本会话）
- 准入：推送 GitHub 可；本机 compileJava 不可（已标【未编译】，须整合会话编译）
- 基线：`origin/integrate-20261014@6f71343c`（起于 213a52f1，交付前变基） ｜ 分支：`feat/obs07-admin-record`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署。**观战通道 `radaraddon:observer_v1` 协议 3→4，双端须同 jar。主通道未动。**
- 相关技术卡：已查 [技术卡索引](../../../工作经验/tech/INDEX.md)，无回放/观战条目。经验：[补录](../../../工作经验/lessons/replay-server-feed.md)、[网络容量](../../../工作经验/lessons/network-capacity.md)。
- 不许碰：客户端录像格式（仍 v4，服务端按 v4 写）、主通道、注册 ID、存档键/SavedData、OBS-05 补录行为。

## 1 目标与玩家可见结果
OP 输入 `/radar_replay record start [名字]` 后，服务端开始录制：全服所有在线玩家正在乘坐/驾驶的 VS 载具（船、飞机、坦克）每 0.2 s 一帧，不论离管理员多远，管理员下线或不观战也照录。`/radar_replay record stop` 停止，`status` 看进度。录满 2 小时自动停，并在聊天里告诉在线管理员。录像存在 `<世界>/radaraddon/replays/<编号>/`，总量超过 2 GiB 时删最旧的。管理员在游戏内 **战地回放 → 服务器战局** 看到列表，点某一段下载到本地录像库，回标题画面在 **战场录像** 里打开播放。

## 2 已证事实（文件:行号）
1. 现有录像只在观战客户端录（`client/observer/replay/ReplayRecorder.java`），服务端 `ObserverFeedServer` 只给"录像中的观战者"发 8192 格内的船/弹（`observer/ObserverFeedServer.java:46-56`），管理员不观战就什么都没有。
2. 客户端录像格式 v4（`ReplayIO.read`）：单文件 ≤10 min、≤6001 帧、≤128 载具、每帧 ≤256 弹、≤256 弹种、≤65536 弹药行、解码对象预算 96 MiB（`ReplayLimits`）。`validate` 另按每弹 176+48+2×种类名长度计预算，比 `read` 更严。2 小时不可能是一个文件。
3. `ObserverServer.LAUNCHES` 只在有观战会话时登记弹药（`ObserverServer.java:359-361`），会话为空就清空，录制不能复用。
4. 玩家所在载具：`CampaignPlayerShip.of(p)` 依次查脚下、座椅、VS 骑乘、包围盒，每 tick 每人缓存（`campaign/CampaignPlayerShip.java:29-56`）。
5. 回放界面只在不在世界里时打开（`ReplayLibraryScreen.open`：`minecraft.level!=null` 时拒绝）。
6. 现有命令树没有 `/radar_replay` 或观战命令；观战通道 3 个包（id 0–2），主通道不涉及。

## 3 设计（已实现）
### 3.1 服务端录制（包 `observer/record/`，全部顶层类）
- `ReplayRecordCommands`：`/radar_replay record start [名字]` / `stop` / `status`，根节点 `.requires(hasPermission(2))`。
- `ReplayRecordServer`（ServerTick END）：每 `FRAME_TICKS=4` tick（5 Hz）采一帧，所有维度：
  - 每个在线非旁观玩家 `CampaignPlayerShip.of(p)` → 该船必录（crewed），位姿基准用 `ObserverFeedServer.ship`（与 OBS-05 补录同一算法：船坞框、中心世界坐标、三根局部轴）；
  - 无人载具（AI、停放）：离任一有人船 ≤512 格的每帧录，更远的每 5 帧（1 Hz），按距离排序最多 64 艘；
  - 弹药：录制期间 `EntityJoinLevelEvent` 登记（可追踪弹药任何位置都登记；普通 Projectile 只登记从已采样船包围盒 +8 格内或其主人在框内发射的，排除野箭），每帧 `level.getEntity` 只读已加载实体；干扰物 `DecoyCloudIndex.query` 最多 64；每帧合计 ≤256。
  - 只读 `loadedShipById`/`getEntity`，**不加载区块、不加票、不改世界**。
- `ReplayRecordSession`（纯 Java）：每维度一个打开中的分段；分段满就关闭、同一帧交给新分段；2 小时（144000 tick）、单场 768 MiB、写盘失败三种自动停止。
- `ReplayRecordSegment`（纯 Java）：按客户端 v4 格式逐帧编码（姿态、弹药行号、消失事件），维护载具表/弹种表/弹药表和与 `ReplayIO` 一致的解码预算。分段在 5 min / 1501 帧 / 128 载具 / 256 弹种 / 65536 弹药 / 88 MiB 预算任一满时滚动。载具表留 32 个位置给有人船：无人船最多 96 个；有人船来了没位置就滚动，**保证玩家载具每帧都在**。被拒的帧不改任何表。
- `ReplayRecordWriter` + `ReplayRecordStore`（纯 Java，单线程 `radaraddon-server-replay-io`）：帧字节追加到 `.frames`，分段关闭时写 `头 + 帧数 + 帧` 的 gzip `.rarpl`（临时文件 + 原子改名），更新 `recording.properties`，然后按 2 GiB 删最旧的录像（不删正在录的、不删别人放的文件）。启动新录制时把崩溃残留的未完成录像标完成并丢掉其 `.frames`。tick 线程只投递不可变快照、轮询事件，**从不碰磁盘**；IO 积压 >16 MiB 时跳过采样计丢帧，不阻塞。停服时 `drain(30 s)`。

### 3.2 回放下发（观战通道 v4）
- 新包：`ObserverArchiveRequestPacket` id 3（C2S：LIST / FETCH 录像编号+分段文件 / CANCEL）、`ObserverArchiveListPacket` id 4（S2C：≤32 场、每场 ≤48 段，满载约 160 KiB；也用于拒绝/失败消息）、`ObserverArchiveChunkPacket` id 5（S2C：30 KiB 一片，按序）。观战通道 id 0–5；主通道不动。
- `ReplayRecordArchive`：先查权限 2；LIST/FETCH 都在 IO 线程读（编号和文件名必须在该录像清单里）；每人一个下载、全服同时 2 个、每 10 tick 一个请求；每 tick 每下载发 2 片（约 1.2 MiB/s）。
- 客户端：`ServerReplayClient` + `ReplayDownload`（按序拼装，乱序/换票/超长即中止并 CANCEL）→ `ReplayIO.importAsync` 先完整解码校验，再原子存为本地 `srv-<编号>-<分段>.rarpl`。`ReplayLibraryScreen` 在连着服务器时多一个"服务器战局/本地录像"切换，服务器模式每段一行，点击下载。

### 3.3 取舍（需用户拍板，均已按推荐先做）
| 项 | 推荐（已做） | 备选 | 理由 |
|---|---|---|---|
| 回放方式 | **按需整段下载到本地，回标题画面播放** | 在世界内分段流式播放 | 现有回放界面明确不在运行中的世界嵌套（第 2.5 条）；下载后复用整套播放器，文件可留存；流式要改播放器和内存模型 |
| 采样率 | **玩家载具 5 Hz，无人载具近 5 Hz/远 1 Hz** | 全部 10 Hz（与客户端录像同频） | 体积减半；回放插值看 5 Hz 足够平滑 |
| 分段长度 | **5 分钟**（2 h=24 段） | 10 分钟（客户端上限） | 崩溃最多丢最后 5 分钟；单段下载约 2–9 MiB |
| 保留 | **单场 768 MiB 停；总量 2 GiB 删最旧** | 其他数值 | 繁忙场 2 h ≈200 MiB，可留约 10 场 |
| 外观 | **服务端只录包围盒与姿态** | 服务端扫船方块外观 | 扫描量大、涉及船内容；回放战术视图画符号、模型视图画包围盒 |
| 开录前已在飞的弹 | 不录 | 开录时扫一遍实体 | 与 OBS-05 一致；最多缺几秒 |

### 3.4 大小估算（`/tmp` 模拟 + 测试实测，gzip 约 0.52）
| 场景（有人/无人/弹） | 5 min 段 | 2 小时 |
|---|---|---|
| 典型 12/10/30 | ≈2.3 MiB | ≈54 MiB |
| 繁忙 40/40/120 | ≈8.4 MiB | ≈200 MiB |
| 满载 128/0/256 | 预算滚动（约每 3 min 一段） | ≈480 MiB（<768 MiB 单场上限） |

### 3.5 tick 开销预算
- 每采样 tick（每 4 tick 一次）：P 名玩家 `CampaignPlayerShip.of`（同 tick 缓存；最坏退到包围盒扫描 P×S 次 AABB 判断）+ 至多 128+64 艘船各 1 次 `localBounds` + 4 次 `pointToWorld`（反射，约 2 µs/次）+ 至多 256 次 `getEntity`（哈希）+ 帧编码（≤40 KiB 字节写）。估算：典型 22 艘 ≈0.1–0.2 ms，满载 192 艘 ≈1.5 ms；平均到每 tick 再 ÷4。
- 硬预算：单次采样 >2 ms 连续 3 次 → 25 帧（5 s）内不录无人船（有人船永不跳过）；`status` 显示均/峰值 ms 和"降级"标记。IO 积压 >16 MiB → 丢帧（计数），不阻塞。
- 磁盘写在 IO 线程；网络下发 2 片/tick/下载，最多 2 个下载。

### 3.6 明确不做
不录方块外观、爆炸、烟雾、地形；不推定命中；不改客户端录像格式和 OBS-05 补录；不在运行中的世界里播放；不提供删录像命令（由保留上限管理）。

## 4 验收（不许删改）
- 4.1 权限：`/radar_replay` 根节点需权限 2；下载请求非 OP 回 ok=false 且不碰存储 → `test_replay_record.py: source_checks`（命令树）、`test_replay_record_glue.py`「non-operator refused」「permission first」。
- 4.2 start/stop/status：空闲 status/stop 提示无录制；二次 start 拒绝；录制中 status 汇总全维度 → glue「status when idle / second start refused / status while recording」。
- 4.3 全员载具：24 名玩家各驾一船相距 5 km + 下界 6 人，无人观战：每帧都含全部 30 艘；旁观者所在船不算有人；未加载船从不采；近处无人船每帧、远处 1 Hz → glue「crewed hull … in every frame」「unloaded hull never sampled」「uncrewed far hull at 1 Hz (20)」；40 名玩家 + 每帧 200 艘新 AI 涌入导致多次滚动，2000 帧每帧都含 40 艘有人船、无帧丢失 → record「crewed hull i in every frame」「no frame lost across rolls」。
- 4.4 弹药：有人船发射的炮弹、远处可追踪导弹、干扰物录到；野箭、未加载实体不录 → glue「shell from a crewed hull…」。
- 4.5 2 小时：恰在 144000 tick 自动停止，24 段 5 分钟、36000 帧、每段可读、清单 finished 且原因含"2 小时"；服务器版只向 OP 播报 → record「auto stop at exactly 2 h」「24 five-minute segments」，glue「2 h stop announced to operators」。
- 4.6 保留淘汰：超总量删最旧的已完成录像，正在录的即使最旧也不删，含外来文件的目录保留，写盘线程在每段后执行并上报 → record「the active recording is never deleted」「oldest finished deleted first」「a foreign file is kept」「writer retention…」「crashed recording recovered」。
- 4.7 帧编解码与截断：服务端写的分段由**真实客户端 `ReplayIO.read`** 读回（载具名/尺寸/朝向、冻结锚点、弹速、消失事件）；文件每个前缀都被拒；帧数少于/多于头部声明被拒；预算满载段仍在客户端 96 MiB 内可解；新包全部截断/尾字节/上限 → record「truncated file at n rejected」「a budget-full segment decodes」，glue 编解码段。
- 4.8 IO 不在 tick 线程：IO 线程卡死时 `frame(...)` 不等待、积压上报、恢复后所有帧都写出；任务只在 `radaraddon-server-replay-io` 上运行；tick 侧类源码不含 `Files.`/文件流、`drain` 只在停服 → record `ioThread`、`source_checks`。
- 4.9 下载：分片按序拼装后与服务器文件逐字节相同且客户端可解；乱序/换票/超长中止；解不了的文件不入库；每 tick ≤2 片；未列入清单的文件拒绝 → record `download`，glue「downloaded bytes equal」「unlisted file is refused」。
- 4.10 变异测试：`test_replay_record.py` 末尾 11 个变异全部被杀（第 6 段）。
- 4.11 回归：现有 observer/replay 测试全部通过（`test_observer_network.py` 通道版本断言 3→4、编译清单加新包）。
- 游戏内检查（交整合卡）：
  1. 双端同 jar 全退再进；OP `/radar_replay record start 测试`；两名玩家在 >2000 格外各开飞机/船交战（含导弹、干扰弹），管理员下线 1 分钟再上线；
  2. `/radar_replay record status` 看帧数、MiB、采样 ms（期望均值 <0.5 ms）；TPS 无明显下降；
  3. `stop` 后 `<世界>/radaraddon/replays/<编号>/` 有 `recording.properties` 和 `*.rarpl`；
  4. 战地回放 → 服务器战局 → 点一段下载，提示已保存；回标题画面 → 战场录像 → 打开 `srv-…`，两架载具全程在、导弹轨迹完整；
  5. （可选）把 `MAX_TICKS` 临时调小验证自动停止提示。

## 5 自检
- [x] 已推送：`feat/obs07-admin-record`（提交号见第 6 段）
- [ ] 编译通过：**【未编译】**本容器无 Forge/Minecraft 类路径。替身编译覆盖：`observer/record/` 全部（除 `ReplayRecordCommands`，Brigadier 未替身）、新增 3 个包与 2 个记录、`ReplayIO`/`ReplayDownload`；`ServerReplayClient`、`ReplayLibraryScreen`、`ObserverController`、`ReplayRecordCommands` 未经任何编译
- [x] 相关测试全跑并通过（第 6 段）
- [x] 回归/变异：11 个源码变异各自让测试失败
- [x] 无吞异常：采样异常记 WARN 跳过该帧；IO 异常转 FAILED 事件 → OP 聊天提示并停止录制；下载失败回 ok=false 消息
- [x] 静态状态：停录清空登记/包围盒/名称缓存；停服停录 + 清下载 + drain
- [x] 协议：观战通道 3→4（新 id 3/4/5）；主通道、注册 ID、存档键、录像格式未改；`ObserverFeedServer.ship` 改为 public（无行为变化）
- [x] 顶层类：tick/网络路径无新匿名类（IO 任务用顶层 `ReplayRecordTask`，比较器 `ReplayRecordOrder`）；指令注册与 `whenComplete` 回调沿用现有 lambda 写法

## 6 结果
- 【未编译】；离线测试通过；**游戏未验**。
- `test_replay_record.py`：80693 项 + 源码检查 55 项；变异 11/11 被断言杀死（编译失败不算）：2 h→3 h；预算镜像去掉弹种名；有人船不滚动；去掉 5 分钟滚动（稀疏帧用例）；锚点不冻结；淘汰不跳过正在录的；头部少写地图键；IO 改同步执行；滚动时丢帧；下载不查序号；导入不校验。
- `test_replay_record_glue.py`：17044 项 + 通道/源码 6 项；变异 6/6 被杀：旁观者算乘员；远处无人船不降频；下载不查权限；每 tick 8 片；野箭也登记；指令权限 0。
- 回归（本卡改动后重跑）：`test_observer_network` 1542（版本断言 3→4、编译清单加新包、FriendlyByteBuf 替身加字节数组）、`test_observer_replay` 271、`test_observer_replay_v3` 1348、`test_observer_recorder` 171、`test_observer_tactical_replay` 60、`test_observer_trail_fade` 108、`test_observer_weapon_chase` 622、`test_observer_map_layer` 21、`test_observer_rig` 83535、`test_observer_camera_math` 7214、`test_observer_camera_path` 9003、`test_observer_collision` 5962、`test_observer_terrain` 639、`test_observer_lifecycle` 32、`test_observer_appearance` 23、`test_replay_tactical_view` 774、`test_replay_screen_input` 39、`test_replay_free_camera` 29、`test_gps_engine` 206、`test_munition_final_runtime` 71、`test_console_stick`/`test_eo_weapons`/`test_observer_camera_order`/`test_observer_mouse_follow`/`test_weapon_cam_jitter`/`test_vs_destruction_ship_index` 通过。
- 未跑：`test_observer_replay_pose`（本容器 Gradle 缓存无 JOML 1.10.5，环境原因）。
- 提交：`ab1c61ba`（主体，基于 origin/integrate-20261014@6f71343c）+ 本卡结果提交。

## 7 风险与未知
- 【未编译】：Forge 签名（`getAllLevels`、`sendSystemMessage`、`FriendlyByteBuf.readByteArray(int)`、`StringArgumentType.greedyString`）按 1.20.1 习惯写，需整合会话 `compileJava` 确认。
- 服务端姿态用物理 `shipToWorld`（同 OBS-05），与客户端渲染姿态有一帧级差异。
- 帧时间按服务器 tick 计：卡服时回放时间等于游戏时间而不是墙钟时间；2 小时也按 tick 计。
- 长时间录制时 `CampaignPlayerShip` 的包围盒兜底每采样 tick 每玩家扫一遍船表（已有缓存，未单独测 200 人×500 船的耗时）。
- 下载整段读入服务端内存（≤96 MiB，同时最多 2 个）。
- 崩溃会丢当前未关闭的分段（≤5 分钟）；下次开始录制时清理。
- 磁盘满：写盘失败 → 停止录制并提示；未预检剩余空间。

## 8 审查结论
（审查者填）
