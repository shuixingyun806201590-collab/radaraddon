package com.yourname.radaraddon.debug;

/** 顶层面包屑。禁止 {@code WorldTelemetryCrumbs$Crumb}（crash-report 路径 CNF）。 */
public final class WorldTelemetryCrumb {

	public final long ts;
	public final String cat;
	public final String lvl;
	public final String err;
	public final String loc;
	public final String msg;

	public WorldTelemetryCrumb(long ts, String cat, String lvl, String err, String loc, String msg) {
		this.ts = ts;
		this.cat = cat;
		this.lvl = lvl;
		this.err = err;
		this.loc = loc;
		this.msg = msg;
	}

	public long ts() {
		return ts;
	}

	public String cat() {
		return cat;
	}

	public String lvl() {
		return lvl;
	}

	public String err() {
		return err;
	}

	public String loc() {
		return loc;
	}

	public String msg() {
		return msg;
	}
}
