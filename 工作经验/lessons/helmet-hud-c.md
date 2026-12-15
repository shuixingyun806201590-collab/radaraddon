# 头盔 HUD C · Codex · 2026-12-15
截图中双侧文字撞刻度，AirborneHmdHud 在 HOTBAR 后画仪表，CraftFlightHud 在 GUI Post 独立画字。默认仪表共享本帧位置，Pre 清除旧坐标，雷达位置计算和绘制须使用相同 compact。手动摆位沿用原布局。只缩小雷达不能解决两套数据重叠。
13b8eeb8d0c6 已验封装和 6 个尺寸收展时的右侧读数下边界，游戏内 Alt、缩放、自定义布局和座椅提示待验。
