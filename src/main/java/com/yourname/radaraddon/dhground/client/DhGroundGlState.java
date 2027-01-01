package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * FAR-MESH-SP-B (Fable 11-24: the per-frame glGet calls brought to one batch): the GL state the mesh's pass after a shader pack's
 * composite changes, read once from GL before it and written back once after it. What is read is what GL has, not
 * RenderSystem's cache (the pack may have set it directly); the colour mask goes back through RenderSystem too so its cache
 * agrees. Top-level (project rule); one instance, render thread only.
 */
public final class DhGroundGlState {
	// The non-pack G/W path owns stencil enable, but never changes clip
	// distances, rasterizer discard or clear colour. All other callers (in
	// particular Iris/HDR) keep their full snapshot and restore contract.
	private final boolean composite;
	boolean stencilTest;

	public DhGroundGlState() { this(false); }
	private DhGroundGlState(boolean composite) { this.composite = composite; }
	static DhGroundGlState forComposite() { return new DhGroundGlState(true); }

	/** Only the resolved Minecraft colour target, never a GUI or pack attachment set. */
	public static boolean worldColourTarget() {
		var mc = net.minecraft.client.Minecraft.getInstance();
		if (mc.level == null || mc.screen != null || mc.getOverlay() != null) return false;
		var target = mc.getMainRenderTarget();
		if (target.frameBufferId <= 0 || target.viewWidth <= 0 || target.viewHeight <= 0
				|| GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != target.frameBufferId
				|| GL11.glGetInteger(GL20.GL_DRAW_BUFFER0) != GL30.GL_COLOR_ATTACHMENT0) return false;
		int count = GL11.glGetInteger(GL20.GL_MAX_DRAW_BUFFERS);
		for (int i = 1; i < count; ++i)
			if (GL11.glGetInteger(GL20.GL_DRAW_BUFFER0 + i) != GL11.GL_NONE) return false;
		return true;
	}

	static final int UNITS = 9; // macro, integer ownership/shadow and world lightmap samplers
	int drawFbo, readFbo, program, vao, activeTexture, depthFunc, clipBits, blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha, blendEquationRgb, blendEquationAlpha;

	double clearDepth;
	private final java.nio.IntBuffer viewport = BufferUtils.createIntBuffer(4);
	final int[] textures = new int[UNITS];
	boolean blend, depthTest, cull, scissor, depthMask, rasterDiscard;
	final boolean[] colourMask = new boolean[4];
	private final java.nio.FloatBuffer clearColour = BufferUtils.createFloatBuffer(4);
	private final ByteBuffer mask = BufferUtils.createByteBuffer(16);

	void save() {
		drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
		program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
		activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		for (int u = 0; u < UNITS; u++) {
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
			textures[u] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		}
		GL13.glActiveTexture(activeTexture);
		blend = GL11.glIsEnabled(GL11.GL_BLEND);
		blendSrcRgb = GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_RGB);
		blendDstRgb = GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_RGB);
		blendSrcAlpha = GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_SRC_ALPHA);
		blendDstAlpha = GL11.glGetInteger(org.lwjgl.opengl.GL14.GL_BLEND_DST_ALPHA);
		blendEquationRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
		blendEquationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
		clearDepth = GL11.glGetDouble(GL11.GL_DEPTH_CLEAR_VALUE);
		depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
		depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
		mask.clear();
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
		for (int i = 0; i < 4; i++) colourMask[i] = mask.get(i) != 0;
		if (composite) {
			stencilTest = GL11.glIsEnabled(GL11.GL_STENCIL_TEST);
		} else {
			GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColour);
			clipBits = 0;
			for (int c = 0; c < 8; c++) if (GL11.glIsEnabled(GL30.GL_CLIP_DISTANCE0 + c)) clipBits |= 1 << c;
			rasterDiscard = GL11.glIsEnabled(GL30.GL_RASTERIZER_DISCARD);
		}
	}

	void restore() { restore(false); }

	// HDR uses indexed blend/mask operations only; avoid broadcasting the
	// draw-buffer-zero settings to every shader-pack MRT attachment.
	void restore(boolean indexedBlendMask) {
		GL30.glBindVertexArray(vao);
		GL20.glUseProgram(program);
		for (int u = UNITS - 1; u >= 0; u--) {
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[u]);
		}
		GL13.glActiveTexture(activeTexture);
		if (indexedBlendMask) {
			if(blend) GL30.glEnablei(GL11.GL_BLEND,0); else GL30.glDisablei(GL11.GL_BLEND,0);
			org.lwjgl.opengl.GL40.glBlendFuncSeparatei(0,blendSrcRgb,blendDstRgb,blendSrcAlpha,blendDstAlpha);
			org.lwjgl.opengl.GL40.glBlendEquationSeparatei(0,blendEquationRgb,blendEquationAlpha);
		} else {
			set(GL11.GL_BLEND, blend);
			org.lwjgl.opengl.GL14.glBlendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
			GL20.glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha);
		}
		GL11.glClearDepth(clearDepth);
		set(GL11.GL_DEPTH_TEST, depthTest);
		set(GL11.GL_CULL_FACE, cull);
		set(GL11.GL_SCISSOR_TEST, scissor);
		GL11.glDepthMask(depthMask);
		GL11.glDepthFunc(depthFunc);
		if (indexedBlendMask) GL30.glColorMaski(0,colourMask[0],colourMask[1],colourMask[2],colourMask[3]);
		else {
			RenderSystem.colorMask(colourMask[0], colourMask[1], colourMask[2], colourMask[3]);
			GL11.glColorMask(colourMask[0], colourMask[1], colourMask[2], colourMask[3]);
		}
		if (composite) {
			set(GL11.GL_STENCIL_TEST, stencilTest);
		} else {
			GL11.glClearColor(clearColour.get(0), clearColour.get(1), clearColour.get(2), clearColour.get(3));
			for (int c = 0; c < 8; c++) set(GL30.GL_CLIP_DISTANCE0 + c, (clipBits & 1 << c) != 0);
			set(GL30.GL_RASTERIZER_DISCARD, rasterDiscard);
		}
		if (drawFbo == readFbo) {
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, drawFbo);
		} else {
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
		}
		GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
	}

	/**
	 * After {@link #restore}: the game's own caches (GlStateManager's texture bindings and active unit, its blend function and
	 * depth function) told what GL now has, for what was changed through them in between; each call there is skipped only
	 * where its cache already holds the value GL was put back to.
	 */
	void syncCaches() {
		for (int u = UNITS - 1; u >= 0; u--) {
			// Raw GL was restored first. The cached active unit may still differ;
			// if _activeTexture short-circuits, _bindTexture must not hit another unit.
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);
			com.mojang.blaze3d.platform.GlStateManager._activeTexture(GL13.GL_TEXTURE0 + u);
			com.mojang.blaze3d.platform.GlStateManager._bindTexture(textures[u]);
		}
		GL13.glActiveTexture(activeTexture);
		com.mojang.blaze3d.platform.GlStateManager._activeTexture(activeTexture);
		RenderSystem.blendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
		RenderSystem.depthFunc(depthFunc);
	}

	private static void set(int cap, boolean on) {
		if (on) GL11.glEnable(cap);
		else GL11.glDisable(cap);
	}
}

