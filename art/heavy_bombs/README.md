# 三款重型航弹与现有挂架适配 · 第七版

FAB-3000 M54、FAB-9000 M54、GBU-57 MOP。原创网格与贴图，公开照片仅作外形参考。

用户在首版之后要求接近模组挂架导弹的略写实风格。第二版使用 16 边曲面截面、分段鼻部与平滑曲面法线，机械边框保留硬边；约 32 像素/米的有限色贴图，较小的外观编号。

## 文件

- `models/<id>/model.glb`：包含纹理的独立模型，米单位，弹头朝 -X。
- `models/<id>/model.bbmodel`：可编辑网格工程，16 单位/格；未做 Blockbench 往返验证。
- `models/<id>/model.gltf`、`model.bin`、`palette.png`：分离格式。
- `manifest.json`：外形比例与几何统计。FAB 外形比例为常见公开值，原始厂商尺寸图尚未直接核验；不是工程尺寸图。
- `build.py`、`exporter.py`：可重复生成，依赖 numpy 和 Pillow。
- `preview/index.html`：单体、同尺度比较、灰模和多视角。展示支座仅是布景，不包含在炸弹模型里。

```powershell
python art/heavy_bombs/build.py
python -m http.server 8790 --bind 127.0.0.1 --directory art/heavy_bombs
```

访问 http://127.0.0.1:8790/preview/?rev=lowpoly-shadow-7 。`check-preview.cjs` 使用本机 Playwright 和 Edge 检查资源/几何/截图，输出在 preview/；需要其他机器运行时调整脚本的依赖与浏览器路径。

## 来源与边界

- [美国空军 MOP 词条](https://www.af.mil/About-Us/Fact-Sheets/Display/Article/104614/massive-ordnance-penetrator/)与 [DTRA 公开展品照片](https://www.dvidshub.net/image/9147122/defense-threat-reduction-agency-tests-massive-ordnance-penetrator-white-sands)：名称和外观参考。词条抓取 403，未声称直接核验完整数据。GBU-57 模型采用公开常见外形比例 20.5 ft / 31.5 in，外部组件艺术简化。
- [FAB-3000 展品照片](https://commons.wikimedia.org/wiki/File:ФАБ-3000М-54.JPG)。
- [FAB-9000 展品页面](https://360carmuseum.com/ru/museum/58/exhibit/3171)。
- 主目录建模参考：`docs/ai/reference/munition-modeling.md`。此轮用户指定略写实风格优先。

没有拷贝第三方网格或照片贴图。`preview/vendor/` 的 Three.js 组件沿用项目已有版本，MIT 许可证随目录保留。

已验证：浏览器可加载、无退化面/异常坐标/越界 UV、多个视角截图。未接入游戏，也未实现质量/伤害/制导或制作发行 jar。BBModel 不保存 GLB 的自定义法线，编辑器预览着色需要独立检查。

第三版按用户要求将 GBU-43 替换为 GBU-57：重新绘制头部、弹身、外部标记、尾部与格栅，不沿用 MOAB 的黄色鼻部或尺寸。两款 FAB 导出文件与第二版相同。旧 MOAB 资源可从历史提交 205ecf53 恢复。

第四版按用户新发的两张图片重建：GBU-57 改为等径尾段、长条主翼、灰橄榄涂装和蓝色展品条带；FAB-9000 改为截锥弹头、外扩肩环、浅灰弹身、长尾翼及窄尾环。三款都有独立空挂架、带弹组合和单独弹体，预览可切换；FAB-3000 单独弹体沿用已做版本。挂架是原创游戏外观，包含主梁、安装板、悬挂连接与两组支撑脚，并非现实承载机构的工程复原。

`game_ready/` 已输出九份现有 `SamModels` 格式的 JSON/PNG，与 GLB/glTF 对照验证。坐标、挂点、状态切换注意事项见 [接入说明](game_ready/README.md)；`models/<弹体id>/mount.json` 记录挂架安装原点。运行 `python art/heavy_bombs/check-assets.py` 检查游戏导出与美术源坐标/UV/法线，以及组合模型一致性。此为准备接入的资源，尚未注册进游戏、未打包部署。


第五版按用户纠正，撤下第四版新造挂架，改为导入模组现有 `custom/gua_jia_`、原 UV 和 `textures/block/gua_jia_.png`；三款适配保持挂架 1:1，仅平移位置。来源指纹写入 mount.json。后续实际接入沿用已有空架方块，不注册新空架。FAB-9000 再按新侧视图修改：缩短收尖弹头、延长尾段、加宽尾环。浏览器状态检查、游戏格式交叉检查，以及原挂架尺寸/贴图像素一致性通过；仍未注册进游戏。


第六版：用户仍不认可 FAB-9000，重新按最后侧视图的轴向轮廓点制作整套表面。改为更饱满的弹身、浅收腰肩部、更粗的长尾锥、沿轴对齐的四翼与宽尾环，移除重复装饰条纹。为忠实参考图外观，展示长度保留 5.05 m，直径采用图示比例 1.38 m，明确是美术比例而非已核验现实参数，不能用于物理或伤害标定。弹体 708 三角面，含现有挂架 960 三角面。新增低透视的“参考侧视”，与用户参考图同为弹头朝右；链接可加 `&model=fab9000&mode=projectile&view=profile&clean=1&gray=1` 查看无遮挡灰模。FAB-3000、GBU-57 和原挂架保持不变。此版本仍仅模型与接入暂存资源。


第七版：处理用户截图的阴影锯齿并适度减面。FAB-9000 改成连续外壳，去掉分段相接处的重合端盖；圆周 12 边，沿圆周平滑法线，轴向轮廓转折保留硬边。8 边试版用户认为减面过多，未作为最终版。弹体由 708 降至 476 三角面（减少 32.8%），带原挂架为 728；弹体网格数由 8 降至 4。原挂架几何没有减面或拉伸。

同时修正通用翼片挤出器顺逆时针不一致导致的内向面/法线，因此 FAB-3000 和 GBU-57 翼片的面绕序、法线与相应 UV 也重新导出，外形与面数不变。预览保留动态阴影，投影改用背面，收紧阴影范围并校正偏置；没有关闭阴影遮蔽问题。`check-shadow.cjs` 提供四角度截图，已查看最终斜视截图未见原截图式锯齿斑块。`check-assets.py` 增加连续壳封闭边计数、禁止内部轴向端盖、翼片有向体积与面数预算检查。实际 Minecraft 光影表现仍待游戏接入验证。
