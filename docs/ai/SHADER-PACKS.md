# 海猴远景与四款光影包

想只看模组的云层和闪电，同时保留光影包的雨雪，请在所选**光影包的设置**中关闭它自己的云。只关 Minecraft 原版云可能仍会看到两层云。保留包内天气和降水透明度，切换预设后再检查一次。

| 光影包 | 建议关闭的包内云 | 实际雨雪输出 |
| --- | --- | --- |
| BSL v8.4.02.2 | Clouds 选 Off（`CLOUDS=0`）。Vanilla 会保留原版云 | `colortex0`，HDR |
| Complementary Unbound r5.5.1 | Cloud Style 选 OFF（`CLOUD_STYLE_DEFINE=0`）。默认值 -1 会跟随风格 | `colortex0`，HDR。槽 1 保存深度 |
| Photon main（8201f788） | 在 Clouds 关闭 Cumulus、Cumulus Congestus、Altocumulus、Cirrus、Noctilucent，保持 Blocky Clouds 关闭 | 槽 13 独立混合，主颜色为 HDR |
| Helian-MMCO v1.3.0 Sundial Lite edit | Cloud type 选 None（`CLOUD_TYPE=0`），再关闭 Plane Cloud（`PLANE_CLOUD`），避免高空仍有一层平面云 | 槽 4 只改透明度，槽 6 是整型缓冲 |

**核对范围**　表格依据四份原始 ZIP 的着色器、设置和主世界天气程序。短指纹依次为 `a9498205`、`61d133b2`、`ccf878d9`、`14baeca9`。Photon main 的后续版本可能不同。未改动任何玩家设置。

在源码目录执行 `python tools/ai/test_atmosphere_packs.py <四份ZIP所在目录>` 可重查完整 SHA-256、云与天气入口、缓冲格式和现有 GUI、音爆、冲击波防护代码。这项检查只读源码，无法证明实机画面通过。实机还需分别观察高空云层和闪电、下雨与降雪、音爆边缘及物品栏、暂停菜单和模组界面切换。
