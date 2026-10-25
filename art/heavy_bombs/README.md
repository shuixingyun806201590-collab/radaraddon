# 三款重型航弹外观资产 · 第三版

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

访问 http://127.0.0.1:8790/preview/?rev=gbu57-3 。`check-preview.cjs` 使用本机 Playwright 和 Edge 检查资源/几何/截图，输出在 preview/；需要其他机器运行时调整脚本的依赖与浏览器路径。

## 来源与边界

- [美国空军 MOP 词条](https://www.af.mil/About-Us/Fact-Sheets/Display/Article/104614/massive-ordnance-penetrator/)与 [DTRA 公开展品照片](https://www.dvidshub.net/image/9147122/defense-threat-reduction-agency-tests-massive-ordnance-penetrator-white-sands)：名称和外观参考。词条抓取 403，未声称直接核验完整数据。GBU-57 模型采用公开常见外形比例 20.5 ft / 31.5 in，外部组件艺术简化。
- [FAB-3000 展品照片](https://commons.wikimedia.org/wiki/File:ФАБ-3000М-54.JPG)。
- [FAB-9000 展品页面](https://360carmuseum.com/ru/museum/58/exhibit/3171)。
- 主目录建模参考：`docs/ai/reference/munition-modeling.md`。此轮用户指定略写实风格优先。

没有拷贝第三方网格或照片贴图。`preview/vendor/` 的 Three.js 组件沿用项目已有版本，MIT 许可证随目录保留。

已验证：浏览器可加载、无退化面/异常坐标/越界 UV、多个视角截图。未接入游戏，也未实现质量/伤害/制导或制作发行 jar。BBModel 不保存 GLB 的自定义法线，编辑器预览着色需要独立检查。

第三版按用户要求将 GBU-43 替换为 GBU-57：重新绘制头部、弹身、外部标记、尾部与格栅，不沿用 MOAB 的黄色鼻部或尺寸。两款 FAB 导出文件与第二版相同。旧 MOAB 资源可从历史提交 205ecf53 恢复。
