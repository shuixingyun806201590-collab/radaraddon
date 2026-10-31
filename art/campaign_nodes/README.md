# 战役节点建筑与分散火力工事

本目录提供可放进游戏的原版方块建筑、同源工事与3D演示，页面和截图明确标注并非游戏实机截图。

- 集中院区保持39×14×37格：平顶灰/砂色建筑、军绿门板、屋顶通风设备与雷达罩、共享硬化场坪、完整围栏和7格宽主门。9个建筑模块组合成5类×3种院区，不把房屋拆散到各武器旁。
- 外围单位采用 `CampaignBatteryLayout` 的确定性分散选点。`layouts.json` 记录生产种子、单位根坐标、实际地形评分选择的朝向、占用半径和院区选址候选；单位既有基础保留，新增土基和低矮灰色护墙。没有仅在预览中添加的碎石坪。
- `fort_launcher / fort_coastal / fort_sensor / fort_ciws` 四个方块模板由 **javac执行真实 `CampaignBatteryLayout.fortificationCells`** 导出，与运行时同源；前方半平面和后方通道保留开口。预览按真实根位置旋转，遵守 `CampaignFortifications` 的坡度、单位净空与道路施工带避让，遇到较高地面会保留缺口。
- `roads.json` 来自真实 `RoadPlanner / RoadCenterline`，使用固定占用组件的生产样例。预览读取每个中心线坐标、路面高度与类型，省略不建设的GAP/APRON，只裁切超出画面的路段，不另画圆环。入口支路遵循已有车辆接路规则。
- 武器使用原有Sam模型与固定阵列模型；CIWS及海防发射器直接解析生产 `CiwsTurretModel.java / ModelP800TwinLauncher.java` 的方块、层级和UV，应用现有渲染坐标转换。COMMAND/SUPPLY/ENGINEER显示其真实注册方块。
- 部署区地形严格保持导出的测试斜坡 `65+floor((x+z)/28)`：道路及施工带、单位与工事半径14格、院区外围11格及入口支路均保持不变。只在这些保护区之外，通过10格渐变加入低幅地形起伏作为展示环境。

资源在 `src/main/resources/data/radaraddon/campaign_structures/`。院区入口朝局部 `-Z`，`y=0`为地板；工事使用独立 `anchor` 对齐武器根的地面投影，不能套用院区入口作为工事原点。旧版已生成院区的历史资源由运行时兼容目录保存。

## 查看与复现

仓库根目录运行：

```bash
python tools/ai/build_campaign_nodes.py
python tools/ai/build_campaign_fortifications.py
python tools/ai/export_campaign_node_roads.py --output art/campaign_nodes/preview/roads.json
python tools/ai/export_campaign_node_demo.py
python tools/ai/prepare_campaign_node_preview.py --client-jar /path/to/minecraft-1.20.1-client.jar
python -m http.server 8796
```

打开 `http://localhost:8796/art/campaign_nodes/preview/`：拖动旋转、滚轮缩放；可选5类院区×3种组合、院区总览、主门近景、疏散全景、工事近景、连续环绕。

原版blockstate/model/texture从本机客户端jar临时提取到 `_minecraft/`，该目录被忽略，**不随mod或源码提交Minecraft素材包**。

```bash
node art/campaign_nodes/preview/capture.cjs --all
node art/campaign_nodes/preview/video.cjs
ffmpeg -y -framerate 12 -i art/campaign_nodes/preview/frames/%04d.png -c:v libx264 -pix_fmt yuv420p -crf 20 -movflags +faststart art/campaign_nodes/preview/tour.mp4
```

需要Python 3、Java 17、Node.js/Playwright/Chromium；视频合成另需ffmpeg。浏览器脚本支持 `PREVIEW_URL` 与 `CHROMIUM_PATH`。截图/视频前后比较结构、工事、布局、道路、生产源码和导出脚本的SHA256；源文件改变会拒绝把结果标记为通过。

输出8张1600×1000截图：`pac_0.png`、`depot_0.png`、`strike_0.png`、`radar_0.png`、`coastal_0.png`、`depot_street.png`、`pac_context.png`、`fortification_close.png`；`tour.mp4`为12秒6镜头。`validation.json`记录15组合加载、材质、地形保护与输入哈希检查；这不替代游戏内的摆放、碰撞、存档和玩家破坏保护验收。
