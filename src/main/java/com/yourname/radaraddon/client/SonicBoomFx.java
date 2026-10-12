package com.yourname.radaraddon.client;

/** 音爆：跟船喷烟 + 延迟听音。顶层类，禁止挂到 EventBus。 */
public final class SonicBoomFx {

	public long shipId;
	public int smokeLeft;
	public int puffPhase;
	public double halfLen;
	public double hullR;
	public double puffScale;
	public boolean riding;
	public int soundDelay;
	public byte band;
	public boolean soundDone;
	public double boomX, boomY, boomZ;
}
