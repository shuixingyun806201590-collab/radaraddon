# 回放模糊、缺模型和自由镜头

来源：[OBS-03](../../docs/ai/tasks/2026-10-27-replay-polish.md)，2026-10-27。生产接缝/几何/文件IO回归与真实缓存只读预览已验；实际GL/模组三角面/光影待验。前置边界见[观战录像](observer-replay-boundaries.md)。

短片自动终止、无同源地图见[录制计时与后台地图](replay-recording-map.md)。远处载具/导弹/干扰物缺失、视角预设、全屏见[服务器补录](replay-server-feed.md)。

- 地图颜色绑129²高程顶点再三角插值，近看模糊；用独立512²纹理、最近邻采样，128²网格仍限制几何量。未知角点不能删掉整块已知地表，未知颜色单独显示中性网格。任何未知高程时整窗明确平面，避免把默认64接成高山坡面。
- 缺文件不能占“64张已解码瓦片”配额；查询次数与驻留分别限额，先粗图再细图，避免预算尾部假黑洞。后台单线程LRU复用，窗口滞回，旧图等新图准备完成再交换；关闭/换分组同worker清理。NativeImage转交DynamicTexture后不能双释放。
- 录像mapKey与手选缓存分组不同必须提示。用户旧录像含新单机身份，但磁盘只有旧地图分组，不能把另一服务器地图当同源。历史未知区域不能靠着色宣称已补齐。
- 只保存BlockState无法复原Copycats/Copyfoxies材质。v4保存有界部件→材质BlockState白名单；离线复用CopycatPreviewModelData，禁止完整BE/库存/运行ticker。旧录像只能近似默认外形，不能还原未录材质。
- 方块状态可能先于材质BE到达；重试要全局预算+跨载具公平轮转，并核对完整初始state，否则会把改造后的材质嫁接旧壳体。失败/超时明确不完整。
- 自由镜头从实际已显示的世界相机进入，坐标double；画面重基后测距两端均减原点。WASD平移、Shift/Ctrl世界Y，dt封顶、斜向归一、释放/失焦清理，暂停可移动。自由滚轮调速、Alt滚轮FOV，避免Ctrl变焦同时下降。近邻模型优先；不能始终烘选中+最先11船。
- 战术分支不能覆盖追弹相机；换载具结束追弹但不拉走自由相机。离散快捷键抑制repeat，避免V反复扫描全部录像。
- 弹药6秒与载具长航迹分窗，smoothstep淡出归零；不能有12%永久底。追弹不得另画重复全亮轨迹。按录像时间淡出，暂停冻结、seek重算，缓存包含clip身份；消失不推定命中。

回归入口：`test_observer_appearance/recorder/replay/replay_v3/tactical_replay/map_layer/trail_fade.py`、`test_replay_free_camera/screen_input.py`；数量、旧码失败反例与实际缓存预览见任务卡。
