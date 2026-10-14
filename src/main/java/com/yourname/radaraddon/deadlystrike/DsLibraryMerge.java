package com.yourname.radaraddon.deadlystrike;

import java.util.ArrayList;
import java.util.List;

/**
 * Same display name does not make a local graph the server entry.
 * A world row keeps its source and program; the local file is a separate row.
 */
public final class DsLibraryMerge {

	private DsLibraryMerge() {}

	public static <T extends DsNamedRow> List<T> merge(List<T> server, List<T> local, int localSource) {
		List<T> out = new ArrayList<>();
		if (server != null) {
			for (T row : server) {
				if (row != null) {
					out.add(row);
				}
			}
		}
		if (local == null) {
			return out;
		}
		for (T row : local) {
			if (row == null || row.dsName() == null || row.dsName().isBlank()) {
				continue;
			}
			boolean listed = false;
			for (T have : out) {
				if (have.dsSource() == localSource && row.dsName().equals(have.dsName())) {
					listed = true;
					break;
				}
			}
			if (listed) {
				continue;
			}
			row.dsMarkLocal();
			out.add(row);
		}
		return out;
	}
}
