# PL-008 A3 效果图（真网格离线光栅化）

`python tools/ai/test_console_a3.py --preview art/radar_console/a3` 重生成（Java 真类出网格 → `render_a3.py`）；贴图 `make_textures.py`。

| 文件 | 内容 |
|---|---|
| `console_front.png` | 模板整台正面：看不到线，只有端子插头 |
| `console_back.png` / `console_back_under.png` | 背面分色走线 / 去地面仰视台下走线 |
| `console_wiring.png` | 手持线缆 / 剪线钳时正面半透明接线示意 |
| `parts_closeup.png` | 部件 3D 特写与状态 |
| `items.png` | 物品栏 3D 图标 |

CRT 画面在游戏里由 D4 渲染器叠加，预览只画暗屏。卡：[A3](../../../docs/ai/tasks/2026-10-29-pl008-a3-aplus-3d.md)。
