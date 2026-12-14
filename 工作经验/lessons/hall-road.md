# 大厅、城镇公路与机械关节 2026-12-15

- JmdGQfHMMl 渲染线程 185712 ms，两条 drawHexWash 路径合计 27932 ms。CompanyHallScreen 只合批连续纯色层，扫描纹理、物品、裁剪边界保持独立。长连线会走上方通道，不能只看两端是否可见。
- iX3kslsn4U 仅渲染线程，LimbHingeBaked.draw 自身 4156/47788 ms。LimbHingeMesh.face 的同一法向数组标识同一平面。局部视点反算要保留 VS 和关节缩放。近处、奇异矩阵、正交和阴影通道保留整面。tools/ai/limb/HingeFacesCheck.java 用原始模型和顶点绕序独立验证，标准/宽角分别跳过 37569/74448 和 34822/68976，不能外推整机 FPS。
- 单大陆默认公路空闲上限 1600，保留原截止时间，自定义非默认值及撤销、拆旧不加速。城镇校正空闲最多 64 步，预读不超四区块边界。玩家坐标每轮排序取一次。tools/ai/infrastructure/run_checks.py 4061 项、CityTailCheck、CityDispatchCheck、CityRoadCheck 53 通过，后者房屋 2042，重叠 0。
- ce861937b8dc reobfJar 和 sealCores 通过。实机需检查科技树缩放、BSL 阴影、近距离关节转动、施工吞吐及 TPS。旧包留在同名 releases 目录。
