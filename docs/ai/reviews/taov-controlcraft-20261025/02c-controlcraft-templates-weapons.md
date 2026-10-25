# Control Craft：飞控模板、武器接口与证据边界

回到 [控制链](02-controlcraft-control-chain.md)。本页 `P/` = `docs/ai/reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/`。这些材料只用于 Minecraft/VS 游戏 AI，不据此评价真实航空器或武器。

## standalone 目录到底是什么

全反编译 Java 树检索 `WarThunderFlight/JetMissile/WtHeli/standalone.projects`，没有发现游戏初始化、BE、事件或注册器直接调用这些飞行模板；唯一目录外项目引用是 `CimulinkStandalone` 引 CCRP。其 `main:34–35` 仅将 `CCRP.cannon8` 构建成 NBT，保存到开发源码资源路径。**这是可序列化的逻辑电路生成器，不是随船自动启动的敌机驾驶员。**[生成入口](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/cimulink/standalone/CimulinkStandalone.java#L34)

检查用户原 jar 的资源清单：`data/vscontrolcraft/cimulinks/` 下只有 `cannon8.nbt`；另外有 `data/vscontrolcraft/lua/luaml.lua`。没有 WarThunderFlight/Jet/FPV 现成 NBT。用户存档可能另装电路，本轮未读存档，不排除外部用户自行部署。

电路进入游戏的实际链：玩家持带 `circuitNbt` 的编译器物品使用 → `CircuitCompilerItem:32–53` 反序列化 → `CircuitBlockEntity.loadCircuit` → `CircuitLinkPort.load:22–34` 构建/替换 circuit → 常规 Cimulink 端口传播。文件存在或 main 能生成，不足以证明船上已接线。[装载](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/content/items/CircuitCompilerItem.java#L32)

## 各模板真正提供的算法

- `WarThunderFlight.java:109–127,147–241`：以视线方向构造目标四元数，slerp 平滑后转回当前机体坐标；分别算 yaw/pitch 和激进 roll，并与水平保持 roll 插值；键盘超过阈值覆盖自动分量。它是视线辅助操纵，不含目标发现/识别、战术、碰撞规避或火控授权。
- 同文件 `:244–350`：左右舵混控 `right=pitch+roll`、`left=pitch−roll`，中舵 yaw，速度误差乘增益。`Flights.java:60–109` 另有限制速度误差幅度的版本。上下表面输出可独立 gain；没有按真实执行器损坏在线求解分配。
- `FPV.java:9–35`：`torque=I*[P*(omegaTarget−omega)−D*omega]`，再按四旋翼几何符号分到四路。输出 w1…w4 是混控量，不经这段代码自动出现四个真实旋翼；臂长、反扭矩系数非零及单侧饱和要外部保证。`WtHeli.pd3:8–26` 只是每轴线性角速率误差增益，没有 D 差分和总距配平。
- `Jet.java:30–95,99–143`：按几何臂长将三轴力矩与轴向力拆给双喷口，再由局部力反解喷口角和 thrust；同时提供角速率与速度闭环。适合研究混控思路，当前不是可直接运行的稳定飞控成品。
- `JetMissile.java:43–53`、`Missile.java:14–35`：目标相对方向转机体系，再 atan/asin 得偏角。`Missile.proportionalGuiding:61–69` 只是两个归一化向量相减再变换，未见 LOS 角速度×闭合速度×导航比，不能仅凭名称写成项目已有 ProNav 的等价实现。
- `AimPredict.java:16–40`：以常速度目标/固定弹速解二次相交时间，再算提前点。判别式负或没有正根时回落当前相对点；`a≈0` 仍直接除 `2a`，不能据此推断零/近退化输入稳健。没有重力/阻力/机动目标完整弹道。
- `CCRP.java:9–35,69–103,137–162`：依据外部预测落点与指定点距离输出触发；有六路火箭循环和炸弹触发组合；`cannon8` 是八路炮序号/边沿及俯仰误差。这里生成的是信号，不是装弹、发射成功、碰撞伤害或命中回执。

所有模板符号均在 [projects 目录](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/cimulink/standalone/projects/)。接入前要补真实上游数据来源、下游绑定、有效期与权限，不能将“有公式”写作“敌人已会该能力”。

## 已核实的模板问题

`Jet.java:125` 的 `Map.of` 在同一次调用重复使用字符串键 `"roll"`，Java 规定该构造不接受重复 key。这不是单纯反编译变量命名问题：对原 jar 执行 `javap -c -p ...projects.Jet`，create 方法偏移 194 与 200 都载入同一常量 `#135 // String roll`，223 调 8-pair `Map.of`。见 [字节码片段](02d-controlcraft-bytecode-evidence.txt)。本轮没有加载完整 MC 环境调用该模板，因此不冒称游戏复现；执行到该 Map.of 必然拒绝重复键。

`WarThunderFlight.flight/flight2/flight3` 的 yaw 与 roll 均读取 `newVal("roll")`（:247–248、276–277、307–308），`Flights`、`FPV.create` 也有相同字符串重复。即使某种命名习惯把 yaw 称 roll，也不能令两个独立自由度使用同一个输入而仍称三轴独立控制。新适配应建立 pitch/yaw/roll 独立轴测试，再决定修模板或重新实现接口。不要把实验代码直接复制进训练体系。

## 实际武器控制能力

**CBC 炮架是有真实入口的能力。** `ControlCraft` 初始化 CreateBigCannonsCompact；`PlantGetter:31` 经兼容 getter 创建 `CannonMountPlant`，必须存在安装的 CBC 与可识别炮架。[Plant 发现](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/foundation/cimulink/game/PlantGetter.java#L20)

- Cimulink 炮架 plant 输出 `pitch` 与名为 `roll` 的 yaw，输入只有 `fire`（`CannonMountPlant:14–20`）；**这条 Plant 并没有 pitch/yaw 输入**。
- fire 从 ≤0.5→>0.5 时安排 `controlCraft$fire(15,true)`，下降沿安排 strength=0；`scheduleTick:51–56` 保证主线程执行。持有高电平不是每物理拍重发一个 new projectile。`:9–11` 的两个 handled 标志没有在排队时置 false，不能将其宣称为完善的重复排队防抖。
- `MixinCannonMountBlockEntity.controlCraft$fire:107–119` 检查服务器世界/炮结构，调用 CBC mounted contraption 的 `onRedstoneUpdate`，由 CBC 决定可否实际射击。没有从此方法返回“确实出了几发弹”的结构化回执；训练不能把开火命令次数当发射数。[开火端](../../reference/decompiled/controlcraft-2.25.6/src/com/verr1/controlcraft/mixin/cbc/MixinCannonMountBlockEntity.java#L107)
- CC:Tweaked 的 `CannonMountPeripheral:29–60` 可 setPitch/setYaw、读角、组装/拆卸，但这个类没有 fire LuaFunction；开火可走上述 Plant/红石。角度直传 CBC float，需按 CBC 实际角度契约接线，不能拿 Jet 弧度直接填入。
- `APAutocannonAccess` / `createExplosion` 有包装代码，但本次 Control Craft Java 调用树未发现其形成独立自主武器系统；不能以包装 API 的存在声称已拥有 AI 弹药管理。

**未发现 TAOV 导弹/鱼雷/雷达导引武器的专用原生 CC 发射策略**。通用红石/电机/脚本可以操纵外部武器，这是待绑定能力，不等于已经具备敌我识别、射界/遮挡、引信、弹药、冷却、发射成功和击中归因。radaraddon 的这些策略必须保持自己的服务端权威入口。

## 可交给实施者的最小闭环

先做一架固定翼和一条船：发现真实 Jet/Propeller/Flap/Motor 设备并锁唯一 owner；统一世界→机体变换与度/弧度接口；输出有限命令帧；同帧记录期望/实际物理态和饱和原因；失活立即撤销；再接一门真实 CBC/本模组武器，验证弹药、真实弹体生成与回执。完成后才扩多旋翼、编队、更多武器。

“更聪明”的学习对象应是可观察结果下的路径/姿态/武器选择与时机；不应通过学会利用过期推力、重复名字广播、虚空施力或虚假发射得分来获得提升。先跑对照、交换出生位、固定种子及留出情景；本篇没有宣称训练或胜率已经提高。
