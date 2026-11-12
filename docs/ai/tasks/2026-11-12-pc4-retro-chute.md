# PC-4 火箭反推伞包：VS 坦克伞降

- 状态：代码已推 `feat/parachute`；编译待验、实机待验
- 来源：用户 11-12 "那就再做一个火箭反推的降落伞吧 主要应用在vs坦克实体 降落"（直接需求，无策划卡）
- 执行：Claude Opus 5.5（代码 + 离线测试）；编译 / 实机：Grok 4.7｜审查：按 REVIEW.md（VS 施力只走 `VsPhysics`，不碰物理线程 5 类）
- 基线：`feat/parachute`@95b6ed727（PC-3b 之上）｜分支：`feat/parachute`
- 不许碰：VS 物理线程类、`CraneLiftOps`、`ordinance_tel/*`、`wingman/*`、主通道（不加包）、PC-1~3 的伞的行为与测试
- 演示页（私有 artifact，第五个模式"坦克伞降"）：https://claude.ai/artifact/PqWE5ibi5PW4yoZHguHNNj
- 参考原理（凭公开资料的大意，细节未逐条核对）：苏联 / 俄罗斯伞降装甲车的伞—火箭系统。主伞把车降到稳定下降速度；伞绳上挂着软着陆反推火箭；车下垂着触地探杆，碰地前一刻点火，把速度降到几乎为零。本作改为三顶伞集束（复用 PC-3 的 `RoundShape`），没有照搬某一型号。

## 玩家可见结果
- **新方块"火箭反推伞包"**（`retro_chute`）：
  - 配方：烟花火箭 ×2 + 重型空投伞 + 铁块（`RHR / _I_`）。
  - 放在 VS 坦克（任何 VS 船）的甲板上。模型是托盘、捆好的伞包、顶上一个火箭筒。
- **开伞**：
  - 所在船下落超过 12 m/s，持续 5 tick，并且船底离地或离下面的船至少 20 m 时，自动开伞。
  - 红石上升沿立即开伞，只在船上有效。
  - 开伞后方块变成空托盘。
  - 右键显示状态：待命 / 不在船上 / 伞已打开 / 已用过。
- **下降**：
  - 三顶大伞，尺寸是重型空投伞的 1.6 倍，先后打开，最大减速 4 g 净值。
  - 船在 60 t 以内稳定下降 8 m/s，更重的按 √(m/60 t) 变快。
  - 伞把歪的车身慢慢扶正，也压住车身打转。
  - 伞绳汇合点下面挂着火箭包。车底两端垂下两根触地探杆，长约 1.85 m。
- **反推**：
  - 船底离地约 v²/44 + 0.4 m 时点火（60 t 约 1.65 m）。
  - 每 tick 推力只够在落到地面时正好停住，最大 4 g，最多烧 30 tick。
  - 有火焰、浓烟、地面扬尘和爆响。
  - 触地速度约 0.5 m/s，不会把车往上推。
  - 水面同样算地面。
- **落地**：
  - 船停稳 5 tick 后伞绳脱开，伞倒在坦克周围，约 3.5 秒后消失。
  - 方块变成"已用过"：烧黑的托盘和散开的带子。
  - 拿重型空投伞右键可以重新装伞，伞衣用那把伞的染色。
  - 打掉用过的伞包只掉铁块，打掉没用过的掉伞包本身。
- **多个伞包**：同一条船上的几个伞包按数量平分船的质量。合起来按 `sink(m/n)` 下降，只刹一次车。

## 实现
- **`parachute/RetroMath`**（纯数学，SI 单位）：
  - 下降与开伞：`sink`、`open`（4 tick 拉直后二次缓出，到 30 tick 全开）、`drag`（逆着整个速度方向，`m g (|v|/sink)²·open`，上限 `(1+4) m g`）。
  - 开伞判定：`shouldDeploy`。
  - 反推：`shouldFire`、`thrust`（`m(G + v²/2h) − 伞的拉力`，限制在 0..m(G+40)；不再下沉就为 0）。
  - 落地判定：`touched` 加 `TOUCH_TICKS` 5。
  - 扶正：`inertia`（按船的盒子取较短的水平边，偏低估计）、`upright`（`I·(2·角度·轴 − 2.8·ω)`，临界阻尼）。
- **`RetroCanopyEntity`**：
  - 服务端每 tick：
    - 先查 `isLiveLevel`，再按伞包方块的船坞坐标 `VsPhysics.shipAt` 找到船，自身位置跟到伞包顶。
    - 用 `inertiaMass` 取质量，除以伞包数。
    - `wake` → `applyForce`（伞阻力 + 推力）→ `applyTorque`（扶正，乘开伞度）。
  - 探杆：`WorldShipRayClip.clip` 从船底中点往下打，跳过自己的船；再用 `clipFluid` 测水面，两者取近的。
  - 状态：开伞 / 点火 / 熄火 / 脱开。
  - 熄火后离地超过 2 m 不会脱开，继续挂着伞降到地面。
  - 伞包或船没了就脱开。
  - 不存档（`shouldBeSaved=false`）。生成包带船 id、伞包位置和已开伞时间。
- **`RetroChuteBlock` / `RetroChuteBlockEntity`**：
  - 方块状态 `packed` / `powered`。
  - 方块实体只在服务端 tick，先查 `isLiveLevel`。下落快了以后每 4 tick 探一次高度。
  - 伞实体因重载丢失时：
    - 船还在空中，就补一个已全开的伞；
    - 否则记为已用过。
  - NBT（新方块实体的新键）：`Deployed`、`Canopy`（UUID）、`Color`。
- **`client/RetroCanopyRenderer`**：
  - 按本客户端对船的渲染变换（`pointToWorld(..., true)`）画，不用实体自身的插值位置，所以伞不会落后于坦克。
  - 集束伞放大 1.6 倍（`RoundCanopyDraw.drawCluster`；`confluence` 抽成方法，PC-3 共用）。
  - 吊带接到船四个角柱最高的方块顶上：从包围盒角往里最多找 2 列，不会挂在包围盒的空角上。
  - 火箭包画在汇合点下面；点火时火焰全亮、闪动。探杆竖直下垂，脱开后不画。
- **注册与资源**：
  - `ParachuteRegistry` 新增 `BLOCKS` / `BES` 两个 DeferredRegister，新 id：方块 / 物品 / 方块实体 `retro_chute`，实体 `retro_canopy`。
  - `ParachuteClientSetup` 注册渲染器。
  - 美术：`tools/ai/gen_retro_chute_art.py` 生成方块模型（装好 / 用过两种）和贴图（帆布、织带、烟熏），沿用绳降挂架的橄榄漆和吊车的钢、电机、警示条纹。已做 z-fighting 修复。
  - 中英文语言、配方、战利品表。
  - 不加通道、包、SavedData，不改旧 id。

## 测试（离线）
- `python tools/ai/test_retro_chute.py`：98/98，17 个变异体全部抓到。
  - 用 javac 跑真实的 `RetroMath`，按实体的方式飞：每 tick 一个力，物理分 6 个子步。
  - R1：8–250 t 从 200 m 投下，检查以下各项：
    - 自动开伞；
    - 开伞减速不超过 4 g 净值；
    - 稳定下降速度 ±3%；
    - 点火高度 1–6.5 m；
    - 燃烧 5–30 tick，不超过 3 g；
    - 触地低于 1 m/s，从不上升；
    - 停在地面后才脱开。
  - R2：120 t 坦克带两个伞包。
  - R3：晚开伞，40 m 高、25 m/s 和 150 m 高、45 m/s 两种情况。
  - R4 / R5：15 m 的落差、5 m/s 的缓降都不开伞。
  - R6：推力规律。
  - R7：扶正：
    - 惯量 ×1 / ×2 时 10 秒内小于 2°，过冲小于 6°；
    - 惯量 ×5 时 20 秒内也能稳住。
  - R8：开伞曲线和阻力。
  - R9：落地判定。
  - D1：演示页的 JS `RM` 和 Java 逐数比对一致；改动点火高度、阻尼的漂移都能被抓到。
  - D2：演示坦克模式按 `RM` 飞。
  - S1–S12：源码检查：
    - 只用 `VsPhysics`，都是顶层类，没有吞异常；
    - 先查 live level；
    - 先 wake 再施力，按伞包数平分；
    - 探杆能测到水面；
    - 实体不存档，生成包带的数据齐全；
    - 渲染按客户端的船变换画；
    - 注册、资源、语言、配方、战利品表齐全。
- `test_parachute.py` 123/123（`RoundCanopyDraw.confluence` 抽方法后不变）。

## 编译 / 实机待验（Grok 4.7）
1. **编译**：`reobfJar --offline`。没有编译过的 API 已按本仓库的同类用法核对过：
   - `ServerLevel.getEntity(UUID)`、`DyeableLeatherItem.hasCustomColor`、`LightTexture.FULL_BRIGHT`、`Entity.shouldBeSaved` 覆写、`AABB.getXsize`；
   - `SoundEvents.ARMOR_EQUIP_LEATHER / FIREWORK_ROCKET_LARGE_BLAST / WOOL_BREAK`。
2. **实机，VS 船**：
   - 伞包放在一辆 VS 坦克上，从 60 m 以上推下或吊运后脱钩：自动开伞，车身扶正，约 8 m/s 下降。
   - 约 1.6 m 时点火，轻轻落地，停稳后伞脱开。
   - 服务端日志不应有 "moved too quickly"。
3. **专用服**：两个客户端看到的伞都贴着坦克，不落后、不抖；中途进入视野的客户端看到的伞是已经开好的。
4. **重载**：空中保存退出再进：伞补回来已全开，继续下降。落地后重载：伞包是"已用过"。
5. **其他**：
   - 红石脉冲在地面开伞，空开一次，伞倒下，伞包变"已用过"。
   - 重型空投伞右键重新装伞，颜色跟着染色。
   - 两个伞包装在一条重船上。
   - 落到水面上。
   - 落到另一条船的甲板上（探杆跳过自己的船）。
6. **性能**：每个伞每 tick 一次 64 m 射线、一次液体射线、一次附近实体查询；方块实体只在快速下落时每 4 tick 探一次。
