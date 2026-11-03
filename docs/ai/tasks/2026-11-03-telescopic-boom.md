# BOOM-1 伸缩钢结构臂：多级转台树上的平移级（吊机第一步）

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：审查通过·修后合（审查者已修，合 `review/telescopic-boom`；编译待 Grok 4.6；游戏待验）
- 来源：策划卡 [PL-011](../plans/PL-011-telescopic-boom-20261103.md)（用户 11-03 原话见该卡第 1 段；中途追加："换成灰色的""再深一点吧"）
- 执行：Claude Opus 5.5 / 高（会话 session_01AcTM7PBK7ujiyuffYrC6zX）；允许替代：无
- 准入：推送 GitHub；容器无游戏库，编译由 Grok 4.6 打包时补
- 审查：Claude Fable 5.1 / 最高（新方块 + 树内新级别种类 + 扩展协议）；不是执行会话
- 基线：`integrate-20261014@df305fa5`｜分支名：`feat/telescopic-boom`（只推分支：不合整合线、不开 PR、不部署、不跑 reobfJar）
- 部署：本卡不部署｜合并整合线后由 Grok 4.6 部署（双端同 jar 全退再进：扩展协议升 11）
- 相关技术卡：[TK-005](../../../工作经验/tech/TK-005-nested-contraption.md)（多级结构，全部不变量；本卡在其后追加"伸缩臂平移级"段）
- 不许碰：旧 Registry ID / 旧 NBT 键 / SavedData；`ordinance_tel` 的转动行为；玩家船尺寸上限；主通道

## 1 目标与玩家可见结果
同向连成一排的 N 个"伸缩钢臂"方块是一根臂：装在模块化转台（任意一级）上组装后，臂端前方粘着的东西成为下一级，可伸出 0..N 格（臂总长 N→2N，2 节→4 格，4 节→8 格）；套筒逐节滑出；挂载物（含其上再挂的转台/炮座）随臂平移；被方块或别的结构挡住就停下；GUI、炮手座 ↑/↓、红石都能控制；存档保留；拆装时收回到 0 再落地。

## 2 已证事实（基线 df305fa5）
- 子级 local→world = 父∘子；`nestApplyRotation` 在 `getRotationAxis()==null` 时直接用父级旋转；渲染 mixin、`addAxis`、`axisMatrix`、`quarter` 已容忍 null 轴（`OrdinanceTelNestOps`、`MixinControlledContraptionTelNestRender`）。
- 推论（test_telescopic_boom §3 数值证明）：null 轴子级的局部 L 在宿主帧位于 `座位 + travel·e + L`，所以平移级只需让 `nestSeat` 沿行进方向偏移。
- 10-21 平移级（9cdff73c）被 54eb37e1 撤回是用户决定，不是 bug；当时未实机。
- TK-005 不变量全部适用：组装位姿守卫、根包围盒绕轴、子级认领（`telController`/`isNestedChild`）、`TEL/CBC/SEAT` 弱引用、`bakeFacing` 转 `stabilizedSubContraptions`、`stashServo`、只经 `controlFor` 建控制器（全文件构造点 = 4）、失败 `warnOnce`。

## 3 设计（定死）
- 新类（顶层，`crane` 包）：`TelescopicBoomBlock`（FACING + TIP，扳手转向，空手查看/潜行切红石）、`TelescopicBoomBlockEntity`（只存 TelTarget/TelSlew/TelMin/TelMax/TelBoomRedstone，不 tick）、`TelescopicBoomMath`（纯类：链长、N→2N、限位、伺服步、红石映射、套筒分段）、`TelescopicBoomLink`（臂端/方向/节数）；`client/TelescopicBoomRenderer`。
- 树接入：`KIND_BOOM=4`，`cutFace/kindOf` 只认 TIP；`structural(kind)` = TEL 或臂，所有 spawn/peel 点照转台处理；CBC 发现/停放不收臂端。子级 null 轴，`angle` = 伸出量（格）。
- 控制器：`OrdinanceTelNestControl` 臂模式（`boom()`、`makeBoom` 客户端晚绑定保留存档值；速度 0.25–8 格/秒；限位 [0,N]；客户端重同步 0.25 格；`setForwardLimit`/`stopHere`；红石边沿触发、载入后首读只记录）。3 参构造保持原样，5 参构造只给臂用。
- 服务端每 tick（`boomServer`，在伺服前）：组装姿态下每 4 tick 读臂身世界位置红石；伸出时 `boomBlocked` 探测前沿方块（含骑在臂上的各级），世界碰撞体/未加载区块/树外机械动力结构 → 停住并取消剩余行程；从不改世界。
- 排除：`aimNodes`（瞄准/炮手/CC）、`bakeRestPose`、`childYawAxis` 都不把臂级当转轴。
- 拆装：`place` 按裸座位（偏移 0）停放，`park` 置 0；`stashServo` 把臂键写回臂端方块表。
- 控制：GUI 用现有 YAW_AXIS 数据槽值 2 表示臂；炮手座 `TEL_BOOM_OUT/IN`（默认 ↑/↓）→ `TelGunnerActionPacket` action 3/4/5；**扩展通道协议 10→11**；按住每 8 tick 续发、服务端 15 tick 超时停。
- 渲染：一级 TEL 方块实体渲染器（不剔除）调 `TelescopicBoomRenderer`，角点经宿主 `toGlobalVector`；失败 `warnRender` 记一次。
- 美术：C5 镂空钢桁架（外节 4 弦杆 + 镂空腹杆板）；内节是一根 N 格长、14px 的同材质桁架，收回时在外节里、伸出时整体滑出（`TelescopicBoomRenderer`；散块由 `TelescopicBoomBlockRenderer` 画），脚本 `tools/ai/gen_telescopic_boom_art.py`，预览 `docs/ai/previews/telescopic-boom/`；GPT 精修清单见 PL-011。
- 明确不做：伸出段碰撞（只渲染，PL-011 方案 C 待定）；空臂（臂端前无方块）伸缩；吊钩抓货/钢索/小车。

## 4 验收（不许删改）
- 成链与长度：1..20 节 → 链长 min(n,16)；N 节 收回 N、全伸 2N → `test_telescopic_boom` §1（javac 跑真实 `TelescopicBoomMath`）。
- 回归在旧代码上失败：9 个变异（去上限、伸出加倍、忽略/误用前方限、步长未除 20、套筒不到位、红石不缩放、限位不排序）全部被捕获 → §2。旧座位（无偏移）在 5 级树上把挂载物留在臂端 → §3 `the seat without the travel offset is wrong`。
- 5 级树平移∘旋转合成、拆装 90° 落点 → §3。
- 阻挡停在墙前、自身方块不算障碍 → §4；源码：只读世界、树外结构阻挡。
- 不破坏转台：`test_tel_nest` 28、`test_tel_levels` 27、`test_tel_gunner` 25、`test_tel_nest_review` 24 全过（含"无撤回的平移级残留""构造点 = 4"）。
- 协议钉：`test_rack_launch_seat`、`test_rcws_world_aim` 接受 11 后通过。
- 游戏内检查项（交整合卡清单）：
  1. 一级 Y 转台上放 2 节臂（水平）+ 臂端粘 1 个方块 → 组装 → 右键臂端开 GUI 显示"格"；目标 2 → 总长 4；4 节 → 8。
  2. 炮手座按住 ↑ 伸、松开停、↓ 收；释放炮手（O）后 ↑/↓ 仍可用。
  3. 伸出路径放石头 → 停在石头前；拿掉石头不自动续伸。
  4. 转台转着伸缩：挂载物与套筒无抖动、无错位；站在挂载物上被带着走。
  5. 臂端挂二级转台 + CBC 炮座：伸出后二级仍可瞄准开火；伸出未回零时右键未组装的子转台不吞世界（守卫）。
  6. 存档退出重进 / 远离再回：偏移、限位、速度保留；一级仍转（R2）。
  7. 拆装：挂载物贴回臂端落地；再组装限位/速度/红石开关保留。
  8. 组装姿态下臂旁拉杆 0/15 → 收回/全伸；转开后拨拉杆无反应。
  9. 竖直臂（朝上）不被当成方位级（GUI 不显示方位、瞄准不驱动）。

## 5 自检
- [x] 已推送，提交号：C0 8a2b6b58、C1 450c10ab、C2 d5d47c4b、C3 见第 6 段
- [ ] 编译通过：未跑（容器无游戏库；改动 Java 仅 javac 语法级检查无语法错误）
- [x] 相关测试全跑：见第 4 段，全部通过
- [x] 回归测试在旧代码上失败：变异 9/9 捕获；旧座位公式数值失败
- [x] 无吞异常：`boom tick`、`boom sleeve render`、`register boom interaction` 走 `warnOnce`；新静态表 `BOOM_KEY` 为 WeakHashMap（键 TEL 方块实体）
- [x] 协议 / 存档键 / 注册 ID：扩展通道 10→11；新 ID `telescopic_boom`（方块/物品/BE）；新键 `TelBoomRedstone`（只在臂 BE 与臂子级 NBT）；旧键语义不变
- [ ] 与整合线冲突文件：合并时由整合会话核对（改动集中在 `OrdinanceTelNestOps/Control/Hub/MovingInteraction`、`OrdinanceTelGunner`、`TelGunnerClient`、`KeyBindings`、`ExtNetwork`、`OrdinanceTelMenu/NestData/Screen/Renderer`、语言文件）
- [x] 未违反 TK-005 不变量（第 2 段逐条）

## 6 结果
- 做了：第 3 段全部。编译未跑；离线测试通过；游戏待验。
- 没做：伸出段碰撞；空臂伸缩；GPT 正式美术。

## 7 风险与未知
- Create 对 null 轴 `ControlledContraptionEntity` 的 tick / 存档是否改写 `angle`（10-21 卡已列，仍未实机）。
- 套筒段无碰撞：站在套筒上会掉下。
- `peelInFront` 沿用转台语义：臂端切面以外、与挂载物相连的宿主方块也会被划进平移级（例如水平臂贴着更宽的甲板）。搭建时挂载物不要与宿主其他部分相接。
- 阻挡探测按方块中心采样：斜向转动时窄缝可能漏判；VS 其他船不在探测内（同一船/船坞内方块会挡）。
- 红石读取点只在组装姿态有效（PL-011 第 7 段②待用户定）。

## 8 审查结论
Claude Fable 5.1（11-03）：**修后合**，合 `review/telescopic-boom`（头提交见分支）（feat C0–C5b 7 提交 + 审查修复 1 提交，已 rebase 到 55c153e5）。报告 [2026-11-03-telescopic-boom-review.md](../reviews/2026-11-03-telescopic-boom-review.md)。
- 交付物齐、基线对、验收逐条有证据；无阻断；TK-005 不变量未破坏。
- 已修：B1（中）阻挡探测只采样前沿块中心，结构转过后角部可推进墙 → 前沿面 3×3 内缩采样，组装姿态下行为不变；B2（低）晚绑定丢 `TelBoomRedstone`；B3（低）未组装臂端 GUI 默认按度数。
- 留卡（低）：B4 三级以下套筒锚点不补帧；B5 停放覆盖空隙方块；B6 深层斜置运动件前沿近似；B7 `remountSaved` 只找根盒 +2；B8 `nearestHub` 理论误配；B9 C5 渲染器角点逐顶点重算（微秒级）。C4/C5 渲染器：自有 buffer、空检查、客户端隔离均未变。
- 验证：`test_telescopic_boom` 181、转台回归 28/27/25/24、协议钉 PASS、`workspace.py check` PASS；合并后树测试全过；编译未跑（容器无游戏库），游戏待验（第 4 段 9 项 + 报告 4 项）。
