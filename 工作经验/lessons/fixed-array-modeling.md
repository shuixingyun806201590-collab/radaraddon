# 可动阵面：模型、动画和扫描方向须使用同一变换

- 状态：生产类替身与离线资源已验证；游戏待验。
- 范围：Minecraft 1.20.1，固定阵面与爱国者模型，2026-10-18。
- 检索词：阵面朝向、收放卡住、BB 动画符号、高舱穿模、倾斜拼接。
- 来源：[任务卡](../../docs/ai/tasks/2026-10-18-fixed-array-radar.md)，源码 26f1ed20。

## 事实与根因

本次发现客户端展开计时不递减，导致可用性无法恢复；已让两端计时各自推进，客户端不写服务器索引。模型底座、转台、阵面拆分后，扫描法向须应用同样的基座和伺服角度；非均匀缩放时用法向逆转置，再交 VsPhysics 变换。不能只更新外观目标角而忽略运动中的实际角。

## 修复与无效尝试

BB4 辅助器已有 X/Y 动画键符号补偿，不可重复补偿。Minecraft 单元素仅支持指定轴角，导出时拆分合法旋转并逐顶点对照，不能只看 BB 预览。高设备舱参考要求重新调整折叠路径，当前美术先抬升再折叠。倾斜长阵面需错层支撑格；初始拼接测试误把两块放进同一格，修正 fixture 后保留原精度边界。

## 下次如何验证

1. test_fixed_array.py 验证有限值、存档消息、各朝向与错层拼缝。
2. test_fixed_array_core.py 检查客户端计时、服务器索引、收拢立即停用与展开延时恢复。
3. check_fixed_array_assets.py 对照游戏网格/BB 顶点与分件动画，确认底座不跟转。
4. 游戏中另验多人设置同步、重载存档、移动船体扫描方向和控制台锁定；本次 NOT_RUN。

## 定位入口

array/ArrayPose、ArrayGeometry、ArrayCoreEntity、ArrayRenderer；tools/ai/build_fixed_array_assets.py、radar_patriot_geometry.py。

## 紫黑缺材质（2026-10-18）

海猴 build=79c1a4141937 的资源日志报 fixed_array/atlas、pbk/pbk_atlas 缺失。PNG 在 jar 中也不等于进入方块图集：自定义 textures/fixed_array、textures/pbk 不属于默认 block/item 扫描目录。须在 assets/minecraft/atlases/blocks.json 追加 single 源，或显式目录源。此次登记两张贴图，不改模型 UV；不能只查文件存在后声称资源加载通过。对照最终 jar 的图集配置、资源路径、受影响模型，游戏重载后的显示仍待验。构建记录见 [资源修复卡](../../docs/ai/tasks/2026-10-18-integrated-resource-build.md)。
