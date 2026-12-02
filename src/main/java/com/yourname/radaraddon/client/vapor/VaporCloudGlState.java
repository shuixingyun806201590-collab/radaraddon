package com.yourname.radaraddon.client.vapor;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL40;

/** The state changed by the cloud batch; WorldColorBuffer itself restores the pack's textures and framebuffers. */
final class VaporCloudGlState {
	private boolean depth, write, cull;
	private int program, buffers, indexedBlend;
	private boolean[] blendEnabled = new boolean[0];
	/** Per draw-buffer source/destination RGB/alpha factors and RGB/alpha equations; reused across frames. */
	private int[] blend = new int[0];
	private float r, g, b, a;
	private ShaderInstance shader;

	void save() {
		depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		buffers = Math.max(1, GL11.glGetInteger(GL20.GL_MAX_DRAW_BUFFERS));
		if (blendEnabled.length != buffers) {
			blendEnabled = new boolean[buffers];
			blend = new int[buffers * 6];
		}
		// Indexed enable state exists in GL 3.0. Independent factors/equations require GL 4.0 or this extension.
		var capabilities = GL.getCapabilities();
		indexedBlend = capabilities.OpenGL40 ? 1 : capabilities.GL_ARB_draw_buffers_blend ? 2 : 0;
		for (int i = 0; i < buffers; i++) {
			blendEnabled[i] = GL30.glIsEnabledi(GL11.GL_BLEND, i);
			if (indexedBlend != 0) readBlend(i);
		}
		if (indexedBlend == 0) {
			blend[0] = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB); blend[1] = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
			blend[2] = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA); blend[3] = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
			blend[4] = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB); blend[5] = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
		}
		program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		shader = RenderSystem.getShader();
		float[] color = RenderSystem.getShaderColor();
		r = color[0]; g = color[1]; b = color[2]; a = color[3];
	}

	/**
	 * Keep Minecraft's cache and actual GL state aligned. A pack can have changed raw/indexed state behind that cache;
	 * cache-only enableBlend/depthMask calls can therefore be no-ops even when the cloud requires different GL state.
	 */
	void prepare() {
		RenderSystem.enableBlend();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glEnable(GL11.GL_DEPTH_TEST);
		GL11.glDepthMask(false);
		GL11.glDisable(GL11.GL_CULL_FACE);
		GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
		GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
	}

	void restore() {
		if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
		RenderSystem.depthMask(write);
		if (blendEnabled[0]) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
		if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
		RenderSystem.blendFuncSeparate(blend[0], blend[1], blend[2], blend[3]);
		setEnabled(GL11.GL_DEPTH_TEST, depth);
		GL11.glDepthMask(write);
		setEnabled(GL11.GL_CULL_FACE, cull);
		GL14.glBlendFuncSeparate(blend[0], blend[1], blend[2], blend[3]);
		GL20.glBlendEquationSeparate(blend[4], blend[5]);
		// The preceding global calls synchronise the Minecraft cache but broadcast to all attachments. Restore the actual
		// per-attachment state last; a final global blend call here would corrupt the pack's MRT targets again.
		for (int i = 0; i < buffers; i++) {
			if (blendEnabled[i]) GL30.glEnablei(GL11.GL_BLEND, i); else GL30.glDisablei(GL11.GL_BLEND, i);
			int p = i * 6;
			if (indexedBlend == 1) {
				GL40.glBlendFuncSeparatei(i, blend[p], blend[p + 1], blend[p + 2], blend[p + 3]);
				GL40.glBlendEquationSeparatei(i, blend[p + 4], blend[p + 5]);
			} else if (indexedBlend == 2) {
				ARBDrawBuffersBlend.glBlendFuncSeparateiARB(i, blend[p], blend[p + 1], blend[p + 2], blend[p + 3]);
				ARBDrawBuffersBlend.glBlendEquationSeparateiARB(i, blend[p + 4], blend[p + 5]);
			}
		}
		RenderSystem.setShaderColor(r, g, b, a);
		RenderSystem.setShader(() -> shader);
		GlStateManager._glUseProgram(program);
	}

	private void readBlend(int i) {
		int p = i * 6;
		blend[p] = GL30.glGetIntegeri(GL14.GL_BLEND_SRC_RGB, i); blend[p + 1] = GL30.glGetIntegeri(GL14.GL_BLEND_DST_RGB, i);
		blend[p + 2] = GL30.glGetIntegeri(GL14.GL_BLEND_SRC_ALPHA, i); blend[p + 3] = GL30.glGetIntegeri(GL14.GL_BLEND_DST_ALPHA, i);
		blend[p + 4] = GL30.glGetIntegeri(GL20.GL_BLEND_EQUATION_RGB, i); blend[p + 5] = GL30.glGetIntegeri(GL20.GL_BLEND_EQUATION_ALPHA, i);
	}

	private static void setEnabled(int cap, boolean enabled) {
		if (enabled) GL11.glEnable(cap); else GL11.glDisable(cap);
	}
}
