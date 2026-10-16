# AIM-54 / AIM-260 / R-37M 与水雷投放架模型

- 执行/构建负责人：GPT；本轮仅模型，不构建游戏包。独立审查未执行。
- 源码基线：feat/naval-weapons-integration@62e40a85，D:/5-naval-integration。
- 范围：新建 tools/ai/build_aam_mine_models.py 与 docs/ai/assets/aam_mine_set；自己的任务/交接。保留其他工作，不改src/main或三包。
- 技术卡索引已查：无对应美术问题；遵循naval-model-integration的真实依赖编译、UV不透明及候选/运行验证分开。
- 交付：三款导弹可编辑模型/贴图/OBJ/Java候选及多角度预览；甲板式水雷投放架、装载组合、独立小车。参考既有球形水雷，不改其本体。
- AIM-54按公开C型展品；AIM-260按NAVAIR公开示意外观，尺寸/未知细节为美术暂定；R-37M以RVV-BD公开展品作家族外观参考，不能将出口展品视作国内型号逐项确证。
- 水雷装置采用历史轨道小车视觉语言，属于本模组原创配套，不声称特定实物装置复刻；只做外观，无触发/投放/物理行为。
- 验收：实拍/官方图核对轮廓，正体积/六面UV/层级/坐标一致，真实Minecraft依赖编译候选，预览逐款查看；Minecraft和Blockbench应用测试NOT_RUN。

## 结果

- 七款模型、512贴图、OBJ/MTL、Java候选、实际几何预览、尺寸与来源记录已生成，见[交付说明](../assets/aam_mine_set/README.md)。
- AIM54/260/R37M分别391/290/369立方体；空轨道35、双雷组合589、空小车35、载雷小车277。
- 正体积、全六面UV不透明、内嵌贴图、UUID/层级、OBJ顶点、Java反射变换通过。组合逐立方体对比旧水雷，只平移，不缩放。
- 预览发现独立小车原点沿用轨道高度，已下移0.28格，使轮底贴地；装载轨道仍保持正确高度。修订后重新生成和编译。
- 七份Java候选使用真实项目Minecraft/Forge依赖单独javac成功。没有构建游戏jar。编译文件SHA见candidate_compile.json。
- 原始NAVAIR PDF成功取得并查看第6页；AIM54馆藏照片、RVV-BD展品照片已目视核对。部分图片403/404/TLS失败，未关闭证书校验；这些来源未计为看过实物的证据。
- 七份BBModel/Java均在zip中，ZIP CRC验证通过。独立审查、Blockbench应用和Minecraft均未执行，不宣称游戏运行通过。
- 三包未覆盖，既有Kh38待安装包保留。本轮模型不需要重启或入库。

## 用户追加（同轮）

- 水雷投放须有动画，装置可拼装延长；本轮落实为可编辑模块/组合模型、投放clip和GIF。尚不做游戏装配/投放行为。
- 用户明确是AIM-260 JATM，不是AIM-120；按指定图片重做主交付，先前NAVAIR图版保留为aim260a_public。
- 新增文件范围tools/ai/build_mine_rail_animation.py。旧“七份静态模型”记录是追加前阶段结果，最终以交付目录/编译清单为准。

## 最终验证

- 交付13份静态模型/Java候选及2份带动画的BBModel，两个4秒投放clip；2模块3格长和4模块6格长，标准延长段每段1.5格。
- AIM260图版经第二张用户图再次重做：656立方体，前粗后细、分级翼面、灰边深内面、肩部翼面；原官方示意稿单独保留。图版尺寸是外观临时标尺，非实弹参数。
- 动画骨骼引用、关键帧UUID唯一、铰链位置、先开杆再移动、队列补位、模块轨端对齐通过；两GIF各101帧/25FPS，关键阶段目视检查完成。
- 四雷组合初次javac触发单方法64KiB上限；改为按group拆helper，保留1172立方体与全部addBox/变换，再编译13候选通过。未修改共享旧导出器。
- 所有候选当前SHA写入candidate_compile.json；BBModel/OBJ/Java几何与透明度检查已通过。实际游戏/Blockbench应用仍NOT_RUN。
- 当前zip CRC通过，含15个BBModel、13个Java；包SHA256：9960e4e144218535c76cfb65c29c38e1e472146b80d6309575c443c1b9f8e2b2。
