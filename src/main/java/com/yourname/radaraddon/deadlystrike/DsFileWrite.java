package com.yourname.radaraddon.deadlystrike;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Replace a file only after the bytes are fully written. Failure leaves the previous file. */
public final class DsFileWrite {

	private DsFileWrite() {}

	public static boolean write(Path dest, byte[] raw) {
		if (dest == null || raw == null) {
			return false;
		}
		Path tmp = dest.resolveSibling(dest.getFileName().toString() + ".tmp");
		try {
			Path parent = dest.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.write(tmp, raw);
			try {
				Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException ex) {
				Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
			}
			return true;
		} catch (IOException ex) {
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
			}
			return false;
		}
	}
}
