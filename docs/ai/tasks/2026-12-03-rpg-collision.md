# RPG-COLLISION：手持 RPG 穿墙 / 穿 VS 船体

- 来源：用户 2026-12-03 实测“RPG 发射后弹头会穿墙或者穿过 VS 实体”。本轮为独立缺陷修复，不续改旧 BREAD-B2A 的验收或伤害规格。
- 状态：源码修复及生产 Java 边界回归完成，已推 GitHub 修复分支；完整构建/实机待验。
- 执行：GPT 6 Astra 当前会话；并行只读根因审查已完成，代码独立复核另记 §8。
- 构建负责人：本会话做可用的生产 Java 离线回归；完整 `reobfJar --offline` + `sealCores` 与既定 Windows 部署由现有 Grok 4.6 构建环境承接。
- 基线：`integrate-20261014@1397a4d95042e4c653f4c27c3319fa9c0c0ae82f`。
- 交付父提交：`c22af195df7057c101ba764daa1e101fa82dceb8`；发布前对比确认其后续两次提交仅新增 PL-033 规划文档，与本修复无重叠，按最新树保留该文档。
- 源码提交：`fix/rpg-collision-20261203@4bcf6a9588c9086c05d42e1e13d4d453231b1916`。工作区来自上述基线的已核对局部快照（非完整 git clone）；GitHub 提交在最新完整远端树上仅覆盖本任务 25 个文件，保留其他内容。
- owner / 范围：`bread/rpg/BreadRpg{Collision,Flight,Fire,RocketOps}`、两个 `Portableantitankrockettanshe*Entity`；共享仅精确 RPG 路由豁免 `BreadMissileVsSafety`、`HullContactFuze`、`MixinAbstractArrowMunitionLife`，`WorldShipRayClip` 追加保留面的方块命中接口，以及 `VsPhysics.mountedShip` 封装既有精确骑乘关联。
- 不动：伤害数值、`BreadRpgBlockBreak`、Registry ID / 网络协议 / NBT 格式、其他武器默认安全规则、云与 FarMesh。
- 技术卡：TK-012 本舰保护、projectile-shipyard 经验；原 RPG 卡 3.2a 硬约束继续生效。

## 1 目标

手持 RPG 从第一段飞行起命中沿途最近的真实墙体、其他 VS 船体或实体；本舰和明确发射者过滤不能令别的目标透明。碰撞位置用世界坐标，船体拆块与命中面保留船局部坐标。

## 2 已证事实

- `BreadRpgFire → RackVsLaunch.stampShipVelocityBeforeSpawn → markLaunchNoclip` 无条件给 8 tick 通用无碰撞，6 格/tick 的 RPG 可越过约 48 格。
- `MissileGuidanceSystem.onProjectileImpact` 和两个实体回调都走 `shouldIgnoreImpact`；未武装且距出生点 <12 格会忽略任意目标。
- 原枪口只查眼线 2 格，实际出生低 0.25 格；通用发射惯性还前移 0.55 格，检查不覆盖真实路径。
- 原实体命中丢失触点；方块命中先 `super.onHitBlock` 会改写计算 HEAT 方向所用速度。
- 公共 `HullContactFuze` 仅武装后回拉补碰撞；RPG 独立扫掠后须精确退出该路径。
- 历史容器台架把真实 safety 换成恒放行替身，因此未覆盖本次根因。新结果须区分离线生产代码与真游戏。

## 3 实现边界

- RPG 自有服务端完整线段扫掠在箭移动之前执行，比较世界墙、VS 实体体素、原版实体的最近有效命中；箭父类只负责运动，不再重复决定碰撞。尊重 Forge projectile-impact 取消结果。
- `WorldShipRayClip` 复用既有已加载方块 DDA；新增接口携带真实命中面，旧调用保持原契约。
- 只凭发射时固定的 ship id / group 豁免本船；不在命中时推断出生船，不使用 12 格 / 8 tick 任意目标透明规则。
- 枪口检查眼线和低 0.25 格的真实出生段；直接记录平台惯性，不通过带前移与 noclip 的挂架套件。
- 终点仍只调用原 RPG 专用过程：最多 4 格 / 抗性预算 24，无通用爆炸写入、载具 HP 或血量债。
- TK-012 原本舰真实体素 2 格 / 60 tick 爆炸后备继续保留：外船接触在该保护范围内仍停止弹体，但不产生破坏；范围外正常终点。不得将“取消爆炸”实现为继续穿船飞行。

## 4 固定验收

1. 两种实际 RPG 实体首 tick 6 格步长跨薄墙/近船：在真实表面终结一次，初始 legacy noclip=true 亦不能穿过。
2. 世界墙/船体/生物不同前后次序：最近有效目标获胜，墙后生物不抢先命中。
3. 自船与同组附属船透明后，同段外船仍命中；无发射船标记的目标不能自动变成本船。
4. 旋转 VS 船：触点世界坐标、BlockPos/Direction 局部坐标；HEAT 入射方向不被父箭入地改写。
5. 眼线通畅但实际低枪口受阻、以及 2–2.55 格墙：不隔墙生成；拒发和 addFreshEntity 失败不耗已装弹。
6. 全局发射保护/近距取消/公共回拉不得重新接管 RPG；其他导弹默认规则保持。
7. 至少一条真实生产路径回归旧版失败、新版通过；不能用源码 grep 或恒放行 safety 替身冒充行为测试。
8. 既有 4 格 / 24 预算、ERA / cage、保护部件回归；无额外载具伤害入口。
9. 完整 Forge/VS 构建、双端静止/旋转/运动船实机与 APS 联调分别记录；环境不具备记 BLOCKED/NOT_RUN，不写 PASS。

## 5 验证

- 当前会话独立复跑：`python3 tools/ai/rpg_collision_regression/run.py --support-root /workspace/scratch/80f47b56ff89/reference --baseline-ref 6eb0085`。
- 候选 **123/123 断言通过、0 失败**；旧版 **3/3 缺陷成功复现**（两种弹首 tick 无碰撞穿近墙、真实 12 格安全规则吞命中）。旧版 `6eb0085` 为卡头远端提交的已核对局部快照，完整 checkout 直接传卡头远端 SHA。
- 实际编译执行 15 个完整生产类；原样抽取执行 15 个生产方法（9 safety、5 clip、1 mountedShip），其余世界/Forge/VS API 为明确 doubles；逐项断言及源码/方法 SHA 见 [候选证据](../evidence/rpg-collision-20261203/candidate.json)、[旧版反例](../evidence/rpg-collision-20261203/baseline.json)。
- Java 21 编译器模块使用 `-source 17 -target 17`；环境无 `ct.sym`，**不代表 Java 17 标准库 ABI 检查**。没有生成可部署 jar。
- `git diff --check` 通过；新增/更新的交接、主经验索引、经验条目均在项目体积预算内。原主经验索引已超预算，将原有载具长条索引完整移至 `工作经验/ground-vehicle-index.md`，不删关键词或链接；其他已有索引预算未扩改。

| 固定验收 | 本轮证据状态 |
| --- | --- |
| 1–5 | 实际 RPG 入口的边界运行通过：首 tick、近墙/薄墙/近船、最近排序、本船过滤、世界/局部坐标、枪口与耗弹 |
| 6 | 实际选定 safety 方法运行 + 独立公共路由源码复核；完整事件总线/Mixin 游戏加载待验 |
| 7 | 真实旧实体/安全方法执行，3 个反例全部复现 |
| 8 | 完整 RPG BlockBreak / 两终点实际执行：4 格/24 抗性、ERA/cage、保护组件通过；未增加载具伤害写口 |
| 9 | **BLOCKED / NOT_RUN**：完整 Forge/VS、真实体素 DDA/区块加载、移动物理船、APS 联调、完整 reobf/seal 与部署 |

## 6 修改结果

- 两种 RPG 在服务端移动前执行独立扫掠，按世界距离选最近有效接触；尊重 Forge 四种 impact 结果及取消，SKIP_ENTITY 后继续查同段后墙。
- 枪口真实路径、精确船号和骑乘关系、一次平台惯性、客户端表现统一；RPG 不再进入公共出膛无碰撞/12 格过滤/船体回拉。
- 命中直接走原 RPG 终点，保留世界入射方向和局部命中面，实体爆点不再落在 tick 起点。原伤害数值、拆块预算、两米本舰爆炸后备、网络与注册格式不改。
- 精确 MC 1.20.1 client 字节码证实父箭 noPhysics 分支反向 yaw；`RocketOps` 在父 tick 后恢复正常姿态，垂直保留旧 yaw，跨 ±180° 用短弧。[字节码证据](../evidence/rpg-collision-20261203/parent-arrow-orientation.json) 仅含哈希与必要摘录，无游戏 jar。

## 7 剩余限制与构建交接

- 当前 Linux 会话没有完整 Forge/VS/Gradle 本地依赖和既定 Windows 部署目录。**未整包构建、未封存、未部署、未声称玩家环境通过。**
- 合入或 cherry-pick 本修复提交到实际使用的最新 `integrate-*`，保留已有 FarMesh/云等修改；Grok 4.6 按 `AGENTS_DEV_ENV.md` 执行完整 `reobfJar --offline` 并核对 `sealCores`，再沿既定授权部署。客户端与专用服使用同一 jar并完全退出重启；协议未升级，无新增存档迁移/重新入库要求。
- 实机固定场景：HEAT/HE 各测 3/6/12/24/48 格一格厚墙，静止/旋转/移动船体、空船壳盒、甲板站立与座椅发射、本船旁邻船、世界墙先于船/反之、APS 拦截。确认实际拆块 ≤4，无额外载具 HP。
- 扫掠使用本 tick 服务端船位姿，不宣称已验证极高速横向穿越或连续旋转体扫掠；这些需真实 VS 同步场景证据。

## 8 独立复核

- `rpg_collision_audit` 只读复核其未实现的四个共享改动：精确 RPG 身份分流在通用取消前；非 RPG 默认规则、RWR/APS 分类不变；旧射线结果契约保持；未发现新增阻断。另对照精确 MC 字节码复核 root 的姿态修正，方向/垂直退化/短弧正确。
- `vs_collision_audit` 只读复核其未实现的 RPG/Flight/Fire：发现 Forge boolean 会吞停止语义、VS 跨维度候选、世界坐标骑乘被误拒绝，root 已分别修复并加入回归；复核修正后未发现新的确认缺陷。
- root 亲自核实旧 8 tick /12 格路径、Forge 事件源、精确父箭字节码，并独立复跑上述 123 + 3 验证。源码审查与边界回归通过，**完整构建与实机仍不列 PASS**。
