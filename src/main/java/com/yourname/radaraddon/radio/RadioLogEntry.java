package com.yourname.radaraddon.radio;

/**
 * 电报日志条。必须独立顶层类：挂在 {@link RadioCommsHub} / 同步包上会 CNF。
 */
public final class RadioLogEntry {
	public final int freq;
	public final String callsign;
	public final String text;
	public final long ms;
	public final boolean urgent;

	public RadioLogEntry(int freq, String callsign, String text, long ms) {
		this(freq, callsign, text, ms, false);
	}

	public RadioLogEntry(int freq, String callsign, String text, long ms, boolean urgent) {
		this.freq = freq;
		this.callsign = callsign;
		this.text = text;
		this.ms = ms;
		this.urgent = urgent;
	}
}
