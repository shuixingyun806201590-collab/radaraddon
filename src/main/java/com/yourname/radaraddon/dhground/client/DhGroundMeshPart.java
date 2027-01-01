package com.yourname.radaraddon.dhground.client;

/**
 * FAR-MESH: one uploaded part of a tier's buffer (a tier is drawn as a few, so one goes up a frame; DhGroundMesh). Render thread.
 * Stutter 11-24: a part is a place (`group`, PART_SIDE x PART_SIDE tiles) and knows its bytes' `hash`: built again the same, it
 * is kept on the GPU, not uploaded again.
 */
final class DhGroundMeshPart {
	final DhGroundTerrainBuffer buffer;
	final int vertices;
	final long group, hash;
	final boolean hasWater;
	final DhGroundPartBounds bounds;

	DhGroundMeshPart(DhGroundTerrainBuffer buffer, int vertices) {
		this(buffer, vertices, Long.MIN_VALUE, 0);
	}

	DhGroundMeshPart(DhGroundTerrainBuffer buffer, int vertices, long group, long hash) {
		this(buffer, vertices, group, hash, true); // unknown: retain all draws
	}

	DhGroundMeshPart(DhGroundTerrainBuffer buffer, int vertices, long group, long hash, boolean hasWater) {
		this(buffer, vertices, group, hash, hasWater, null);
	}

	DhGroundMeshPart(DhGroundTerrainBuffer buffer, int vertices, long group, long hash, boolean hasWater, DhGroundPartBounds bounds) {
		this.bounds = bounds;
		this.hasWater = hasWater;
		this.buffer = buffer;
		this.vertices = vertices;
		this.group = group;
		this.hash = hash;
	}

	/** 64 bits of a part's vertex bytes (CRC32 and Adler32 of them, and their length): the same only for the same bytes, but by chance 2^-64. */
	static long hash(java.nio.ByteBuffer bytes) {
		// Hash the same attribute bytes that the indexed path compares. The builder reuses
		// storage and leaves the byte after the normal untouched, including unindexed parts.
		if (bytes.remaining() % 32 == 0) {
			if (bytes.isReadOnly()) bytes = java.nio.ByteBuffer.allocate(bytes.remaining()).put(bytes.duplicate()).flip();
			for (int i = bytes.position() + 27; i < bytes.limit(); i += 32) bytes.put(i, (byte) 0);
		}
		java.util.zip.CRC32 crc = new java.util.zip.CRC32();
		java.util.zip.Adler32 adler = new java.util.zip.Adler32();
		crc.update(bytes.duplicate());
		adler.update(bytes.duplicate());
		return (crc.getValue() << 32 | adler.getValue()) ^ (long) bytes.remaining() * 0x9E3779B97F4A7C15L;
	}
}
