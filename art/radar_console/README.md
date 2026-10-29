# PL-008 A1/A2 操作台美术方向稿

设计稿与贴图草稿，**不是游戏资源**（不进 `src/main/resources`）。界面卡：[docs/ai/tasks/2026-10-29-pl008-a1-console-art.md](../../docs/ai/tasks/2026-10-29-pl008-a1-console-art.md)。

| 文件 | 内容 |
|---|---|
| `scheme_a.png` / `scheme_b.png` / `scheme_c.png` | 三套方案效果图（整台、7 种部件全状态、端子与线缆、核心、席位、视距） |
| `scheme_a_plus.png` | 推荐版 A+（A 柜体 + 暗色整根线） |
| `compare_distance.png` | 四版在 8/16/32 格视距下的对比 |
| `crt_amber.png` | A2：三组琥珀余辉参数 × PPI/A 显/B 显 + 衰减曲线 + 绿色备选 |
| `textures_draft/<方案>/` | 原生分辨率贴图草稿（部件 32 texel/块，面板 16 texel/块） |

重生成：`python3 render_console.py && python3 render_crt.py`（需 Pillow、numpy；中文字体 wqy-zenhei）。
