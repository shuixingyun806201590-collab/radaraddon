# 战役节点建筑组与分散火力工事

本目录提供与游戏共用的原版方块建筑资源，以及执行真实Java规划和施工日志得到的3D预览。页面、截图和视频均明确标注**非游戏实机**。

- 新节点采用独立模块组合：12款指挥、营房、维修、仓储、通信、救护、炊事与岗哨资源，体量包含双车库、开放修理棚、L形双层楼、窄长营房、低矮仓堡等。`CampaignVillageClusters`按稳定种子选择5–8栋、2–3个邻近功能小组，改变功能选取、栋数、组型、间距、朝向和轮廓。没有整片共用大平台或完整围墙。
- 每栋建筑独立适应浅坡；相邻建筑之间保留2–6格，功能小组之间保留8–14格的开敞通道。组内支路与组间通道来自真实`CampaignVillages.tick`的成功施工日志，连接到真实道路。浏览器不重排房屋，也不自行补画连接。
- `layouts.json`由生产`CampaignVillageClusters / CampaignVillages / CampaignBatteryLayout`经javac执行导出。每栋记录实际接受的位置、旋转、地板高度和组号；`pathBlocks`、`foundationBlocks`记录实际日志结果。执行边界复用现有生产测试的已加载世界API替身，使用原R3缓坡和路网；这不是Minecraft运行验收。
- 五类节点各有三套固定种子样例。装备保障组A使用worldSeed21：5栋/2组，含双车库、低矮仓堡、L形指挥楼和长营房；B使用worldSeed13：7栋/3组，含开放修理棚、小指挥楼、岗哨、炊事房、通信房和短营房。两组保留实际Java输出的位置，便于比较建筑数量、用途与整体轮廓。
- R3武器根位置、分散朝向、工事和道路样例继续保留。固定阵位在样例中作为已有单位记录；建筑组合使用各自明确记录的种子。`fort_launcher / fort_coastal / fort_sensor / fort_ciws`来自真实`CampaignBatteryLayout.fortificationCells`，保留射界、通道、道路施工带及单位净空。
- `roads.json`仍为真实`RoadPlanner / RoadCenterline`的规划版本7样例。预览读取每个中心线坐标、路面高度和类型，不绘制额外圆环。CIWS、海防发射器、SAM和固定阵列仍复用已有生产模型与坐标转换。
- 道路施工带、每栋建筑周边、实际支路以及单位/工事周边保持导出的`65+floor((x+z)/28)`测试地形；只有保护区以外，通过渐变加入低幅自然起伏作为展示环境。

新资源位于`src/main/resources/data/radaraddon/campaign_structures/clusters/`，每栋入口朝局部`-Z`，`y=0`为地板。v1历史资源、v2整院与R3工事资源完整保留；新建筑组不转换已有存档院区。

## 查看与复现

在仓库根目录运行：

```bash
python tools/ai/build_campaign_clusters.py
python tools/ai/export_campaign_node_demo.py
python tools/ai/prepare_campaign_node_preview.py --client-jar /path/to/minecraft-1.20.1-client.jar
python -m http.server 8796
```

既有R3路网样例需要重导出时，单独运行`python tools/ai/export_campaign_node_roads.py --output art/campaign_nodes/preview/roads.json`。工事源副本由`python tools/ai/build_campaign_fortifications.py`生成。

打开`http://localhost:8796/art/campaign_nodes/preview/`。拖动旋转、滚轮缩放，可切换五类节点、比较另一组合、查看建筑组总览、建筑近景、道路武器全景及工事近景。主镜头沿共享通道端部斜俯取景；同一节点类型的A/B/C保持相同角度和相机距离，直接比较真实体量。近景分别展示双车库开口、覆土库入口和另一排勤务建筑的雷达罩、门窗及支路。

原版blockstate/model/texture从本机客户端jar临时提取到`_minecraft/`，该目录被忽略，**不随mod或源码提交Minecraft素材包**。

```bash
node art/campaign_nodes/preview/capture.cjs --first
node art/campaign_nodes/preview/capture.cjs --all
node art/campaign_nodes/preview/video.cjs
ffmpeg -y -framerate 12 -i art/campaign_nodes/preview/frames/%04d.png -c:v libx264 -pix_fmt yuv420p -crf 20 -movflags +faststart art/campaign_nodes/preview/tour.mp4
```

需要Python3、JDK17、Gson/Brigadier、Node.js/Playwright/Chromium和ffmpeg。依赖默认从`GRADLE_USER_HOME`下查找，也可用`--classpath`或`VILLAGE_TEST_CLASSPATH`指定。浏览器脚本支持`PREVIEW_URL`与`CHROMIUM_PATH`。

`--first`先输出同类型A/B两张图供审阅。完整捕获输出10张1600×1000截图：五类`*_0.png`，`depot_1.png`对比图，`depot_street.png`、`depot_variant_detail.png`建筑近景，`pac_context.png`道路武器全景和`fortification_close.png`工事细节。`tour.mp4`为1280×800、12秒6镜头，先比较同类型两套组合，再展示道路武器与指挥建筑。

`validation.json`记录15组合载入、建筑差异、材质和地形保护检查。导出时逐格核对每栋JSON在实际施工世界中的结果，并保存生成输入哈希；截图/视频先拒绝陈旧导出。输入SHA256递归覆盖新模块、旧资源、真实布局、支路、道路、生产类、导出脚本及浏览器代码；截图和视频必须使用相同输入。原版包与`frames/`不提交。这些离线证据不替代游戏中的摆放、碰撞、通行、存读档和玩家破坏保护验收。

本轮最终审计：测试文件恢复35000读取上限后，STUB源码逐字节一致，15场景的完整布局与施工结果也一致；10张最终截图已实际重新捕获。视频保留经逐帧视锥及12格阴影余量核对的120帧，仅重拍修复可选朝向字段后受影响的PAC全景24帧，再编码为12秒。`validation.json`明确记录保留/重拍范围及输入哈希更新，没有将整段标为重新录制。
