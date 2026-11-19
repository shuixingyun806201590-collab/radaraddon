# SOLDIER-4A 实机录像（真源码 + 替身台架）

同一轮录制（真 Forge 1.20.1-47.2.0 客户端 + 集成服务端，Xvfb + llvmpipe 软件渲染，中文客户端）按驱动日志剪成四段，1280x720 / 20 fps。
台架见 [../README.md](../README.md)；驱动日志 `soldier-test.log.txt`（每秒一行 `P`：实体号、k 兵种 0 步枪 1 机枪、p 姿态 0 持枪 1 走 2 瞄准
3 换弹 4 手势 5 蹲 6 冲 7 卧倒、x,z），喊话日志 `soldier-shouts.log.txt`（`-Dradaraddon.soldier.debug=true`）。时间轴里的秒是驱动场景时钟。
每段开头重刷一个 4 人班（1 机枪班长 + 3 步枪）。整轮单 tick 射线峰值 16（预算 48）。

| 文件 | 长度 / 大小 | 看什么 | 日志对应 |
|---|---|---|---|
| `4a-1-shouts-gestures.mp4` | 25 s / 1.6 MB | 玩家（摄像机）在班南 8 格悬停。0–1 s 班长（机枪）举手 SIGNAL，头顶"前面有人！"；随后步枪手"包过去！"冲向两侧（RUSH），"掩护我！"/"掩护你！"成对出现；弹着点粒子打在镜头前（玩家创造模式不掉血） | `P 2s` 335 `p4`；`shout contact by 335`、`flank by 401`、`moving by 406` + `covering by 401`（同一秒） |
| `4a-2-blast-prone-cover.mp4` | 20 s / 0.6 MB | 玩家隐身（替身 exempt，无人有目标），机位在班西 12 格。约 3 s 处 TNT 在班东 14 格爆炸 → 头顶"炮击！趴下！"，四人同时卧倒约 3 s，再起身蹲进掩体 | `blast at 15 -59 2 via detonate -> squad 2 … (fresh true)` 只一次；`P 39s`–`41s` 四人 `p7`，`42s` 起 `p5` |
| `4a-3-aircraft-roof.mp4` | 22 s / 0.5 MB | 替身飞机（灰色方块，离地 10 格）自西向东飞过；"无人机！"后四人立刻蹲下。一人走 2 格到北侧长顶棚边，另三人原地蹲（见下"发现"） | `shout drone by 480`；`P 56s` 四人 `p5`，480 从 z 6.5 走到 8.7 |
| `4a-4-rifle-suppression.mp4` | 25 s / 0.9 MB | 玩家在墙后 28 格露头 2 s（远景），隐身后机位移到侧面。0 号火力组（机枪班长 493、步枪 495）向南跃进，1 号组步枪手 496 原地瞄准、喊"压制！"，对最后见到的位置打点射 | `contact by 493`；4 s 后 `suppress by 496`；`P 89s`–`91s` 493/495 `p1` 移动，494/496 `p2` 不动 |

## 替身（录像里不算真机验证的部分）
- 飞机不是 VS 船：`block_display` + 驱动每 tick 写的碰撞盒，经替身 `CampaignCiws.pickAir` 交给真 `SoldierThreats` / `SoldierRoof`。
- 爆炸是 TNT（`ExplosionEvent.Detonate`）；CBC 炮弹后备分支（`CbcExplosionHooks`）要 CBC 本体，没录。
- "隐身"= 替身 `CampaignIntel.exempt` 返回真。
- 第 4 段的"跃进"标记由驱动每 tick 调 `SoldierSquad.bounding`（另一组真的在走，但标记不是它们自己发的）。

## 实机发现（待定，不在本次改）
1. **蹲顶棚只有一人进得去**：`SoldierRoof` 搜 64 格（约 5 格曼哈顿半径）+ 蹲点间距 5 格（`SoldierThreats.SPREAD`），一个班通常只分到 1–2 个
   有顶的点，其余原地蹲。到点判据 1.2 格，这一人停在离棚檐 0.3 格的地方，身体没完全进棚。要"班长带人都蹲到有顶的格子下"需要放宽搜索格数或
   间距、到点判据收到 0.5 格——改参数要用户定。
2. **刷班用旧坐标**：FIX1 的 `SoldierPlayers` 按 tick 缓存玩家坐标，同一 tick 里先传送再 `/campaign siege soldiers` 会按传送前的位置刷班
   （台架提前一 tick 传送绕开）。正常游玩里只差一 tick 的移动，影响小。
3. 早期一轮里 TNT 放在班中心 10 格，有一人被炸倒（"倒了一个！"）；14 格无伤亡。

# SOLDIER-4B1 实机录像（放烟、烟挡视线、撤退）
台架 `SCENE=smoke`，剪辑 `../cut_smoke.py`，1280x720 / 30 fps。摄像机就是玩家（创造模式，也是士兵唯一的目标），悬在班的西南方向。日志：`4b1-smoke-test.log.txt`（P 行字段：实体号、m 成员号、k 兵种、p 姿态、x,z、大脑状态、`aim` 表示有目标、`RET` 撤退途中 / `HOLD` 守点），`4b1-smoke-events.log.txt`。

| 文件 | 长度 / 大小 | 看什么 |
|---|---|---|
| `4b1-1-smoke-bound.mp4` | 25 s / 2.0 MB | 跃进兵要跨 9 格开阔地冲到矮墙：班长喊"放烟！"、停火投烟，烟落在跃进路线和玩家之间，跃进兵在烟后冲过去 |
| `4b1-2-player-smoke.mp4` | 18 s / 1.7 MB | 玩家的烟在中间炸开，1 s 内全员丢失目标，转去搜寻最后见到玩家的位置 |
| `4b1-3-fall-back.mp4` | 24 s / 1.3 MB | 6 人班被打掉 4 人后喊"撤！"，朝玩家扔烟，全班往远离玩家的方向退约 22 格，守 30 s（剪掉中间），再回原扇区 |

替身：烟雾弹实体（原版粒子画烟，烟场是真 `OpticalObscurants`），"隐身"同 4A。

# SOLDIER-4B3 实机录像（battle2：射击位探身、连发合计、残血不冲、追兵限距）
台架 `SCENE=battle2`（两道掩体墙每 3 格一个缺口，z=−9 墙拆 x=±5 两列造出墙端射击位），剪辑 `../cut_battle2.py`，1280x720 / 30 fps，字幕按日志自动放（三行，不重叠）。日志：`4b3-battle2-test.log.txt`（P 行加 `los`/`cov`/`st` 字段）、`4b3-battle2-events.log.txt`。

| 文件 | 长度 / 大小 | 看什么 |
|---|---|---|
| `4b3-battle2.mp4` | 110 s / 3.4 MB | 墙端侧身探出、缩回；"连发合计"字幕对应日志 `npc hit … hits N dealt D` 一次结算；残血兵不再跃进；追丢的士兵只追到最近的射击位 |

批量对比（修复前 12 轮 / 修复后 10 轮，不录像）：`4b3-batch.txt`（`../../beh_batch.py` 输出）。4B1 回归：`4b3-smoke-regression.txt`（`SCENE=smoke` 一轮的 falls back / smoke registered 行）。
# SOLDIER-ANIM 样片预览（结构，非成品）
`anim-sample-preview.mp4`：台架 `SCENE=anim`，同一脚本跑两遍。左边是开关关闭的现版本，右边是 `-Dradaraddon.soldier.animSample=true` 的新做法（只限步枪兵）。剪辑脚本是 `../compare_anim.py`。

新做法的骨架和动作：
- 骨架由 `tools/ai/build_soldier_rig.py` 从现有模型派生，新增膝盖、骨盆、脊柱，枪改挂到躯干下；
- 腿部片段（站、跑、低姿走、左右横移、蹲）是按脚步轨迹用 IK 生成的占位关键帧，着地脚零滑动；
- 上身沿用现有的 hold、aim、reload 片段；
- 上下身分层播放，骨盆朝向瞄准方向，脊柱扭转，后坐作用在脊柱和胸部。

动作的观感最终要靠 4F 美术。卡里的逐帧指标（脚滑、上下身分离、切换跳变、渲染耗时）还没做，留给第一阶段交付。日志见 `anim-sample-new.log.txt`。
