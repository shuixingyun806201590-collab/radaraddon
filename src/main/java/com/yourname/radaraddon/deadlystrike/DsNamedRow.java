package com.yourname.radaraddon.deadlystrike;

/** Library row identity used by the merge rule. Top-level type, not an inner class. */
public interface DsNamedRow {

	String dsName();

	int dsSource();

	/** Mark this row as a local file. Must not be called on a server row. */
	void dsMarkLocal();
}
