# 独立光电实施

- owner：GPT 当前会话；状态已交付候选包，游戏验收待执行；基线 `96e62b6`。
- 工作副本 `D:/5-eo-20261013`，分支 `codex/independent-eo-20261013`。D:/5 的工坊/地形未提交工作保留，不并入本次提交。
- 用户已授权实现、回归、封存、既定三包部署与 GitHub 推送。实际游戏验收不可由构建/替身测试代替。

## 冻结约定
- 独立 EO 模块 `eo/`，专用版本化网络。目标引用区分维度/世界点/船局部点/实体/逻辑弹。未知不可授权锁定。
- 观测10Hz、环境2Hz、控制20Hz；有效5tick，遮挡记忆20tick，仅最后观测外推。记忆不读取隐藏实时坐标。
- AGM1–4 挂架下一发选 VISIBLE/INFRARED/LASER/TV；GPS 单独显式模式。发射前绑定确切实体；发射后合同不可变。物理/伤害保持现有入口。
- 直接输入、80ms倍率平滑、FOV增益、完整姿态限位；T出入/F跟踪/G解锁/L照射/N通道/V导引头，滚轮倍率、Shift滚轮挂架、方括号切弹。
- 五公里为观测理想上限，未知数据准备未完成显示未知；不能用粗模型承诺精确部位瞄准。烟幕/火灾、昼夜、雨、玻璃、水面按通道判定。

## 文件分工
- GPT主：station/track/session/专用网络、BE接线、雷达去耦、整体验收。
- camera：client/eo（除EoClientSession）、吊舱/电视输入与HUD、mouse mixin。
- environment：目标/观测/可见性/烟区、VsPhysics方向facade、FLIR缓存。
- weapons：发射合同、四导引头、RackVsLaunch出生绑定、旧制导ownership护栏、Runtime适配。
- 不改工坊模块，不覆盖远端 AGM 动力/SurfacePass 修复。

## 验收与进度
- 已实现：统一鼠标/倍率/完整姿态，独立服务端观测与跟踪，四导引头+明确GPS、确切出生绑定、AI预截获、世界吊舱/挂架弹头/无人机适配、烟区与离线区块只读准备、单一副视图预算。注册ID、弹头伤害、既有气动参数不改。
- 已修复：旧雷达覆盖、旧临时力学叠加、每观测写NBT、旧会话/回包覆盖、解锁后一小段时间仍可发射、失锁设备无限重复查询、记忆镜头跳点、重复创建光斑、无人机站台坐标误作机体姿态。
- 测试执行真实生产Java类，Minecraft/Forge世界边界用替身；环境数万断言主要是palette单元枚举，不等于数万游戏场景。当前全编译已通过；最终封存结果见下方发布记录。
- 回归：`python tools/ai/test_eo_camera.py` 2429；environment 36935、weapons 59+4、tracking 33、station 24、client_session 18、views 16、wingman 781、wingman_controls 32、access 12、ai_spawn 17（同前缀脚本）；旧 munition_runtime 70 / munition_final_runtime 42，全部通过。
- 初次发行构建在sealCores失败：隔离副本缺Git忽略的`tools/seal`，不是运行代码CNF。已接入原工作区封存工具；libs同样通过junction复用，不提交工具/密钥/依赖jar。
- 待游戏实测：找目标/细瞄/跟踪/发射，30/60/144FPS与网络延迟；独立无雷达、四弹/GPS、烟夜雨、1/2/5km、卸载重连、多源多人、0/1/8设备和0/50/200弹。
- 性能目标非成绩：8设备 p95≤2ms/tick。记录总MSPT/帧时间和查询指标。
- 2026-10-13 `reobfJar --offline` + `sealCores` 成功，137个修改/新增源码资源文件在构建前后哈希一致。f/r/p.dat齐全，三个Work.class均不在包内。
- 三包已覆盖：海猴V1.0、TAOV2 Sea Power、2.3c；均57,692,435字节、SHA256 `5CE7752B8BA763A1ADD6A575FE1B5EBC68938861B9CB214C7E75752286A70690`。覆盖时无Java进程；旧包备份在`.minecraft/radaraddon-backups/20261013-independent-eo/`。专用服路径未知，未同步。
- 双端完整退出后同包重进；本轮没有要求蓝图重新入库的存量结构变化。不能将候选包部署等同全部计划验收通过。
- 工作区检查仅有基线已有的 `2026-10-13-missile-aero-grok.md` 超8KiB；本任务卡/经验/短交接均在预算内，没有删改其他会话卡来掩盖该结果。

## 接口和后续维护
- `EoStationRuntime` 唯一推进设备观测任务；`EoControlSession` 校验控制者/随机会话/递增序号。退出视角只关闭手动会话，自动任务继续受观测有效期约束。
- `OpticalTrack` 只保留真实观测。丢失后不使用目标实时位置制导；保存任务意图不保存有效锁定。`OpticalTargetRef` 包含维度和选中表面锚点。
- `OpticalWeaponService.fireUsing` 返回出生范围内绑定的确切实体。所有新成像AGM需截获；不能恢复近邻找弹、雷达中心伪GPS和配置覆盖在途合同。
- `EoWingmanDevice` 是真实ServerLevel上的内存适配，组装BE仍留在Create原世界；不得把FakeLevel BE强塞真实世界。
- `OpticalTerrainCache` 只读已生成区块数据，缺失/版本不明标UNKNOWN。未知新地形和客户端远景精细显示仍必须实机验收，不能把射线5000常量当5公里能力已通过。
- 新专用通道 `radaraddon:optical` 版本1；旧主353/弹药6/schema3未改。双端必须同包。旧飞行弹继续旧生命周期，新发弹写独立光电合同。
- `/radaraddon_eo` 报设备、在途寻的与合计p95/p99；总MSPT、帧时间、显卡/光影与网络延迟仍需外部对照，不宣称达标。
- 原D:/5存在其他任务未提交工作，未移动、覆盖或混入提交；切回原目录前先协调主分支同步，不能拿落后的原源码重新打包覆盖候选包。
- 新协议快照还向已跟踪设备区块的客户端发布纯显示姿态；旁观不会取得控制会话或触发扫描。主视图复制不占额外world-render预算。
- 接管：Shift+右键明确操作，同队/同载具/管理员且处于可操作范围内；先撤销旧nonce再让新操作者进入。连接未确认便关闭也发送EXIT，避免闲置控制者泄漏。
