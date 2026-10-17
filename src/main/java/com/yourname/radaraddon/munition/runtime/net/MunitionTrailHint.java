package com.yourname.radaraddon.munition.runtime.net;

import java.util.UUID;

/** Far-trail sample. Position only; no flight authority. */
public record MunitionTrailHint(UUID id, double x, double y, double z, boolean powered) {
	public boolean valid() {
		return id != null && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
	}
}
