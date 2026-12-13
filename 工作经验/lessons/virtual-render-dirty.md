# Copycats 材质加载触发 VirtualChunk 强转
2026-12-13 海猴客户端 Forge 1.20.1 / Flywheel 0.6.11-13。来源 crash-2026-12-13_19.20.22-client.txt，粘贴日志 57–73 行。提交 d33bdc8ab。

## 根因
残骸首次建立渲染缓存时，Copycats 的 read 经 setCTEnabled、notifyUpdate 触发 blockEntityChanged，原版 getChunkAt 要求 LevelChunk。Flywheel 只提供 VirtualChunk。已有 draw 异常隔离覆盖不到创建缓存的阶段，关闭 supportsFlywheel 也不阻断这条通知。

## 修复和验证
仅在无持久化的 TurretDebrisRenderWorld 覆盖脏标记通知。单格读 NBT 或模型数据异常时保留基础模型，不全局改变 Level。构建和封存通过，javap 确认覆盖为空，发布包确认 m_151543_。实机待重进原存档、重复观察 Copycats 材质和排查 [debris] 回退日志。

## 残骸外观复查（2026-12-13）
用户截图显示局部黑色和缺材质，latest.log 7241、7269 两次记录分离成功。与崩溃不同，不能仅从分离成功推断客户端的材质、光照或粒子表现。CopyFoxies 1.4.6 继承多材质实体，Copycats 2.2.1 模型检查 ModelUtil.isVirtual。此次在读标签前 markVirtual、保留基础 ModelData 并添加 VIRTUAL_PROPERTY，合并残骸上方采样光照。额外烟雾走客户端本地粒子，结束时间随快照保存。原版快照无此字段，不补播。
车体在回收前只读已加载区块，局部方块坐标按 VS 基向量变换。回收放至 tick END，失败查 [debris]、船对象与池复用。未对实机外观和回收完成率作结论。

## 伪装专项复查 e38a7f616
上一版仅 virtual 标记没有解决全部格纹。用户 N90M_ 蓝图有 84 格 Copycats，其中 20 格同时含底纹占位和真实材质，不能以整个 material_data 非空判定所有部件已还原。按分层名称合并真实材质，客户端用 CopycatPreviewModelData.forCopycat。新残骸需对照 [debris-skin] server blank、材料名与 client direct、fallback、quads、textures。客户端探针每个部件缓存初建采样最多 8 种状态，不能用旧存档里已丢字段的残骸验证采集效果。实机待验。
