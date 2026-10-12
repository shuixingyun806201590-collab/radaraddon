package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexBuffer;

/** 手办静态网格。顶层类，不挂在渲染事件上。 */
public final class DsFigurineMesh {

	public final VertexBuffer buffer;
	public final VertexBuffer shadow;
	public final DsFigurineLit lit;
	public final int revision;

	public DsFigurineMesh(VertexBuffer buffer, VertexBuffer shadow, DsFigurineLit lit, int revision) {
		this.buffer = buffer;
		this.shadow = shadow;
		this.lit = lit;
		this.revision = revision;
	}

	public void close() {
		closeOne(buffer);
		closeOne(shadow);
		if (lit != null) {
			lit.close();
		}
	}

	private static void closeOne(VertexBuffer buffer) {
		if (buffer == null) {
			return;
		}
		try {
			buffer.close();
		} catch (Throwable ignored) {
		}
	}
}
