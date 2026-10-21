# 物资托盘美术首稿

- 执行/构建负责人：本会话 GPT。
- 源码基线：art/tor-reference-20261020 @ 19c0c2316ec70c48cebde7bcae8926893206d6b6。
- 用户要求：制作一个物资托盘供查看。
- 范围：art/supply_pallet/；原创像素风木底托、四只补给箱、绑带与半覆盖篷布。GLB、BBmodel、预览。
- 复用已有 art/wrecks/exporter.py 的通用网格导出，不改三车或游戏逻辑。不打包、不部署、不自动推送本稿。
- 尺寸：约 2.4 × 2 × 1.9 格；叉车插孔位于底托。
- 状态：首稿完成，已提供交互预览；等待用户外观反馈。
- 结果：3298 三角面、32 材质分组网格、7 部件组，GLB/BBmodel 已生成。浏览器加载无页面错误；已查看整体、背面、插孔与空托盘截图。未游戏实测。
- 预览：http://127.0.0.1:8782/preview/；截图 art/supply_pallet/preview/hero.png。

## 用户追加纯托盘

单独导出 models/empty_pallet/model.glb 和 model.bbmodel（600 三角面），不是只在网页隐藏货箱。独立预览 ?variant=empty，已实际加载并检查截图。随 art/cranes-20261021 的美术交付提交，未接入游戏。
