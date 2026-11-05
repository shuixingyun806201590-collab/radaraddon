# 海拉姆 · 面包近防炮改型

以整合线 `c627a413` 当前使用的面包军火库 `CiwsTurretModel` 为底制作。保留原底座、侧支撑、后部机箱、方块化雷达与光电组件；将炮管和前接头替换为海拉姆外观的 11 单元发射箱，前脸为 **4–3–4** 排列。

![海拉姆预览](output/previews/searam_clean.png)

## 打开文件

- `output/searam.bbmodel`：Blockbench 可编辑网格、骨骼与 `aim_demo` 动画；两张贴图内嵌。
- `output/searam.blend`：Blender 工程，含原近防炮对照、材质、摄影棚和可启用的动画轨道。
- `output/searam.glb`：带可动层级的静态初始姿态。
- `output/searam_aim_demo.glb`：水平转动与独立俯仰演示。
- `output/searam.obj` / `.mtl`：静态通用网格；三张引用贴图需保持同目录。
- 在 `output` 运行 `python serve.py` 打开离线交互预览，可切换原近防炮、转动模型和调整俯仰。

## 原资源复用

原 Java 模型共 21 个 cuboid，原样保留 13 个；删去转管组的 6 个部件及 2 个炮口接头。保留件顶点、尺寸、源 UV 均从原 Java 数据转换，不用新造的密集阵候选替代。`bread_ciws.png` 和 `bread_ciws_glow.png` 与当前游戏原 PNG **字节一致**。

新增发射箱使用独立的 128×128 `searam_module.png`；灰色取自原图集，保持像素边缘与原模型色阶。公开照片只用于外形观察，不作为贴图输入。原矩形雷达外形按本次“用面包模型改”的要求保留。

## 动画与接入

底座固定；`yaw` 带动上部和雷达水平转向；`launcher_pitch` 只带发射箱俯仰。11 个 `slot_01…slot_11` 和对应 `cap_01…cap_11` 都有独立定位，可供后续装填显示或出弹锚点接入。封盖是可隐藏的独立部件，没有臆造翻盖动作。

`integration_contract.json` 记录坐标、枢轴、节点、槽位与原资源来源。单位为 16 模型单位/格，Y 向上、−Z 向前；底座中心为原点。6 秒动画和 0–60°滑块仅为美术姿态演示。

本次交付独立模型资源，没有替换现有近防炮，也没有新增注册、拦截逻辑、伤害或武器数值；游戏接入和实机显示待后续完成。

## 生成与检查

Python 需要 `numpy Pillow shapely`，三维导出使用 Blender 4.3。目录结构保持不变时依次运行：

```sh
python output/make_module_texture.py
python output/build_model.py
blender --background --factory-startup --python output/export_blender.py
python output/check_browser.py
```

`source/` 保存源数据、提取脚本与原资产哈希；`reference/sources.json` 列出外观参考来源；`output/model_validation.json`、浏览器/Blockbench记录及 `audit/` 保存几何与导入检查。

Three.js 预览依赖随包提供，许可见 `output/viewer/LICENSE`。面包原资源的权利归原项目及其作者，本改型沿用该项目资源使用范围。
