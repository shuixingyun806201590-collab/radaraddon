# EW 构建：Create 继承接口映射

- 用户：2026-11-04 构建 EW；构建负责人：GPT。
- 基线：integrate-20261014@27737487；范围：build.gradle 的 Create 依赖声明、构建记录。既定海猴主包备份覆盖，专服未知。
- 修前：release-0154-27737487.log，compileJava失败3条：CranePartEntity未实现存档抽象方法、super.defineSynchedData为抽象；CraneBaseBlock未实现newBlockEntity。
- 根因：fg.deobf(files(...))被ForgeGradle忽略，Create仍为SRG，而Minecraft为Mojmap。javap证明Create实际方法为m_8097_/final m_7380_/m_7378_，IBE默认工厂名称同样不匹配。
- 修法：使用既有flatDir的模块坐标local.create:create:1.20.1-0.5.1.j触发ForgeGradle映射。同一libs原jar，不升级、不修改游戏类或存档结构。未尝试新增存档覆写：发行后会与父类final方法冲突。
- 修后：release-create-remap.log 全量compileJava --offline成功；javap确认继承方法与默认工厂映射正确。
- 离线：test_crane_rig 34项（含真实Create矩阵）、test_iff_intercept 51项、test_sam_blind_radar_sync 16项通过。未跑城镇完整回归。
- 后续完成：源码18d1bc15a0f0干净树reobfJar/sealCores成功（release-0154-18d1bc15.log）；发行包CranePartEntity的super调用已为SRG，未产生final存档覆写；CRC/封存/主包隔离、Flak对实际CBC链接检查通过。运行待验：启动海猴，组装吊机、保存退出重进及拆解，确认机架同步和Create实体存档；专用服未同步。

## 交付
- 主包0.1.5.4，81901332字节，SHA256 5C8BACB19214AA68D10B3F94B8CA7FC29A87E8AE27DCC285985E075EEAD5D43B。
- 已确认游戏退出后覆盖海猴mods/early-warning-0.1.5.4.jar；旧4C1125FC包备份在同整合包radaraddon-jar-backups/20261104-before-18d1bc15/。专用服未同步，probe未改。
- 补充回归：rig_assembly45、rig_drive24、rig_lift43、observer_mouse_follow10检查通过。游戏启动/吊机存档加载和实操待验。
