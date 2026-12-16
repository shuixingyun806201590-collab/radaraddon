package com.yourname.radaraddon.deadlystrike.v2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One deployment at a time per operation. The first ship to present the marker wins.
 * A second ship, or the same marker with a different ship, is refused.
 */
public final class DsDeploymentLedger {

	// Other handles can commit to this ledger. Publish only after atomic replacement.
	// The counter never retains a server, a world path or deployment data.
	private static final java.util.concurrent.atomic.AtomicLong COMMITS = new java.util.concurrent.atomic.AtomicLong();
	private long observed = -1;
	private List<DsDeployment> pending = List.of();

	/** Only the level-owned recovery handle uses these snapshots. Editing handles still reload. */
	public List<DsDeployment> prepareRecovery() throws IOException {
		long before = COMMITS.get();
		List<DsDeployment> initial = rows();
		pending = initial.stream().filter(r -> "BINDING".equals(r.phase) || "SWITCHING".equals(r.phase)).toList();
		rows.clear();
		observed = before;
		return initial;
	}

	public List<DsDeployment> recoveryRows() throws IOException {
		if (observed != COMMITS.get()) prepareRecovery();
		return pending;
	}

	private final Path file;
	private final List<DsDeployment> rows = new ArrayList<>();

	public DsDeploymentLedger(Path file) {
		this.file = file;
	}

	public DsDeployment open(String operationId, String marker, long oldShipId, String assetId, int revision) throws IOException {
		load();
		if (!valid(operationId) || !valid(marker) || !valid(assetId) || revision < 1 || oldShipId <= 0L) {
			return null;
		}
		for (DsDeployment row : rows) {
			if (operationId.equals(row.operationId)) {
				return marker.equals(row.marker) && row.oldShipId == oldShipId && row.assetId.equals(assetId) && row.revision == revision ? row : null;
			}
		}
		for (DsDeployment row : rows) if (marker.equals(row.marker)) return null;
		DsDeployment created = new DsDeployment(operationId, marker, oldShipId, assetId, revision);
		rows.add(created);
		save();
		return created;
	}

	public DsDeployment findMarker(String marker) throws IOException {
		load();
		for (DsDeployment row : rows) {
			if (row.marker.equals(marker)) {
				return row;
			}
		}
		return null;
	}

	public DsDeployment findOldShip(long oldShipId) throws IOException {
		load();
		for (int i = rows.size() - 1; i >= 0; i--) {
			if (rows.get(i).oldShipId == oldShipId && !rows.get(i).keepOld) {
				return rows.get(i);
			}
		}
		return null;
	}

	public java.util.List<DsDeployment> rows() throws java.io.IOException {
		load();
		return new java.util.ArrayList<>(rows);
	}

	public String claim(String marker, long shipId) throws IOException {
		load();
		DsDeployment row = null;
		for (DsDeployment item : rows) {
			if (item.marker.equals(marker)) {
				row = item;
			}
		}
		if (row == null || shipId <= 0L || shipId == row.oldShipId) {
			return "REJECTED";
		}
		if ("READY".equals(row.phase) || "BINDING".equals(row.phase) || "SWITCHING".equals(row.phase)) {
			return row.claimedShipId == shipId ? "OK" : "REJECTED";
		}
		if ("BLOCKED".equals(row.phase) || "FAILED".equals(row.phase)) {
			return "REJECTED";
		}
		row.claimedShipId = shipId;
		row.phase = "BINDING";
		save();
		return "OK";
	}

	public void flush() throws IOException {
		save();
	}

	public void phase(String operationId, String phase) throws IOException {
		load();
		for (DsDeployment row : rows) {
			if (row.operationId.equals(operationId)) {
				row.phase = phase;
				save();
				return;
			}
		}
	}

    private static boolean valid(String value) {
        return value != null && !value.isBlank() && value.length() <= 256
                && value.chars().noneMatch(Character::isISOControl);
    }

    private void load() throws IOException {
		rows.clear();
		if (file == null || !Files.isRegularFile(file)) {
			return;
		}
		for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
			DsDeployment row = DsDeployment.parse(line);
            if (row == null && !line.isBlank()) throw new IOException("invalid deployment ledger row");
            if (row != null) rows.add(row);
		}
	}

	private void save() throws IOException {
		if (file == null) {
			return;
		}
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		List<String> lines = new ArrayList<>();
		for (DsDeployment row : rows) {
			lines.add(row.encode());
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        byte[] bytes = String.join("\n", lines).getBytes(StandardCharsets.UTF_8);
        try (var out = java.nio.channels.FileChannel.open(tmp, java.nio.file.StandardOpenOption.CREATE,
                java.nio.file.StandardOpenOption.TRUNCATE_EXISTING, java.nio.file.StandardOpenOption.WRITE)) {
            var buffer = java.nio.ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) out.write(buffer);
            out.force(true);
        }
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        COMMITS.incrementAndGet();
    }
}
