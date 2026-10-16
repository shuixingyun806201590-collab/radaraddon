# 三款反辐射导弹外观模型

- 执行者：GPT 当前会话。审查：自检与照片复查完成，无独立审查结论。
- 基线：D:/5-naval-integration，feat/naval-weapons-integration@53051d4c。
- 用户范围：LD-10、Kh-58、Kh-31 先只做模型；随后要求逐款增加实拍参考、纠正 Kh-31P 四个锥体。
- 文件范围：tools/ai/build_arm_models.py、docs/ai/assets/arm_set、本卡及自己的交接条目。禁止改运行源码、配方、注册、武器数值、协议或安装包。
- 技术卡索引已查：无直接命中；复用既有外观导出工具及 naval-model-integration 经验，所有UV六面不透明，坐标/缩放显式记录。

## 交付

[模型包说明](../assets/arm_set/README.md)、[合集](../assets/arm_set/collection.png)、[来源清单](../assets/arm_set/references.json)。每款包含 BBModel、PNG、OBJ/MTL、Java 候选、四视图、几何/校验数据。静态外观，不新增发射动画。

用户指出的四锥体问题已对照 Kh-31P MAKS-2009 前侧近照修正：闭合外罩与筒身同宽，不再使用细棕色中心锥和宽黑环。另修LD-10挂架误识别、尾翼和Kh-58尾翼/侧整流条；照片重复转载在清单中去重说明。

## 验证结果

- LD-10：348个立方体，模型包围尺寸0.72×3.93×0.72格。
- Kh-58：397个立方体，1.17×4.8×1.17格。
- Kh-31P：1215个立方体，0.914×4.7×0.914格。
- 全部正体积、六面UV不透明、Java/BBModel坐标回读一致、UUID与层级完整通过。
- 三个Java候选以真实项目Minecraft依赖运行javac通过。首次稿及用户纠正后的稿分别编译；没有执行新的游戏jar构建。
- 目视检查真实几何预览；未运行Blockbench应用、Minecraft或独立审查。实弹尺寸没有全部通过厂家资料确认，详细可信度见说明。
- 参考下载中ROE证书信任失败、部分Commons返回429；改用公开摄影原图，未关闭证书验证。图片搜索的自动文字说明有错配，未作为结构判定依据。
- 原Kh-38MT封存包仍在build/pending-install/kh38mt-a2bd4aca；本轮不覆盖三包。
