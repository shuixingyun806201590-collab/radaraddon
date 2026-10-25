# 全导弹默认极速 ×2.5、加速度 ×2

- 状态：代码/回归/封存通过，已部署海猴；实机待验。owner/构建负责人：本会话 GPT。
- 用户已确认：改模组默认参数，不只调整当前存档。
- 基线：integrate-20261014@9699d2fe，合入已有 release/0.1.2-20261021@09e1105d 的发行修正，保留 0.1.2。
- 工作区：D:/5/.tmp/missile-defaults-20261025；分支 balance/missile-defaults-20261025。
- 文件范围：flight/MissileFlightScale、MissileTuningData、MissileTuningCommands；munitions/big_cannon/CannonMissileProjectile；相关测试和本卡。不改破坏、锁定、协议、存档键。

## 行为

- 新世界或没有设置过倍率的世界默认使用2.5/2；`/radarmissile reset` 恢复这一新默认。
- 已显式保存的倍率保持，包括1/1；旧世界需恢复新默认时执行 reset，不后台修改存档文件。
- 求解器的恒等倍率仍为1/1，非导弹的默认回退不受影响。档案只在采样后应用一次，反复 reset 不叠乘。
- 各弹种原基础性能保留，极速/纵向动力按比例缩放；二次阻力按 acceleration/speed²调整以维持既有倍率语义。实际能否达到极速仍受燃烧时长、姿态、阻力与重力影响。
- 不放大初始速度、平台继承速度、转弯过载、射程、燃烧时间或弹头；不调整炸弹、鱼雷、水雷、无制导火箭和外部模组武器。

## 覆盖入口

- 普通/空空/反辐射/对地/电视/巡航和舰载、防空目录弹：FlightPublisher hold/steer/steerNow 的 MissileTuning.sample。
- 托管刚体导弹：MunitionRuntime→MunitionRecord（kind3/5）→withFlightScale。
- 旧抛射/助推段：已有 MissileTuning.boost；APS 拦截弹：已有独立 tuning 适配。
- 模块化导弹：OrdinanceBallisticFlight 的各飞行模式。
- 战役 shell 逻辑弹：CampaignCombat→MissileTuning.sample。
- **补漏**：本模组炮射导弹原来直写0.06加速/20格每拍限速，未使用统一倍率；现接 MissileTuning，默认变0.12/50。炮射初速和延迟制导不变。

## 验证与发布

- `test_missile_tuning.py`：PASS 94903（含逐拍数值断言，并非94903个独立场景）。真实命令树/保存边界/气动及刚体内核，验证新默认、重置幂等、世界隔离、缺失/损坏字段、旧显式值保留。测试补齐旧脚本缺失的日志和过载常量边界桩；不替代生产飞行内核。
- `test_munition_runtime.py`：PASS 76；`test_munition_farflight_runtime.py`：PASS 41（真实 runtime 入口，world/VS 为桩）。`test_fleet_flight.py`：PASS all-round fleet powered flights + targeted departure gate。
- 首次测试因旧脚本缺少 FoxGuideLog/SeekerGLimit 编译依赖失败；补齐测试边界后通过。普通沙箱临时目录权限失败，已在授权环境重跑。
- 发行源码 `1f70ddd63670`；完整 `reobfJar --offline` 和 `sealCores` 成功（2m12s）。ZIP CRC、三份封存载荷/原 Work.class 缺席、0.1.2/dirty=false 均通过；javap 核对包内 WORLD_DEFAULT=2.5/2.0。
- 成品 `build/libs/early-warning-0.1.2.jar`，67048612 bytes；SHA256 `10BC6D7B0313FB02C5C4E3896B6E2071DAB23E0865B672AF42DC2DAA3D2CF2A6`。构建及测试证据在本工作区 `build/tasklogs/`。
- 2026-10-25 16:37:20 +08:00 两次确认无游戏进程后，覆盖海猴 `mods/early-warning-0.1.2.jar`，目标 hash 与成品一致。
- 旧包 SHA256 `9EE62C51B6994BD97C8D4DB4768ED5BA46BEDCBF674828644F21CE96ADBF4435` 已备份至海猴 `radaraddon-backups/20261025-163720-missile-defaults/early-warning-0.1.2.jar`，备份 hash 一致。未改配置、存档或训练记录；未启动游戏。
- TAOV2 Sea Power / 2.3c 目录不存在；专服未同步。下次启动加载新包；联机双端需相同 jar。后续打包须保留本分支的倍率提交，不能只拉整合分支覆盖回旧默认。
- 游戏及专服实机：NOT_RUN；不能用单测代替高速扫掠和命中率测试。
- 沿用既定发布授权；覆盖前核对运行进程并备份旧jar；游戏运行中不覆盖、不强杀。仅改jar时无需重新入库；旧显式倍率用 reset 应用新默认。
