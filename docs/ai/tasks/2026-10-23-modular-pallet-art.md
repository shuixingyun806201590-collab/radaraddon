# 可拼接托板美术

- Owner：GPT；工作树 D:/5-tor-reference；分支 art/cranes-20261021；基线 af7b06bc。
- 用户要求：再做几个托盘，托板方块像铁轨一样一格一格拼接。
- 本轮范围：art/cranes/pallets、build_pallets.py、prepare_pallet_preview.py 与本卡。只做美术和连接状态资源，不改其他会话源码，不打包或部署。
- 三种样式：原木、金属包边木板、钢格栅。每格占地 1×1、高 6/16 格；同高度四邻接自动选外沿，内部不重复边框。
- 交付：3×16 个 Java Block 模型与 BBmodel，16px 不透明贴图、三个 blockstates 资源、connection_contract.json，以及可逐格加减的预览。
- 连接约定：N/E/S/W 位 1/2/4/8，三个样式可互接；放置、拆除和加载时更新本格及四邻格；不连对角、不跨高度。游戏注册、BooleanProperty 和邻居更新由后续接入实现。
- 游戏未接入；预览的自动拼接不能作为游戏已完成的证明。
- 完成记录：48 状态的尺寸/UV/纹理/外沿检查通过；实际 Blockbench 导入与 Java 重导覆盖三种样式 00/15 共 6 个模型；浏览器无错误，填中心、删中心和全空布局通过。
- 交互预览：http://127.0.0.1:8783/pallets/preview/?rev=pallet-tiles-1 。证据在 art/cranes/pallets/validation.json、preview/browser-check.json 与 preview/blockbench-check.json。

## 用户纠正：沿用之前的纯托盘（original-pallet-2）

- 用户否定三种新设计，要求直接用之前做的托盘改。当前交付以本节为准，上述三款仅为历史记录。
- 直接读取 art/supply_pallet/build.py 的原始纯托盘几何，复用原 palette.png；不改原资产。七面板、九支脚、三底梁、三横梁、28 钉头都保留。
- 缩为 1×1 占地、高约 0.186 格，保持扁平外形；碰撞约定改为 16×3×16 像素。相邻边延伸到网格边界，无新包边。
- 当前只交付 pallet_original 的 16 状态 Java/BB 模型与一张 256px 原图集；撤掉新设计资源及其截图。游戏注册与邻居更新仍待接入。
- 验证：16 状态尺寸/UV/构件检查通过；Blockbench 实际导入 00/15，50 构件，Java 重导一致；浏览器零错误，填中心/删中心/全空布局通过，单块及拼接画面已目检。
- 预览：http://127.0.0.1:8783/pallets/preview/?style=pallet_original&layout=platform&rev=original-pallet-2 。未构建或部署。
