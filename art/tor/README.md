# 9K330 Tor · 原创建模稿

本稿用新搭建的长方体、斜面、多边形轮组和网架表达 Tor 发射车。下载的 Tor-M1 只用于观察外形；当前生成器不读取它的 glTF、顶点、UV、网格或贴图，也不使用减面后的源模型。

## 文件

- `model-original/tor_9k330.bbmodel`：Blockbench 通用模型工程，含材质与动画。
- `model-original/tor_9k330.glb`：嵌入贴图的通用三维文件，含相同动画。
- `model-original/tor_9k330.gltf`、`.bin`、`tor_palette.png`：分离格式。
- `preview/index.html`：本地交互预览。
- `original_geometry.py`：手工编排的车体、轮组、雷达与舱盖几何。
- `build.py`：自绘像素调色板、导弹几何、层级与动画导出。

动画包括搜索雷达旋转、战斗舱回转、跟踪雷达俯仰和八个独立弹位的开盖/出舱/离舱后倾转。八弹位由前后两块大舱盖覆盖，每块盖住四弹位；发射时打开对应的一块大盖。舱内补有八个空心筒、筒口加强圈、内壁、导向条、隔板与底座；已移除遮挡筒内的车体封板。预览“弹舱内构”可同时开盖并隐藏弹体，检查空舱。`bay_inspection` 是检查用动画，不是齐射。履带静止。出舱后的弹体朝向与平滑弧线一致；动画时序是预览设计，不是现实武器参数。尾焰和尾烟使用 radaraddon 内面包垂发导弹的现有粒子贴图。

这是美术模型，不是已经接入 Minecraft 的可用武器。通用网格还需要后续游戏渲染与发射逻辑接入；不能直接用原版方块 JSON 或 ModelPart 导入并声称等价。未打包、未部署。

## 复现

Python 依赖仅需 `numpy`、`Pillow`。执行 `python build.py` 会重新生成美术文件，不读取下载资源。`python prepare_preview.py` 获取固定版本的 Three.js 0.169.0 并启动本机预览服务，随后打开它提示的地址。本地交付 ZIP 已带对应浏览器依赖。

## 外形参考

- [Scout / Tor-M1 | High-Quality model](https://sketchfab.com/3d-models/tor-m1-high-quality-model-77f476c8d6af490791d40075dbee26d5)，下载文件声明 CC BY 4.0。仅观察结构，不把其网格纳入本稿。
- [One half 3544 / 9A330 Tor](https://commons.wikimedia.org/wiki/File:9A330_Tor.JPG)，公开照片，作者声明公有领域。
- [Mike1979 Russia / 9A330 Rear View](https://commons.wikimedia.org/wiki/File:9A330_TEL_9K330_Tor_system_Rear_View_2017-12-24.jpg)，CC BY-SA 4.0，观察后部布局。

本稿采用六对负重轮和简化的 Tor 外观；属于 Minecraft 风格化造型，不标作某批次车辆的工程级复刻。此前直接改编下载模型的试稿已撤出交付目录。

预览新增“完整发射 · 跟随镜头”：连续查看开盖、出舱、点火与倾转；拖动视角会退出跟随，仍可暂停或拖动进度。URL 参数 autoplay=1 自动播放，loop=1 在结束后短暂停留再重播。

## 发射与粒子（当前版本）

- 保留两块大舱盖与八个空心弹筒。弹体离开筒口后逐渐倾转，位置和朝向共享轨迹采样。
- 出舱烟使用 `radaraddon:newsmoke_4`；点火使用 `radaraddon:rocketmissiletrail_4`；飞行烟使用 `radaraddon:newsmoke_3`。依据仓库 `GroundMissile3trailProcedure` 及三种粒子类，复制 171 张原 PNG，未重绘、未改色或覆盖游戏资源。
- `model-original/particle_sequences.json` 记录原粒子寿命、换帧规则和原图校验值；`launch_fx.json` 保存展示轨迹与粒子标记。`fx_assets.py` 只复制现有资源，独立 ZIP 可使用已附带的资源重建。
- 已移除实体火焰锥。GLB/Blockbench 包含车体、导弹及运动动画；烟火由 `preview/launch-effects.js` 重现。浏览器调整了展示尺寸、采样密度和渐隐，不能当作 Minecraft 粒子引擎或游戏碰撞已验证。后续游戏接入应调用上述原粒子类型。
- 验证：八弹位动画、筒内通路、轨迹切线、171 图逐字节一致、往返拖动进度、粒子淡出/清空和实际 Blockbench 导入通过。未构建或部署游戏 jar。
