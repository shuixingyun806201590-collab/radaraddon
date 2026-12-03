# FLY-TEST 坐垫准星测试飞行

- 状态：已合入整合线，离线验证通过；完整构建、客户端与专用服待验。
- 来源：用户 2026-12-03 直接要求 GPT 阅读 EW/依赖，制作坐在 VS 坐垫上朝准星飞行的通用测试指令。
- 执行：GPT 6 Astra，本会话；用户本轮直接授权优先于历史模型分工。
- 独立复核：GPT 子会话 `pilot_math`（数学/物理与权限），`vs_control_research`（依赖/兼容），`pilot_commands`（会话与命令台架）；不是主实现者自填外部模型验收。
- 基线：`integrate-20261014@a26e75e6b3ab0937be37748824fd3b57ca472ced`；分支 `feat/test-pilot-look-20261203`。
- 构建负责人：既定本机 Grok 4.6；当前云端无 Windows 游戏目标、本地依赖 jars 与封存密钥。源码提交：`417ef2b15eb64a4d7efd38ce89dc5d394b3bd34f`（已合入 `integrate-20261014`）。
- owner：`testflight/*`、`vs2/VsTestFlight*`；共享仅 `VsPhysics` 新门面/巡航互斥、`MixinPhysShipWrapperForceScale` 的显式租约门。
- 技术卡已查：TK-004（坐垫/船坞坐标）、TK-006（真实单位/单一持杆）、`.cursor/rules/vs-physics.mdc`。

## 1 玩家结果

坐在已经组装的动态 VS 结构坐垫上，管理员执行 `/radar_fly on [速度]`（默认 60 m/s；0–1000 m/s）。整架结构沿当前世界准星方向平移，保持启用时机身姿态。可爬升、下降、改方向；不需要会操作控制学发动机/舵面。

`speed <速度>` 调速；`hover` / `stop` 先制动再悬停；`off` 解除辅助并恢复正常重力和控制学施力；`status` 显示目标/实际速度。离座、死亡、掉线、换维度、卸船、回池或服务器停止自动解除。关闭并非空中锁定，悬停应使用 `hover`。

## 2 已证事实与不变量

- `build.gradle`：VS 2.3.0-beta.10、ControlCraft 2.24.13；`AGENTS_DEV_ENV.md` 记录用户实际 CC 2.25.6，均查源码。
- VS beta10 `MixinEntity.preCalculateViewVector` 已将坐垫视线转到世界坐标；不能再乘船旋转。坐垫镜头随船旋转，直接追该视线旋转机头存在持续转向反馈，因此本测试模式捕获姿态并保持。
- 不能用 `player.position()`、甲板接触/拖拽记忆或最近 AABB 代替实际坐垫归属；新 `VsPhysics.seatedShip` 只认当前乘坐关系/provider 或座椅船坞位置。
- 业务只走 `VsPhysics`；物理子步直接 `ShipForcesInducer.applyForces` 提交力/力矩；不传送、不改 pose、不强解他人固定，不新增区块加载。
- 惯量 getter 同时支持 `get_inertia` / `getInertia`；真实质量和完整船体惯量来自同一个对象。速度 m/s，角速度 rad/s，重力按生产栈 10 m/s²；不乘 20，不估算 100 吨或最大对角惯量。
- 控制学普通推进器、anchor、spatial 飞控经过 `PhysShipWrapper`；本船有效租约期间暂时清零这五个已有施力入口，退出恢复。不改控制方块设置、不改持久数据。运动学约束/多船联动不在普通施力门内，固定船拒绝接管。

## 3 结构与范围

- Forge 服务端事件自动注册命令/生命周期；每 tick 只遍历实际活动会话。OP 2，一船一人；绑定玩家、座椅 UUID、维度、loaded 船对象与非重复 token。
- 物理输入为不可变顶层 `VsTestFlightTarget`，一个 volatile 发布。1 秒租约；过期、错误或已退役 token 不能后台复活。停服清理，回池/删除撤销，旧 owner 不得释放新 owner。
- 速度误差向量限加速度 30 m/s²，独立补偿重力；姿态误差最短四元数 + 阻尼，完整惯量变换。NaN、缺失速度/质量/惯量直接解除并记录原因。
- 悬停先速度收敛到 <1 m/s 再设锚点，避免拉回高速制动的起点。
- 无新网络包/协议/Registry/NBT；旧 `/radar_cruise` 与本测试互斥，原有巡航算法不变。

## 4 固定验收

1. 普通 Create 船坞坐垫和 provider 世界坐席均能定位；非乘坐、仅甲板接触、附近船、不同维度不能接管。
2. 世界准星三维方向、60/100/1000 m/s 单位正确；上下/反向/悬停均有界，无 NaN；机身保持启用姿态，消除随船视线反馈。
3. 完整各向异性惯量、任意姿态、q/-q 等价；两种真实惯量 getter 均可用，缺失物理数据拒绝施力。
4. 多人抢船拒绝；离座/换座/掉线/死亡/权限丢失/换维度/卸载/船号重用/停服退出。token A→B→退出B 后 A 不得复活。
5. CC 五入口仅当前受控船被屏蔽；off/过期/错误后恢复，其他船无变化；旧定向巡航与试飞互斥。
6. 测试执行真实生产 Java 类；API 替身明确标注。用变异版本证实失效门移除会被捕获，不能把检查字符串当行为验证。
7. 完整 `reobfJar --offline`（含 sealCores）与真实客户端/专用服、原有活跃 CC 飞控、自定义坐席实飞分别记 PASS/BLOCKED/NOT_RUN，不用数学台架替代。

## 5 自检与证据

- 数学台架：真实 `TestFlightMath`，Java 21 编译模块生成 Java 17 字节码；37,352 条断言/10 组已过。不是 Java 17 平台 ABI 或游戏运行证明。
- 会话/命令台架：161 条断言/9 组通过；实际生命周期、命令树和 strict 姿态捕获均执行。
- 物理适配器/CC 门/真实 seatedShip 台架：202 项通过，逐字抽取 10 个门面方法；两个物理变异被捕获，三个会话变异被捕获。
- 证据：[数学](../evidence/testflight-20261203/math.json)、[会话](../evidence/testflight-20261203/sessions.json)、[物理](../evidence/testflight-20261203/physics.json)、[来源](../evidence/testflight-20261203/dependency-sources.md)、[构建阻塞](../evidence/testflight-20261203/build-attempt.txt)。
- 首次完整构建尝试：`bash gradlew reobfJar --offline`，缺 `org.gradle.wrapper.GradleWrapperMain`；当前工作区是从固定远端提交取得的范围快照，无 Gradle distribution、Forge/Minecraft/VS/CC 等本机依赖、封存密钥、目标游戏目录。完整包构建与部署 BLOCKED；不产出伪可用 jar。
- 已核对整合线仍为固定基线，完整远端 tree 为基础只写 22 个明确文件，保留全部其他资源与并行分支；原交接文件未改。

## 6 交付记录

源码提交：[417ef2b15eb6](https://github.com/shuixingyun806201590-collab/radaraddon/commit/417ef2b15eb64a4d7efd38ce89dc5d394b3bd34f)，已推送功能分支，并在核对整合线未变化后 fast-forward 合入 `integrate-20261014`。实现和台架脚本已完成，完整 Forge 构建/封存/部署与客户端、专用服实机待本机执行。没有修改 Registry、网络或存档，不需要重新导入蓝图。部署完成后双端更换同一 jar、完全退出再启动。

原 `AGENTS_HANDOFF.md` 已为 10,237 字节，保留其所有未完成事项。本卡完整登记 owner、共享范围与待验内容，不删除他人记录腾空间。

## 7 待实机边界

本功能是沿准星移动且保持姿态的测试辅助，不是控制学真实气动驾驶；不自动绕障碍。普通动态单船为首验目标，多船约束和 CC 运动学马达不得强解。特殊摄像机/控制学鼠标锁视角与自定义重力需另测。

## 8 独立复核

- `pilot_math` 发现并修复：更旧 token 可在新 owner 退出后复活；质量不能只沿旧 `getInertia` 路径读；泛用 `entityShip` 甲板回退不适合作为试飞控制权限。
- 四处复核发现已修：旧 token 重获控制、质量 getter 版本兼容、座椅权限不认甲板回退、姿态未知不回退单位四元数；后两项分别在实际门面与会话台架验证。
- 数学、物理/兼容、会话源码已由独立子会话核查；根会话亲自运行三套台架，结果如上。完整 Forge 和实机仍 NOT_RUN；不冒充其他模型审查或实机验收。
