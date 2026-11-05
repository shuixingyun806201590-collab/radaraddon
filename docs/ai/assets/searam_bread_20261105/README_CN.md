# 海拉姆：基于面包原近防炮的本会话样稿

用户指定用 radaraddon 内的面包军火库近防炮改装。本稿直接导入现用源模型与源贴图，保留原底座、双侧支撑、雷达塔和绿色光电窗，炮管位置换为十一联装发射箱。供用户与另一会话的独立作品比较，尚未视觉定稿。

本轮根据用户反馈“外面的导弹舱做大了点”和补充照片，收紧新增舱壳：主体宽 1.60→1.36 格（−15%）、高 1.10→0.92 格（约−16%）、长 1.83→1.43 格（约−22%）。后端接口位置不变，前端后收 0.40 格；十一管的口径与排列间距同步收紧，原炮座、雷达、光电及其原图像素保留。此数值为游戏美术调整，不是从照片推算的现实尺寸。

![舱体缩小前后，同尺度同相机](revision_compare.png)

[面包原炮与改装对照](before_after.png)

## 文件

| 文件 | 用途 |
|---|---|
| `searam_bread.bbmodel` / `.glb` | 封盖主模型，含 6 秒方位/俯仰展示动作 |
| `searam_service.bbmodel` / `.glb` | 拆下十一枚封盖，检查管口与内壁；不是另造开盖机构 |
| `bread_ciws_reference.bbmodel` / `.glb` | 从当前 Java 导出的面包原近防炮，供比较 |
| `searam_bread.png` | 512×512 像素图集；左上 256² 原贴图逐像素保留，新增部分放右上 |
| `searam_bread_glow.png` | 原发光层在扩展图集中的对应位置；供游戏独立 glow pass 使用，当前 GLB 未启用该层 |
| `preview.png` / `before_after.png` | Blender 实模主视图 / 同尺度同相机原版对照 |
| `tracking_demo.mp4` / `.gif` | 直接播放 GLB 动画录制，展示转向与俯仰 |
| `preview/index.html` | 可旋转、缩放、切换原版/改装/拆盖、材质、动作进度的本地查看器 |
| `preview_scene.blend` | 主视图灯光与静态展示场景；动画请用 BB/GLB |
| `validation.json` / `browser_validation.json` | 数据检查与实际 WebGL 加载记录 |
| `source_evidence.json` | 原始 Java/PNG SHA256、21 个原部件、保留与替换清单 |

解压后，在本目录运行 `python -m http.server 8000`，浏览器打开 `http://localhost:8000/preview/`。查看器的 Three.js 与许可证随包提供，不依赖外部 CDN。BB 文件可直接用 Blockbench 打开；通用 mesh 工程不等于能直接作为 Minecraft 方块 JSON 加载。

## 改了什么

- 原 Java 21 块完整导出作对照。改装保留其中 14 块的顶点、尺寸、膨胀量及 UV，移除前端炮管外罩和 6 块转管部件。原生产文件没有修改。
- 新箱体前口为 **4–3–4 共十一口**，箱壳有连续倒角和实体厚度。管口有真正的八边形孔、内壁、后隔板及独立封盖；没有用黑色贴图假装深孔。
- 原机匣改作固定的雷达承托，与雷达/光电一起只随方位转动。前端接头、两侧原轴座和箱体随俯仰；底座固定。这样保留静态原件，同时避开机匣俯仰穿入雷达底部的问题。
- 配色沿用原模型白灰面板、深灰支撑和绿色光电。新增表面以少量接缝、扣件和色阶表达，不增加随机斑点。

## 尺度和动作

- BB：16 单位/格；GLB：格。前方 −Z，上方 +Y。原 Java 转换为 `Y_up = 24 − Java_Y`，烘焙静态支撑斜角并修正绕序，没有负缩放。
- 主模型静态包络约 **宽 2 × 高 3.5625 × 深 3.276 格**；原模型同尺度约 2 × 3.5625 × 3.28125 格。底座与雷达未缩放。
- 展示动作 6 秒循环：方位 0°→30°→−30°→0°，俯仰 0°→18°→0°。这些只用于看模型活动，不代表现实机构范围或游戏参数。
- 此次不包含 RAM 导弹单体、发射/拦截逻辑、装填库存或炮台注册；没有替换现有近防炮，也没有部署游戏。

## 来源与权属

基线：`integrate-20261014@032ced36449445789ee67157410c23efd9c41c36`。

原模型：`src/main/java/com/yourname/radaraddon/client/model/CiwsTurretModel.java`，文件注释明确为面包军火库 `Model近防炮`。原材质：`src/main/resources/assets/radaraddon/textures/entities/jin_fang_pao_shi_ti_.png` 及同目录 `jin_fang_pao_shi_ti_fa_guang_.png`。这是一份基于既有模型的改装，不能将原底座、传感器和贴图声称为本会话全新原创。

新增箱体外观参考 [RTX SeaRAM 公开页面](https://www.rtx.com/raytheon/what-we-do/sea/searam-ship-defense-system) 的正面与侧面照片，采用十一口的可辨识排列。参考照片没有放进模型纹理或下载包。本稿是 Minecraft 美术适配，不是实物工程复刻。另一会话的候选模型未作为本稿输入。

## 已验与待验

- 3 套 BB/GLB、原 14 件完整保留、原贴图与 glow 像素相等、十一管口及拆盖状态、UV 范围与非退化面通过检查。
- 181 个动作姿态验证底座固定、承托/传感器不随俯仰、箱体与雷达纵向包络间隙至少约 0.2627 格、接头 AABB 保持接触；5 个动作时刻比较 BB/GLB，最大点误差低于 0.000002 格。检查不是全模型扫掠碰撞或力学计算。
- 浏览器实际加载三套 GLB，检查正常光照、原色与灰模、播放/暂停/复位和循环；另用 Blender 加载主模型渲染。真实侧视发现箱尾共面条纹后，将后隔板收进内轮廓并重新检查。
- 修改原顶点、删除一个管组的两个负例均被检查拒绝。生产 `src/` 与基线相同。
- **Blockbench GUI 往返、Minecraft 接入与实机、用户视觉定稿、独立审查均未完成。** 纯美术任务未编译或部署游戏 jar。

## 仓库内重建

生成脚本：`art/searam_bread_20261105/`，复用仓库 `art/phalanx_20261104/` 的通用网格/纹理/动画工具，不使用其近防炮几何。

```sh
python -m pip install numpy Pillow mapbox-earcut
python art/searam_bread_20261105/make_model.py
python art/searam_bread_20261105/validate.py
python art/searam_bread_20261105/compare_revision.py
blender -b -t 6 --python art/searam_bread_20261105/render_blender.py -- searam_bread /tmp/searam-hero.png
# 在产物目录启动 127.0.0.1:8778 的静态服务器后：
node art/searam_bread_20261105/check_preview.cjs
python art/searam_bread_20261105/package_art.py
```

浏览器检查需要 Node Playwright、Chromium 和 ffmpeg。生成器可选使用 `/tmp/searam-python-deps` 中的任务依赖；正常 Python 环境安装同名包也可。完整源文件的解析仅面向本基线的 CubeListBuilder 格式，不是任意 Java 模型的通用转换器。
