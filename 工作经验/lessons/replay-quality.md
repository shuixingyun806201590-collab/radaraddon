# 回放模糊、缺模型和自由镜头

来源：[OBS-03](../../docs/ai/tasks/2026-10-27-replay-polish.md)，2026-10-27。生产接缝/几何/文件IO回归与真实缓存只读预览已验；实际GL/模组三角面/光影待验。前置边界见[观战录像](observer-replay-boundaries.md)。

短片自动终止、无同源地图见[录制计时与后台地图](replay-recording-map.md)。远处载具/导弹/干扰物缺失、视角预设、全屏见[服务器补录](replay-server-feed.md)。

- 地图颜色绑高程顶点会插值变糊。OBS-08改宽景2048²纹理、近景1024²纹理；宽8–32km保留，近512–2048格可缩回，最近邻过滤。近景单元四角高程有效才起伏，未知纹理透明；宽平面先画且不写深度，不遮低地。
- 64张解码LRU只限驻留；256次查询分批继续，不可当覆盖总上限。远景也读已有细LOD，区域聚合保留孤立已知像素，未知不伪造。单worker与source隔离、窗口滞回、旧图等新图准备完成再换；两层各有builder，关闭/上传异常资源只释放一次。两层CPU软预算不等于真实GPU帧时。
- 录像mapKey与手选缓存分组不同必须提示。用户旧录像含新单机身份，但磁盘只有旧地图分组，不能把另一服务器地图当同源。历史未知区域不能靠着色宣称已补齐。
- 只保存BlockState无法复原Copycats/Copyfoxies材质。v4保存有界部件→材质BlockState白名单；离线复用CopycatPreviewModelData，禁止完整BE/库存/运行ticker。旧录像只能近似默认外形，不能还原未录材质。
- 方块状态可能先于材质BE到达；重试要全局预算+跨载具公平轮转，并核对完整初始state，否则会把改造后的材质嫁接旧壳体。失败/超时明确不完整。
- 自由镜头从实际已显示的世界相机进入，坐标double；画面重基后测距两端均减原点。WASD平移、Shift/Ctrl世界Y，dt封顶、斜向归一、释放/失焦清理，暂停可移动。自由滚轮调速、Alt滚轮FOV，避免Ctrl变焦同时下降。近邻模型优先；不能始终烘选中+最先11船。
- 战术分支不能覆盖追弹相机；换载具结束追弹但不拉走自由相机。离散快捷键抑制repeat，避免V反复扫描全部录像。
- 弹药6秒与载具长航迹分窗，smoothstep淡出归零；不能有12%永久底。追弹不得另画重复全亮轨迹。按录像时间淡出，暂停冻结、seek重算，缓存包含clip身份；消失不推定命中。

新一轮见[OBS-08](../../docs/ai/tasks/2026-11-07-replay-quality.md)：仅当前帧取对象会让1Hz远船在5Hz录像闪烁；有界双端补间，不外推。关注过滤统一作用于模型、标签、航迹与取景，P固定两机、L切全部。

回归入口：`test_observer_appearance/recorder/replay/replay_v3/tactical_replay/map_layer/trail_fade.py`、`test_replay_free_camera/screen_input.py`；数量、旧码失败反例与实际缓存预览见任务卡。
