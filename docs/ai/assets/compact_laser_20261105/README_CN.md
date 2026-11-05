# 小型激光近程防御系统 · 第二版

本轮为模型与动作样板，尚未接入游戏。用户否定首版“没有 MC 的风格，而且口径太小了”；第二版待用户视觉评价。旧版保留在 `v1_rejected/`，不可作为当前交付。

## 本版修改

- 发射开口由约 0.51 格扩大到 0.88 格，线性尺寸约 1.73 倍。小八角窗改为大切角方窗、厚外圈和深色内凹层；此尺寸是美术比例，不是现实武器参数。
- 主体采用方正壳体、小切角、16 像素/格附近的纹素密度；用成片明暗表达边缘、盖板、凹槽，避免平滑机箱与连续高光。小传感器局部至少 10 像素宽。
- 放大后不再沿用原滑盖行程，换为两侧铰接防护门，随俯仰一起运动。顶部小传感器用底脚接到主体，左右俯仰轴接入原支架。
- 固定底座占地 2×2 格；中立待机模型约高 2.35 格。动画运动包络不等同于静态占地。

## 原近防炮保留范围与出处

来自本项目 `CiwsTurretModel.createBodyLayer`：底板、底座领圈、左右支架及两侧斜撑，共六件。保留原尺寸、坐标和 UV，未用自制密集阵样板代替面包原底座。原炮身、炮管、上部雷达移除。固定底座不转，左右支架跟随水平转动，新光学头单独俯仰。

源贴图为 `src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_.png`；SHA256：`1357d7dc23dd149d4fa0ea711f98a3dffdc7e63eb816424d8aa67a582a992e0c`。512×512 图集左上 256×256 是逐像素保留的源图，新内容单独分配。新图集尺寸不是纹素密度。

## 文件与动作

- `compact_laser.bbmodel`：主模型，56 件，5 组动画，嵌入贴图；Blockbench generic 格式。
- `compact_laser.png`、`compact_laser_emissive.png`：普通图集与发光遮罩，发光遮罩仍须游戏渲染接入。
- `compact_laser.obj`、`.mtl`：中立收纳静态模型，面已三角化，不能代替带骨骼的动画工程。
- `animations.json`：上述 generic 关键帧备份，不是已经适配游戏动画库的运行资源。
- `compact_laser_demo.bbmodel`、`compact_laser_demo.png`：另带演示光束的工程。主资产不含长光束几何。
- `preview.png`、`multiview.png`、`animation.gif`：由交付模型、图集和关键帧直接渲染。

`scan`：6 秒循环搜索；`deploy`：0.7 秒开门；`track_fire`：3 秒跟踪和发光；`stow`：1 秒关门；`demonstration`：8 秒完整循环。发射没有炮管后坐或弹壳抛出。光束为动作示意，不代表游戏伤害、目标跟踪或粒子已实现。

## 验证与重建

运行 `python -X utf8 art/compact_laser_20261105/build_laser.py`，再运行同目录的 `check_motion.py`。依赖仓库现有 `art/phalanx_20261104` 通用图集/几何/预览工具、`tools/ai/polygon_triangles.py`，以及 numpy、Pillow。

已检查多视图、完整动作的六个关键帧；205 个采样姿态固定底座不动、循环首尾一致；网格闭合、UV 范围和源图保留通过。指定的新头对原底座/支架、双门对前框/壳体/凹圈共 72160 对采样碰撞检查通过；连接轴与铰链的有意嵌入不计为碰撞错误。此项不是全模型连续扫掠验证。详情见 `validation.json`。

Blockbench GUI 往返、游戏导出接入和实机效果尚未验证。本轮未构建或替换 jar。
