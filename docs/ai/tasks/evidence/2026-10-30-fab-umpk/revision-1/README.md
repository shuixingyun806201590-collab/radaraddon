# 低速短射程 / 套件材质返修

基线 `feat/fab-umpk@790150fd`；候选为本目录所在提交。JDK17 / Python3.12 / Pillow。复跑命令沿用上级证据README的 `test_fab_umpk.py --render-classpath ... --report ...`。

- [生产测试报告](revision-final.json)：退出0，99291次断言（包含逐tick门）、88资产门、8实际PNG/UV材质门、13个变异全杀；16帧真实SamNode/Forge PoseStack离线顶点对照通过。新增两型×8速度×GPS/无点共32场景，实际Y500→Y64、初始垂直速度-0.32、水平速度=飞机速度/20+0.12。
- 旧模型/贴图、原弹UV、旧三型生产轨迹仍逐位相同；套件只改大面UV，PNG未改。材质门沿实际三角形UV取样颜色，旧的单色取样会失败。资源转换脚本依旧可重跑。
- [材质对照](material-comparison.png)：左为790150fd资源，右为本次资源；WebGL用实际Sam模型顶点/UV和PNG绘制展开姿态，两侧光照一致。PNG像素未编辑、模型几何未改；可见翼面/背梁沿用原图的干净接缝和像素边缘。此为资源预览，不是Minecraft内截图。
- [编译报告](revision-compile.json)：临时真实Forge类路径（132个jar的上级清单）+本仓库sourcepath，显式编译本次唯一修改的Java类UmpkGlideMath。基线源码由`git show 790150fd:<路径>`取得；两边`javac --release 17 -encoding UTF-8 -proc:none -implicit:none`均退出0。没有整包reobfJar/sealCores或部署结论。
- [回归报告](regressions.json)：23项中16过、7项旧失败；逐项重跑698a09f9基线并归一化路径核对错误签名完全相同。所有原始日志以gzip保留。

本轮只推功能分支，部署由整合会话负责；实机验收见测试名单G7。用户当次投放速度尚未确认，因此这里只把245–278格称为低速离线复现，不将其当作用户环境根因已确认。
