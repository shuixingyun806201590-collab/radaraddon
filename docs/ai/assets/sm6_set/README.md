# SM-6 标准 6 与 Mk 41 模型套件

这是可编辑的 Minecraft 美术资产，延续本项目导弹的立方体造型与像素材质。外形包含尖头整流罩、四条长边条翼、四片尾翼、较粗助推段、分离接口、喷口与黄/棕识别环。配套选择 2×4 八单元 Mk 41 风格垂发，附独立弹筒、单元和浅甲板展示版。

## 内容

- `sm6_launch`：完整发射外形，助推器独立分组；附助推器分离展示动画。
- `sm6_flight`：移除助推器后的外形，独立居中。
- `sm6_booster`：独立助推器。
- `sm6_stowed`：收纳展示外形。翼面收拢尺度为美术近似，未声称真实折叠机构，也未制作翼面展开动画。
- `sm6_canister`：配套弹筒外观近似，独立铰链盖。
- `mk41_single`：单元展示件；不是对真实独立武器系统的命名。
- `mk41_eight`：完整八单元模块，八盖可独立控制。
- `mk41_deck`：浅甲板展示版，保留八盖及中央排气外观。

每套包含内嵌贴图的 `.bbmodel`、512×512 PNG、OBJ/MTL、Java 模型候选及验证报告。带动画的文件另存为 `_animated.bbmodel`（Blockbench 通用自由模型格式）；静态文件保留实体模型格式。Java 文件仅放在文档资产目录，尚未注册进游戏。

## 比例与尺寸

原始模型 16 单位 = 1 格；建议 1 格 = 1 米、游戏模型缩放 1.0。完整 SM-6 长约 6.55 格，翼尖宽/高各 1.08 格。主弹体直径取 0.343 格、助推段主体直径取 0.533 格，外凸条带最大约 0.555 格；后两项及细节比例为本次建模取值。

模型实际外包围（长/宽/高按摆放方向理解）见各目录 `validation.json` 的 XYZ 米值：弹体鼻端沿 Y，因此完整弹为 X 1.08 × Y 6.5501 × Z 1.08。完整 Mk 41 为 X 3.4563 × Y 7.6656 × Z 2.5963；主体高 7.6，余量来自舱盖把手。弹筒为 0.825 × 7.1656 × 0.825。Mk 41 横向尺寸、单元间隔和弹筒外形是美术近似，不是官方工程尺寸。

## 动画、坐标与接入

Blockbench/OBJ 的弹头指向 +Y；Java 已反射为 -Y，不要再次负缩放。导弹居中；发射器底面为 Y=0，部署时完整垂发主体应埋入甲板，舱口位于主体顶端。浅甲板版只用于独立展示。

`hatch_1` 至 `hatch_8` 分别绕外沿铰链转动，盖子始终连接箱体。每个开/关动画长 1.2 秒、25 个采样关键帧，角度 105°；这些是游戏展示参数。编号先取 Z 负侧，从 X 负到正为 1–4，再取 Z 正侧为 5–8。Java 候选提供 `setHatchOpen(cell, amount)`，cell 从 1 开始，amount 为 0–1，调用者决定平滑时间。动画文件与 Java 铰链位移补偿已作 248 次数学一致性校验。

助推器分离动画是编辑器中的位置轨迹，不能直接宣称具备游戏碰撞、重力或落地效果。配套尚未接入红石、装填、CBC、方块碰撞或网络同步；弹筒目前为空筒资产，未附整弹出筒动画。不要用播放展示动画代替服务端发射逻辑。

接入时沿用项目已修正的渲染坐标约定与不透明材质，翼面有实际厚度。物品栏需单独设显示缩放，碰撞尺寸与渲染尺度分别设置。八单元模型不是一个已实现的多方块结构；完整主体可见不代表碰撞已覆盖。未改变现有武器性能、注册 ID 或已安装 jar。

## 公开外形参考

- [美国海军 Standard Missile 资料](https://www.navy.mil/DesktopModules/ArticleCS/Print.aspx?Article=2169011&ModuleId=724&PortalId=1)：SM-6 Block I 的公开长度约 21 英尺 6 英寸，翼展约 3 英尺 6 英寸（网页给约 1.08 米）；本模型取 6.55 米及 1.08 米。
- [RTX SM-6 页面](https://www.rtx.com/raytheon/what-we-do/sea/sm-6-missile)：系列识别与公开外形参考。本资产采用常见带粗助推段外形，不代表全部批次完全相同。
- [Lockheed Martin Mk 41 产品卡](https://www.lockheedmartin.com/content/dam/lockheed-martin/rms/documents/naval-launchers-and-munitions/MK41_VLS_Vertical_Launching_System_Product%20Card_8.5x11_042419.pdf)：标准模块八单元，strike 长度 7.6 米。配套外壳、面板和弹筒细节为 Minecraft 风格重建。

参考照片不随资产重新分发。模型没有复制导弹内部结构或工作参数。

## 验证与复现

运行 `python -X utf8 tools/ai/build_sm6_set.py`，依赖 Pillow/NumPy。复用本项目几何、UV 和 Java/OBJ 导出器。生成器检查正体积、层级、唯一 UUID、完整不透明 UV、内嵌贴图、OBJ 顶点、Java 反射坐标、动画目标和铰链一致性；结果见 `manifest.json`。

`overview.png`、`hatch_states.png` 和 `hatch_cycle.gif` 均由实际导出几何/材质离线渲染。GIF 固定镜头，避免每帧重新取景造成缩放。已人工查看静态预览；Blockbench GUI 导入、Java 编译、Minecraft 实机、光影和物理表现尚未验证。ZIP 是美术套件，不是可安装 mod。

当前游戏接入工作见 [舰载武器接入卡](../../tasks/2026-10-16-naval-weapons-integration.md)，分支 `feat/naval-weapons-integration`。下文原“仅美术”状态属于初始资产阶段；本轮完整游戏包另行封存，不使用原美术分支候选覆盖整合包。
