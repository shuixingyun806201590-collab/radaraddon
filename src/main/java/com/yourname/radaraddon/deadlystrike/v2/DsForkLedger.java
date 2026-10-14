package com.yourname.radaraddon.deadlystrike.v2;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Remembers a fork so the same package imports to the same asset after a restart. */
public final class DsForkLedger {
	private final Path file;

	public DsForkLedger(Path file) {
		this.file = file;
	}

	public String recall(String actor, String repository, String source) throws IOException {
		String value = load().getProperty(key(actor, repository, source));
		return value == null || value.isBlank() ? "" : value;
	}

	public void remember(String actor, String repository, String source, String assetId) throws IOException {
		if (actor == null || repository == null || source == null || assetId == null || assetId.isBlank()) {
			throw new IOException("fork");
		}
		Properties state = load();
		state.setProperty(key(actor, repository, source), assetId);
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (OutputStream out = Files.newOutputStream(tmp)) {
			state.store(out, "fork");
		}
		try {
			Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (java.nio.file.AtomicMoveNotSupportedException ex) {
			Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private Properties load() throws IOException {
		Properties state = new Properties();
		if (file != null && Files.isRegularFile(file)) {
			try (InputStream in = Files.newInputStream(file)) {
				state.load(in);
			}
		}
		return state;
	}

	private static String key(String actor, String repository, String source) {
		return actor + "|" + repository + "|" + source;
	}
}
