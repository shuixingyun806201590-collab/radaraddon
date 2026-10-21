# 防空与岸舰 · 重度破坏版（第四版）

用户在轻度战损预览后反馈“没区别了，改成重度破坏”。本版以明显改变轮廓的大块断失、共同支架塌落和落地残件替换轻微缺角；保留低对比度烧蚀材质，避免重复脏花纹。

![完整与重度破坏对照](previews/comparison.jpg)

| 模型 | 重度破坏表现 |
| --- | --- |
| PAC-2 四联装 | 筒组随原铰点塌到平台；上排前半段断失，下排保留较长残段；局部筒壁破开、液压杆折断、端盖落地 |
| PAC-3 MSE 十二联装 | 三排筒体形成长短不同的大断面，上排大幅截断；共用托架与拖车仍可辨识 |
| 爱国者雷达 | 阵面中部断开，上半部整体落地，下半部绕原铰点倾倒；前屋顶向舱内塌落，侧壁形成大开口 |
| P-800 / Oniks 双联 | 一筒只剩短筒根，另一筒倒伏落地；上部托架断失，底座与支撑断根保留 |

损伤按装配关系组织：共用铰点、连续筒壁、连接在断口的剥离片以及有地面接触的落件。属于游戏美术静态造型，不是爆炸物理仿真。

## 文件与预览

每件提供 `*_destroyed.bbmodel`、`.blend`、`.glb`、`.obj`、`.mtl`，并附 `*_intact.glb` 对照。Blockbench 为可编辑 Free Mesh，不能直接用作 Minecraft 方块 JSON；两张贴图内嵌，Blender 贴图打包。OBJ 与 MTL、`wreck_atlas.png`、`source/` 中原贴图一起使用。

运行 `python serve.py` 后打开 http://localhost:8788/preview.html ，可旋转、切换四件装备、原模型/残骸/对照、线框及复位。完整 ZIP 已附 Three.js r170。预览图包含整体、背面和 Blockbench 实际导入截图。

## 来源与重建

八份原始工程/贴图见 `source_manifest.json`，哈希核对后使用，原稿未改。保留原 BB 坐标和比例，Blender `(BB.x,-BB.z,BB.y)/16`，GLB +Y 向上。P-800 原稿地面 Y=-4.9，预览地面随资产切换。

1. `python prepare_sources.py` 核对并恢复原稿。
2. `python make_texture.py` 创建烧蚀图集。
3. `blender -b -t 6 -P build.py` 生成资产及对照预览。
4. `python check_contacts.py` 核验指定落件接地、剥离片根部及筒壁段接缝。
5. 启动本地预览后运行 `python check_browser.py`；联网运行 `python check_blockbench.py`。

自查记录：`validation.json`、`contact_validation.json`、`browser_validation.json`、`blockbench_validation.json`、`package_validation.json`。接触检查只覆盖指定部位，未执行全模型碰撞认证、独立审查或游戏实测。

本轮仅交付美术资产；未接入游戏内摧毁状态、生命值、碰撞、掉落、战役逻辑，未构建或部署游戏包。

源模型基线 `a7415bd3f957b26e330e34e875d99f036bd0231d`；Git 修订基线 `3a3fbc22fe1eb184e8d749323afda9596663a475`；分支 `art/patriot-wrecks-20261021`。第三版轻度战损为本地中间稿，本次提交以第四版重度破坏为准。
