package com.yourname.radaraddon.vs2;

/** 顶层 Gson 配置。禁止 {@code PhysicsVoxelGovernor$Cfg}（EventBus 路径 CNF）。 */
public final class PhysicsVoxelGovernorCfg {

	int defaultsRev = 0;
	Boolean autoLod = Boolean.FALSE;
	int warnAboveBaseline = 1500;
	int farCalmAboveBaseline = 2000;
	int absoluteFloor = 12000;
	double absoluteFactor = 1.5;
	int nearPlayerCalmBlock = 72;
}
