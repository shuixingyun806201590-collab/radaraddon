package com.yourname.radaraddon.vs2;

/** 顶层 Gson 配置。禁止 {@code PhysicsThreadBooster$Cfg}（tick 路径 CNF）。 */
public final class PhysicsThreadBoosterCfg {

	/** 0=旧档，load 时一次性关掉提权/绑核。 */
	int defaultsRev = 0;
	boolean boostPriority = false;
	boolean affinityEnabled = false;
	int affinityCore = -1;
}
