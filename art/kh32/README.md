# Kh-32 · radaraddon 游戏外观模型

![Kh-32 与原模组挂架](mount/previews/overview.jpg)

原创低多边形弹体、256×256 少色像素贴图，以及与 radaraddon 原挂架对齐的组合。按用户要求采用白色涂装，保留短深色尖头罩、大后掠主翼、上下尾翼；接缝和检修盖为浅灰，识别文字为深灰。网格由本目录脚本生成，没有下载或转换第三方模型。

## 使用

- `kh32.bbmodel`：独立弹体，Blockbench Free Model，贴图内嵌。
- `kh32.blend`、`kh32.glb`、`kh32.obj/.mtl`：Blender 源文件及通用交换格式。
- `mount/kh32_mounted.bbmodel/.blend/.glb/.obj/.mtl`：原挂架与 Kh-32 组合。
- `mount/mod_rack_empty.bbmodel/.glb/.obj/.mtl`：同一挂架的空载状态。
- `kh32_atlas.png`：原创白色弹体贴图；`mount/gua_jia_.png` 为项目原挂架贴图。
- 运行 `python serve.py`，打开 <http://localhost:8783/preview.html>，可切换组合、空架和弹体，旋转、缩放、切换视角及线框。ZIP 包含离线 Three.js；GitHub 源码首次启动会下载固定 r170 依赖。

独立弹体在 Blender 中朝 -X，+Z 向上；独立 GLB/BBModel 朝 -X，+Y 向上。组合 GLB 使用 Minecraft X/Y/Z，原点位于方块角点，弹头默认朝北 -Z。Blockbench 每游戏单位对应 16 编辑单位。

## 原挂架对位

挂架由原 `gua_jia_.json` 的全部 21 个元素重建，保留几何尺寸、元素旋转和 UV，原贴图逐字节保留。弹体使用 7.2 游戏单位的美术长度、0.30 的弹身半径；这是游戏比例，不是核准实物尺寸。

弹身中心高度 0.2375，导轨底面 0.5625，弹身与导轨间隙 0.025，顶部浅整流条间隙 0.010。两处挂点各有 0.004 的有意嵌入。四个朝向坐标与 `FleetLaunchGeometry` 的变换约定一致，详见 `mount/mount_contract.json`。

尾翼采用静态展开展示状态，没有折叠、离架或飞行动画。原挂架的共面重叠方块会在 Cycles 中产生自阴影瑕疵，因此摄影棚关闭挂架阴影射线；导出几何保持原样。

## 外形依据与推定

1. [H. I. Sutton：Kh-22 / Kh-32 外观辨识，2022-02-17](https://www.hisutton.com/Russia-Med-BACKFIRE-Kh-32.html)。实际查看作者配图中的两款挂载照片，采用其所指出的较短头罩特征；不引用其中性能数字。
2. [Tu-22M3 挂载红色弹体的公开照片](https://techno.bigmir.net/technology/7415977-chto-znachit-kassetnaya-boegolovka-na-raketakh-kh-32-okkupantov-analiz-analitikov)。实际查看照片，只用于配色与整体轮廓；转载页对型号和日期的说明没有作为独立认证。
3. 查阅了 Wikimedia 的 Kh-22 照片说明页以排除混用，未将其认定为 Kh-32 的实物证明；原图直取返回 403，未计为目视证据。

所有照片仅作目视参考，不作为贴图、不随包分发。白色涂装是用户指定的美术配色，未据此认定某批次实物。翼面比例、隐藏表面、接缝、喷口浅腔、挂点和文字标记是美术简化。当前交付是 Kh-32 外观游戏资产，不声称逐项精确复刻某批次实物。

## 生成与验证

独立弹体：47 个网格、5 个分组、988 个顶点、1,750 个三角面。原挂架组合：68 个网格、2,002 个三角面。已在 Blockbench Web 实际导入弹体与组合，并在 Three.js 中实际加载三种状态，页面无异常。

执行顺序：

```sh
python make_texture.py
blender -b -t 6 -P build.py
blender -b -t 6 -P build_mount.py
python serve.py
```

Blender 生成脚本输出 `validation.json` 和 `mount/mount_validation.json`。浏览器检查脚本 `check_browser.py`、`check_mount_browser.py` 需要 Python Playwright 与 `/usr/bin/chromium`，在本地服务启动后运行；结果见两份 `browser_validation.json`。

白色修订另检查了三个 BBModel 的内嵌贴图，以及弹体和组合 GLB 中的贴图像素，均与当前白色贴图一致；见 `white_livery_validation.json`。

**本轮只交付美术资产。没有新增 Kh-32 游戏注册、Java 渲染路径或武器行为，未构建 jar、未部署、未做 Minecraft 实机验证。** BBModel 是通用 Free mesh，不能直接当作原版方块 JSON 或 Java ModelPart 使用。后续接入应按坐标文件处理中心原点，不能用负缩放或随意旋转来修补朝向。

源挂架与坐标依据快照见 `mount/source/`，基线为 `art/kh35u-model-20261020@7bd3c99b6e25e5e777a7517b8ef14d06296b79f8`。Three.js 许可见 `THIRD_PARTY_LICENSE.txt`。
