# 台架D · GL 状态比对（AIRC 11-25，用户现配置）：判据（取数前写死）

- jar：feat/farmesh-unified-composite@d28c87917（候选最终锁定），台架密钥不可部署。
- 配置：用户现配置 = 光影开（BSL v8.4.02.2，enableShaders=true）+ meshWithShaders="off"；其余 dhground 为用户原 toml + 迁移值（mesh 开/关两态由 `/radar_farmesh on|off` 切换）；DH 开。
- 机位 p1 3632.5,110,-363.5 yaw -90 pitch 15，正午，晴。
- 取数：探针 `/stagemark glstate <tag> 3`，网格开、网格关各连续 3 帧；每帧每阶段 first/last 一行状态全集（混合开关与 blendFuncSeparate、混合方程、颜色/深度写掩码、深度测试与函数、剔除、裁剪、RASTERIZER_DISCARD、裁剪距离 0–7、当前 program、VAO、DRAW/READ FBO、视口、活动纹理单元与单元 0–7 的 2D 绑定、glGetError）。
- 比对点：每帧 AFTER_LEVEL/last（我方 AFTER_LEVEL 之后），与下一帧 AFTER_SKY/first（下一帧开头，我方最早的监听点之前）。
- 判定：网格开与网格关在两个比对点上**每一项都相同**，且所有行 glGetError = 0 ⇒ "一致、无报错"；任何一项不同 ⇒ 列出差异项与帧号，记"不一致"；任何非 0 错误 ⇒ 记"有报错"。帧间本身变化的项（同一态 3 帧之间就不同的）单独标注，不计入开/关差异。
