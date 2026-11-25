# 台架D · GL 状态比对（用户现配置：光影开 + meshWithShaders=off）：结果

**结论：一致、无报错。** 证据等级：整机台架已验（3 帧 × 2 态，llvmpipe）。判据：CRITERIA.md（取数前提交）。
- jar：feat/farmesh-unified-composite@**d28c87917**（候选最终锁定），sha256 a7aea4b4…b614，台架密钥 **不可部署**（文件名标签 d4fd，SHAS 记录的提交即 d28c87917）。
- 整合包 e245836，Forge 47.3.32，DH 2.4.5-b 开，Oculus 1.8.0 + BSL v8.4.02.2（enableShaders=true，shaderPack=BSL_v8.4.02.2.zip）；dhground：用户原 toml + 迁移值，mesh=true，meshWithShaders="off"，meshComposite 用候选默认（配置行已删）；status 显示 "a shader pack is on and the mesh is NOT drawn (meshWithShaders = off)"。全集 `config-dhground-run.toml.txt`。
- 机位 p1 3632.5,110,-363.5 yaw -90 pitch 15，正午，晴；canary 偏差同前。
- 网格开 3 帧、网格关 3 帧，每帧 30 行（各阶段 first/last）：**180 行 glGetError 全为 0**。
- 比对点 AFTER_LEVEL/last 与下一帧 AFTER_SKY/first：网格开/关**逐项相同**（混合 false、blendFunc 770/771/1/0、方程 32774、颜色写 1111、深度写 false/true、深度测试 true、函数 515、剔除 true、裁剪 false、丢弃 false、裁剪距离 0、program/VAO、FBO 2/2、视口 0:0:1280:720、活动单元 0、单元 0–7 绑定），且同一态 3 帧之间也无变化项。见 `compare.txt`、原始 `glstate-mesh{on,off}.csv`。
- 局限：GlStateManager 缓存的深度测试标志未读出（`gsmDtest=?`，reobf 后私有字段名不同），只比对了 GL 实际状态；单机位单时刻。
