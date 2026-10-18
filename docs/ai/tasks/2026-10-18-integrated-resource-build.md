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

构建与封存结果待补。无游戏实测，不声明其他日志中的第三方模组错误已修复。
