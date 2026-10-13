package com.yourname.radaraddon.deadlystrike.v2;

/** One compiler or installer message. Points at a module or field, not a generic failure. */
public final class DsGraphDiagnostic {
	public final String code;
	public final String where;
	public final String detail;

	public DsGraphDiagnostic(String code, String where, String detail) {
		this.code = code;
		this.where = where == null ? "" : where;
		this.detail = detail == null ? "" : detail;
	}
}
