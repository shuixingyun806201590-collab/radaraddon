# LIMB：在真 Forge + Create + VS 客户端里跑机械肢（容器内回归）

`tools/ai/test_limb.py` 只测纯核心和源码接线。这里把**机械肢与吊机部件的真源码**（`limb/*`、`CranePartEntity`、`CranePartContraption`、`CranePartLighter`、伺服 / 跟随、`CranePartRenderer`、`FlwLightVolumeMove`）加上几个替身编成一个小测试模组，装进真 Forge 1.20.1-47.2.0 + Create 0.5.1.j + Valkyrien Skies 2.3.0-beta.10 的客户端（集成服务端）里跑。做法照 AIRC 的 [`tools/ai/airc/realvs/README.md`](../../airc/realvs/README.md)，不同处写在下面。

## 文件

文件带 `.txt` 后缀（要 Minecraft 才能编，不能被仓库别的脚本当源码扫到）。`build.sh.txt` 自己把它们放进包目录：

| 文件 | 作用 |
|---|---|
| `RadarAddonMod.java.txt` | 主类替身：照真主类注册 `crane_part` 实体，注册 `LimbRegistry` |
| `RadarAddonContraptionTypes.java.txt` | 只注册 `crane_part` 结构类型 |
| `CraneBaseBlockEntity.java.txt` | 吊机底座替身：测试世界里没有吊机，`bind` 永远 false |
| `CraneRigProbeLog.java.txt` | 探针日志替身（关） |
| `VS2ReflectionHelper.java.txt` | `isLiveMinecraftLevel`（照抄真类）；步行机脚掌用的 `asLoadedServerShip`（VS 自己的 API） |
| `VsPhysics.java.txt` | LIMB-3：肢体用到的几个方法（`shipAt`、`pointToWorld` 模拟变换、`localBounds`、`shipId`、`footController`），用 VS 自己的 API；测试世界无 QoS，`wake` 空操作 |
| `WeaponDestructionService.java.txt` | LIMB-10 D：真破坏服务是整条管线（CBC 方块血量、保护、Forge 爆炸事件、VS 船域），测试模组里没有。替身同契约（仅服务端线程；剂量 < 1、空气、不可破坏 → false），剂量在格子上累加，到 10 × 爆炸抗性（至少 10）就破坏；计数 `calls` / `breaks` 给场景 V 读。**V 的“方块受损”只证明调用与累计，不证明真服务的阈值** |
| `ShipBlockAccess.java.txt` / `IffRegistry.java.txt` | LIMB-11：控制站用到的两个调用。真类连着整套船坞 / 敌我注册，测试模组里没有。`isPlayerNear` 与真类同义：船上的方块换算到它现在的世界位置再量距离；`isFriend` 查一张场景可填的友军表（默认为空，即 false）。**S 不验证真敌我判定** |
| `CraneRigRenderer.java.txt` | 真类对“没有吊机底座列着的部件”就是什么都不画；替身同 |
| `LimbClientSetup.java.txt` | 照真 `ClientSetup` 给 `crane_part` 注册 `CranePartRenderer` |
| `LimbGameTest.java.txt` | 驱动（`-Dlimb.test=1`），见下 |
| `build.sh.txt` / `run.sh.txt` / `mods.toml.txt` | 编译打包改名 / 跑一轮出结论 / 模组清单 |

`CraneRigSpike` 由 `build.sh` 从真源码抽出 `Params` 类和 `warnOnce` 生成；`VsWheelInducer` 同样只抽出真类里脚掌用的静态助手（`kinematics`、`massOf`、`invInertia`、`physicsDt`）。真 `VsFootInducer`、`ReflectCache`、`WheelLevelProbe`、`LoadedBlocks` 原样编进来。

## 一次性准备（工作目录 `$RG`）

1. 照 AIRC README “从零搭建”第 1–3、8 步：Forge 安装器装 `$RG/server`、`$RG/client`；客户端里补 `versions/1.20.1/1.20.1.json`（piston-meta 取）后跑 `fetch.py`；`launch.py` 打印启动命令，存成 `$RG/launch.sh`，把 `-Dairc.client=1` 换成 `-Dlimb.test=1`、`--gameDir` 指 `$RG/game`、`--quickPlaySingleplayer` 改 `limb`。服务端 `server.properties` 设 `level-type=minecraft\:flat` 跑一次生成 `world` 后正常 `stop`。
2. 编译类路径 `$RG/cp.txt`：**不用自己做官方名 jar**——ForgeGradle 缓存里已有官方名的 Forge / Create / Flywheel / Registrate / VS（与全源 javac 用的同一份类路径）。
3. 官方名 → SRG：`python mkmap.py client/libraries/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-mappings.txt client/libraries/de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/mcp_config-1.20.1-20230612.114412-mappings-merged.txt $RG/official2srg.tsrg`（`mkmap.py` 在 AIRC 目录）。
4. `$RG/game/mods/`：Modrinth 下的 `create-1.20.1-0.5.1.j.jar`、`valkyrienskies-120-2.3.0-beta.10.jar`、`kotlinforforge-4.11.0-all.jar`。

## 跑

```
RG=... CP=$RG/cp.txt bash tools/ai/limb/realgame/build.sh.txt
RG=... bash tools/ai/limb/realgame/run.sh.txt
```

一轮约 10 分钟（进世界 60–90 秒，场景 A–F 约 55 秒，W 约 100 秒，W 的 R2 段约 5 分钟）。工具调用超时给 ≥ 16 分钟（`run.sh` 默认 900 秒）。结果：`$RG/game/limb-test.log`、`$RG/game/screenshots/`。`LIMB_SCENES=W` 只跑步行机；`LIMB_TIMEOUT` 改超时（秒）。录演示视频：游戏跑在自己起的 `Xvfb :99` 上，`ffmpeg -f x11grab -i :99` 录屏（真客户端画面）。

## 驱动做什么、判据

超平坦世界里按描述（基座、朝向、铰链尺寸、段长）搭肢体，通过底座方块实体自己的接口（指令和红石用的同一套）驱动：

- A：四个朝向各一根 1x1 手指（LIMB-1 回归）：组装、蜷 60、右偏 20、各关节不同角度、弯着放回。
- B / C / D：2x2（朝东）、3x3（朝北）、5x5（朝东）各三节：抬 45、下弯 60、左右偏 20、各关节不同角度、弯着放回（5x5 改为弯着拆底座）。
- E：用物品把铰链放到石块侧面（朝向 / 首层 / 每格编号），生存拆（掉 1 个）、创造拆（不掉），3x3 里爆炸（整块没、最多 1 个）。
- F：一条真 VS 船上的 2x2 肢体：组装、弯曲、放回。
- W（LIMB-3）：测试步行机。5×2×8 铁块车体，四角各一条腿（1x1 髋在 1、膝在 4、脚在 7；前腿朝北、后腿朝南），趴在地上做成 VS 船，组装四条腿，经 `LimbWalk`（指令同一套）：`stand` → 小跑 0.8 m/s 22 s → `stop` → 爬行 0.5 m/s 18 s → `stop` → 全速跑 17 s（R1，要 5 m/s、计划按关节限封顶）→ `stop` → `relax`。每个客户端 tick 采船的真位姿。判据：站高（质心离地 5.0 ± 0.5）、起身不被抛起（< 5.6）、四脚都承重、小跑向北 > 6 m 且倾斜 < 10°、走直、停下后 1 s 内不动且四腿回站立、客户端部件 = 服务端、爬行 > 3 m、全速跑稳态 > 1.8 m/s 且倾斜 < 10°、走直、停住，趴回地面（质心 < 1.6）且脚掌撤力。R2（11-17）：腿改成三段（1x1 铰链在 1 / 3 / 5、脚在 7），全速跑要 5 m/s（稳态 ≥ 4.5）；趴下后在车北边 10 格现搭 100 格赛道（1:3 台阶上到 6、平台、1:3 下、3 根原木、34 格森林地面：灌木 / 倒木 / 一格台地、两侧有树），再 `stand` → 1 m/s 小跑走完（车身最高比地面高 > 9.5、离脚下地面 > 2、倾斜 < 25°）→ 1.5 m/s 小跑中 `turn 15` 右转到 85° 时 `turn 0`（要 90 ± 15° 并保持、倾斜 < 10°） → `turn -15` 转回到 5° 内时 `turn 0`（偏差 < 15°）→ `stop`（1 s 内移动 < 0.15 m）。赛道段摄像机抬高到树冠以上。R3（11-17）：停稳后四条腿的脚掌偏离竖直 < 26°（不跪地）→ 0.5 m/s 小跑中 `turn 15` 急转，25 秒内到 90° ± 15°（最多等 30 秒） → `stop` → `walk 0.1` 慢走 20 秒（移动 > 1.0 m、倾斜 < 8°；不过时打印逐条腿的承重 / 腿高 / 脚高 `WL` 行）→ `stop`。R3b（11-17）：慢走停下后向东 `walk 23`（加速约 9.4 s），最后 8 s 平均 ≥ 80 km/h、全程倾斜 < 10°、离地 > 3.5 → `stop`（1 s 内移动 < 0.15 m，四脚承重）；不过时打印逐 tick 姿态与逐腿数据。`LIMB_W_SPRINT=1`：站起后直接冲刺（向北，一轮约 4 分钟）。R3c（11-17）：冲刺停下后改为侧面镜头（镜头高度固定在站高）：`pitch 12` / `pitch -12` / `pitch 0` 各保持 3 s（与要求差 < 1.5°、侧倾 < 2°、每次原地 < 0.3、四脚承重）→ `rock down`（前俯后仰）、`rock up`（前仰后俯）：两边 12 ± 2.5°、顺序对、回平 < 1.5°（不过时打印每条腿的动作状态和逐 tick 数据）→ `jump`（1.5）：升高 > 1.275、四脚全离地 ≥ 0.3 s、倾斜 < 8°、原地 < 0.5、回到原高 ±0.3、落地结束 → `walk 2` 中 `pitch -8`（差 < 1.5°、侧倾 < 4°、> 1.2 m/s）→ `pitch 0`（< 2°）→ `stop`。`LIMB_W_POSE=1`：站起后直接做 R3c 段（一轮约 3.5 分钟）。
- N（R3d，11-17）：任意搭建的多足。六足（5×2×12，髋在 1 / 5 / 10，中间一对外移一格免得伸直的腿穿过前腿底座）与八足（5×2×16，髋在 1 / 5 / 9 / 14，中间两对外移一格），各自：趴着做船 → 组装 → `stand`（质心离地 5.0 ± 0.5、倾斜 < 4、全脚承重）→ 小跑 1 m/s 16 s（聊天里的步态说明须为 3 + 3 / 4 + 4；向北 > 8 m、倾斜 < 10、走直）→ `stop`（最后 1 s < 0.15、全腿站立、全脚承重、客户端 = 服务端）→ 爬行 0.5 m/s 18 s（六足一次一条、八足成对；> 4.5 m）→ `stop` → 小跑中 `turn 15` 12 s（> 30°）→ `turn 0`（多转 < 8°）→ `stop` → `relax`。停住不过时打印停后轨迹、逐腿状态和每秒 4 行逐腿承重 / 打滑 / 脚高 / 腿高（`N legs`）。`LIMB_SCENES=N` 只跑这两台，`LIMB_N=6` / `8` 只跑一台（一轮约 4 分钟）。R3e（11-17）第三台：拱腿四足（5×2×8，x 190；髋、膝 1x1，踝为大角度关节 `limb_joint_wide`，大腿 2 / 小腿 3 / 末段 5），同一套步骤，站起的质心高度按腿的站高（5.13），起身最高不超过站高 + 0.6，聊天步态为 `trot` / `crawl`；`LIMB_N=4` 只跑它（`build` 的铰链尺寸 −1 = 大角度关节）。R3f（11-17）：N 的每台在 `relax` 前加原地转——站着 `turn 24`（聊天须为 `turning on the spot 24.0 deg/s right`）16 s：四足 360° ≤ 15.5 s，六足 / 八足 ≥ 聊天里“up to”上限 × 0.6；倾斜 < 6、质心位移 < 1、离地 > 3.5；`turn 0` 后停住（同 `stop` 的检查）、客户端 = 服务端。第四台：普通三段腿四足（5×2×8，x 190 z 40，腿与离线台 legs3 相同），`LIMB_N=4` 与拱腿四足一起跑。R3g（11-18）：N 的每台在原地转停住后、`relax` 前加“按高度放平”——每条腿 `lieDown`（与 `LimbWalk.legLost` 同一套：从当前高度到折叠极限、同一时长，然后脚离地），检查过程中最大倾斜 < 10、平躺（倾斜 < 4、质心离地 < 2.5）、全部脚离地、客户端 = 服务端。真实断腿在 LIMB-4 的场景 X（本分支 `LimbDamage` 为占位）。SH-1（11-18，用户：“你没看出来有阴影bug吗”）：N 的每个客户端 tick，按 `FlwContraption` 实际的 `modelViewPartial` / `lightBox` 和光照体积纹理在 CPU 上采样每个腿段（三线性、镜像，与 Create 结构着色器相同），原地转一圈着色器采到的最暗天空光须 ≥ 13（`light (SH-1)` 行按每 30° 朝向列出最暗值）；放平一步另打印逐 0.1 s 的高度 / 俯仰 / 横滚（`lying trace`）。
- K（LIMB-5，11-18，用户：“那现在能否让驾驶员去操作了？”；卡上写“场景 D”，D 已是 5x5 肢）：普通三段腿四足（同 N4，x 130 z 120）背上一把机械动力座椅，趴着做船 → 组装 → `SeatBlock.sitDown` 让玩家坐上（之后不再移摄像机，第三人称）→ 用原版按键映射模拟真按键（`KeyMapping.set`，客户端自己的 `LimbDriveClient` 读移动输入、走 `radaraddon:limb_drive` 真网络包）：点 W 站起（质心 5.0 ± 0.6）→ R1（用户 11-18“最高挡位至少 20 m/s”）：疾跑 + W 最高挡（18 m/s，用户 11-18 在证据后选定）沿 x 130 往北 14 s（后 3 s 稳态 ≥ 17 m/s、沿视线、倾斜 < 10）→ 松疾跑键加 D 6 s（按速度限到约 4.2°/s、1.3 s 渐入，右转 8–40°、≥ 15 m/s、倾斜 < 10）→ 全松 13 s 内停下站住（倾斜 < 10）→ 按住 W 10 s（巡航 5 m/s：沿视线 > 8 m、后 3 s 4–7 m/s、倾斜 < 10）→ 松开 3 s 内停下站住 → 按住 A 4 s 原地左转 > 60° → 松开停转 → 转后按 W 沿新视线走（检验视线换到船坐标，TK-004）→ W + D 8 s 右转 > 30°（R1 前 1.5 m/s 时转向率受外侧步幅限制，首轮 4 s 只转 28°）→ 松开站住 → 空格起跳升高 > 1 → 按住 S 1.5 s 趴下 → 点 W 再站起 → 走着按 Shift 下座，2 s 内停下 → 不坐座椅的玩家发 W 包 2.5 s，步行机不动 → 再坐上开起来，模拟重启（下座 + 清空驾驶员表），驾驶员的步行须 3.5 s 内自己停下站住（审查 11-18）。`LIMB_SCENES=K` 只跑这一段（一轮约 3.5 分钟）。

- U（LIMB-10 B / C，11-18）：触手轮盘（对讲机那套 commo rose：`LimbTentacleOverlay`）。四足（腿不组装，趴着）背上座椅与一条 12 关节触手；玩家坐下、看准羊按住右键（`KeyMapping.set`）→ 轮盘打开 → `pointAt` 把光标放到扇区 → 松开右键由覆盖层下个 tick 发包。抓羊 → 砸地（受伤）；抓羊 → 甩飞（上升 > 5）；抓羊 → 放到金块（< 1.5）；正前方撑地（前端抬高 > 0.5，船不翻）；天花板悬吊，挖掉地面后 10 s 质心变化 < 0.5。看点在轮盘打开前每 tick 重设（11-18 四轮里两轮视角被转开），转开会打印一行。`LIMB_SCENES=U`。
- V（LIMB-10 D，11-18）：船。同一台四足背上三条触手；靶船：重（6×5×6 铁，比本机重）、轻（3×2×3 石头）、两个船舱（3×5×3 橡木板，内有座椅坐着村民）。抓重船被拒；抓轻船（上升 > 1.5）→ 重摔（破坏替身有调用、有破坏）→ 松开；突刺船舱一 → 破墙、村民拉出并抓住 → 砸地；编队围攻船舱二 → 一条抓船、其余突刺 → 村民拉出并被砸。`LIMB_SCENES=V`（约 3 分钟）。
- S（LIMB-11，11-19）：肢体控制站与控制头盔。12 格长的四足船身（腿不组装；8 格长时未组装的 24 格触手会把船压得向前栽倒）背上一条触手和一个控制站，地面再放一个。打开控制站界面（截图）→ 领头盔（地面那个不发）→ 改参数（攻击 50%、盘卷、挥摆 150%），服务端与界面一致 → 关界面用 `closeContainer`（等同 Esc；`setScreen(null)` 不发关闭包，盔甲槽不同步）→ 戴上：已连接、HUD（截图）→ Alt+1 抓村民（抓之前村民离地 < 2）→ Alt+2 砸地，扣 0.5–10.5 → 再领一顶，旧的失效（服务端与 HUD 都是 4）→ 换新的 → 近防开：尸壳被抓砸（会一直砸到死）；关：另一只不碰 → 整场没有窒息伤害。有逐 tick 的 `S trace` 行（抓、砸时爪子位置，生物受伤 / 死亡原因）。地面高度要先 `getChunk` 再取（未加载区块会返回世界底 -64，清场会挖穿基岩）。`LIMB_SCENES=S`（约 5 分钟）。
- L（LIMB-12 / 13，11-19）：只有触手的船爬行与控制站态势页。
  - 搭建：3×3×3 铁块四侧中间各一条 4 关节触手（8 格，臂长 7.4）；顶面、底面各一条沿面平放（底座只能水平朝向）。顶上放控制站。做船后先 `setStatic` 定住，组装触手、领头盔、戴上。
  - 爬行：Alt+9 指向东边 12 格的地面；抓牢 ≥ 3 后解除定住。首个目标须在准星正上方。
  - 途中检查：船旁生成村民，Alt+1 必须由空闲触手抓取，全程抓牢 ≥ 3；抓着村民时再按 Alt+9，须仍被受理。
  - 到达：2 格内（按最新目标水平距离）后保持不动；打开控制站切到态势页（截图），视图里 6 臂、抓牢数一致、1 个持有光点、裕度与目标有限。
  - 返程：Alt+9 指回起点附近，2 格内到达；两程全部逐 tick 抓牢 ≥ 3、倾斜 ≤ 20°。
  - 收尾：Alt+5 放村民，Alt+8 收回，须全部松开；在船上加一条腿并组装，Alt+9 须提示有腿、拒绝。
  - 有逐 tick 的 `L trace` 行和每 2 s 一行 `L plan`（规划内部：每臂状态 / need / 拉伸 / 能否松开，以及目标被谁按住）。
  - `LIMB_SCENES=L`（约 6 分钟）。
- P（LIMB-IK2，11-23，用户「激活后渲染会掉帧」）：`P_COUNT`（默认 4）条 `-Dlimb.pjoints`（默认 22）关节触手并排朝南。三个 10 s 窗口量渲染线程帧时（`P frames` 行：均值/p50/p95/p99，集成服均 tick）：搭好未组装、组装待机、追踪每秒移动的目标；之后近景截图。每客户端 tick 一行 `P trace`（第一条触手关节 0 / 中 / 末的客户端伺服角）。`-Dlimb.spark=true`（`mods/` 放 spark 1.10.53）在组装后两个窗口采 `--thread *`。`-Dradaraddon.tentacleMotion=legacy|ik2` 对照。一轮约 3 分钟场景。
- X（LIMB-4，11-17）：受伤损毁。新的测试步行机（x 300）站起 → 经 CBC 自己的飞行（腿甲钩子）打：大炮穿甲穿过 RF 脚掌（臂段方块）、机枪打 RF 踝关节、爆炸在 RF 膝关节（不破坏方块）都不伤；机炮穿甲打 RH 踝关节扣 38、腿仍可用；大炮穿甲打 LF 膝关节 → 断在 1、膝 / 踝两段变残骸掉落、行走只剩 3 条腿、断腿不再发脚、客户端一致、三条腿不翻倒（站平 < 10° 归控制的 `legLost`）→ 拿机械动力扳手对 LF 底座按住修好（两段放回、4 条腿站起并小跑）→ 破甲射流（`LimbArmor.heat`）打 RF 踝关节断在 2 → 30 s 后先掉的残骸消失。**需要 `$RG/game/mods/` 里放 CBC 5.8.x**（Modrinth `createbigcannons-5.8.2-mc.1.20.1-forge.jar`；`build.sh` 把腿甲 Mixin 用 `MixinConfigs` 打进测试模组，非必需：没装 CBC 时跳过）。`LIMB_SCENES=X` 只跑这一段（进世界后约 50 s）。

每一步：伺服到位；每个动块用 Create 自己的变换（`toGlobalVector`）求出的位置，与独立写的正运动学逐块比较（静止点 x → W_j + R_j (x − P_j)，P_j = 铰链立方体中心，旋转矩阵按“+俯仰抬起、+偏航向右”，容差 0.02 格）；客户端部件与服务端逐个比位置和转角；放回后每格方块与搭建时相同、无残留部件。

通过：`LIMB_TEST done: N pass, 0 fail`、`GL errors: 0`、`foot physics errors: 0`（11-16：220 项；11-17 加 W：235 项；只跑 W：R1 19 项，R2 28 项，R3 加 5 项，R3b 加 2 项，R3c 加 16 项；只跑 R3c 段 22 项；全场景 R2 248 项、R3 253 项）；再看截图（着色、形状、轮毂、步行机姿态）。
