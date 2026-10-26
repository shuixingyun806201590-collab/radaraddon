package com.yourname.radaraddon.vehicle.wheel;

/**
 * 外部动力接口（留桩，VW-6 接 Create 转速）。顶层接口。原型不调用。
 * <p>
 * 约定：返回轮子目标转速 rpm（正 = 车头方向），NaN = 没接外部动力、用自带驱动。
 * VW-6 会给轮子加自转自由度：外部转速决定轮速，轮速与地速之差（滑移率）经 Pacejka 出纵向力，
 * 反作用扭矩回传给 Create 网络（应力）。
 */
public interface WheelExternalDrive {
	double targetRpm();
}
