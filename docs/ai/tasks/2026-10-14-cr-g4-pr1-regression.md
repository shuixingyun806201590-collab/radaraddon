# G4 PR #1（Claude 审查修复）游戏内回归

- 类型：**游戏实测**｜优先：高｜owner：Grok / g4-a11-rework
- 基线：`origin/main` `8c28eb8`。分支 `g4-a11-rework`。**不合** `g4-pr1-regression` `dca0fef`。
- **协议 main 353**（未 bump）：双端同 jar，全退再进。

## 六缺陷返修（2026-10-14）
源码已修，`compileJava`/`reobfJar`+sealCores 通过。jar `radar-standalone-1.5.5.jar` 57789551 字节 SHA256 `25D8F1077C6D6D625F96248A22C6DCC25B54C77C59C79378BCFC7CE8E529FACE`。三包已覆盖。运行待验。不含红外 356。
1. 保险：`storageId`+`liveShipId` 无条件核验；保管库仍有该船拒赔；不按船名跳过残骸。
2. 弹药库：委托 handler + `attachZone` 失效重建 cap。
3. 锁船：对真实跟踪雷达做 `allowSensorC2S`，不再信任客户端 `sourcePos`。
4. 火炮：`getUpdatePacket`/`onDataPacket` + 开着菜单补发状态。
5–6. 当前树无 `/radar_munition salvo` / `AiProbeCommands`，未移植。

## 核对清单（每项 通过 / 失败 / 未运行）
网络
1. 雷达界面“制导模式”按钮在跟踪雷达和机载雷达上都生效（原被包号溢出覆盖）。
2. 视奸（peek cam）请求与图片仍正常。
3. 远距离（>96 格）对他人雷达改 IFF / 开关干扰 / 锁船被拒；自己在旁边正常。 **源码已修，运行待验**
4. 空袭控制器 Shift+右键进入 RTS → 退出回到原位；RTS 中断线重连不被相机劫持。
5. 航母 RTS 只能指挥自己绑定的那台。

弹药库/挂架
6. 弹药库一格放 200+ 发，保存重进数量正确；漏斗送入弹药后界面可见、重进不丢。 **源码已修（漏斗 handler），运行待验**
7. 空挂架设频道/坐标模式后装填，设置保留。
8. 坐标指示器 20 格内的箱子 NBT 不再被写入。
9. AI 炮击方块界面状态与计时实时刷新。 **源码已修，运行待验**

船坞
10. 设计局上架/购买：货物不随船复制；不能低于港口造价；自购无分成。
11. 船体保险：原船仍在保管库时拒赔；出库后损毁才可理赔。 **源码已修，运行待验**
12. 管理员关闭 /myship 后，设计局、蓝图上传、回收站放出/删除均被拒。

竞技场/航母/僚机
13. 对战中途断线：重新登录后背包、末影箱、经验、位置恢复。
14. 航母投弹后停服重开：`/forceload query` 无残留强加载区块。
15. 打开过无人机站后，普通激光吊舱不再被按旧站距离踢出。
16. 僚机所在区块卸载后，雷达上无幽灵僚机。

破坏/VS/客户端
17. 一次爆炸任务出错不导致反复崩服（可用损坏存档或强制异常验证）。
18. 手动冻结的船不被旋翼/推进器解冻。
19. 开着激光吊舱 HUD 10 分钟，进程内存不持续上涨（原每帧堆外泄漏）。
20. 核爆蘑菇云换维度/换存档后消失，雾恢复。
21. 单人切换存档：岛屿复原、设计局报价、AI 缓存不串档。

PvP AI（**手感需调**）
22. 原生 PVP AI 船朝目标转向且不持续自旋；记录转向是否过猛。

## 审查结论（2026-10-14 Claude，静态审查，未运行）
**结论：驳回。**
- 提交 `dca0fef`（分支 `g4-pr1-regression`，父 `338a202`）**编译不过**：`DsMissileShipAirframe.java:66-72` 仍调用已删的 `AiMissileDbg`。“海猴包已验证”的 jar 不是这个提交构建的；lesson `ai-missile-ship-identity.md` 描述的修复（只认本船 schematic BE）也不在提交代码里（仍无条件 `rememberSchematic`）。所有运行结论需用提交构建后重测。
- 验收被改写：第6（保存重进数量）、11（出库后损毁才可理赔）、13（位置恢复）、14（`/forceload query`）、17（损坏存档/强制异常）、21（岛屿复原/报价/AI缓存）、22 被删减；新增“模拟”状态不算实机，须标“未运行”；第4/5项“雪藏不测”但 RTS 包仍注册（`RadarAddonNetwork.java:157-181,262-289`），要么测要么移除。除第9、15项外“通过”均无日志路径/计数。
- 新缺陷：
  1. 保险可刷船（`ShipYardOps.java:1093-1106`）：只在无已出库船时检查且按船名匹配；先出库便宜船再理赔，或改名仓库记录即可绕过。应绑定 `storageId` 并无条件检查。
  2. 弹药库漏斗刷物品/吞物品（`MagazineBlockEntity.java:102,497`）：`LazyOptional` 缓存旧区 handler，区合并后漏斗仍读写被吸收区的 `items`。应在 `attachZone` 失效重建或用委托 handler。
  3. 锁船距离检查查错对象（`LockShipPacket.java:45`、`findTracking`）：检查客户端传来的 `sourcePos`，而非实际被锁雷达，最远约 190 格可锁他人火控雷达，第3项未真正成立。
  4. AI 火炮界面卡状态（`AIArtilleryBlockEntity.java:124` + `AIArtilleryScreen.java:148-151`）：回到空闲不同步，界面一直显示冷却/锁定。
  5. `/radar_munition salvo`、`/aiprobe salvo` 调 `MunitionRuntime.enabled(true)` 并 setDirty，一次就永久打开原型弹药运行时且无提示。
  6. `MunitionSalvoOps.java:58`、`AiProbeCommands.java:94,196` 吞异常。
- 可保留：主通道 353→354、ext 1→2 且主通道恰 256 条带上限守卫；各包 `enqueueWork`；船坞 `mayUse` 门控；客户端代码隔离；未改 NBT/SavedData 键。
