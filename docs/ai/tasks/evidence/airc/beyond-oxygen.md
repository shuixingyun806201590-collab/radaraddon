# 对标：Beyond Oxygen（“超越氧气”）怎么做密闭舱

- 来源：`https://github.com/SierraVanguard/beyond-oxygen`，提交 `8678f0f`（2025-12-27），Minecraft 1.20.1 / Forge 47。Modrinth 上另有给 VS 2.3 用的 0.12.6 版 jar，本文只读了仓库源码，没有反编译 jar，也没有运行过它。
- 许可：**GPL-3.0-only**。本仓库是“保留所有权利”的私有代码，所以**一行都不能抄**，只能看它的做法和行为。本文只记事实和行号。
- 路径前缀：`src/main/java/com/sierravanguard/beyond_oxygen/`。
- 本仓库已有的软兼容：`compat/BeyondOxygenCompat.java`（反射调用，`SubmersibleControllerBlockEntity.java:268` 用它给潜艇控制器一个“密闭”提示）。

## 它做了什么

| 方面 | 做法 | 位置 |
|---|---|---|
| 找密闭区 | 从“通风口”方块出发做广度优先搜索；每个格一个 `BlockPos` 对象放进 `HashSet`，队列里每格再包一个对象；每个邻格调一次 `level.getBlockState` | `utils/HermeticArea.java:129-180` |
| 规模上限 | 一个区最多 `max(2048, 配置的通风范围)` 格，超过就判为不密闭 | `utils/HermeticArea.java:127,161` |
| 方块变化 | 区的包围盒里任何方块变了，下一 tick 把整个区重新搜一遍，一次做完，不分帧 | `utils/HermeticAreaServerManager.java:39,59` |
| 同步 | 每次重搜后把整个区的所有格发给**服务器上所有玩家**，每格 3 个 double（24 字节）；另外每个玩家每 tick 收两次“是否在密闭区”的包 | `utils/HermeticArea.java:238-240`，`network/SyncHermeticBlocksS2CPacket.java:31-33`，`mixin/EntityMixin.java:48`，`utils/HermeticAreaManager.java:47` |
| 客户端数据 | 每个格建一个 `AABB` 对象作哈希表的键 | `client/HermeticAreaClientManager.java:37` |
| 画面 | 只有一样：在海面高度画一层只写深度的面，把密闭区里的海面挡掉。每帧对**每一格**取船变换、变换 8 个角点（新建 16 个向量）、求与水平面的交、三角化。海面高度取船包围盒中心那一列，每秒探测一次 | `client/renderer/HermeticWaterMaskRenderer.java:64,85,106,127,218` |
| 镜头 | 玩家在密闭区时镜头不算在水里（去掉水下雾） | `mixin/CameraMixin.java:32-44` |
| 实体 | 只看眼睛所在的格：在密闭区就整个跳过原版的水中判定（不游泳、不被水推） | `mixin/EntityMixin.java:58-90`，`utils/HermeticAreaManager.java:53` |
| 浮力 | 每个物理步把 VS 的浮力系数写成 `0.01 × 密闭体积`（整条船一个标量，会覆盖别人写的系数）；每 tick 还往控制台打印一行 | `compat/valkyrienskies/BuoyancyForceInducer.java:18-19`，`compat/valkyrienskies/VSCompat.java:66` |

## 它没有做的

- 没有进水过程：区要么密闭要么不密闭，破一个洞整个区立刻失效，没有水量、水位、流量。
- 没有水的重量、横倾、纵倾、自由液面，没有困气和气压。
- 舱内没有水面，窗外没有水的样子，没有喷水、气泡、声音。
- 玩家身体一半在水里的情况不处理（只看眼睛）。
- 不分房间：一个通风口一个区，门开着两间就是一个区。

## 与本仓库的冲突点（AIRC-3 开卡时处理）

- 它每个物理步写 `buoyantFactor`，会覆盖本仓库浮筒 / 系数的写入。两个模组同装时谁最后写谁生效，需要实机确认现状。
- 它和 AIRC 都会改实体的水中判定与镜头的水下判定。同装时以谁为准要定规则（建议：有气室核心的船只听 AIRC）。
