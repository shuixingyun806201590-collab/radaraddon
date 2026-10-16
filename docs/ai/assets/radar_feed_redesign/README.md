# 雷达馈源外观重做

按用户提供的网状反射面雷达照片取深色工业造型，保留本模组馈源独立方块的用法。重做馈源本体，未把整面雷达反射面或长支撑臂烘焙进馈源方块。

新版包括内凹矩形喇叭口、带厚度口沿、分层收口内壁、短颈外壳、背部法兰、螺栓、底部支架和铭牌。共 61 个方块模型元素；原版为 2 个实心元素。材质为不透明深灰蓝金属，未添加动态渲染器、每帧扫描或实体。

## 尺寸与兼容

原版和新版安装边界相同：模型单位 `[3,3,-7]` 至 `[13,13,16]`，即宽/高 0.625 格、总长 1.4375 格。前端为北向 -Z，口轴经过 X=8、Y=8；后法兰止于 Z=16。保留既有六向 blockstate、注册 ID、方块碰撞、交互与雷达参数。外形朝向不改变雷达辐射朝向；既有世界中的方块无需重放。

喇叭口是真实空腔，中心到深处背板前没有封口立方体。没有给内凹部件设置错误的邻接剔除方向。局部关闭 AO，避免内壁产生过重黑影；仍保留各面的正常明暗。破坏粒子继续使用已有完整不透明 shaft 贴图，避免从稀疏 UV 图集采到透明区域。

物品使用独立显示变换，提高物品栏辨识度；游戏实际大小未放大。反射面、轴承、组装与服务端功能均未改动。

## 直接看效果

`Radar_Feed_Redesign_MC1.20.1.zip` 是 Minecraft 1.20.1 客户端外观资源包（pack_format 15），需要当前 radaraddon。放入整合包 `resourcepacks`，在“选项 → 资源包”启用并放到高优先级。资源重载后现有馈源和物品图标会使用新版。禁用该包即可回到 jar 自带模型。

相同资源包已复制到海猴、TAOV2 Sea Power、2.3c 的 resourcepacks，三份 SHA256 一致，记录在 `resourcepack-install.json`。游戏正在运行，未修改 options.txt，也未替换 mod jar；需要在游戏里手动启用。专用服务器不需要该客户端外观包；其他玩家各自启用才能看到新版。

源码中的 `models/block/radar_feed.json`、`models/item/radar_feed.json`、`blockbench/radar_feed.json` 和可编辑 bbmodel 已同步更新，新增 `textures/block/radar_feed_v2.png`。未来合入正式游戏包后可移除外置覆盖包，避免后续模型更新被旧资源包遮盖。

## 可编辑资产与检查

同目录有 `radar_feed_v2.bbmodel`（内嵌贴图）、PNG、OBJ/MTL、`comparison.png`、`preview.png` 与验证记录。Blockbench 为 Java Block 格式；所有元素保持原生方块 JSON 可用的坐标。旧版对照从基线 b738dde 直接读取原始模型和贴图，按相同视角/比例渲染。

复现：`python -X utf8 tools/ai/build_radar_feed_model.py`，需要 Pillow/NumPy。脚本同时更新正式资源、可编辑源和资源包。

已检查：正体积、UV 不透明覆盖、模型边界、前口空腔、六向 blockstate 不变、源码/编辑源/资源包一致性和 ZIP CRC。已查看真实几何新旧对照；尚未在 Minecraft 或 Blockbench GUI 中实际查看，不能把离线渲染当作游戏验收。参考照片只用于外形方向，不随资产重新发布。
