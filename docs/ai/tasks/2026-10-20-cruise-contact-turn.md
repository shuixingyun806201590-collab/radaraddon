# CRUISE-01 普通巡航弹 VS 接触与机动

- 状态：实现自检/发行封存通过；独立审查及游戏待验。
- 来源：用户报告 `radaraddon:cruisemissileblock` 穿过 VS 船，并要求适度增强机动。
- 执行/构建负责人：本会话 GPT；不自动派发。
- 基线：`origin/integrate-20261014@86b6f1de`（含 Claude 提前点火修复）。
- 源码：`fix/cruise-contact-turn-20261020@35150aff4f9c`（主修复 `0ba1d970`），已推 GitHub；隔离目录 `D:/5-cruise-contact`。
- 部署：用户指定只推 GitHub，不替换 jar、不改存档。
- 实际安装：海猴 `early-warning-0.1.1.jar`，内置 `commit=cd932c25b102`、`dirty=false`。尚未安装上述基线或本次修复。

## 1 本阶段范围

核对实体/碰撞/点火入口，修复可复现漏判，适度增强普通巡航弹机动；提交生产路径回归、旧实现失败反例、完整发行/封存构建。
不调整威力、注册 ID、网络、训练评分、存档，不替换游戏 jar；不调整舰射系列、核巡航弹或空空弹的飞行档案。

## 2 证据与边界

- `CruisemissileblockBlock → CruisemissilegoProcedure → CruisemissiletansheEntity`；常规挂架同属此弹体。
- `ShipAimContact.sweep` 原先从上一位置直接连到当前位置加新速度，转向时切掉真实折线路径；近炸距离也使用该弦。几何反例：旧 `(0,.5,.5)`、当前 `(4,.5,.5)`、新速度 `(0,4,0)`，实际已穿过 `(2,0,0)` 船壳，但旧弦漏掉；反过来 `(2,2,0)` 只在弦附近，不应命中。
- `beginAabbPass` 打开 12 拍 noPhysics；目标补充碰撞依赖 MGS 跟踪/制导分支。普通巡航实体没有独立实际航迹检查，锁失效时不能依赖这条路径兜底。
- Claude `86b6f1de` 将 `beforeCruiseMotor` 的有目标等待缩为 16 拍，但 `CruisemissiletrailProcedure` 坐标/点火分支仍写死 40；旧测试只查字符串，未运行 trail。
- `BombDropSafe.inTip` 原先一直持续到 44 拍，tick END 重新开启原版重力，和已点火飞行内核重复作用。
- 本轮先对当前 `logs/latest.log` 分组；没有查到能关联用户这一发巡航弹的完整轨迹。因此不能声称用户每次看到的穿越均已证明是碰撞漏判，也不能排除部分弹偏靶。

## 3 实现

- `ShipAimContact` 按旧→当前、当前→下一步分别求接触/最近距，保留原有提前查询范围和真实体素要求。
- 普通 `CruisemissiletansheEntity.tick` 在 vanilla 移动后、下一次制导前调用 `CruiseMissileContact.afterMove`：只扫实际移动段，世界/船体使用现有 loaded-only `WorldShipRayClip`；与锁定及临时空盒通行解耦。已武装、本舰排除、逻辑弹 owner、死亡、客户端、异常坐标均有门控。舰射子类不接此入口。
- 保存移动前世界速度，以碰撞当拍船变换冻结 FX-02 面/速度，然后在世界命中点调用原 `BombexplodeProcedure`。不把 `toBlockHit()` 的占位 UP 当成真实法线；不扩大引信/爆炸范围。
- `cruiseMotorTicks` 统一等待与坐标/点火分支；完全对准时也发布动力指令。已点火巡航退出投弹姿态段，普通炸弹仍按原 44 拍。
- 普通巡航中/末段结构过载 `60/78 → 90/117` 格/s²，最大俯冲 `45 → 65°`，舵效参考速度 `2 → 1.7` 格/tick，诱导阻力 `.011 → .009`。推力、极速、燃烧时长、能量耗散、低速舵效衰减和过靶锁存保留。

## 4 验证口径

- 真实 `ShipAimContact`、`CruiseMissileContact`、FX-02 几何/冻结方法；真实 entity tick 原文提取执行，vanilla 移动/体素查询为有限替身。
- 真实完整 cruise trail 与 BombDropSafe 所涉方法原文提取执行；世界/发射指令接缝替身。
- 真实 `MissileFlightProfiles`、`AamKind`、`FlightKernelWork` 与 `SurfacePass`；固定输入对比原档案。不是完整 VS 实机。
- 游戏待验：薄船壳高速直击/斜击、空盒穿行后失锁、正常偏靶不爆、地形先挡住、发射本舰保护、16 拍锁定发射、无锁投放、海上及高空接近；客户端和专服各验一次。

## 5 自检结果

- `test_cruise_contact.py --demo`：31 项通过；恢复旧弦算法、删除实体补充接触入口两个反例均失败在指定断言。
- `test_cruise_drop_window.py --demo`：19 项通过；恢复旧 40 拍 trail 门控会失败在第 16 拍坐标制导断言。
- `test_cruise_flight.py`：211 次断言通过（含逐拍有限值/限速）。固定初速 3.2 格/tick、180 高度的 85°转向：中段 34→24 拍、末段 27→19 拍。仅内核场景，不承诺游戏命中率。
- `test_fleet_flight.py`：全舰射弹、地形/运动目标/出管回归通过。
- `test_weapon_destruction.py`：3778 项及弹药协议 7 契约通过。
- `test_munition_farflight_runtime.py`：初次编译失败，现有替身缺 FoxGuideLog、SeekerGLimit、CampaignRuntime、CampaignCollision。补齐日志及“战役关闭”边界替身后，41 项实际 runtime 断言通过；未改战役/远距弹生产代码，不声称覆盖战役碰撞。
- 初次飞行测试的过靶样例把目标距离放到了转弯半径以外，不满足既定判失条件；将测试输入改为半径内持续远离后通过，未放宽生产过靶规则。
- 完整 `reobfJar --offline` + `sealCores` 通过，最终构建 2m14s，83 条既有警告，AI 蓝图索引 16 项通过。
- jar 内 `commit=35150aff4f9c`、`dirty=false`、`seal=aes-gcm`，指纹 `c1cd4be4`；CRC、f/r/p 封存、三个 Work.class 原文缺席检查通过。
- 本地验证产物：`D:/5-cruise-contact/build/libs/early-warning-0.1.1.jar`，61875554 bytes；SHA256 `207CEEE23475A892035EE092012DFEC176FEFDD256B078B1F66020EB19420E8C`。未复制到 mods。
- `workspace.py check` / `git diff --check` 通过；源码已推并核对远端提交。后续提交只补测试替身及记录，不改变已构建生产代码。

## 6 发布与交接

只推修复分支；整合者从 `86b6f1de` 之后合入，核对共享 `BombDropSafe`、`MissileFlightProfiles`、`ShipAimContact` 是否有新改动。
协议/NBT/注册未变；本次不部署。未来安装同一包并完全重启后做第 4 段运行验收。

## 7 未知

真实旋转/移动 VS 船、区块未就绪与渲染插值尚未实机验；loaded-only 旧弹路径不保证未加载船坞碰撞。
固定飞行探针能证明相对转向变化，不能代替完整 PN/雷达闭环命中统计。

## 8 独立审查

待审；实现者不填写自己审查通过。
