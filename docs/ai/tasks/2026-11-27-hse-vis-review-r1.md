# HSE-VIS-1 / HSE-VIS-2 审查 R1（Claude，读码；对 88d92d0da 与 89ce569c7）——修后再审
结论：结构照卡、边界处理认真（事件去重、船坞坐标转换、失败即关闭、上限齐全），**无崩溃级问题**；但有 2 项会让玩家直接看到缺陷，1 项不满足卡上验收，须先改。整包编译与台架尚未跑（台架 B 正在先验 FLY-1）。

## 必修
### M1（VIS-2）原版跟踪结束后有 10 tick 的“谁都不画”空窗
- `WeaponEchoServer.tick`：`wantsEcho(native, false, stopped==null ? MAX : now-stopped)`，而 `WeaponEchoPolicy.wantsEcho` 要求 `sinceNativeStopped >= TRACK_GRACE(10)`。原版 `StopTracking` 之后的 10 tick 内既没有原生实体也不回显 → 导弹飞出原版跟踪距离（`min(类型跟踪距离, 视距×16)`，12 视距即 192 格）时**凭空消失半秒再出现**。
- 卡 §3-B 的 10 tick 滞回是为了“不重复画”，方向是 回显→原生；原生→回显 必须立即接上。客户端已有 `nativeDraw(actual, logical)` 去重（同 UUID 的真实实体存在就不画 proxy），所以服务端在 `StopTracking` 当 tick 起就该发回显；滞回只用于 `StartTracking` 之后延迟发移除行（或干脆不延迟，交给客户端去重）。
- 验收补充：台架逐帧计数，穿越跟踪距离前后“原生实体或 proxy 至少其一被绘制”的帧占比 100 %。

### M2（VIS-1）分离爆炸画面在远处基本看不见
- `MunitionEventFx.accept`：一个原版 `EXPLOSION` 粒子 + 6/12/24 个 `CAMPFIRE_COSY_SMOKE`，与 `radius` 只有粒子数挂钩、与观察距离无关。原版爆炸贴图约 1–2 格，500 格外不足 1 像素；卡 §1 的可见结果是“命中或触地有爆炸画面”，§3-C 写的是“闪光 + 烟团，复用现有客户端爆炸特效入口”。现实现既没复用模组已有特效，也没有随半径/距离放大。
- 要求：按 `radius` 与相机距离决定规模（例如闪光用持续 2–4 tick 的自有 billboard 或 `EXPLOSION_EMITTER`，烟团的尺寸/数量/寿命随半径放大，远距离时保证屏幕上不小于若干像素）；优先复用本模组现有的客户端爆炸/烟效入口（实现者自行定位并在报告写明用了哪个）。粒子总量仍受 `MissileSmokeBudget` 约束。
- 验收补充：台架在 96 / 500 / 1500 格各截一张，爆炸在画面中肉眼可辨（给出像素包围盒尺寸）。

### M3（VIS-2）不满足卡验收 9 的“稳态 0 分配 / 无武器时开销为 0”
- `WeaponEchoServer.tick` 每 tick 对 `active` 全体调用 `sample()`（每个实体若干 `Vec3` + 一个 `WeaponEchoRow`），即使所有实体都被原版跟踪、没有任何玩家需要回显；每个候选再 `new WeaponEchoCandidate`。本项目当前最大的卡顿来源就是每秒一次的 Young GC（见 farmesh trace 分析），新增的常驻分配不可接受。
- 要求：先按玩家筛出“确实需要回显”的实体再采样；候选与行对象复用（数组/对象池，或把行拆成原始类型缓冲）；`active` 非空但无人需要时本 tick 0 分配。附分配计数测试。

## 应修（不阻断，随上一并处理或答复）
1. `FarExplosionEcho.flush` 用 `sendEvent(l, null, packet)`：通用爆炸一律按 2048 格，发射者的 8192 格用不上。可从 `explosion.getIndirectSourceEntity()`（或直接源为 `Projectile` 时取其 owner）得到所有者时传入；旧过程 `explode(null, …)` 取不到就维持现状。
2. `ExplosionEchoFields` 用 SRG 字段名反射（`f_46013_`…`f_46017_`）：请用 `javap` 对 srg jar 核对四个名字并贴原文；位置可改用 Forge 的 `Explosion.getPosition()`，只留 `radius` 走反射。失败即关闭的兜底保留。
3. `MunitionSpawnAdmission`：从磁盘加载的实体 `tickCount` 也是 0，会进待查表；`admitDetached` 靠 `managed(e)` 与“非 ENTITY_TICKING”过滤。请确认并写明：旧路径存档里残留在边界区块的目录弹种被这样接管是否符合预期（会再走一次 `applyLaunchInertia`）。
4. `SkippedSectionEntityDraw`：光影包（Oculus）下 AFTER_ENTITIES 自有 buffer 的外观未验，列入台架项。
5. VIS-1 与 FLY-1 的交互请在报告里写一段：目录弹种同时在 `chunk_free_weapons` 时，出生 tick 末被 `admitDetached` 接管并转虚拟、原实体带 TRANSFER 标记 `discard()`——确认 `ChunkFreeWeapons` 的活跃表随 `EntityLeaveLevelEvent` 清掉、无残留票。

## 已核对通过（读码）
- 弹药通道 8→9→10，包编解码有界且校验有限值；逻辑弹药的早发事件与提交时事件以 `visualEventSent` 去重；`FarExplosionEcho` 对同 tick 1 格内的逻辑事件去重；船坞坐标经 `VsPhysics` 转世界（TK-001）。
- 默认开启的三态（`enabled` / `operatorOff` / 配置默认）与卡一致，旧键含义未变。
- `MunitionNetwork.sync` 空转提前返回；`MissileTrailPublish` 去掉了区块硬条件并扩了判定。
- 用 Forge 的 `StartTracking/StopTracking` 判断原生下发，比卡上写的区块判据准确（FLY-1 §2-8 已订正），接受这处偏离。

## 下一步
修 M1–M3 → 推送 → 审查方安排台架：三支合并后的整包编译、进世界自检、再按三张卡的验收逐条跑。三支目前互相独立（VIS-2 含 VIS-1，不含 FLY-1），合并时 `MunitionRuntime`/标签文件需人工核对。
