# 密集阵近防炮：建模与贴图样板

2026-11-04。本项目原创 MC 风格模型，以 Phalanx Block 1B 外形为参考；用于和用户讨论建模风格，尚未接入游戏。

- `phalanx.bbmodel`：结构第 2 轮可编辑自由模型，内嵌贴图；95 个 cuboid、36 个 mesh、32 分组。含转向、炮管旋转、24 节供弹输送示意 clip，不是游戏开火逻辑。
- `phalanx.png`：256×256 原创色图，约 16px/格；当前 24 个可见颜色。第 1 轮冻结贴图为 23 色。
- `phalanx.obj` + `phalanx.mtl`：静态模型与材质引用。
- `preview.png` / `multiview.png` / `turntable.gif`：实际导出数据的离线预览；不是生成的概念图。
- `texture_before_after.png` / `texture_unlit_before_after.png`：同模型、同相机下的贴图返修对比。
- `structure_before_after.png` / `feed_animation.gif`：第 2 轮结构对比与实际模型关键帧的供弹动画。连续导槽、弹链与遮挡回程属于展示性游戏美术，并非真实机构复刻。
- `before_texture_revision/`：修改前模型、PNG 和预览，供后续复查。
- `before_structure_revision/`：冻结第 1 轮贴图结果。后续结构改变不影响旧贴图对照的证据范围。
- `texture_revision_checks.json`：几何不变、灰模一致、UV 方向/尺寸、图集边缘及文件哈希；`validation.json` 为模型基础统计。
- `structure_revision_checks.json`：第 2 轮 24 组指定连接与 241 次动画姿态采样、循环连续性；不代表完整物理受力或所有部件扫掠碰撞通过。

本轮学习面包原版 2.6.0 四张贴图和 Create 0.5.1.j 四张贴图的明暗组织。原创贴图没有复制第三方 PNG；参考来源、适用范围与规则在项目 `docs/ai/reference/munition-modeling.md` 的 2026-11-04 章节，证据在同级 `texture-shading-20261104.json`。模仿的是凸凹层次和材质组织，不是照搬黄铜/木纹。

Blender 连接不可用。Blockbench GUI 导入往返、Minecraft 光照/距离与实际动画均未验；模型结构检查通过不代表游戏已可用，也不代表用户已认可新风格。包含 mesh 的自由模型不是可直接塞入普通方块 JSON 的成品。

## 从资源包复现

当前联合资源包保留仓库结构：`art/` 为生成器，`docs/ai/assets/` 为成果，`docs/ai/reference/` 为建模卡与来源清单。不包含第三方原始 PNG 或照片。较早的 `phalanx_model_texture_revision_20261104.zip` 是第 1 轮冻结包，其目录约定以包内说明为准。

需要 Python 3、NumPy、Pillow。解压后运行：

```text
python art/phalanx_20261104/build.py
python art/phalanx_20261104/check_texture_revision.py
python art/phalanx_20261104/check_structure_revision.py
```

生成器会写回解压目录的 `docs/ai/assets/phalanx_study_20261104/`。中文对比图脚本默认使用 Windows 微软雅黑；其他系统须替换字体路径。

模型原型资料：https://www.rtx.com/raytheon/what-we-do/sea/phalanx-close-in-weapon-system 。本项目没有制作现实武器工程或工作参数。
