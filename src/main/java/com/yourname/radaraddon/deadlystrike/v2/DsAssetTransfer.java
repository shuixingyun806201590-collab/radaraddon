package com.yourname.radaraddon.deadlystrike.v2;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One actor's upload. A second actor cannot see or finish it. */
public final class DsAssetTransfer {
	private final Map<String, DsTransferSession> sessions = new ConcurrentHashMap<>();

	public synchronized String begin(String actor, String transferId, int totalBytes, int chunks, String hash, long now) {
		if (!id(actor) || !id(transferId) || totalBytes <= 0 || totalBytes > DsAssetLimits.MAX_BYTES
				|| totalBytes < chunks || chunks <= 0 || chunks > DsAssetLimits.MAX_CHUNKS
				|| (long) chunks * DsAssetLimits.MAX_CHUNK < totalBytes || !hashOk(hash)) {
			return "REJECTED";
		}
		expire(now);
		String key = key(actor, transferId);
		DsTransferSession existing = sessions.get(key);
		if (existing != null) {
			return existing.sameBegin(totalBytes, chunks, hash) ? "OK" : "REJECTED";
		}
		int open = 0;
		for (DsTransferSession session : sessions.values()) {
			if (actor.equals(session.actor)) {
				open++;
			}
		}
		if (open >= DsAssetLimits.MAX_SESSIONS || sessions.size() >= 32
                || sessions.values().stream().mapToLong(s -> s.totalBytes).sum() + totalBytes > 32L * 1024 * 1024) {
			return "REJECTED";
		}
		sessions.put(key, new DsTransferSession(actor, totalBytes, chunks, hash, now));
		return "OK";
	}

	public synchronized String chunk(String actor, String transferId, int index, byte[] data) {
		DsTransferSession session = sessions.get(key(actor, transferId));
		if (session == null || session.done || data == null || index < 0 || index >= session.chunks
				|| data.length == 0 || data.length > DsAssetLimits.MAX_CHUNK) {
			return "REJECTED";
		}
		byte[] previous = session.parts[index];
		if (previous != null) {
			return Arrays.equals(previous, data) ? "OK" : reject(actor, transferId);
		}
		if ((long) session.bytes + data.length > session.totalBytes) return reject(actor, transferId);
        session.bytes += data.length;
        session.parts[index] = data.clone();
		session.received++;
		return "OK";
	}

	public synchronized String end(String actor, String transferId, String hash) {
		DsTransferSession session = sessions.get(key(actor, transferId));
		if (session == null || !hashOk(hash) || !hash.equals(session.hash)) {
			return "REJECTED";
		}
		if (session.done) {
			return "OK";
		}
		if (session.received != session.chunks) {
			return "REJECTED";
		}
		int size = 0;
		for (byte[] part : session.parts) {
			if (part == null) {
				return "REJECTED";
			}
			size += part.length;
		}
		if (size != session.totalBytes) {
			return "REJECTED";
		}
		byte[] all = new byte[size];
		int cursor = 0;
		for (byte[] part : session.parts) {
			System.arraycopy(part, 0, all, cursor, part.length);
			cursor += part.length;
		}
		if (!session.hash.equals(DsBlueprintService.sha(all))) {
			return reject(actor, transferId);
		}
		Arrays.fill(session.parts, null);
		session.body = all;
		session.done = true;
		return "OK";
	}

	public synchronized byte[] take(String actor, String transferId) {
		DsTransferSession session = sessions.get(key(actor, transferId));
		if (session == null || session.body == null) return null;
        sessions.remove(key(actor, transferId));
        return session.body;
	}

	public synchronized void expire(long now) {
		Iterator<Map.Entry<String, DsTransferSession>> it = sessions.entrySet().iterator();
		while (it.hasNext()) {
			DsTransferSession session = it.next().getValue();
			if (now < session.started || now - session.started > 200L) {
				it.remove();
			}
		}
	}

    public synchronized void cancel(String actor, String transferId) { sessions.remove(key(actor, transferId)); }
    public synchronized boolean contains(String actor, String transferId) { return sessions.containsKey(key(actor, transferId)); }

    public synchronized void disconnect(String actor) { sessions.values().removeIf(s -> s.actor.equals(actor)); }

	public synchronized void clear() {
		sessions.clear();
	}

	private String reject(String actor, String transferId) {
		sessions.remove(key(actor, transferId));
		return "REJECTED";
	}

	private static boolean id(String value) {
		return value != null && !value.isBlank() && value.length() <= DsAssetLimits.MAX_NAME && value.chars().noneMatch(Character::isISOControl);
	}

	private static boolean hashOk(String hash) {
		return hash != null && hash.matches("[a-f0-9]{64}");
	}

	private static String key(String actor, String transferId) {
		return actor + "\0" + transferId;
	}

}
