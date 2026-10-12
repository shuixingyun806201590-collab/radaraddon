package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.resources.ResourceLocation;

/** 手办上玩家皮肤的静态网格。顶层类，不挂在渲染事件上。 */
public final class DsFigurineCrewMesh {

	public final VertexBuffer[] buffers;
	public final ResourceLocation[] skins;
	public final int revision;

	public DsFigurineCrewMesh(VertexBuffer[] buffers, ResourceLocation[] skins, int revision) {
		this.buffers = buffers;
		this.skins = skins;
		this.revision = revision;
	}

	public void close() {
		if (buffers == null) {
			return;
		}
		for (VertexBuffer buffer : buffers) {
			if (buffer == null) {
				continue;
			}
			try {
				buffer.close();
			} catch (Throwable ignored) {
			}
		}
	}
}
