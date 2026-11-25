# 台架B · d28c87917

- 编译：reobfJar+sealCores 成功，0 编译错误，SHA-256 `9c8c12e8…5d530540`（本容器台架密钥，BENCHKEY 不可部署）。
- 冒烟（`smoke/`，默认配置 = 用户 toml 原样 → meshComposite=false）：tp 后 41 s 全部 live；status `composite: turned off (meshComposite)`、`midframe failures 0`、`shader-pack prime off`；OpenGL debug message 0；日志中与 dhground/FAR-MESH 相关的 ERROR/Exception 0 条（radaraddon 另有 25 条既有方块模型缺失 WARN，与本功能无关）。证据：整机台架已验（无光影、llvmpipe）。
- 高速 a：合成关一遍完整（`a-composite-false/`，30 跳全部落地，plain 视图）；**合成开一遍未跑**——AIRC 以最高优先改派 7d3833cde 自适应冒烟，高速 a 中止；meshComposite 默认开已由用户拍板出包，此对照只作发版后参考。
