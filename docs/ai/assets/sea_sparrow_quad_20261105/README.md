# RIM-7 海麻雀＋四联装发射箱（无底座）

用户已明确选择经典 **RIM-7**。本套为原创 MC 风格美术：四片中部大翼、四片尾舵、细长等径弹体；配套 2×2 箱式发射筒与独立筒盖。按用户反馈，已删除底座、支柱、轴承和整套俯仰支架，仅保留箱体。没有把 ESSM 的长边条翼套到 RIM-7 上。

![整套实模渲染](preview.png)

## 文件

| 文件 | 内容 |
|---|---|
| `rim7.bbmodel / .glb` | 展开中翼的独立弹体，原点居中、鼻尖 +Y |
| `quad_loaded.bbmodel / .glb` | 四筒装弹、筒盖关闭，含两段动画 |
| `quad_open.bbmodel / .glb` | 四筒装弹、筒盖打开，中翼收拢 |
| `quad_empty.bbmodel / .glb` | 无导弹、筒盖打开，真实内壁与筒底 |
| `quad_vertical.bbmodel / .glb` | 筒组垂直的装弹姿态 |
| `display.bbmodel / .glb` | 带独立弹体的整套展示，不作为容量模型 |
| `sea_sparrow.png` | 原创 256² 最近邻像素图集，BB / GLB 均内嵌 |
| `preview_scene.blend` | Blender 实模展示场景、相机与灯光 |
| `preview/index.html` | 无 CDN 的旋转/缩放/材质/动作查看器 |
| `states.png / material_comparison.png` | 状态对照、正常光照/无光照/灰模 |
| `release_demo.mp4 / release_demo.gif` | GLB 实际开盖、离筒及展翼演示 |
| `validation.json / browser_validation.json` | 文件/动作和浏览器实际检查结果 |

`sea_sparrow_quad.zip` 为可编辑资产和预览包；不含游戏 jar。模型支持 Blockbench Generic Mesh；本轮没有打开 Blockbench GUI 做往返保存。

## 外观来源与改编范围

- [美国海军 RIM-7 Fact File](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2168965/seasparrow-missile-rim-7/)：约 3.64 m 长、203 mm 弹径、四片中翼和四片尾舵。
- [美国海军发射照片](https://commons.wikimedia.org/wiki/File:RIM-7_Sea_Sparrow_-_ID_070813-N-4166B-041.jpg)：核对中翼、尾舵、雷达罩和识别色带的整体形状。
- [海军装填照片](https://picryl.com/media/fire-controlmen-load-a-rim-7p-nato-sea-sparrow-missiles-into-a-mk-29-sea-sparrow-93f826)：核对收纳外观与方筒排列。参考照片没有复制进贴图或交付包。

四联装箱体、盖铰链和中翼收折细节为游戏外观改编，**不是真实 Mk29 八联装或 Mk25 模块的工程复刻**。尾舵 0.62 格跨度、中翼分段及收折角是美术取值；不代表实物内部尺寸、机构或性能。

## 尺度与层级

- 16 模型单位 = 1 格。GLB 为格单位、+Y 向上；BB 同轴但坐标为模型单位。
- 弹长 3.64 格、主弹径 0.203 格、展开中翼跨度 1.02 格。四枚载荷缩放均为 1；没有为塞进发射筒缩小导弹。
- 四筒间距 0.78 格，净方孔宽 0.68 格；中翼外段在筒内侧折，尾舵不缩放。主体长度约 4 格。
- 默认箱体横放、筒口朝 +Z；`quad_vertical` 保留沿 +Y 的垂直姿态。`launch_box` 是整箱根组，默认绕 X 90°、原点 `(0,0.832,0)` 仅设置展示朝向，不代表机械俯仰轴。
- 默认关盖实测外廓约 **1.664 宽 × 1.640 高 × 4.187 深**格；开盖约 **2.162 × 1.640 × 4.867**格。它是可放置的模型外廓，不是已实现的方块碰撞箱。

```text
launch_box（箱体根组，不含安装支架）
├─ box_rear_panel（箱体后端板）
├─ cell_1…4（筒内壁、口框、盖铰链固定部分）
├─ lid_1…4（各自外侧边缘转轴，绕局部 Z）
└─ round_1…4（整枚弹体）
   └─ radial_1…4
      └─ wing_fold_1…4（中翼外段绕局部 Y）
```

贴图使用按实际尺寸分配的逐面 UV，主要轴向约 16 px/格。弹壳使用连续环绕带，避免把八个分面各画成一根带描边的管；中翼内外段共用同一套连续 UV 坐标，折缝不会重复贴一圈黑边。

## 动画

`open_covers` 仅开盖；`open_and_release_demo` 为 6 秒单次 hold 演示：

- 0.25–0.95 秒：四盖各向外开 110°。
- 1.25 / 2.15 / 3.05 / 3.95 秒：四枚依次沿筒轴离筒。
- 每枚开始离筒后 0.68–0.95 秒：中翼外段展开，检查时整枚弹已越过筒口。
- 箱体不动；弹体不随盖转，不使用隐藏/缩小模拟出筒。GIF 会为观看重播，模型动画本身为 hold。

离筒平移和这套秒数仅用于美术演示，**接入游戏时不能与实体世界位移重复叠加**；翼片与盖的层级可供接入者复用。本卡未添加发射、库存、反导/雷达或制导逻辑。

## 预览与复现

在本目录启动：

```bash
python -m http.server 8777 --bind 127.0.0.1
```

浏览器访问 `http://127.0.0.1:8777/preview/`。鼠标拖动旋转、滚轮缩放；可选单体/装弹/空筒、正常光照/原色/灰模及动作进度。脚本已用 Chromium 实际打开六个模型并检查播放、暂停、复位及保持末态。

在仓库根重建：

```bash
python art/sea_sparrow_20261105/make_model.py
python art/sea_sparrow_20261105/validate.py
blender -b -t 6 --python art/sea_sparrow_20261105/render_blender.py -- quad_open /tmp/sea-sparrow-reference/blender_hero.png
```

生成器复用仓库 `art/phalanx_20261104/` 的 Generic Mesh、图集分配与变换采样工具，不修改其原资产。预览依赖本地 Three.js，许可在 `preview/vendor/LICENSE-three.txt`。

## 验证与待验

已检查六套导出资产、241 个动画姿态、五个动画时刻 BB/GLB 坐标一致、四个变异反例；筒内载荷顶点余量最小约 0.03 格，筒盖始终高于口框且盖间 AABB 不重叠；箱体静止；所有状态均无底座/轴承/支柱/俯仰支架及其分组。导弹单体与上一版的几何、UV、分组完全一致。检查不是通用全网格碰撞求解或现实机构验证。

Blender 真正导入 GLB 并渲染；浏览器真正在 WebGL 中加载与运行。**用户视觉定稿、Blockbench GUI 往返、MC 中比例/碰撞/物品/挂载/飞行与动画接入均待验。** 原 ESSM / Mk41 / Java / 注册 / 协议未修改，未编译或部署游戏包。
