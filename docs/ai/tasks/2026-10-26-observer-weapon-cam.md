# OBS-03 观战/回放嵌入导弹跟随镜头（M0+M1+M2）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审
- 来源：用户拍板（2026-10-26，父会话转达）；OBS-01/OBS-02 审查发现 1–7
- 执行：Claude（本会话）；允许替代：无
- 准入：能推送 GitHub；本机无 `libs/` 本地依赖，**不能**跑项目 compileJava/reobfJar（见第 6 段的替代编译）
- 审查：GPT（观战 OBS-01/02 原作者）；父会话负责汇总汇报
- 基线：`origin/integrate-20261014@ddd81f49` + 合并 `origin/feat/cinematic-observer-20261025@091a2b95`（合并提交 `979b2070`）｜分支：`feat/observer-weapon-cam`
- 部署：本卡不部署；快进合入 `integrate-20261014` 后由 Grok 4.6 构建部署。**OBS-02 候选 jar（0.1.3 发行线 D04E0B45…）不应单独部署，应从 integrate 构建部署。**
- 相关技术卡：已查技术卡索引，无观战/武器镜头条目；经验见 [录像边界](../../../工作经验/lessons/observer-replay-boundaries.md)
- 不许碰：主通道协议/编号、Registry ID、NBT/SavedData、ObserverSession.RETURN_TAG 语义、MITL/导引头控制

## 1 目标与玩家可见结果
- 实时观战：数字 9 / V 跟随最新在飞弹药，Tab 轮换，退格键回载具，Ctrl+A 自动跟弹（所选载具发射即切过去，命中/消失停留 3 秒后自动回）；右上角显示在飞弹药列表与发射载具（不能判定写“未知发射者”）。镜头手感与 B 键武器视角一致（同一 WeaponChaseRig）。
- 观战中录像：跟弹期间服务端锚点随弹移动，远距导弹不再出客户端跟踪范围，录像能记全航迹。
- 历史回放：点击弹药十字或按 V/9 进入跟弹；Tab 轮换；终点停 2 秒后回发射载具（判定不了就停在终点）；战术视图里高亮被跟随弹药，模型视图画简易弹体 + 5 秒尾迹。
- 录像 v3：弹种调色板 + UUID 表、每弹速度、消失事件；读 v1/v2/v3；内存估算按实际对象大小，同屏多弹不再几十秒/一两分钟就停录。

## 2 已证事实（文件:行号，均为合并基线 979b2070）
- 镜头仲裁分三处：`ObserverController.conflict()` :122、`WeaponCamKeys.free()` :91、`DetachedWorldCamera` :23；两处各自反射 `Camera.setPosition(m_90584_)`：`ObserverCameraAccess` :16、`MissileChaseCamController.trySetPositionVS` :1441。
- 跟弹手感全在 `MissileChaseCamController.computeFollowCamera` :1316-1411（追点速度外推 + 0.1s 收敛、chaseDir 0.18s 低通、环视 1s 后 0.6s 回正、距离 0.5–3×、穿地 clip 回拉 0.4、命中停留）。
- 录像只记客户端跟踪中的 Projectile：`ReplayRecorder` :112；观战锚点固定船上方 16 格：`ObserverServer.follow` :160；我方弹 clientTrackingRange 16–24 区块 → 远距弹录不全（发现 3）。
- 内存估算 `shots*800B` :118 且每帧 `ENTITY_TYPE.getKey().toString()` 新建弹种字符串 :115（发现 4）；弹只有位置，无速度/消失事件（发现 5）。
- 每个观战者每秒全维度扫 VS 船 `ObserverServer` :137（发现 7，可选）。
- 录像只能在观战中开 `ObserverController.recording` :155、:196（发现 2，属 M3）。

## 3 设计（定死）
### M0 公共件（行为不变）
- `client/WeaponChaseRig`（顶层，实例）：跟随点外推/收敛、chaseDir 低通、环视与回正、距离、clip（`BinaryOperator<Vec3>` 返回命中点或 null）、linger。只做算术，不读世界。`MissileChaseCamController` 只保留弹位来源选择（客户端实体 vs 服务端位姿外推）与日志，其余交给 `RIG`。
- `munitions/ChaseableMunitions`（顶层，公共包，不引 client）：搬 `isChaseable/munitionLabel`；控制器保留同名委托。
- `client/CameraPositions.set(Camera, Vec3)`：唯一的 m_90584_ 反射；解析失败记一次带堆栈的 warn 并对每次调用抛 `NoSuchMethodException`。观战失败即安全退出（原语义）；武器视角保留 VS/dev 名回退。删除 `ObserverCameraAccess`。
- `client/CameraOwnership`：`observerBlocked()` / `weaponCamFree(mc)` / `detachedWorldCamera()` / `feedCapturing()`，三处调用改为委托，各自成员与原列表一致（互斥语义不变）。

### M1 实时观战跟弹（独立观战通道 VERSION 1→2）
- `ObserverRequestPacket`：+`FOLLOW_MUNITION=4`（ID 字段=实体 ID，0<id≤Integer.MAX）、`UNFOLLOW=5`（ID 必须 0）；仍 9 字节严格解码，沿用 2 tick 限速与 STOP 应答语义。
- `ObserverStatePacket`：+`followEntityId`（0=跟船）、`munitions`（≤32 条 `ObserverMunition(entityId,label≤32,launcherShipId|0)`，按年龄新→旧，被跟随的必在列表里）；未激活不得带跟随/列表；解码先查数量再分配。旧 4/5 参构造保留。
- 服务端 `ObserverServer`：
  - 校验：实体存在、`ChaseableMunitions.isChaseable`、同维度、坐标可锚、距选中船 ≤8192（船未加载用玩家位置）。不合格回带原因的状态，不移动玩家。
  - 跟随：首次一次 `teleportTo`；之后每 tick `setPos + resetPosition + chunkSource.move`（与跟船同一 `anchor()`），不挂票、不强加载。
  - 弹消失：锚点停在终点 60 tick，然后回选中船（`follow(..., true)`）并发状态；船在跟弹途中卸载时保留上次清单条目，回船后给 100 tick 等船重新同步，期间不判“目标已卸载”。
  - SELECT/UNFOLLOW 结束跟弹；`ObserverSession` 只加内存字段，`RETURN_TAG` 不变。
  - 发射归属：`EntityJoinLevelEvent`（仅有观战会话时）记一条 `ObserverLaunch(维度, 发射船)`：owner 所在 / 生成点所在的被观战船世界包围盒（膨胀 8）唯一命中才算，多船重叠或从盘加载记 0；上限 1024 条，每秒清理已消失实体，停服清空。被观战船发射时下一 tick 推送状态（自动跟弹不用等 1 秒）。
- 客户端 `ObserverController`：`ObserverView.WEAPON`（第 9 机位）；仍用观战唯一 lens + `ComputeCameraAngles`，不启动 `MissileChaseCamController`；跟弹时客户端锚点镜像弹位置，船在本端卸载不触发“目标未同步”。1–8 或左右键换船时先结束跟弹。旁观者无 MITL/导引头输入。
- `ObserverRig.solve(WEAPON)` 退化为 CHASE（防御，避免 AssertionError）。

### M2 回放跟弹（录像 v3）
- `ReplayLimits.VERSION=3`；`ReplayProjectile` +`velocity`（v3 必有，≤20000 格/s；v1/v2 必须为 null），`ReplayFrame` +`vanished`（`ReplayVanish(UUID,kind,最后位置)`，只写“消失”）。
- v3 文件：头 → 弹种调色板（≤256）→ UUID 表（≤65536，每行指向弹种）→ 载具 → 帧（弹=表行号+位置+速度；消失=表行号+位置）。解码出的帧共享表里的 UUID/字符串对象。读 v1/v2/v3，v1/v2 仍按原格式写；损坏/越界/重复/截断全部拒读。
- `ReplayRecorder`：弹种按实体类型缓存一个字符串；速度=客户端 tick 位移×20（异常值记 0，不猜）；与上一帧比对写消失事件；内存估算 `FRAME 160 + POSE 224×n + SHOT 128×n + VANISH 88×n + 新弹行 192×n`。
- `ReplayMunitionTrack`（纯 Java）：相邻样本（≤250ms、≤512 格）间三次 Hermite，切线=v3 存储速度或 v1/v2 的 Catmull-Rom；缺口保持前一样本；终点=最后消失事件或最后样本。
- `client/observer/ReplayChase`：WeaponChaseRig 跑在录像轨迹上；终点后按回放时间停 2 秒 → 首个样本落在某载具包围盒+8 格内的最近载具 → 回该载具；判定不了停在终点；`newest/next` 选弹。`ReplayScreen` 接入（点十字/V/9/Tab/退格/1–8，中键环视、滚轮距离），战术视图高亮、模型视图简易弹体+尾迹。
- 明确不做：录像脱离观战（发现 2，M3）、共享名单缓存（发现 7，可选，本轮未做）、ACMI 导出、击毁/命中判定。

## 4 验收（不许删改）
1. 合并：`feat/observer-weapon-cam` 含 979b2070；版本号 `build.gradle` 仍 0.1.2；不回退 integrate 任何文件（合并只新增/修改观战与 OBS-02 文件，INDEX 冲突两边保留）。
2. M0 等价：旧控制器（979b2070）的跟随代码与新控制器+WeaponChaseRig 同输入逐帧逐值位级一致（`test_observer_weapon_chase.py`），并对 rig 常量做变异必失败。
3. M1 编解码：v2 请求/状态往返、每个截断前缀拒读、32 上限、重复/超长/负值/未激活带跟随均拒（`test_observer_network.py`）。
4. M1 服务端：非弹药/不存在/超 8192/已死亡拒绝且不移动；跟随后锚点每 tick 等于弹位置且无 teleport；船卸载不结束会话；消失后停 60 tick 再回船；UNFOLLOW/SELECT 结束跟弹；列表 32 上限且被跟随者保留、新→旧；发射归属（包围盒/owner/重叠为 0/盘加载为 0）。
5. M2 编解码：v3 往返、共享对象、截断/越界/重复行/NaN 速度拒读；v1/v2 由**旧版生产 ReplayIO** 写出后新代码可读（`test_observer_replay_v3.py`）。
6. M2 内存：同屏 200 弹 10 秒仍在录且估算 <8 MiB；单帧增量等于公式；弹种只查一次（`test_observer_recorder.py`）。
7. M2 跟弹：Hermite 匀速精确、转弯误差远小于折线、缺口保持、终点停 2 秒回发射载具、无法判定停终点、V/Tab 选弹（`test_observer_weapon_chase.py`）。
8. 全量 `tools/ai/test_*.py` 合并前/合并后/交付各跑一次，只允许预期变化。
9. 游戏内（交整合卡，运行待验）：观战按 9/V/Tab/退格/Ctrl+A；远距导弹全程可跟且录像航迹完整；终点停留与回船；回放点十字跟弹、2 秒回载具；B 键武器视角手感无变化；Oculus/BSL 下画面。

## 5 自检
- [ ] 已推送，提交号：见第 6 段
- [ ] 编译：见第 6 段（项目 compileJava 不可用，改用真实 MC/Forge 类 + sourcepath 类型检查）
- [ ] 相关测试全跑，各自通过数见第 6 段
- [ ] 回归测试在旧代码上失败：见第 6 段
- [x] 无吞异常：CameraPositions 解析失败带堆栈记录并上抛；武器视角回退链 catch 收窄为 `ReflectiveOperationException | RuntimeException`
- [x] 新静态状态清理：`LAUNCHES` 无会话时/停服清空；客户端跟弹状态在 `restore()` 清空
- [x] 协议：观战通道 1→2（独立通道）；主通道/存档键/注册 ID 未改；录像格式 v2→v3（读兼容）
- [ ] 与整合线冲突：见第 6 段

## 6 结果（执行者填）
（交付时填写）

## 7 风险与未知
- 服务端发射归属只在有观战会话时记录；会话开始前已在飞的弹不进列表（可在飞行中途用 Tab 也看不到）。
- 弹被区块卸载/离开服务器实体管理也算“消失”，停留后回船；不区分原因。
- 跟弹期间观战者锚点可能远离选中船，该船若无人靠近会被服务端卸载；回船后最多等 100 tick，仍未加载就按原规则退出观战。

## 8 审查结论（审查者填）
