# 战役节点建筑 · 紧凑军事院区

这是可实际放置的原版方块建筑及同资源3D演示，页面和截图明确标注并非游戏实机截图。结构资源在 `src/main/resources/data/radaraddon/campaign_structures/`：9款军事建筑模块，以及防空、维修补给、战区、雷达、海防5类×3变体的完整院区。

- 建筑采用灰/砂色混凝土、平顶、窄窗、少量军绿门板、屋顶通风设备、通信杆及雷达罩。房屋靠近布置，共用硬化场坪和内部通道；完整围栏、7格宽主门和门岗形成一个整体。
- 每个整院为39×14×37格，入口 `[19,0,0]` 朝局部 `-Z`，`y=0` 是地板。`buildings` 元数据记录组成建筑、旋转及实际入口，几何仍全部来自 `blocks`。无库存箱子、战利品表或额外武器副本。
- `build_campaign_nodes.py` 生成9个模块和15个整院。旧版已生成站点的历史模板由运行时兼容目录保存，新版不会用新外观接着覆盖旧半成品。
- `export_campaign_node_demo.py` **javac执行真实 CampaignVillageLayout**，导出5类×3组生产摆位。新版每节点放一个完整院区，在节点一侧约78格处整体朝向公路，不再把房屋散布在环路四周。
- 预览直接读取完整院区JSON；主门前呈现5格宽圆石车辆通道和随地形起伏的台阶。自然地形、道路为场景示意，实际选址与接路由游戏运行时决定。场景中没有装饰花园或树木。
- “公路与火力区”镜头展示现有 `patriot_launcher_pac2/pac3_mse` Sam模型及 `custom/fixed_array/patriot_*` 雷达模型，按 `CampaignRuntime.createComponents` 的初始根位偏移摆放。武器仍在院外原节点中心，院区建筑不生成或复制它们。

## 查看与复现

在仓库根目录运行：

```bash
python tools/ai/build_campaign_nodes.py
python tools/ai/export_campaign_node_demo.py
python tools/ai/prepare_campaign_node_preview.py --client-jar /path/to/minecraft-1.20.1-client.jar
python -m http.server 8796
```

打开 `http://localhost:8796/art/campaign_nodes/preview/`：拖动旋转、滚轮缩放；5类院区、每类3种组合；可选择院区总览、主门近景、公路与火力区、连续环绕。

预览读取原版1.20.1的blockstate/model/texture，素材从本机客户端jar临时提取到 `_minecraft/`。该目录被忽略，**不随mod或源码提交Minecraft素材包**。最终验收截图必须无材质回退。

```bash
node art/campaign_nodes/preview/capture.cjs --all
node art/campaign_nodes/preview/video.cjs
ffmpeg -y -framerate 12 -i art/campaign_nodes/preview/frames/%04d.png -c:v libx264 -pix_fmt yuv420p -crf 20 -movflags +faststart art/campaign_nodes/preview/tour.mp4
```

需要 Python 3、Java 17（可用 `JAVA_HOME` 指定）、Node.js/Playwright/Chromium，视频合成还需ffmpeg。浏览器脚本支持 `PREVIEW_URL` 与 `CHROMIUM_PATH`。

截图：`pac_0.png`、`depot_0.png`、`strike_0.png`、`radar_0.png`、`coastal_0.png`；维修站主门近景为 `depot_street.png`，院外武器/道路关系为 `pac_context.png`。`tour.mp4` 为12秒、6个镜头的同资源渲染，包含主门近景及院外道路/火力区全景。`validation.json` 记录浏览器加载检查，不替代实机摆放、碰撞、存档和玩家破坏保护验收。
