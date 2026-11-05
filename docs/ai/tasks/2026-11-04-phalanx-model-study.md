# 密集阵样板：贴图、结构与动态细节返修

- 状态：review（本地资产已完成；用户视觉评价、独立复核与游戏待验）。
- owner：本会话 Codex / phalanx-20261104；无其他 agent 委派。
- 用户目标：重读建模卡、任选原型并展示模型；随后要求学习面包军火库和机械动力的阴影/纹理，修改当前样板，并将修改经验写入建模卡供以后参考。
- 基线：D:/5 `cr-offline-20261014@b8b5340a` 存在其他工作；本模型原本未提交。修改前模型、PNG、预览保存在资产目录 `before_texture_revision/`，哈希见 `texture_revision_checks.json`。建模卡修改前 SHA256：AB64E8DA9867E795ABE83A70933452C20B7DF0C252A6F43395BC0AA373A2F572。
- 本轮文件范围：`art/phalanx_20261104/`、`docs/ai/assets/phalanx_study_20261104/`、本卡、共享建模卡 `docs/ai/reference/munition-modeling.md`、新增证据 JSON；经验摘要只更新入口。共享文档改动前已重读当前交接与文档尾部。
- 不涉及游戏代码、运行包、存档。用户随后明确“做完上传”，上传分支 `art/weapon-style-studies-20261104`，远端 main 基线 `e16ed2ecee0ec52d5d8465a5ebcf1f2c89aeffc1`；使用隔离上传工作树，不提交主工作区其他修改。

## 原型与证据

- 原型：[Phalanx / Raytheon](https://www.rtx.com/raytheon/what-we-do/sea/phalanx-close-in-weapon-system)，按 Block 1B 识别外形做原创 MC 风格样板，非尺寸精确复刻。
- 参考照片：[USS Elrod 实物](https://commons.wikimedia.org/wiki/File:Phalanx_CIWS_Block_1B_Full_Sized_USS_Elrod_FFG-55.jpg)。照片与第三方 PNG 只留本地研究，不混入原创发行贴图。
- 面包：原提取 2.6.0 的垂发头/尾、重型火箭巢、弹药箱；机械动力：运行包 `create-1.20.1-0.5.1.j.jar` 的 andesite_casing、brass_casing、gearbox、mechanical_bearing_side。逐 PNG 查看最近邻放大，未研究所有资产或动画。
- [具体路径、版本范围和 SHA](../reference/texture-shading-20261104.json)。本地研究拼图 `D:/5/build/phalanx-reference-20261104/texture_study.png`。

## 已实施

- 样板 87 cuboids + 3 八角 mesh、7 分组、六根炮管；可编辑 `.bbmodel`、OBJ/MTL、256² 原创像素图集，约 16px/格；方位与炮管旋转示意动画。
- 贴图第 1 轮保持所有顶点、旋转、层级与动画不变，仅修改 PNG 与 UV。将纯色/单线面板改为外凸边、内凹缝、局部接触暗部及按材质设计的像素簇；图集实际 23 可见色，不把它当未来色数上限。
- 纠正雷达罩侧面 V 方向；图块外扩 1px 防透明边；对应位置区分 UV 变体，避免八个棱面复制同一花纹。光照与相机保持不变。
- 不采用的尝试：每个雷达罩面上复制同一斑块会形成环形花纹；给拼合八角盘的每个长方体描边会露出假结构缝。已去掉这些描法，不继续用随机斑点掩盖问题。
- 唯一长期规范入口：[建模卡的 2026-11-04 贴图章节](../reference/munition-modeling.md)。今后每轮根据用户反馈追加原因、做法、对照与验收状态，保留旧证据，不把未评价方案写成用户认可。

## 检查与交付

- `python D:/5/art/phalanx_20261104/build.py`：重新导出并重载文件；UV 范围、层级引用、六管数量检查通过。
- `python D:/5/art/phalanx_20261104/check_texture_revision.py`：几何/层级/动画一致、灰模像素一致、内嵌 PNG 一致、cuboid UV 尺度、罩体 UV 朝向、图集边缘外扩与不重叠检查通过。证据在资产目录 `texture_revision_checks.json`。
- 作者查看同相机普通光照前后对比、无光照前后对比和六视图。该预览为正交离线渲染，没有宣称测得游戏相机 4–8 格效果。
- `workspace.py check` 全局未通过：未改动的交接/经验索引超预算，以及既有任务的失效链接和超长卡；不把全仓检查说成通过，不擅改其他任务。新增/更新文档的本地链接另行逐一核对。
- Blender 连接不可用；Blockbench GUI 往返、Minecraft 实机、独立审查均未运行。美术最终评价待用户；技术检查不等于风格验收。
- 资产入口：[前后对比](../assets/phalanx_study_20261104/texture_before_after.png)、[可编辑模型](../assets/phalanx_study_20261104/phalanx.bbmodel)。仅资产/文档，不构建或替换 jar。

## 第 2 轮：按三张用户裁图修结构

- 反馈：无理由的托架空洞、条纹方块冒充弹链、细悬臂托光学头；用户要求将这些问题作为后续建模共同规则。
- 保留第 1 轮到 `before_structure_revision/`，原始裁图到 `feedback_structure/`。`check_texture_revision.py` 固定比较第 0/1 轮，不把新结构混入“几何一致”断言。
- 修改：完整雷达托座与轴承桥；光学头底脚/立柱/两片三角加劲板；删除装饰空架和悬浮把手；后箱落座、弹鼓/鼓盖同轴、鼓体补连接；六组拼合八角体换闭合棱柱。
- 弹链：24 个独立链节，每节弹壳、收尖头、连接夹；沿连续路径输送，导槽接到两端，隐藏回程。示意 clip 同时转动炮管；非现实内部机构复刻。
- 当前 95 cuboids + 36 meshes、32 分组、24 色；其中 72 个形体用于有功能的链节，不能只按总件数评价优化。其余静态形体 59 个。
- `check_structure_revision.py` 通过 24 组凸体连接、中心一致、241 次姿态有限性/跳变/循环采样；作者检查多视图与多帧。全模型扫掠碰撞、Blockbench GUI、游戏仍未验。
- 长期规则已追加到同一建模卡“结构用途、支撑与动态细节”；用户未评价当前完成版，不宣称风格定稿。
