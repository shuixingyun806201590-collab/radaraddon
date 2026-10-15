# R3 武器站弹道服务 —— 代码终审（2026-10-15，Claude Fable 5.1）

- 交付物：分支 `r3-rcws-rounds@2a6c503`，叠在 `ui002-rcws-screen@286340d` 上，两者共同基线 `integrate-20261014@b1008b4`（卡头基线一致）。R3 自身改动 17 个文件（+1354/−78）。**卡第 6 段未填**（自检清单未勾、输出未贴，只在聊天里报了"937 项"）。
- 执行者是 Grok 而非卡头的 Opus：由用户定；本审查只看代码。
- 本地复跑：`python3 -I tools/ai/test_rcws_ballistics.py` → `rcws ballistics: 937 checks passed`，含"把 lead 改回无解画在目标上即失败"的演示输出；测试编译真实 `RcwsBallistics / RcwsRoundBook / RcwsRoundSim / 两个包`，无 grep 式断言。
- 试合并：`git merge-tree` 对整合线头 `90c2c82`（已含 EW-01）**一处冲突** `RcwsNetwork.java`（EW-01 把 `PROTOCOL` 改 public 并加 `protocol()`，R3 改成 `"2"`）——合并时保留 `"2"` + getter 即可。另：分支带着未合入的 UI-002 提交，合并 R3 会把 UI-002 一起带进整合线；要么 UI-002 先走它自己的流程合入，要么 R3 重排到整合线头。

## 逐条验收
1. 提前量必中（150 m 横穿 120 m/s；重力 2.0 分支）：有断言，通过。
2. TOO_FAST / OUT_OF_RANGE / 200 格 EXPIRE：有断言；`lead` 已用 `spec.rangeBlocks`，`advance` 把最后一段截到射程。通过。
3. 扫掠 vs 当前姿态：有断言（当前姿态 −1、扫掠 ≥0），通过——但见"真问题 1"。
4. 512 满拒、卸载隔离、400 发只推 256 且不丢、一站一次实体查询、未加载即 EXPIRE 且不请求加载：有断言，通过。生产侧 `hasChunkAt` 只读属实。
5. 协议 `"2"`、Shot/Impact 往返：有断言，通过。
- 编译输出、游戏内四项：未交（第 6 段空）。

## 真问题
1. **高（阻断级，必须改）：包围盒扫掠被当成命中本身，而不是复核。** `RcwsRoundService.finish`：精确射线没打中船时，`sweptShip` 对附近每艘船用**世界包围盒**（`getShipAABB` 减去船心，不是船体）做扫掠，一旦相交就当作命中、`impact()` 在包围盒表面的空气里引爆；精确射线打中船时，又用 `sweptOne` 的包围盒表面点**覆盖**真实命中点（`if (swept != null) hit = swept;`）。后果：① 长船斜着停、子弹从船体旁的空气飞过也"命中"，`AiCombatMass.onCiwsHit` 给船记伤、爆炸音效火花在空中；② 真打中船体时，`impact` 的 `blockPos` 变成包围盒表面的空气块，`chip` 不再碎方块——比旧代码还差。→ 修法：扫掠只做**门**：精确射线未命中且扫掠说"可能命中"时，把线段按目标位移反向平移（`p0+u → p1+u` 在当前姿态下）再跑一次 `WorldShipRayClip.clip` 只针对那艘船，命中才算、命中点用射线的；精确射线已命中时**不**用扫掠覆盖。验收 3 补一条"包围盒内但船体外的线段 → 不命中"（用桩船：包围盒大、船体只占一角）。
2. **高（项目约束）：曳光渲染用了全局 `Tesselator.getInstance()`。** 入口规则"世界渲染用自有 buffer，不复用全局 Tesselator"，卡第 3 段 D 也写了"自有 buffer"。`RcwsTracerRenderer.onRender` 用 `Tesselator.getInstance().getBuilder()`。→ 改成类自持 `BufferBuilder`（固定容量）+ `BufferUploader.drawWithShader`，异常路径恢复状态。
3. 中：客户端 `LIVE` 静态列表不随退出世界/换存档清空；重新进世界会画出上一局的曳光。→ 订阅 `ClientPlayerNetworkEvent.LoggingOut` 与 `LevelEvent.Unload`（客户端）清空。
4. 中：`sweptShip` 每发每拍对附近每艘船做 4–5 次反射调用（取船、船心、速度、包围盒）。256 发上限下可承受，但按问题 1 改成"门"之后，先用包围盒粗筛、只对位移明显（|u| > 0.05 格/拍）的船做精确二次射线，否则跳过。
5. 低：`lockVx/Vy/Vz` 写进了方块 NBT（`Lvx/Lvy/Lvz`）。卡头"不许碰存档键"虽是新增键、无害，但它只是同步用的瞬态量；`write()` 同时服务存档和同步包所以难拆，接受，第 7 段记一句。
6. 低：`RcwsRoundBook.remove` 是 `List.remove(Object)` 线性查找，256 发×512 表每拍最多 13 万次比较，暂可接受；若验收 4 的 MSPT 超标先改这里。
7. 低：`RcwsShellFlight.launch` 适配器传 `stationKey=0`，所有经它发射的弹共用一个宽相盒；目前无调用方走这条，留着无害。

## 没改的、核过的
伤害数值（4/8、AP、软块、近炸 3/1）未变；近炸查询半径改成 `ARM + 本拍位移`；服务器不再发尾烟；`LevelEvent.Unload`/`ServerStoppingEvent` 清表；`strikeLiving` 共用列表；世界点都做了 8e6 守卫；未加载区块只读检查；MG 走同一服务。TK-001 不变量：命中点来自 `WorldShipRayClip` 的世界坐标（问题 1 修后仍成立）。

## 结论：**修后合**
由执行者修问题 1–3（问题 4 顺手做），补第 6 段（自检逐条、编译输出、测试输出、`merge-tree` 结果），推送后我只复审 `RcwsRoundService.finish/sweptShip/sweptOne`、`RcwsTracerRenderer` 和新增的验收 3 用例。合并前置：UI-002 的去向、`RcwsNetwork` 冲突按上面解。执行者身份与积分由用户定。

## 复核（2026-10-15，`r3-rcws-rounds@25295df`）：通过，可合
- 问题 1（扫掠误当命中）：`RcwsRoundService.java:178-187` 现为"当前姿态精确判定 → 未命中才扫掠门"；`sweptOne :244-265` 过门后 `from = p0 + u`（`u` = 船心世界速度/20，即本拍位移），`WorldShipRayClip.clipShip(level, shipId, from, p1)` 体素判定，`miss` 返回 null。相对运动推导：船从 c0 到 c1=c0+u，弹相对起点 = p0−c0 = (p0+u)−c1，所以在当前船系里线段是 (p0+u)→p1，方向正确。旋转仍按平移近似，可接受。覆盖精确命中的 `else if` 分支已删。
- 问题 2（全局 Tesselator）：改用 `client/ImmediateMeshGuard`（初始导入即有，21 处在用），自建 `BufferBuilder`，`tryEnter/exit` 防重入，异常 `discardQuiet`。初始容量 8192 字节，512 条线 ×2 顶点 ×16 字节 = 16 KiB，`BufferBuilder` 自动扩容，不是上限。
- 问题 3（曳光表不清）：`LevelEvent.Unload`（仅客户端世界）与 `ClientPlayerNetworkEvent.LoggingOut` 清 `LIVE`。
- 测试：本地 `python tools/ai/test_rcws_ballistics.py` → `938 checks passed`，演示失败有效，`PROTOCOL is 2`。新增检查 `AABB gate is not a hull hit` 只是纯函数的小盒不命中，不能替代游戏验证；"包围盒内船体外不命中"列为运行待验。
- 合并：`git merge-tree origin/integrate-20261014 origin/r3-rcws-rounds` 仍只冲突 `RcwsNetwork.java`（整合线 EW-01 把常量改私有并加 `protocol()`，R3 改成 `"2"` 并加两条注册）。解法：`private static final String PROTOCOL = "2"; public static String protocol() { return PROTOCOL; }` + 保留两条 `registerMessage`。R3 叠在 `ui002-rcws-screen@286340d` 上，两者一起合。
- 第 6 段空：执行者从 `docs-agent-workflow` 拉卡补齐（提交号、测试数、AI 船判据、游戏待验清单）。不阻塞合并，阻塞结算。
