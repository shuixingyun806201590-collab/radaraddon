# 整合包资源修复与重新构建

- 构建负责人：本会话 GPT；用户要求接手构建，截图为爱国者雷达紫黑缺材质。
- 源码基线：`merge/ai-weapons-20261018@79c1a4141937`，隔离目录 `D:/5-build-repair`，分支 `build/radar-resource-repair-20261018`。
- 保留 `D:/5-merge-gpt` 原有未提交的 `ArrayContent` / `PbkContent` 注册时机修复，复制进本分支形成可追溯提交；不改原整合目录。
- 范围：上述注册修复固化、Minecraft 方块材质图集登记、完整重混淆与 sealCores 构建和产物检查；不追加其他功能或核爆改动。
- 用户此前指定不测试、仅上传 GitHub。本次构建不启动游戏、不覆盖运行包；实际显示待用户验证。

## 定位证据

海猴 `logs/latest.log` 2026-10-18 19:11 会话，1072 行：build=`79c1a4141937`、dirty=true；已是含 V4 的新整合包，不能再以旧交接的 V3 身份解释此会话。

2220–2380 行附近反复出现 `Missing textures in model radaraddon:*`，涉及爱国者、舰载阵列、PBK 母弹/子弹/挂架；缺少两个 sprite：`radaraddon:fixed_array/atlas`、`radaraddon:pbk/pbk_atlas`。

PNG 实际存在，但放在 `textures/fixed_array` / `textures/pbk`，并非默认方块/物品扫描目录。整合源码未定义 `assets/minecraft/atlases/blocks.json`，文件存在检查不能证明已加入方块图集。

## 修复

在 Minecraft 方块图集追加两个 `minecraft:single` 源，保持模型引用、原贴图、UV、注册 ID 不变。资源包图集配置合并，未替换原版图集源。

## 交付状态

源码提交 `14db3f94e009`，dirty=false。`reobfJar --offline` 成功，2m36s，含 sealCores 的 f/r/p 三内核；日志 `build/resource-repair-build.log`。

候选：`D:/5-build-repair/build/release-candidates/radar-resource-14db3f94/early-warning-1.0.0.jar`，60,181,058 字节，SHA256 `4a0de7210a9399fef4f5cc2b7f4cd218c0a24c172a20806f3a212f613ce0bdb6`。同目录 `manifest.json` 保存包内比对结果。

包内 CRC、两张 PNG、图集定义、19 个独立模型引用（去重前为 37 次引用）核对通过，V3 云环/烟雾资源不存在。和实际已装包 SHA256 `f96ceaaf06b8e96d7c1caf9a5861764b3305c0e0bf22f9202cad05e7345e2621` 对比：只新增 blocks.json；无文件删除；变化仅为构建元数据、manifest 和封存密钥分片/加密载荷。其余 class/美术资源逐字节一致，保留当前整合功能。

未运行自动化测试/游戏；不声明其他日志中的第三方模组错误已修复。代码与记录上传本任务分支。

## 2026-10-18 19:32 部署

用户明确要求“覆盖啊”，替代此前仅上传的限制。两次确认无运行的 Minecraft 进程，已覆盖海猴 mods/early-warning-1.0.0.jar，覆盖后 SHA256 与候选一致（4A0DE721…）。旧包备份：`D:/5-build-repair/build/deploy-backups/20261018-193201/early-warning-1.0.0.jar`，旧 hash F96CEAAF…。TAOV2 Sea Power、2.3c 目录不存在，未部署；专用服未同步。未启动游戏，重新启动即可加载，显示仍待验；本修复不要求蓝图重新入库。
