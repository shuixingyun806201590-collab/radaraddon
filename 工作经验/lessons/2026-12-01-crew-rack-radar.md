# 车组雷达交接：原生弹体、准确来源和准入顺序

任务：[战车平台第十一阶段](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。固定架、复合架及高低机构件挂架；离线已验，未部署，实机与独立审查未运行。

## 已核实与修复
- 历史 slot kind 与实体的实际制导所有权不同。`AA_IR_RADAR.isRadar()` 为 true，但 IR-R2 仍由 `IrSeekerFlight` 决定捕获，不能直接登记成强制雷达追踪。导入中距使用原 Missile2 实体，仍为 SARH；原垂发3是 VLS_SAM，垂发2不能被旧 NBT 误标成中距。
- 当前锁定必须来自 CrewRadar 的物理天线、新鲜实测 STT；列表选择不等于稳定锁定。有天线但关机/无有效观测拒发；没有车组天线才保留原生入口行为。空空和垂发按原 AirTargetCheck 类别处理。
- 同步发射 scope 冻结 level/source、真实操作者、天线、会话 UUID、epoch、锁定代次、目标。Join 前清旧雷达运行缓存并给准确创建对象写 cue；不搜索附近玩家、雷达或弹体，也不借 PendingPgBind 全局窗口。异维度、换锁、重入拒绝，finally 释放。
- Join 可先登记后被其他 Forge 监听器取消。取消时撤销 MGS 缓存和 ActiveMissileIndex；全局 WeaponAssignment/齐射分配只在真正 accepted 后执行。发射结果仍由原 admission+原库存提交判断，失败不能推进车组轮射。
- 既有 EO/IR/激光/手动制导不能被覆盖；Join 期间若原生所有权改变，后置分配也不抢回。Native SARH/ARH/垂发飞行与照射、惯性、末制导继续由原逻辑负责，本轮没有重写飞行。
- FarMissile1rackgo 与 Missile2rackgo 原先生成后扫邻域写频道/锁定模式，中距还重标 SARH。紧密多架时能串写邻弹。现在把同样初始化放到本次工厂对象上、在 Join 前完成；原工厂/姿态/冷发射/音效/空架替换保留。
- 独立 FleetLauncherBlock 开盖前已有冻结与复查，继续走该路径；复合架里的目录空空弹没有独立弹盖，按实际同步 spawn 交接。

## 验证与边界
入口 `test_crew_rack_radar.py`（实际 scope/cue/memory/AamKind/IR owns/清理方法）和 `test_crew_rack_radar_native.py`（完整原中距、远距、垂发 Procedure），另跑原物理雷达、GPS、固定回执、原事务、Fleet、重型弹与车组规则。具体数量/故障注入见任务卡与交付证据。

MC 世界/权限/注册/加入世界、武器分配及物理初始化用明确替身，NBT/记忆/类别和目标顺序使用生产代码。不能以测试替身宣称真实 VS 几何、照射持续制导、多玩家、装填动画或整体平台验收。

测试复用时 FarRocketOps 与对应 BE 必须使用同一组边界；只替换其中一项会发生字段/类型链接失败。这是测试装配问题，不能为其修改生产代码。
