package com.yourname.radaraddon.vs2;

/** 顶层 Gson 配置。禁止 {@code VSPhysicsSoftTuner$Cfg}（tick 路径 CNF）。 */
public final class VSPhysicsSoftTunerCfg {

	int defaultsRev = 0;
	boolean enabled = false;
	boolean autoSleepOnDedicated = true;
	boolean autoSleepOnIntegrated = false;
	double farShipSleepDist = 256.0;
	double farShipWakeDist = 180.0;
	boolean allowJacobiOnCritical = false;
	double warnPhysTps = 45;
	double critPhysTps = 30;
	double warnIslandMs = 8;
	double critIslandMs = 25;
	int critCalmTicks = 30;
	boolean calmIncludeParked = true;
}
