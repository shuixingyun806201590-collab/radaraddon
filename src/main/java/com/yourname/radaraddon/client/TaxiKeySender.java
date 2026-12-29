package com.yourname.radaraddon.client;

/** 一份客户端按键状态，不缓存世界或座椅。-1 = 无需发包，0 = 松开。 */
public final class TaxiKeySender {
	private int sent, elapsed;

	public int poll(int keys, boolean inControl, boolean gearReady) {
		int next = inControl && gearReady ? keys : 0;
		if (next == sent && (next == 0 || ++elapsed < 3)) return -1;
		elapsed = 0;
		sent = next;
		return next;
	}
}
