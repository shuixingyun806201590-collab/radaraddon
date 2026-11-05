# 2026-11-04 武器美术样板

- [通用航弹预览](../mk82_study_20261104/preview.png) · [工程](../mk82_study_20261104/mk82.bbmodel) · [多视图](../mk82_study_20261104/multiview.png)
- [密集阵结构返修对照](../phalanx_study_20261104/structure_before_after.png) · [供弹动画](../phalanx_study_20261104/feed_animation.gif) · [工程](../phalanx_study_20261104/phalanx.bbmodel)
- [联合资源包](weapon_style_models_20261104.zip) · [文件 SHA256 清单](manifest.json)
- [后续建模共用卡](../../reference/munition-modeling.md)

航弹按用户要求去掉弹体型号和 TNT 字母，仅标 `110KG`。它是引用 Mk 82 Tritonal 版本报告口径并取整的当量参考值；来源与适用范围在[航弹说明](../mk82_study_20261104/README_CN.md)。没有绑定游戏毁伤参数。

密集阵包含贴图明暗改进、完整承托关系、光学头支架和 24 节供弹动画。前后工程及用户反馈裁图一并保留，方便继续迭代。不要把第 1 轮贴图检查的“几何一致”解释为第 2 轮仍未修改结构。

这是美术资源分支：没有新增游戏注册或替换 jar，Blockbench GUI 往返和 Minecraft 实机待验。模型/UV/指定连接/循环检查已做，具体覆盖范围见每套资源的检查 JSON。

联合包保留仓库布局，解压后 Python + NumPy + Pillow 可运行：

```text
python art/phalanx_20261104/build.py
python art/phalanx_20261104/check_texture_revision.py
python art/phalanx_20261104/check_structure_revision.py
python art/mk82_20261104/build.py
```

中文标题默认使用 Windows 微软雅黑。参考照片及第三方 mod PNG 未包含在包内。各源模型与绘制脚本均可编辑。
