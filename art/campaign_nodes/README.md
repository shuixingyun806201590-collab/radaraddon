# 战役节点建筑 · 村落式驻地

本目录是可放进游戏的原版方块建筑和同资源3D演示，不是概念画或游戏截图。游戏结构在 `src/main/resources/data/radaraddon/campaign_structures/`，9款：指挥所、长屋营房、双开间维修站、开放货台、瞭望塔、救护屋、路口岗亭、通信小屋、炊事房。

- 石砖/圆石小基础、原木骨架、不同坡屋顶、窗与门廊；室内工作台、座椅、床铺造型、货架。没有箱子/桶库存、战利品表或空刷奖励。
- 尺寸及入口见 `catalog.json`；全部入口朝局部 -Z，y=0为地板。JSON 内包含空气体积来表示建筑内部，放置器必须先保护性检查，不能无条件清空世界。
- `build_campaign_nodes.py` 生成9份结构资源；`export_campaign_node_demo.py` **javac执行真实 CampaignVillageLayout**，导出5种节点×3种布局。预览不另造一套建筑布局；旋转朝节点道路，在游戏里还要服从实际路面、地块和玩家建筑检查。
- 门前支路按运行时的三格宽圆石、逐格降高和圆石楼梯方向呈现；连接地形仍为演示地形。
- 预览环路、自然台阶、树与场景照明是演示环境；游戏中由现有RD3路网及节点放置器决定，并非保存一个整块平地预制村庄。
- 防空阵地中心叠加现有 `patriot_launcher_pac2/pac3_mse` Sam模型与 `custom/fixed_array/patriot_*` 雷达模型，按 `CampaignRuntime.createComponents` 的初始根位偏移摆放，用于展示建筑与既有武器的尺度关系。建筑本身不生成或复制武器。

## 看3D与复现

在仓库根目录：

```bash
python tools/ai/build_campaign_nodes.py
python tools/ai/export_campaign_node_demo.py
python tools/ai/prepare_campaign_node_preview.py --client-jar /path/to/minecraft-1.20.1-client.jar
python -m http.server 8796
```

打开 `http://localhost:8796/art/campaign_nodes/preview/`：拖动旋转、滚轮缩放；5类驻地、每类3组布局、鸟瞰/路口视角/环绕。

预览读取原版1.20.1的blockstate/model/texture，纹理从本机合法客户端jar临时提取到 `_minecraft/`，该目录被忽略，**不随mod或源码提交Minecraft素材包**。没有本机纹理时页面可回退为配色模型，不能把回退截图当最终材质验收。

`node art/campaign_nodes/preview/capture.cjs`：5张鸟瞰、1张工坊近景、浏览器错误/材质加载统计。
`node art/campaign_nodes/preview/video.cjs`：生成6镜头共144帧；然后在仓库根运行：

```bash
ffmpeg -y -framerate 12 -i art/campaign_nodes/preview/frames/%04d.png -c:v libx264 -pix_fmt yuv420p -crf 20 -movflags +faststart art/campaign_nodes/preview/tour.mp4
```

需要 Python 3、Java 17（可用 `JAVA_HOME` 指定）、Node.js/Playwright/Chromium，视频合成还需ffmpeg。

输出在 `preview/`：`pac_0.png`、`depot_0.png`、`depot_street.png`、`strike_0.png`、`radar_0.png`、`coastal_0.png`、`tour.mp4`；几何源同游戏JSON。实机摆放、碰撞、玩家破坏后不重刷、专服存读档仍需游戏验收。
