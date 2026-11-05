# 通用航弹样板（固定尾翼）

2026-11-04，为检验用户对建模的反馈而制作的原创游戏美术。以公开 Mk 82 低阻尾型照片为外观参考，采用橄榄色弹体、黄色带、灰绿尾部；游戏比例经过风格化处理，不是精确复刻。

- 可编辑模型 `mk82.bbmodel`，内嵌 `mk82.png`；另有 `mk82.obj` / `mk82.mtl`。
- 8 个 cuboid + 9 个 mesh，四片固定尾翼，两只带底座的挂耳。连续弹体的各段共用截面顶点；尾翼根嵌入尾锥/尾轴，没有为了装饰增加无用途的几何块。
- 128² 图集、11 个可见色，主轴约 16px/格。色带、接缝和游戏当量标识画在贴图上；小尺寸尾翼/斜面按面宽取整，不能把 16px/格写成所有面的精确测量值。
- 按用户最终要求，弹体只写 `110KG`，不写具体型号或 TNT 字母。数据含义仍是原型当量：采用 [ESTCP / Naval EOD Technology Division 2002 年报告附录 D-1](https://s3.us-gov-west-1.amazonaws.com/sepub-demo-0001-124733793621-us-gov-west-1/s3fs-public/project_documents%2FUX-0104-FR-01.pdf#page=47) 对 Mk 82 Tritonal 主装药采用的 243 lb TNT 等效值，换算 110.22294591 kg，贴图取整 110 kg。该省略仅为外观约定，不把当量改称整弹重量；它不是所有装填版本、所有爆炸效应的统一精确值。
- `label.json` 保存数值、来源与未绑定游戏玩法的状态。文件名中的 mk82 仅用于追溯原型研究。轮廓照片含蓝带展示弹；当前通用游戏航弹采用黄色带，未把惰性展示物当成真实装药数据来源。
- `preview.png`、`multiview.png`、`texture_and_grey.png`、`inspection.gif` 均由实际导出几何和 UV 渲染。动图是检查视角变化，固定尾翼没有虚构开翼动画。
- `validation.json` 保存数量、图集、文件 SHA 和 UV/连接检查结果；Blockbench GUI 往返、Minecraft 均未运行。尚未接入挂架、投放或爆炸逻辑。

参照照片：[美国空军侧视图的公共存档](https://commons.wikimedia.org/wiki/File:Mk-82_profile_view_picture.jpg)、[Tomás Del Coro 2022 年实物展示照片](https://commons.wikimedia.org/wiki/File:MK-82_LD_Bomb_Low-Drag_General_Purpose_Air_to_Ground_Bomb_(52578395332).jpg)。照片仅本地观察，未复制进原创贴图或资源包。

重建依赖 Python、NumPy、Pillow。保留联合资源包的仓库布局，运行 `python art/mk82_20261104/build.py`。它复用同级 `art/phalanx_20261104/` 的几何、UV 与预览工具，输出到 `docs/ai/assets/mk82_study_20261104/`。中文标题使用 Windows 微软雅黑。
