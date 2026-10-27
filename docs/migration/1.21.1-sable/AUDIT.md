# 代码范围审计 — 2026-10-27

## 起点与隔离

登记的本机仓库 C:/Users/ZhuanZ（无密码）/Documents/ChatGPT/mod开发 只有 .git，未发现可用源码。旧文档指向 D:/5，但本环境只挂载 C:，没有去修改旧部署。当前任务目录新建独立克隆 radaraddon-port；不复用原 checkout、存档、jar 或缓存。第一次完整克隆被主动中止，后以 shallow 单分支克隆成功；比较分支再单独 fetch。

已读根 AGENTS.md、AGENTS_HANDOFF.md、WORKFLOW、MODULES、环境说明、VS物理规则、技术索引及 TK-001/TK-006。未读取无关会话历史。未发现适用于此迁移的专门本地技能；不因有技能而加载无关工作流。

远程 refs 经 git ls-remote 与 GitHub API 核实：

|分支|精确 SHA|
|---|---|
|main|e16ed2ecee0ec52d5d8465a5ebcf1f2c89aeffc1|
|integrate-20261014|1b30ba26e4fa826d6dfe56c902b44a606cc9692f|
|release/0.1.2-20261021|4ff4d88dde84b7a686c1f46e7f9c6f8a78c6348d|
|release/0.1.3-20261025|2c305da56dd56cd9d24911f898c241c1efeffda7|

选择 integration@1b30ba26 作为功能最完整的起始快照，而非宣称它已稳定。main→integration 的 Java tip diff 为2007文件、133206新增/11312删除；main树3112路径，integration树4364路径（其中4362 Java文件）。release0.1.2→integration为443 Java文件、22239新增/3120删除。release0.1.3→integration为31 Java文件、485新增/108删除。main 与 integration 拓扑上1021 ahead/6 behind；release0.1.3与integration为8 ahead/7 behind，共同祖先 dbecb9811399ccb0f41fce66ab5aaa839162905f。拓扑提交不等于缺失功能。

main新增 OwnAirframe/AirframeGraph/AirborneRf 与integration文件无差异；AirborneRadarBlockEntity已经继续加入扫描光栅与航迹功能。release独有 a7cda180 给 StandardWheelBlock/LandingGearBlock 增加 newBlockEntity；ce544479 修 observer/RCWS 测试夹具；版本和部署文档差异不作为功能搬运。integration保留更多起落架、刹车、登机梯、UR77调整。把release两处工厂及测试夹具列为后续逐项复核，未盲目合并发布分支。

历史2c4711c2/77d5a749/5aea2d02不是本次远程尖端；本次不据它们推断当前发布或完整性。migration分支创建前远程 refs/heads/port/1.21.1-sable 不存在。

## 可重算规模

执行 tools/ai/audit_sable_port.ps1，见 evidence/source-inventory.csv、modules.csv、summary.json。
4362 Java文件，27114265字节，585517个LF拆分文本段（包括空行/注释及文件末尾空段，非有效代码LOC）。
直接 import VS：17文件；VS/坐标/适配符号候选：766；Forge：1379；Create：131；TAOV/ControlCraft候选：424；旧网络类候选：391；SavedData/NBT候选：541。
统计为正则候选文件，范围重叠，不是语义调用图或覆盖率。反射、字符串、Mixin与间接调用需人工复核。

|模块|文件/文本行|迁移重点|
|---|---:|---|
|client|674 / 139252|世界渲染、GUI、模型、相机、逻辑与插值姿态分离；Create/Flywheel大版本|
|bread|756 / 66639|生产弹药不能删除；实体同步、NBT、破坏坐标、模型|
|ai + deadlystrike|473 / 57574|TAOV握杆、船体池、阵营、战术控制与生命周期|
|network|294 / 23290|SimpleChannel→payload，权限/方向/长度/线程/版本|
|fleet + campaign|244 / 36097|船体身份、生成/死亡/波次/弹药/维修|
|vs2|73 / 16926|反射/本地引擎/Mixin不能原样保留|
|mixin|167 / 12845|逐目标核实是否仍必要；不得静默失败掩盖功能消失|
|radar + sensor|84 / 10647|自舰排除、移动坐标、可见性、未加载区域、IFF|
|guidance + munition + munitions + ordnance|328 / 36921|制导、碰撞、射线、生命周期、区块票、爆炸|
|shipyard + blueprint|56 / 16348|存船/恢复/交易、容器、嵌套结构/附属船/外部NBT|
|observer|12 / 949|另有client/observer与网络/回放类，不能只计这个目录|

## 源码证据与关键差异

- build.gradle: Java17，ForgeGradle [6.0,6.2)，MC1.20.1/Forge47.2.0，flatDir libs，多项旧版本地依赖；sealCores/reobfJar链也需NeoForge重新验证，不能照搬SRG封装。
- mods.toml要求VS，GeckoLib mandatory。compileOnly并不代表运行路径不耦合。
- VsPhysics.java:43 shipAt；约135起 pointToWorld/pointToLocal 分逻辑/渲染姿态；VS2ReflectionHelper存在大量VS反射；RadarShipForceInducer:166+在物理线程applyInvariantForce/Torque。
- VsPhysics ID使用long。Sable Companion SubLevelAccess.getUniqueId为UUID（跨保存/网络稳定）；必须设计维度+后端+持久ID，禁止UUID截断为long。
- FullShipIO.java:约68起 captureKeepItemsUnguarded 读取船坞AABB、TAOV注册信息，拆ControlCraft/CBC结构、捕获附属船与NBT。不能用Sable只读坐标工具替代完整存取。
- RadarAddonNetwork.java:21 主协议370；ObserverNetwork.java:14 协议2。需逐通道清点和新协议拒绝旧客户端，不按数字大小拼接。
- 同一src中存在1056行 new ResourceLocation / getOrCreateTag / getTag 候选，涉及MC资源构造、ItemStack数据组件、registry-aware序列化；不是全都可机械替换。
- 已发现28份内置AI .nbt蓝图。TAOV方块/网络/附件/飞控缺失时不能声称它们可在Sable直接使用。

## 测试现状和边界

tools/ai有272个test*.py入口；src/test未发现文件。抽查 test_observer_weapon_chase.py：编译真实生产相机/回放代码，但MC类型用测试替身，且依赖历史提交979b2070；test_munition_terrain同样包含模型化MC环境。这些是有价值的算法/契约测试，不能证明真实Sable/NeoForge联动。尚无测得的覆盖百分比，不以测试文件数当覆盖率。

本次已运行统计脚本，已检查git分支差异。gradlew.bat --version失败：JAVA_HOME未设置且PATH没有java；当前无可调用Python，历史Java/Python测试未运行。没有编译、启动客户端、专用服、真实物理、存档或压力测试。没有部署或PR。详细状态见DAILY与ACCEPTANCE。
