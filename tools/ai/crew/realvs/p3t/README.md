# CREW-P3T B 段：车组炮手操纵自制炮塔，容器真客户端测试台（TK-017）

卡：`docs/ai/tasks/2026-11-18-crew-p3t-turret.md` §4 B 段（5–12）。在 P3S 测试台（`../p3s/`）上加真炮塔类和真车组炮塔后端。

## 组成
- `build_p3t.sh.txt`：P3S 测试台（驱动、替身都取本分支 `../p3s/` 里提交的那份），另加：
  - 真炮塔源码：`turret/*`、炮塔转动部件（`crane/rig` 的部件实体、装置、伺服等，和 TURRET 测试台同一张清单）、`ai/ground/gun` 的 `GroundTurretPort / GroundGunLoader / GroundGunFrame`；
  - 真车组炮塔后端：`crew/backend/TurretGunBackend`、`TurretCrewHold`、`TurretCrewRules`、`CrewAmmoPort`、`CrewBreech`、`CrewOwnStores`、`CrewCampaignUnits`；P3 自己的火控 `GroundGunnery / GroundGunSpec / GroundGunHold`；
  - 资源：炮塔的方块状态、模型、贴图、掉落表；`turret_live_use` 物品标签（真文件）；`turret_live` 方块标签按 TURRET 测试台的写法（台上没有 `weaponcontrolsystem_2`，真文件里这一项是必需项，缺了整个标签不加载）。
  - `OLD=1 OUT=testmods/p3told.jar`：同一棵树，去掉 B 段的后端（`TurretGunBackend` 等不编、不注册）——卡 §4.9 的旧代码演示。
- 测试台替身（`stub-*.java.txt`，都不是模组自己的）：
  - `RadarAddonMod`：P3S 那份，加炮塔转动部件实体 `crane_part` 和 `TurretRegistry.register`（同 TURRET 测试台）。
  - `vs2/VS2ReflectionHelper`：P3S 那份，加 `getShipOmega`（炮塔端口读船角速度）、`isOfficialShipyardChunk`（部件照明）、`asLoadedServerShip`，都用 VS 自己的 API。
  - `ai/ground/gun/GroundTurretMount`：只给 `CrewAmmoPort` 的 P3 构造器一个类型名（真类要 TAOV）；台上从不构造。
  - `campaign/CampaignGroundTanks`、`CampaignSavedData`：台上没有战役，任何船都不是战役单位。
  - `selftest/TurretClientSetup`：部件实体的渲染器，抄自 TURRET 测试台。
  - 另用 TURRET / 步行机测试台的 `RadarAddonContraptionTypes`、`CraneBaseBlockEntity`、`CraneRigProbeLog`、`CraneRigRenderer`、`CraneRigSpike`（只留参数类）、`WeaponDestruction`（只记录）。
  - 共用测试模组：`CrewVsTest` 的跳过条件加 `crew.p3t`（构建时打补丁）；`VsPhysics` 替身加 `rotation`、`isShipInDimension`（同 TURRET 测试台）。
- 驱动：
  - `CrewP3TTurret` / `CrewP3TTurretClient`（`-Dcrew.p3t=turret|reload|auto|old`）：
    - 一条 VS 船：19×7 铁甲板，两座炮塔（座圈 + 木板 + 耳轴 + CBC 炮；炮塔里各一只箱子），两个车长座（各靠一座炮塔），中间一个炮手座（坐车组成员），甲板上一只弹药箱。A 炮是钢制速射炮闩 + 药室 + 6 节炮管（`-Dcrew.p3t.barrels`，默认 6；2 节时 CBC 散布大，见卡 §6.4 第 1 条），B 炮是铸铁炮（不是速射炮闩，卡 §4.12）。
    - 客户端按真键：Shift 轻按开视角；转玩家视线瞄 200 格外的石墙；真攻击键开火；V 切手动；按住 S。
    - `/radar_turret` 的 HAND：直接调该命令自己调用的 `ring.command(HAND, …)`（命令前面的“看向座圈”射线省略）。
    - T0 炮镜挂到激活炮塔的耳轴：服务端走 Create 装置交互的真入口 `TurretLiveInteraction.handlePlayerInteraction`（玩家手里拿炮镜物品）。
    - 换座：玩家从 C1 换到 C2；收起 B（车组正在用）；收起 A、再激活；存档。
    - `reload`：用上一轮存下的存档重开游戏（新进程），查激活炮塔的存储，再收起查箱子。
    - `auto`：A 换成铸铁机关炮（32 发弹匣），按住攻击键 2 秒。
    - `old`：旧 jar，同一场景，查车组是否接管炮塔（应失败）。
- 运行：`run_p3t.sh.txt <mode> <名字> [keep] [jar]`；整批 `chain_p3t.sh.txt`（turret → reload → auto → old → P3 回归 `-Dcrew.p3=gun` → P3S 回归 `-Dcrew.p3s=gun`，后者带 X 键侧车）。
- 日志节选：`tools/ai/crew/logs/p3t-*.txt`。
