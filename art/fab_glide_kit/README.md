# FAB 游戏滑翔套件 · 倒挂投放版

执行：本会话 Codex，按用户直接请求制作。基线：art/fab-minecraft-textures @ f529105；续改本分支首版 22655e1。
范围：仅 art/fab_glide_kit；无共享游戏代码修改。独立审查未进行，构建/部署不适用。

两款均按用户要求：挂架上套件朝下、机翼收拢；投放离架后机翼展开，整弹绕纵轴翻转半圈，让套件转到上方。不是只让翼盒绕弹体转动。挂架始终固定。

弹壳和尾翼的形状、UV、贴图保留；原吊耳分组刚性移到套件对侧，因此倒挂时吊耳向上对接原挂架。固定箍、背梁、横梁、盖板和左右折叠翼沿用原贴图颜色，不增加斑点。

每款 animated 为 release_and_roll 动画；folded 为套件朝下的倒挂静态模型；open 为套件朝上的展开静态模型。另附原尺寸的独立 rack/model.glb，用于挂载预览。model.bbmodel 是 Blockbench 工程，model.glb 内嵌贴图，model.gltf / model.bin / palette.png 须一起保存。animated GLB 默认倒挂；Blockbench 默认建模姿态为展开，播放 release_and_roll 动画看完整顺序。

动画根节点：release_motion 只管离架位移，bomb_roll 只管整弹纵轴滚转，所有弹体和套件分组都跟随它；左右翼在各自铰点转动。独立挂架不属于动画根。美术坐标鼻尖 -X、上方 +Y，滚转绕 X；转入现有 SamModels 坐标后对应纵轴 Y，不能把美术 X 直接当游戏 X。

顺序见 release_sequence.json：先离架，0.5 秒开始展翼，0.65 秒开始整弹滚转，1.8 秒完成展开和半圈翻转，2.4 秒演示结束。时间和下落位移仅供外观预览；游戏接入时应由实体运动负责位移，避免叠加此演示位移造成穿模/错位。

预览：在本目录运行 `python -m http.server 8792`，打开 http://localhost:8792/preview/ 。不需要联网。按钮切换型号/姿态，滑条检查过程。PNG 是实际 GLB 渲染。
复现：仓库根目录 `python art/fab_glide_kit/build.py`（numpy、Pillow）；服务器运行后 `node art/fab_glide_kit/check.cjs`（Playwright、/usr/bin/chromium）。

验证：两款各 49 个时间点检查：初态套件下/吊耳上，末态套件上/吊耳下；纵轴方向保持不变；挂架不随弹体移动；翼面与挂架垂直间隙采样通过。有限坐标、非退化三角面、UV 范围及完整播放通过，截图人工检查。此为模型和预览动画，尚未接入游戏挂架渲染、实体滚转或滑翔逻辑，未构建游戏 jar。用户已授权上传此美术分支，游戏逻辑由其他开发者接入。

## 逻辑接入交接（2026-10-30）

交付分支：`art/fab-glide-kit`，模型/动画提交 `134af31`（首版 `22655e1`）。本目录包含两款 Blockbench 工程、GLB/GLTF、贴图、静态倒挂/展开模型、投放翻转动画、原挂架预览、校验结果及截图。无需重新制作外观。

现有接入入口位于 `src/main/java/com/yourname/radaraddon/munitions/heavy/`：`client/HeavyBombRackRenderer.java` 为挂载显示，`client/HeavyBombRenderer.java` 为飞行实体显示。本次没有改这些文件，也没有把新资产写入 `src/main/resources`。

接手时保留：挂载套件朝下且机翼收拢；先离架再展翼/整弹半圈滚转；最终套件朝上。使用 `bomb_roll` 和左右翼分组的层级/铰点；挂架不能跟随滚转。实体运动负责世界位移，勿直接叠加 `release_motion` 的演示下落。动画时序可由游戏状态驱动；GLB 外观预览不等于现有 SamModels 渲染器已支持导入、层级和动画，须完成资产转换与游戏内验证。

本轮只上传模型资产和说明，不合主线、不构建、不部署；滑翔/投放逻辑和实机验收交由接手者完成。
