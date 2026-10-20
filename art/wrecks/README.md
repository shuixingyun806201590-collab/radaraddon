# 三车击毁美术与药架殉爆预览

原创完好模型的残骸变体，保留像素材质。没有使用下载模型的网格。

- `models/tor_wreck/`：烧蚀弹舱、掀开的大盖板、折倒搜索雷达、变形侧壁。
- `models/gepard_wreck/`：折倒雷达、歪斜炮臂、折弯炮管、散落部件。
- `models/t72_cookoff/`：车体和炮塔分组；`cookoff` 动画包含抛起、翻转、触地和停稳。
- `models/t72_wreck/`：同一动画末态的静态残骸，敞开座圈、内舱和分离炮塔。

每项提供 GLB、glTF/bin、Blockbench 网格工程、像素色板。Blockbench 格式为 Free；不是可直接放进 Minecraft 的 GeckoLib 方块模型。

## 观看

运行 `python prepare_preview.py --port 8781`，打开 <http://127.0.0.1:8781/preview/>。
可选择三辆车、完好对照、静态残骸或殉爆过程。声音需勾选“播放原音效”，然后重播。

T-72 在 0.8 秒开始抛起，3.6 秒首次触地，5.3 秒停稳。炮塔使用预制动画，包含整个炮塔与炮管的平地防穿透；不是适应任意游戏地形的刚体模拟。
药架阶段持续到约 60 秒，末批粒子自然淡出，65 秒只保留残骸。重播会恢复完好模型。

## 现成药架效果

复用本模组移植的面包药架 54 张序列贴图、药架连爆和远爆音效。源码中的 `missile_explode` 音频为空，预览从用户提供的面包 2.6.0 jar 中取同名声音事件引用的原音频；没有修改源码资源。

`fx/manifest.json` 记录文件校验值、声音来源和原流程时序。浏览器粒子的数量、运动及大小经过展示适配，不能代表 Minecraft 中完全相同的运行效果。

**当前交付为美术资产和预览。三辆车尚无对应游戏实体及死亡事件入口，未接入游戏死亡事件，未打包或替换 mod。** 接口约定见 [INTEGRATION.md](INTEGRATION.md)。

## 验证与重建

四份工程已实际导入 Blockbench；GLB 已在浏览器加载，动画地面净空、重播、残骸保留、粒子淡出和音频解码记录在 `preview/*check.json`、`flight-check.json`。未启动游戏测试。

`build.py` 读取同一 `art/` 目录下原来的 tor、gepard、t72 几何脚本；需要 Python、NumPy、Pillow。`fx_assets.py` 读取本地 D:/5 的现有资源及用户提供的面包 jar。导出的 GLB 和 BBmodel 已嵌入贴图，可以单独编辑使用。

预览 Three.js 0.169.0 依赖及 MIT 许可在 `preview/vendor/`。面包特效素材保留原来源，不另行声明为原创素材；后续对外分发遵守原资源授权。
