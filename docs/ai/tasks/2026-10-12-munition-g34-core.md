# G3修复 / G4核心前置交付（GPT，2026-10-12）

## 结论与基线
G0按用户结论已过。G3仅kind3近距红外已接；本卡修复两项实际生命周期错误，不代表G3整批完成。G4计算器、实例配置与穿透接口已交付，尚未注册任何G4弹体。保留kind0–4及Grok滑翔弹成果。源码占用结束。

源码D:/5；备份`backups/munition-g34-core-20261012-213155`。发行证据`build/releases/20261012-munition-g34-core/`：13037份源码/资源构建前后一致。主协议353不变，弹药4，保存schema3（读取旧1/2）。jar 57,431,564字节，SHA256 `8D9E83C32187E6335718328468B093D2F5A600D22457A9D79B54E5CF9D4CBE91`。三包已部署且hash一致，部署前无游戏Java进程；旧jar在该发行目录deployment-backups-*。专用服未部署。双端同包、完全退出重开；不需重新入库；回退旧jar须恢复相配旧存档。

## G3已修与保留行为
- 观测归MunitionRecord所有，删除静态UUID→方向缓存。offer只接受当前实体表示；按真实观测tick计算5tick有效期，重复observe不续期；空/非法方向立即清除。切换表示仍保留逻辑身份，旧实体不能回写。重启清掉短时观测，等待新观测，不保存过期锁定。
- 未点火、带冷发射标志的弹撞地后成为哑弹；逻辑速度/角速度/舵角归零、撤销事件与区块票、不引爆，900tick地面寿命单独保存。旧AamDropSafe运动/姿态循环不再覆写受管弹。
- 冷发射仍保留载机继承速度和重力，不恢复旧最低速补能。统一气动与旧定速/无重力路径的差异是已接受的物理方向，平衡尚未实机验收。
- 仍待：点火/两段动力/滑行、失锁再捕获、近炸、掉线/射手退出、跟飞相机、原尾烟差异、原爆炸范围、其余近中远程/地空/对地/巡航弹种。相机调度继续由GPT负责。

## 冻结接口（源码前缀src/main/java/com/yourname/radaraddon/）
1. `FlightKernel.assemble(MunitionProfile template, FlightAssemblyInput input)`返回只读实例profile。公式在封存FlightKernelWork。
2. 输入是1–64个`FlightAssemblyModule(centerZ,length,radius,dryKg,fuelKg)`，单位格、秒、kg、kg·格²；+Z向弹头，直线同轴圆柱。input复制列表；fuelKg是实际初始燃油。`FlightAssemblyEngine(boostSeconds,sustainSeconds,boostAcceleration,sustainAcceleration,boostFuelFraction)`为明确两段时长、初始湿质量加速度、首段耗油占比；null表示无动力。输入校验有限值/正尺寸，有动力须有燃油。
3. 输出求和干/湿质量、分别绕干体/燃油自身重心的惯量、干体/燃油重心和有限两段推力/流量；积分时随余油增加相应平行轴项。燃油按原分布同比例减少；不模拟逐箱排空、偏轴模块或液体晃动。气动系数、控制限制和固定稳定力臂来自template，不声称完成重心移动对压心力臂的再平衡。
4. `MunitionDefinition`原9/10参数构造保持兼容，新12参数构造末尾追加`MunitionProfileSource`和`MunitionContactHandler`。source只在出生/读档接收初始实体NBT副本，返回与template同id/version的实例profile；不在tick解析NBT，不读世界/BE。Runtime保存独立profileSeed，读档从此重建，不从已消耗燃料的实体快照重建。改参数必须改profile版本并提供迁移规则，不能静默解释旧存档。
5. Contact handler是主线程已准备事件区后的回调；输入为exact几何和逻辑`MunitionContactState`。只能返回DETONATE、CONTINUE、PENETRATE、WAIT。PENETRATE使Runtime速度乘0.92一次；CONTINUE不改速度；两者从接触位置下一tick继续。WAIT不改状态/世界，不当空气；DETONATE才进入原impact回调且先设置终止守卫。禁止自己setPos/setDeltaMovement、推进、discard、引爆或调用旧穿透tick/nudge。
6. `MunitionPenetrationAdapter::commit`可供本模组AP弹调用：沿用EarthPenetratorOps的7层铁当量与已有方块破坏；真实世界/船坞单格消耗，不能打穿的方块或预算耗尽返回引爆。旧外部炮弹路径未改。序号/余量独立保存；重复序号不重复挖块；世界和保存仍遵循Minecraft普通存档周期，不承诺断电时跨区块原子事务。
7. Runtime提交穿透前用queryFlight(false,当前船候选)重新核实原扫掠段；未知船几何等待，船坞目标格也须加载。存档只保存扫掠端点，命中几何重查。每次接触最多处理一个格，下一tick再飞；这与旧同tick多格+nudge不同，必须测穿透速度/射程，不能冒充平衡已一致。

## 交给Grok的执行卡：G4首批
阅读根入口/交接/本卡，不再等待“计算器或穿透接口”。先只接本模组模块弹普通HE/AP，外部CBC/TAOV原生弹禁止接管；核/集束/燃烧等另批。允许改模块弹注册、发射/制导/碰撞边界、配置映射、客户端模块外观与其测试；禁止改本卡内核/线程/四子步/地形精度/既有kind0–4/伤害公式。

步骤：
1. 清点全部模块弹出生与速度写入者，核对`ord_layout`（实体保存顶层，尾→头，最多16段）和ForgeData中的ord_fuel/ord_fuel_l/ord_fuel_q等。使用出生时实际装载，不能用容量冒充燃料，不能对未填油旧存档补无限燃油。未知code拒绝，不调用fromCode的CHARGE默认回退。无效布局在接管前验证并保持旧路径，不能让source异常中断世界tick。
2. 建立独立只读模块配置映射（标明游戏参数来源/版本）。每段转FlightAssemblyModule，再调用计算器；参数与模板交回本批代码审查。最小调用示例见`tools/ai/test_munition_g4_core.py`，实例注册/重载示例见`test_munition_g4_runtime.py`中的临时kind300；不得把测试kind注册生产。
3. 使用新增profileSource和contactHandler：普通HE返回DETONATE；AP调用专用adapter；最终impact仍调用原弹头过程。保留引信延迟，点火仅FlightCommand；继承速度只出生时转换一次（Minecraft速度×20），禁止旧包线限速/补能与Runtime叠加。
4. 按G1追加kind，不复用0–4；Runtime唯一推进/终止。客户端需新增有界模块布局初始化数据（≤16合法code），中途加入/虚拟显示都还原同布局，初始化变更须升协议。当前包没有该模块外观元数据，不能直接省略并宣称模块弹完成。
5. 子弹药用新逻辑ID、父弹继承速度只加一次；终止先标记再生成。此首批不放开集束，但要留下一批明确接入点。AP子类不调用旧nudge或实体穿透tick。CBC派生仅本模组注册实体逐类验证，不批量继承接管。
6. 通过下列及布局往返测试后封存部署。报告配置/入口/hash/协议/测试与待验，GPT审查后再扩弹种。

## 验证与实机验收
已通过：g4_core 9408（源码及封存jar；含G2核心/预测、10000控制步0分配）、g3_lifecycle 27（含12远飞）、g4_runtime 19（实际Runtime/codec/AP适配，世界边界替身）、旧kernel 73841、runtime 70、registry 55、g2_boundary 18、client_fx 134。完整reobfJar与sealCores成功，三种seal资源存在且三个Work.class未暴露。没有TPS/FPS或游戏行为实测成绩。

在D:/5运行：`python tools/ai/test_munition_g3_lifecycle.py`、`test_munition_g4_runtime.py`、`test_munition_g4_core.py`（均同tools/ai前缀）；后者支持`--jar build/libs/radar-standalone-1.5.5.jar`；同时跑kernel/runtime/registry/g2_boundary/client_fx和workspace.py check。构建遵守AGENTS_DEV_ENV。

用户实机下一轮先kind3：复制存档，prototype_on后低高度投放碰地，确认不爆、不继续移动、能拾取或45秒消失；再高空点火、失锁后短时归中与重新捕获；哑弹/飞行中存档重进、远近表示切换、射手退出。G4接入后测不同布局/实际余油重启一致、连续薄板/不可破坏块/运动船真实格穿透、缺数据等待、同弹一次引爆。每弹每tick只推进一次；200/500压力、未知地形和多人另测。
