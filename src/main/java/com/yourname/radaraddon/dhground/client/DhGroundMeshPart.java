package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;

/** FAR-MESH: one uploaded part of a tier's buffer (a tier is drawn as a few, so one goes up a frame; DhGroundMesh). Render thread. */
final class DhGroundMeshPart {
	final VertexBuffer buffer;
	final int vertices;

	DhGroundMeshPart(VertexBuffer buffer, int vertices) {
		this.buffer = buffer;
		this.vertices = vertices;
	}
}
