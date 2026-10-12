package com.yourname.radaraddon.client;

/** 远距粒子逻辑/显示坐标。独立顶层类，禁止挂在 EventBus 的 {@code FarParticleCull} 上。 */
public final class FarParticleCullTrack {
	public double lx, ly, lz;
	public double lxo, lyo, lzo;
	public boolean display;
}
