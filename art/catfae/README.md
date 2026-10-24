# CATFAE-inspired pixel launcher

原创 MC 风格独立排雷发射模块；取材于 AAVP7 搭载 CATFAE 的概念，并非原车或真实装备的工程复刻。

- 21 发、6 排交错短筒；八角轮廓、筒内壁、空筒底、连续横梁、支架与底座。
- 自绘 128×128 像素图集，大面约 16 px/格；面板接缝、识别带采用贴图。
- `models/catfae/model.glb`：内嵌纹理，可编辑导入。
- `models/catfae/model.bbmodel`：自由网格工程，含单发、连续发射动画。
- `preview/`：单发、连续发射、慢放、时间轴、空筒、灰模和特效演示。
- `screenshots/`、`validation.json`：浏览器截图与本轮检查。

从本目录运行本机 HTTP 服务，打开 `/preview/`。本轮地址：<http://127.0.0.1:8787/preview/?rev=catfae-1>。

## 来源和改编边界

系统名称与 AAVP7 载车线索由 [DVIDS 官方 CATFAE 试验影像说明](https://www.dvidshub.net/video/758452/catfae-test-support) 核对；[National Guard 同源页面](https://www.nationalguard.mil/Resources/Videos/videoid/758452/) 也可检索。影像本体在本机读取被拒绝，未声称已逐帧核对实物。

发射模块支撑、尺寸、间距、出筒顺序、时间和轨迹均为游戏展示设计。六排交错短筒是外观改编，并非已验证的真实装备安装尺寸。没有导入第三方模型；未实现真实发射、散布、燃料或起爆计算。

模组特效 PNG/OGG 原样沿用上一轮 UR77 资源，来源与 SHA256 见 `preview/fx/sources.json`；每个特效帧都以正方形绘制，无拉伸。Three.js 文件保留原 MIT 许可证。

## 已验与未验

浏览器：模型加载、单发/连续发射、倒放复位、有限坐标、特效不拉伸、最终消散、三次循环资源计数稳定通过。静态几何 4,872 三角形、23 个网格。此数字和资源计数不代表 Minecraft 性能实测。

Minecraft、Blockbench 往返、伤害、碰撞与网络：未实现/未验证。美术交付分支 `art/catfae-20261025`；本轮未打包、未部署。
