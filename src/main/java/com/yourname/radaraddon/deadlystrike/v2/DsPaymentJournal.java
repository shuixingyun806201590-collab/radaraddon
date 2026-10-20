package com.yourname.radaraddon.deadlystrike.v2;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Durable charge record. A reserved take is not refunded, because the wallet result is unknown.
 * A taken charge refunds once only when the deployment ledger is still absent.
 */
public final class DsPaymentJournal {
	private final Path file;

	public DsPaymentJournal(Path file) {
		this.file = file;
	}

	public static String decide(String phase, String spawn) {
		if (phase == null || phase.isBlank()) {
			return "NEW";
		}
		String where = spawn == null ? "" : spawn;
		return switch (phase) {
			case "RESERVED", "REFUNDING" -> "HOLD";
			// FAILED means the ledger proves no ship exists; UNKNOWN alone still waits for an operator.
			case "UNKNOWN" -> "FAILED".equals(where) ? "REFUND" : "HOLD";
			case "TAKEN" -> "ABSENT".equals(where) || "FAILED".equals(where) ? "REFUND" : "READY".equals(where) ? "DONE" : "HOLD";
			case "SETTLED", "REFUNDED", "ABORTED" -> "DONE";
			default -> "HOLD";
		};
	}

	public synchronized String phase(String request) throws IOException {
		return read().getProperty(key(request) + ".phase", "");
	}

	public synchronized int price(String request) throws IOException {
		try {
			return Integer.parseInt(read().getProperty(key(request) + ".price", "0"));
		} catch (NumberFormatException ex) {
			return 0;
		}
	}

	public synchronized void put(String request, String phase, int price) throws IOException {
		if (request == null || request.isBlank() || phase == null || phase.isBlank()) {
			throw new IOException("payment");
		}
		Properties properties = read();
		properties.setProperty(key(request) + ".phase", phase);
		properties.setProperty(key(request) + ".price", Integer.toString(price));
		properties.setProperty(key(request) + ".body", request);
		Path dir = file.getParent();
		if (dir != null) {
			Files.createDirectories(dir);
		}
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (var out = Files.newOutputStream(tmp)) {
			properties.store(out, "payments");
		}
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	public synchronized List<String> requests() throws IOException {
		Properties properties = read();
		List<String> ids = new ArrayList<>();
		for (String name : properties.stringPropertyNames()) {
			if (name.endsWith(".body")) {
				ids.add(properties.getProperty(name));
			}
		}
		return ids;
	}

	private Properties read() throws IOException {
		Properties properties = new Properties();
		if (file != null && Files.exists(file)) {
			try (var in = Files.newInputStream(file)) {
				properties.load(in);
			}
		}
		return properties;
	}

	private static String key(String request) {
		return DsBlueprintService.sha(request.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}
}
