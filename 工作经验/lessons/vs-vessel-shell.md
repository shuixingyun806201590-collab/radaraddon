# VS 飞机旁出现灰蓝绿橙方块虚影

适用海猴 1.0.0-alpha 0fd634daff5e，2026-12-29。原图像素与绘制来源已核，双影消除待实机。

- **先认绘制者**　latest.log:1284 核构建，debug.log:14718–20 核 ShellClient、ShellServer 和 ShellNetwork，26435 核 far_shell 2。javap 已安装包的 ClientPacketHooks.shipLodOccupancy 只有 return。只看这个空入口会漏掉独立外壳。
- **颜色指纹**　ShellShape.color 用地图色，取不到用 686e70。ShellMesh 压成 RGB565 再展开为 106/109/115。ShellGpu 两个方向亮度 0.83 和 0.74 截断得到 87/90/95 与 78/80/85。原图右上机体和三块彩色面各自三方向均匹配。单图无法确认左下残骸是否相同船号。
- **交接**　原 ShellInstance.ready 在超过有效区块半径时直接返回 false。接入新系统时必须在 ShellWorld / ShellViewer 按连接分流 VS 与船载 Create，保留战役、物流和独立结构。真实船用当帧 VS 变换判断近距，代理网格先就绪再接管。静止时也发租约。删除、离场、卸载、关档及资源重载时释放，后台结果核销旧对象。
- **复验**　参见[任务卡](../../docs/ai/tasks/2026-12-29-vslod.md)。单世界对比转动前后、夜灯和近距、删船。观察原生、旧壳、新网格是否重复，GPU 字节数及待上传数应回零。
