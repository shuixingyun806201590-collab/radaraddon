package com.yourname.radaraddon.deadlystrike;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.stream.Stream;

/** Reads the old payment files once and renames them. It never refunds. */
public final class DsPaymentFiles {
	private DsPaymentFiles() {
	}

	public static int importPayments(Path dir, DsPaymentBook book) throws IOException {
		if (dir == null || book == null || !Files.isDirectory(dir)) return 0;
		int imported = 0;
		try (Stream<Path> files = Files.list(dir)) {
			for (Path file : files.toList()) {
				String name = file.getFileName().toString();
				if (!name.endsWith(".properties")) continue;
				Properties properties = new Properties();
				try (InputStream in = Files.newInputStream(file)) {
					properties.load(in);
				}
				for (String key : properties.stringPropertyNames()) {
					if (!key.endsWith(".phase")) continue;
					String id = key.substring(0, key.length() - ".phase".length());
					DsPaymentRecord row = new DsPaymentRecord(id, "", "SPAWN");
					row.phase = DsPaymentTxn.importPhase(properties.getProperty(key));
					row.note = "imported " + properties.getProperty(key, "");
					try {
						row.price = Integer.parseInt(properties.getProperty(id + ".price", "0"));
					} catch (NumberFormatException ex) {
						row.price = 0;
					}
					book.put(row);
					imported++;
				}
				Files.move(file, file.resolveSibling(name + ".migrated"), StandardCopyOption.REPLACE_EXISTING);
			}
		}
		return imported;
	}
}
