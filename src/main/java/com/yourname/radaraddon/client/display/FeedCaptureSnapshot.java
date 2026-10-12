package com.yourname.radaraddon.client.display;

/**
 * 抓帧前 GL 尺寸快照。必须独立顶层类：挂在 {@link FeedCaptureGlState}（EventBus）上会 CNF。
 */
public final class FeedCaptureSnapshot {
	public final int winW;
	public final int winH;
	public final int mainW;
	public final int mainH;
	public final int viewW;
	public final int viewH;

	public FeedCaptureSnapshot(int winW, int winH, int mainW, int mainH, int viewW, int viewH) {
		this.winW = winW;
		this.winH = winH;
		this.mainW = mainW;
		this.mainH = mainH;
		this.viewW = viewW;
		this.viewH = viewH;
	}
}
