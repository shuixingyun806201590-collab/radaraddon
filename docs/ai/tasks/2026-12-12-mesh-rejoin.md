# 远景切档
复现条件为客户端不退出，换存档后只剩蓝灰底和山形。检查复合目标、备用目标和切档后地形绘制。限制在 legacy FarMesh 客户端。

f1a1372e3 复合与备用 FBO 在切档释放，绘制前重挂主颜色纹理。新增 /radar_farmesh rebind 和 120/600 帧 FarMeshWorld 日志。fa12d51bd 修正 DH 物件导入缓存 API。海猴 798BCB3A 已部署，备份见 deploy-log。
独立 AMD 610M 隐藏 GL 上下文强制同名复用，主画面绿色 0→255。旧 R2 检查遗漏 localWater 和当前上传结构，补查两个水面路径后 4 项通过。整合包 DH 反射、reobfJar、sealCores 通过。游戏使用 RTX 5060，尚需同进程切档实测，纹理复用仅为可复现机制，现场未记录当时的绑定。
