package com.yourname.radaraddon.torpedo;

/** PL004-W2 空投包线结论（顶层枚举，见 {@link TorpedoDropEnvelope#evaluate}）。 */
public enum DropVerdict {
	OK,
	TOO_HIGH,
	TOO_FAST,
	TOO_STEEP,
	NO_WATER_AHEAD
}
