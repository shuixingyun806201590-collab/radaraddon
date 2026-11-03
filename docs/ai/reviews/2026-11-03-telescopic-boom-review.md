# 伸缩臂平移级（BOOM-1 / PL-011）审查 + 修复（Claude Fable，11-03）

审查对象：`feat/telescopic-boom`（8a2b6b58..55c153e5，7 提交：C0–C3 逻辑 + C4/C5/C5b 美术与渲染器）相对 `integrate-20261014`。基线核对：`git merge-base` = `df305fa5`，与卡头一致；整合线已前进到 `a76c7174`（TC-2 own-ship），与本分支无 Java 文件重叠，`merge-tree` 无文字冲突，合并后树上 5 个转台测试全过。容器无游戏库：**编译未跑**（javac 仅语法级，改动文件无新语法错误），离线测试通过，游戏待验。

**结论：修后合（审查者已修，合 `review/telescopic-boom`，它包含 feat 的 7 个提交 + 1 个审查修复提交）。** 无阻断；1 条中严重度已修，2 条低已修，6 条低留卡。

## 1 交付物 / 2 验收 / 3 反查测试
- 已推送，提交号与卡第 5 段一致；自检清单项有输出（变异 9/9、旧座位公式数值失败）。
- 卡第 4 段逐条：成链/长度 §1 完成（javac 跑真类）；9 变异 §2 完成；5 级树平移∘旋转 + 90° 落点 §3 完成；阻挡语义 §4 完成（玩具模型 + 源码约定）；转台回归 28/27/25/24 完成；协议钉接受 11 完成；游戏内 9 项待验（本卡准入即如此）。
- 测试在基线上失败：文件不存在即失败（新功能，无旧实现可对照）；变异全部被 javac 真跑捕获，不是只 grep。源码约定部分是字符串检查，但关键不变量（null 轴、`atAssemblyPose` 守卫、`aimNodes`/`bakeRestPose`/`childYawAxis` 排除、构造点 = 4、无撤回残留）已覆盖。本次新增 10 项（126 过）。

## 4 发现（严重度 / 位置 / 触发 → 错误 / 状态）

| # | 严重度 | 位置 | 触发 → 错误 | 状态 |
|---|---|---|---|---|
| B1 | 中 | `OrdinanceTelNestOps.boomBlocked`（C1 只采样前沿块中心） | 结构转到非 90° 倍数后伸臂：前沿面相对世界格斜置，一个面最多跨 9 个世界格，只探中心格 → 角部进入的格子探不到，挂载物角可推进墙/地形 ≤ 0.7 格；轴承结构本身不与方块碰撞，不会自停 | 已修：每个前沿块按自身方块轴（`faceAxes`：`reverseRotation`/`applyRotation`）在面内 3×3 内缩采样 `TelescopicBoomMath.FACE_SAMPLES`（间距 0.45 < 格内切半径 0.5）；组装姿态下 9 个样点落在同一格，行为与 C1 相同；上限改按前沿块数 1024（≤ 9216 次 `getBlockState`，仅伸出时）。测试：300 随机转角覆盖面积 ≥ 0.1 的格子零漏判、中心采样确有漏、变异"采样出面"被捕获 |
| B2 | 低 | `OrdinanceTelNestControl` 3 参构造、`load` | 控制器在臂链接未知时建（`telController` 先于 TEL tick 且 `hubOf` + 座位回退都失败）→ 消费掉 `RESTORED` 后晚绑定 `makeBoom` 不读 `TelBoomRedstone` → 红石开关回到默认开 | 已修：两处读键（对转动级无影响）。服务端读档时骑乘关系随实体加载恢复，实际难触发 |
| B3 | 低 | `nestMin/nestMax/nestSlew` | 未组装臂端的 GUI 按度数默认显示 −180/180/45 | 已修：0..N 格、2 格/秒（`nestBoomReach` 从宿主方块表数节） |
| B4 | 低 | `TelescopicBoomRenderer.render` | 套筒角点经宿主 `toGlobalVector(local, pt)`：转角补帧，但锚点是宿主 tick 位置；挂载物自身渲染走 `nestRenderOffset` 补帧 → 臂在三级及以下且上级在转时套筒相对挂载物有 ≤ 1 tick 滞后（视觉抖动）。二级臂（宿主 = 一级，位置不动）无此问题 | 未修；改法：锚点用 `lerp(pt, host.xo, host.getX())` |
| B5 | 低 | `place`/`park` 臂级按偏移 0 停放 | 伸出期间玩家在臂与挂载物的空隙里放方块 → 拆装时挂载物贴回臂端，Create `addBlocksToWorld` 覆盖空隙里的方块（与 11-03 待实机 4 同类） | 未修（设计如此，卡第 1 段） |
| B6 | 低 | `boomBlocked` 深层运动件 | 骑在挂载物上又转过的转台（三级以上）："下一格是否自家"按格取整，前沿块判定是近似；VS 他船不在探测内（卡已列） | 未修 |
| B7 | 低 | `remountSaved` | 只在根包围盒 +2 内找掉队子级；臂伸出 > 2 格时若原版 Passengers 嵌套恢复失败则不会重新挂上 | 未修；原版存档正常时不触发，实机关注"远离再回"（卡第 4 段 6） |
| B9 | 低 | `TelescopicBoomRenderer`（C5） | 每个弦杆盒 4 个面各自把 4 个角点过 `toGlobalVector`，共享角点重算 2–3 次：每段 80 次变换 + 2 次 `getLightColor`，16 节臂每帧约 1300 次（C1 为 8 次/段）；每次 ≤ 5 级 `VecHelper.rotate`，仍是微秒级 | 未修；要省就先把 8 个角点变换一次再出 4 个面（C1 写法） |
| B8 | 低 | `remountKept`/`nearestHub` | 世界里独立存在的转台结构按距离匹配挂点，理论上可配到臂端挂点得到转动控制器；但独立转台离自己挂点距离为 0，实际不会 | 记录 |

另核对无问题：
- TK-005 不变量：`atAssemblyPose` 守卫在任何世界搜索前（臂偏移 ≠ 0 时自然不满足，回零再组装）；根包围盒 `expandBoundsAroundAxis` 未动，子级 `sphereBounds` 随实体位置；一级 BE `attach` 拒绝 `isNestedChild`（臂子级带 `TelNestSeat`）；`TEL/CBC/SEAT` 弱引用、新表 `BOOM_KEY` 为 WeakHashMap（键 TEL BE）；`bakeFacing` 转 `stabilizedSubContraptions` 未动；`stashServo` 写回臂端方块表（含 `TelBoomRedstone`）；构造点仍为 4；失败走 `warnOnce`。
- 变换合成：null 轴子级 `nestApplyRotation` 直接用父级旋转，`nestSeat` 沿 `travel·getAngle(partialTicks)` 偏移，渲染 mixin 跳过 null 轴；§3 数值证明 5 级混合链 `host.toGlobal(seat + travel·e + L)`。拆装 `place` 用裸座位、`park` 置 0，`quarter(null)` = 单位。
- 同步：臂级与转台同走 `writeServos`（按 UUID）；客户端 `applySync` 重同步 0.25 格；阻挡时 `stopHere` 改目标 → 签名变 → 下一包客户端一致停；`nestMoving` 的 `wrapDegrees` 对 ≤ 16 格是恒等。
- 阻挡：只在服务端、`driven` 且伸出时、伺服前；`isLoaded` 再 `getBlockState`，不触发区块加载；未加载 = 阻挡；只读世界、无 set/remove；树内结构不算障碍、树外机械动力结构算。
- 网络：协议 10→11 只加 action 值，包字段不变（1 字节，`readUnsignedByte`，未知值忽略）；服务端只认 `root(p.getVehicle())`，要求 TEL 已组装；无坐标；按住每 8 tick 续发、15 tick 无包自停；刷包无放大（每包一次 ≤ 5 级树遍历）。释放炮手后 ↑/↓ 仍可用是卡设计。
- 渲染（含 C5 镂空桁架重做）：走 TEL 方块实体渲染器（`shouldRenderOffScreen`）与其 `MultiBufferSource`（腹杆板 / 弦杆两种 `entityCutoutNoCull`），非 RenderLevelStage/共享 Tesselator；宿主/链接/关卡空检查齐；`RuntimeException` → `warnRender` 记一次；`TelescopicBoomRenderer` 只被客户端类引用，`crane` 包三类为公共纯类。C5 只改画法与 `SLEEVE_*` 常数（第 1 段半宽 0.375 = 模型内桁架 12 px，测试钉住），伺服/探测/同步逻辑未动；贴图为透明底 cutout，与 RenderType 匹配。`docs/ai/previews/telescopic-boom/` 入库约 3.5 MB（4 张 PNG + 内联 three.js 的 HTML），是否长期留库由整合会话定。
- 存档：新键仅 `TelBoomRedstone`；`Angle` 复用为伸出量（Create 原生存/同步）；旧档无臂不受影响。
- 红石：组装姿态 + 每 4 tick + 边沿触发，首读只记录；`getBestNeighborSignal` 在臂身原世界位置（已成空气）读邻居。

## 5 试合并
`git merge-tree --write-tree origin/integrate-20261014 origin/feat/telescopic-boom` 无冲突；重叠文件仅 `工作经验/tech/INDEX.md`、`tools/ai/test_rack_launch_seat.py`（文本合并干净）。合并后树上 `test_telescopic_boom` 116、`test_tel_nest` 28、`test_tel_levels` 27、`test_tel_gunner` 25、`test_tel_nest_review` 24、`test_rack_launch_seat` PASS。

## 待实机确认（交整合卡，在卡第 4 段 9 项之外）
1. Create 对 null 轴 `ControlledContraptionEntity` 的 tick/存档不改写 `angle`（10-21 风险，仍未实机）。
2. 结构转到 45° 再伸臂：挂载物角部应停在墙前（B1）。
3. 三级臂 + 一级转动时套筒是否抖动（B4）。
4. Flywheel 开启时套筒（原版 BER）与结构（实例化渲染）是否同帧。

## 验证
- `review/telescopic-boom`（头提交见分支）（已 rebase 到 55c153e5）：`test_telescopic_boom` 181（C5 加 55 项美术/模型检查，审查加 10：3×3 采样覆盖/中心漏判/组装姿态等价、变异"采样出面"、B2/B3 源码约定）、`test_tel_nest` 28、`test_tel_levels` 27、`test_tel_gunner` 25、`test_tel_nest_review` 24、`test_rack_launch_seat` PASS、`test_rcws_world_aim` NOT_RUN（需 MC 类，与基线相同）；`python tools/ai/workspace.py check` PASS。
- javac：改动的 3 个 Java 文件无新语法错误（缺依赖包的报错与改前数量相同）。
- 未改 Registry ID / 旧 NBT 键 / SavedData / 主通道；未部署、未跑 reobfJar。
