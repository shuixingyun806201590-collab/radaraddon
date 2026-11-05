# Create 生产依赖命名与渲染构建

触发：2026-10-27 整合舰载弹射/拦阻后，实际本地 Create 0.5.1.j 为 SRG 命名，9 个 Java 错误；来源与证据见 [发布卡](../../docs/ai/tasks/2026-10-27-release-0.1.3.md)。

- 先用 javap 查看实际编译依赖，不能照开发版 API 假定默认方法可用。IBE.newBlockEntity 在本地编译接口上为 abstract；使用真实对应实体工厂，保留 START/master/null 的已有生成约束。
- SafeBlockEntityRenderer 的 SRG m_6922_ 为 final。单纯在子类补 Mojmap render 可能编译，却在 reobf 后覆盖 final，不能作为修复。此次四类直接实现 BlockEntityRenderer 并保留 hasLevel/AIR 门；确认没有其他继承方法依赖。
- 修复前真实构建失败；65d33cff 完整 reobf/seal 构建通过。游戏显示及加载仍待验，不能将编译等同运行。
- Windows 美术生成逐字节检查可能因 CRLF 或 PNG 编码差异失败。保留原失败，另比对规范化文本、解码后像素及几何，不覆盖美术源文件或宣称原检查通过。

## 2026-11-04：继承链正式修复
- 27737487 构建出现 CranePartEntity 三个抽象/父方法错误和 CraneBaseBlock 默认工厂缺失（共3条编译错误）。ForgeGradle 明确提示 files(...) dependencies are not deobfuscated；不能补存档覆写绕过，因为 Create 原方法为 final，发行重映射后会冲突。
- build.gradle 的 Create 引用改为 fg.deobf('local.create:create:1.20.1-0.5.1.j')，复用已有 flatDir/libs 与同一原 jar，不升级依赖。javap 确认映射产物含 defineSynchedData、final add/readAdditionalSaveData、IBE 默认 newBlockEntity/getTicker；原文件仍是 SRG 名。
- compileJava --offline 全量通过，test_crane_rig 34项通过（含真实Create旋转矩阵）。这修正了上述历史本地依赖不映射的根因；不代表游戏已验。[构建记录](../../docs/ai/tasks/2026-11-04-ew-build-create-remap.md)。
