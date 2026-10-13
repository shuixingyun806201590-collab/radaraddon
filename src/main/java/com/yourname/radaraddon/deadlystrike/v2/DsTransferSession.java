package com.yourname.radaraddon.deadlystrike.v2;

public final class DsTransferSession {
	final String actor;
	final int totalBytes;
	final int chunks;
	final String hash;
	final long started;
	final byte[][] parts;
	int received;
    int bytes;
	byte[] body;
	boolean done;

	DsTransferSession(String actor, int totalBytes, int chunks, String hash, long now) {
		this.actor = actor;
		this.totalBytes = totalBytes;
		this.chunks = chunks;
		this.hash = hash;
		this.started = now;
		this.parts = new byte[chunks][];
	}

	boolean sameBegin(int totalBytes, int chunks, String hash) {
		return this.totalBytes == totalBytes && this.chunks == chunks && this.hash.equals(hash);
	}
}
