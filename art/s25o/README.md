# S-25-O 重型航空火箭弹与 O-25 发射筒

用户已确认型号为 **S-25-O / С-25-О**。本包包含原创游戏外观模型、单管发射筒、原模组挂架组合、收拢与展开状态，以及四片尾翼的收放演示。

![S-25-O 与配套挂载](previews/overview.jpg)

## 资产

| 文件前缀 | 内容 | 坐标 |
| --- | --- | --- |
| `s25o_flight` | 展开尾翼的火箭弹 | 弹体中心附近原点，弹头 -X |
| `s25o_folded` | 向后收拢尾翼的火箭弹 | 同上 |
| `o25_launcher` | 独立中空 O-25 发射筒 | 与火箭弹共用原点和轴向 |
| `s25o_mounted` | 原挂架＋发射筒＋收拢火箭弹 | Minecraft 北向 -Z，方块角点原点 |
| `o25_mounted_empty` | 原挂架＋空发射筒 | 同上 |

以上均提供 BBModel、GLB、OBJ/MTL。`s25o_system.blend` 为含全部分组和打包贴图的完整工程，默认显示独立火箭弹，载具部分隐藏，便于播放尾翼收放；通过 Outliner 恢复 `O25_LAUNCHER` 与 `ORIGINAL_MOD_RACK` 下的网格可编辑组合。

`s25o_deploy.glb` 含 `tail_deploy` 动画，四个翼根各自旋转。0.6 秒为美术演示时长，不是实物时序或飞行仿真。BBModel 为两个静态可编辑姿态，**不含该动画**。

Blockbench 使用 Free Mesh；不可以直接当 Minecraft 方块 JSON。新贴图 512×512，原挂架贴图 64×64，均内嵌 BBModel。OBJ 需要与 MTL 和两张 PNG 保持相对路径。

## 查看与重建

运行 `python serve.py`，打开 http://localhost:8789/preview.html 。查看器可切换五种状态、旋转缩放、侧面/尾部、线框，并拖动滑块观察尾翼收放。所需 Three.js 文件随包提供。

1. `python make_texture.py`
2. `blender -b -t 6 -P build.py`
3. 本地预览运行后执行 `python check_browser.py`；联网执行 `python check_blockbench.py`。

验证记录在 `validation.json`、`browser_validation.json`、`blockbench_validation.json`、`package_validation.json`。

## 比例与挂载

参考外观比例：展开包络长约 3.76、弹体直径 0.266、头部最大直径 0.420、翼展 1.17 模型单位。折叠翼向后延伸后，本资产长约 3.99；O-25 外形、局部接缝、翼根与连接件是为游戏表现拟合的外观，不代表实物测绘数据。

沿用项目 16 BB 单位对应 1 模型单位。Blender 弹头 -X、+Z 向上；独立 GLB/BB 弹头 -X、+Y 向上。已组合的 `*_mounted*` 文件直接使用 Minecraft 北向坐标，**不要再次增加半格偏移**。

`mount_contract.json` 记录转换、原挂架锚点、四朝向、筒内收拢包络和挂点接触。原 `gua_jia_` 挂架的 21 个元素、UV 和贴图来自仓库，保持原尺寸。三个输入文件的 Git blob 哈希记录在 `source_manifest.json`。

## 外观依据与边界

- [S-25 外形照片与型号对照](https://weaponsystems.net/system/734-S-25)：区分 O 型鼓形方格外壳与 OF/OFM 头部，参考展品正侧视、折叠状态、尾部四片翼及四个外部出口。
- [S-25-O 展品照片出处](https://commons.wikimedia.org/wiki/File:S-25_rocket.jpg)：外部轮廓参考；本模型未采用展品红色标记涂装。
- 对照照片包含 VargaA 和 Vitaly V. Kuzmin 的拍摄作品。照片只用于目视核对，不作为贴图或网格输入，原图不随本包再分发。

仅美术资产交付：未新增 Java 注册、弹药数值、碰撞、发射逻辑或伤害；未构建部署游戏包，未进入 Minecraft 实测。保留既有 ID、协议及存档。尾翼轨迹是外观动画，不代表真实机构认证。

源码参考基线 `build/latest-package-20261020@a7415bd3f957b26e330e34e875d99f036bd0231d`；交付分支 `art/s25o-model-20261023`。
