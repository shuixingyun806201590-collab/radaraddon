# 近防炮美术生成器

依赖 Python 3、numpy、Pillow；`python art/ciws_20261104/make_ciws.py` 生成资源和动作 GIF，`--still` 仅生成静态图与工程。默认使用 Windows 微软雅黑作为中文预览标题字体。

共享源文件在相邻的 `art/phalanx_20261104`，本次资源包包含全部六个必需文件。输出至 `docs/ai/assets/ciws_study_20261104`，不会写入游戏源码或 mods 目录。

模型比例、动画语义、来源及未验证项目见输出目录 `README_CN.md`。`motion_keyframes.png` 是从导出的 GIF 抽样得到的检查图，不参与模型生成。
