# 整合包 `integrate-20261014`：一个 jar 装下目前已审的更新

- 状态：三包已覆盖｜构建/部署：Grok（`D:/5-deploy`）｜整合：Claude｜协议：主 **357** / EO **5** / munition **7** / ext **2** / rcws **3** / fleet **8**
- 未合 main：等实测后再决定。与旧 03d7cca（主 356 / EO 4 / munition 6 / rcws 2 / fleet 1）不兼容，**双端同 jar、全退再进**；不用重新入库。专用服未同步。

## 包含（按合并顺序）
| 来源 | 内容 | 审查 |
|---|---|---|
| main `ee96672` + `eo-tgp-polish` | 吊舱手感/HUD/热像 + G1–G6 + 美化第二轮（热像、黑热、P 面板、完整显示布局） | 通过，运行待验 |
| `cr-rework-half` | C1 日志与隔离、C2 爆炸区块/高度缓存、C3 飞行票、C10 第3/4/6项、C7、G5 文档；含工坊 V2 存档 `78bab59` | 通过，运行待验 |
| `ds-blocks-core` | 工坊 V2/学习 B2 生命周期修复 `1c413a9` + 积木编程核心 `bffba20` | Claude 自写，运行待验 |
| `grok/missile-authority-ir` | 红外返修（会话/序号/预热，协议 356）+ HUD 拒绝原因 + TAOV 冷目标热度 | GPT/Claude 审，运行待验 |
| `eo-fixes-20261014` | 导弹打船不破坏方块（船坞坐标爆心/船等待上限）；V 键回爆点；吊舱装定 GPS（M/面板，EO 通道协议 2→3）；弹头小窗不再卡进弹体、离架提示；弹头视角与小窗重画；显示屏弹头画面只在 12 格内拍、所有弹头画面按耗时降频（投弹后掉到 21 帧）；挂架导引头角落小窗（驾驶舱 I 接管、鼠标转导引头、F 锁定、开火发射；吊舱里随动吊舱视线），激光弹不能从此发射；弹头画面改回按速度方向；爆炸掉落物按 1/威力、船上不掉、单次最多 48（原来每块都掉，炸弹后上万）；薄 copycat 外壳按整格受爆（原来只碎内部部件）；吊舱角落 SKR 小窗不再闪；吊舱世界系瞄准（STB 不漂）、F 闸门捕获、船跟踪换锚、记忆 3 s、万向节过顶 150°、天顶/天底画面不转（EO 协议 3→4，[经验](../../../工作经验/lessons/eo-gimbal-stab-track.md)） | Claude 自写，运行待验 |
| `cr-c8-c9` | C8 船体损伤事件/账本 + `/radar_diag shipdamage`；C9 战术层（目标预约、脱离/重整、轮转游标） | 代码通过；**本包即 G6 对战基准**，C9 合 main 前要数字 |

## 不包含
- G4 `dca0fef`（审查驳回，6 项缺陷未修）。
- `claude/audit-fixes-1`（WIP 快照）。

## 合并处理
- `DsServerTick`：C1 与积木核心都改了 `guard`，内容等价，取一份；核对过所有 tick/clear 钩子都在。
- `RadarDiagCommands`：红外 `/radardiag irtrace` 与 C8 `/radar_diag shipdamage` 都保留。
- `CloseMissileCommand`：保留红外追踪的 `guide steer/hold`，去掉 C1 已清理的 `DsNdjson` 调试日志。
- 测试桩：`test_munition_runtime.py` 补 `IrLaunchCueService`/`IrShotTrace` 桩（合并后 `MunitionRuntime` 引用了它们）。
- 文档：删去指向 GPT 本机未入库文件的死链接。

## 已验证（本机，无 Forge）
`test_aam_fire_gate`（含热度 7 项）、`test_eo_tgp_feel` 383、破坏 3135、吊舱万向节/画面 1323、吊舱站 41、C3 半径 7、C10 齐射 9、远飞 17、弹药运行时 70、地形 173 全过；项目内类引用无缺失。

## Grok：构建与部署（2026-10-16）
- 源：`origin/integrate-20261014` `e3956777`；工作树 `D:/5-deploy`。**编译通过**；游戏 **运行待验**。
- 类型错误（不改行为）：`CarrierStrikeTarget.fromNearbyTrackingLock` 重复 `final long ownShip` 删后声明；`build.gradle` sealtool `exclude 'obf/**'`（否则 `compileSealtoolJava` 编 ObfuscateCores 缺 ASM）。提交 `32bf9c15e447`。
- `reobfJar --offline` + `sealCores`：`early-warning-1.0.0.jar` **59219680** SHA256 `5B6324EA0311F49B2FD92D37BF3FD0335727D5FC14C5B5461A30DEDCE5F19975`；`radaraddon/build.properties` commit=`32bf9c15e447` dirty=false seal=aes-gcm sealKey=c1cd4be4；`f.dat/r.dat/p.dat` 在包内，无 Work.class。
- 三包已覆盖同一 jar；旧 `03d7cca` 备份为 `early-warning-1.0.0.jar.03d7cca.bak`；覆盖时无 java 进程。专用服未同步。
- 进游戏先 `/radardiag irtrace on` 能执行 = jar 对。**必须双端同 jar 全退再进**。

## 实测重点
1. 红外：锁 TAOV AI 机，圈下应 `WARM`→LOCK（不再 `COLD H0`）；发射后 `/radardiag irtrace` 截图。
2. 吊舱：[G1–G6 清单](2026-10-14-eo-tgp-feel-grok.md) 1–8 项。
3. C1–C3：AI 船持续工作、慢速 AGM 跨区块不冻、爆炸区块完整。
4. 破坏：导弹打 AI 船、打地面各一发都应掉方块，船上应先在外壳开洞（不再只碎内部部件），地上掉落物只有零星几十个（不再上万）；`/radar_destruction status` 的 applied 增长、jobs 不堆积。打船后 `latest.log` 搜 `[weapon-destruction]`：每发碰到船的爆炸有一行，末尾 `-> ok` 才算船上碎了；其他结论（`ship-dropped`/`all-filtered`/`below-break`/`ship-unbroken`/`start cancelled`/`breaks no blocks`）连同这行发回。
5. V 键：一发炸后按 V 应提示无在途弹，不再飞回爆点。
6. GPS：吊舱跟踪目标或对准地面按 M，状态区出现 `GPS SET`、画面有菱形；FCR 挂架的 GPS 武器可发射。
7. 弹头小窗：刚发射显示 ON RAIL，离架后是弹头前方画面，看不到自己的弹体；V 全屏同。
8. 挂架导引头小窗：驾驶舱选中电视/红外制导弹，右上角出现 SKR 小窗（CAGED）；按 I 变 UNCAGED，鼠标转导引头，F 锁定后出 RDY，开火键发射；再按 I 释放鼠标。激光弹应提示不能发射。吊舱里没有在途弹时，角落小窗显示选中挂架导引头、随吊舱视线转（SLAVE），画面持续不闪。
   弹头画面：发射后小窗/全屏都应朝前看。V：有飞行中的弹时按 V 应接管它（人在回路改向、重锁）。
9. 吊舱稳像/跟踪：载机转弯爬升时准星停在地面点上不漂（状态区显示 STB）；F 一下就能锁准星旁的移动船，不用连按；目标转向、被打掉一块仍保持跟踪，遮挡 3 s 内恢复自动续上；对准地面点飞越其正上方，画面不旋转、准星不甩，越过后画面缓慢回正。
10. G6（C9）：[基准卡](2026-10-14-cr-g6-ai-benchmark.md) 的击杀/损失比、同目标平均追击架数、交战时长、MSPT；打到 AI 船后 `/radar_diag shipdamage <id>` 应有攻击者与数量。

## 合入 GPT 分支（2026-10-26，Claude）
- 背景：本机海猴 10-26 两次部署（17:10 GPS、21:42 VS 碰撞，`0.1.3`）都从 GPT 自己的 `fix/vs-collision-lod-20261026` 打包，不含整合线 94 个提交（ECS-2、UR-77、舰炮、FCR-W1、GP-1、起落架、火箭炮支线、新过场等）；整合线也缺 GPT 的 GPS-02 与 VS 碰撞修补。用户 10-26 让 Claude 合并。
- 合入 `fix/vs-collision-lod-20261026@4722ce01`（含 `feat/gps-rebuild-20261026`）。冲突两处：`MissileWarningScreen` 取 ECS-2 版本，把 GPT 的地图状态行移到 PPI 底部；`工作经验/INDEX.md` 两边条目合并。GPS 用独立通道 `GpsMapNetwork`，主通道编号未动。
- `docs/art-palette-20261026` 只摘 `c89c821f`（TK-ART-001 像素材质卡 + 参考图）；该分支其余是旧文档提交，未合。索引超预算，`吊舱稳像` 条目移入 legacy-index。
- 已跑：ECS/ECS-2 10 组、GPS 8 组、回放/地图层、VS 碰撞配置/LOD、worldmap、吊舱/VLS GPS、争夺 HUD 4 组全过；ECS 测试重写的截图已还原。未用 MC 编译。
- 下一步：Grok 从 `integrate-20261014` `reobfJar --offline`（含 sealCores）构建部署；本机 VS 配置 `lodDetail=65536` 已由 GPT 改好，不随 jar 变化。双端同 jar 全退再进。
- 10-26 续：合入 GPT `fix/vs-weapon-damage-20261026@fa99a4e1`（船体破坏结算单位 ×5 还原 CBC 原始单位、殉爆未到期不再拖住正常命中、队列饥饿、异维度船、集束子爆坐标与禁破坏继承；GPT 已从自己分支部署 `4762FCF0`，同样不含整合线）。冲突仅经验索引（两条船体破坏经验合成一行）。`WeaponDestruction`/`Service`/`VsPhysics` 两边改动互不重叠，签名与调用核对过。GPT 新测试的替身编译补上整合线的 `TaggedBlastTrace`；`test_naval_gun_reset` 的后续卡 ID 白名单补 `campaign_smerch`（MLRS-1 漏加）。破坏 9 组、VS 6 组、舰炮/UR-77/战役/起落架/争夺/ECS-2/GPS 回归过；`test_legacy_blast_shield`（FarMissileexplode 无 hurt）在合并前的整合线上已失败，未动。

## 合入 10-26 晚 / 10-27 上午各分支（2026-10-27，Claude）
- 用户 10-27："整合一下上午和昨天的更新 包括你写的还有GPT写的提交"。整合线此前已含 Claude 10-26/27 全部功能分支（ECS-2、AR-1/2、起落架、EM-1 弹射、AG-1 阻拦索、GF-1、UR77-2、SH-1/SH-2 舰船 AI 等）。
- 本次合入：
  - GPT `release/0.1.3-20261025@2c305da5`：版本号 0.1.2→**0.1.3**（用户要求的发布号）；`LandingGearBlock`/`StandardWheelBlock` 给 Create 依赖补方块实体工厂（构建修复）；两份测试夹具对齐；部署记录。破坏修复 `78a1e31e` 内容整合线已有。
  - GPT `fix/vs-weapon-damage-20261026@fa99a4e1`（文档；`deploy-log` 冲突取整合线，已含该条与 0.1.3 部署行）。
  - GPT `art/boarding-ladder-20261026@0d3d1995`：登机梯美术源与预览（`art/`、卡），**未接入游戏资源**。
  - GPT `art/smerch-models-20261026`：只摘 `0bbc4b59`、`aeaebeb1`（火箭炮车模型/动画/毁伤美术源，`art/`、`docs/ai/assets/smerch/`）。该分支基于 `main`，直接合会把 10-25 PR #9 的旧版机载雷达代码带进来（整合线已有其改写版并经 AR-1/AR-2 演进，冲突 9 个文件），故不合 `main`。
  - 用户 `art/fab-minecraft-textures@f5291056`：FAB-3000/FAB-9000 像素贴图（游戏内 `textures/sam/fab3000.png`、`fab9000.png` 换图）。
- 不合：Codex `port/1.21.1-sable`（1.21.1 NeoForge 迁移预研，另一条线）；`docs/art-palette-20261026` 的像素材质卡整合线已有（再摘只会重复索引）。
- `test_rcws_world_aim` 主通道协议夹具 369→371（整合线现值；合并前就是旧值 357，失败）。
- 已跑：舰船 AI 141、对地编队 28、对地 198、战役占领 113、核弹任务 81、持杆租约 15、旧 AI 恢复 37、登机梯、观察者武器追踪 622、RCWS 世界瞄准，全过。未用 MC 编译（本机无 VS/TAOV/CBC jar）。
- 下一步：Grok 从 `integrate-20261014` `reobfJar --offline`（含 sealCores）构建 `early-warning-0.1.3.jar` 部署；有新方块 `ship_ai_core` 与协议 371，双端同 jar 全退再进。
