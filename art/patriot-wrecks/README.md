# 防空与岸舰阵地摧毁模型 · 第二版

基于仓库已有原稿制作：PAC-2 四联装、PAC-3 MSE 十二联装、爱国者配套雷达，以及岸舰阵地使用的 P-800 / Oniks 双联发射器及底座。

第二版按用户反馈重做连接和塌落关系。旧版各部件独立扭转、悬空板件、装饰性散碎片及不连贯的液压杆已撤掉；本版用共同铰点、连续折弯和有根部的撕裂薄板表达破坏。

![完整与摧毁状态对照](previews/comparison.jpg)

| 模型 | 第二版处理 |
| --- | --- |
| PAC-2 / PAC-3 MSE | 整组托架绕原铰点放倒，筒体保持成组连接；局部筒壁有实际开口，剥离薄板仍接在断口根部；故障液压杆保留下端支点，端盖和少量蒙皮落地 |
| 爱国者雷达 | 主阵面绕原底部铰点倾倒，右上角破损；设备舱保留后段屋顶和墙体，前顶板沿支边向舱内塌落；移除悬空面板和整齐外露设备架 |
| P-800 双联 | 使用仓库现有双联筒和底座，保留一个撕裂筒根与断裂托架，另一筒作为整体倒伏并落地；未另造车辆底盘 |

这是游戏静态美术残骸，不是现实爆炸数值仿真。检查覆盖指定接触和连接关系，不能据此宣称现实物理精确或无任何几何相交。

## 使用

每件都有 `*_destroyed.bbmodel` / `.blend` / `.glb` / `.obj` / `.mtl`，另有 `*_intact.glb` 用于原稿对照。BBModel 为 **Free Mesh**，贴图内嵌；不能直接当 Minecraft 方块 JSON 使用。Blender 已打包贴图。OBJ 需要同目录 MTL、`wreck_atlas.png` 和 `source/` 中相应 PNG。

运行 `python serve.py`，打开 http://localhost:8786/preview.html ，可旋转、缩放、切换四件装备的完整/残骸/并排状态和线框。完整下载包带离线 Three.js r170；仅取 GitHub 目录时启动器会补下载依赖。

原始工程和贴图记录在 `source_manifest.json`，完整 ZIP 已附。GitHub 目录运行 `python prepare_sources.py` 会从仓库原路径复制并校验八份原始文件，不改原稿。

## 坐标和后续接入

保留原稿原点：BB 16 单位对应模型空间 1 单位；Blender 坐标为 `(BB.x,-BB.z,BB.y)/16`，GLB 向上轴为 +Y。P-800 使用仓库 `twin_launcher_metre_scale.bbmodel`，与现有模型的 1.6 缩放一致，其原生底面在 Y=-4.9；没有擅自重新居中。预览地面相应下移，切换资产时恢复。

`asset_contract.json` 给出状态映射、坐标和地面信息。碎片合在静态网格内；本轮没有接入生命值、摧毁状态自动切换、碰撞、烟火、掉落或战役逻辑，也没有构建/部署游戏包。

保留原贴图的部位在 GLB / Blender / OBJ 中额外乘暗；BBModel 使用原贴图与新增烧蚀图集，光照材质可能与渲染图有差别，几何和 UV 共用来源。

## 重建和检查

1. `python prepare_sources.py` 核对原稿；`python make_texture.py` 生成新增像素图集。
2. `blender -b -t 6 -P build.py` 导出四套资产和预览图，末尾自动补齐 OBJ 贴图引用。
3. 启动本地预览后运行 `python check_browser.py`；联网运行 `python check_blockbench.py`；运行 `python check_contacts.py` 核对指定接地、剥离薄板根部和连续筒壁接缝。

记录分别见 `validation.json`、`browser_validation.json`、`blockbench_validation.json`、`contact_validation.json`、`package_validation.json`。这些是资产自查，未执行独立审查或游戏实测。

原稿基线 `build/latest-package-20261020 @ a7415bd3f957b26e330e34e875d99f036bd0231d`；本次修订在上一版 `e9ca16d8477c60d87c5fa6a3277798474d5a52d7` 上继续，分支 `art/patriot-wrecks-20261021`。岸舰对应关系来自 `docs/ai/tasks/2026-10-19-regional-campaign.md` 中 COASTAL / ONIKS_TWIN 的记录。
