# 台架B · 66265aa22 BSL 黄昏快测
整机台架已验（llvmpipe）。旧配置（configVersion 0, off）+ BSL 8.4.02.2；进世界 30 s 后 time 12500，tp 3860.5,160,-767.5 yaw90 pitch4，75 s 后截图。
- 编译 0 错误，SHA-256 327688aa…2c9399cc5417（BENCHKEY）。
- 迁移日志在；FAR-MESH on，1101/1101/1101；after its composite 125 帧，0 releases；light: sun up 0.08, day 0.92, warm 0.90。
- 着色器编译报错 0（log-shader-errors.txt 唯一一行是 status 聊天的误匹配），FAR-MESH ERROR 0，GL debug 0。
- 对比 dusk-far-35be-vs-66265.png（上 35be，下 66265）：远岛不再是黑色碎条，已融入黄昏雾；网格远海由灰绿变为暖黄灰。近处 BSL 区（橙）与网格的阶梯形交界仍可见，但色差明显减小，左右两侧中景仍偏灰绿。
- 为提速未取 3/6 分钟 truth 与服务端忙度（AIRC 同意不补）。
