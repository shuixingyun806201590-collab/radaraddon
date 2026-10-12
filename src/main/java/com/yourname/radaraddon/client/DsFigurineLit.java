package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsNdjson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL20;

import java.lang.reflect.Method;

/**
 * 光影开启时把手办交给 Oculus/Iris 的实体管线。
 * 网格只上传一次，顶点光标固定在满光。绘制时改光影的光照矩阵，
 * 让这艘船跟手办方块的天空光、方块光走。不用全局 Tesselator。
 */
public final class DsFigurineLit {

	private static final ResourceLocation LIGHT =
			new ResourceLocation(RadarAddonMod.MOD_ID, "dynamic/ds_figurine_light");
	private static final ResourceLocation VANILLA_LIGHTMAP = new ResourceLocation("dynamic/light_map");
	private static final RenderType HULL = RenderType.entityCutoutNoCull(LIGHT);
	/** 块光 15、天空光 15。绘制时用矩阵把这两个 240 缩放到真实亮度。 */
	private static final int FULL_LIGHT = 15728880;
	private static final float LIGHT_BIAS = 0.03125f;
	private static final float LIGHT_SCALE = 0.00390625f;
	private static DynamicTexture lightTex;
	private static int texStamp = 0xFFFFFFFF;
	private static int cachedProg = -1;
	private static int cachedLoc = -2;
	private static boolean lightLogged;
	private static final float[] MAT = new float[16];

	private static final int CAP = 2000000;
	private static float[] xyz = new float[12 * 1024];
	private static float[] nrm = new float[3 * 1024];
	private static int[] rgb = new int[1024];
	private static int count;
	private static boolean open;

	private static boolean shadowKnown;
	private static Method shadowNow;

	public final float[] xyzMesh;
	public final float[] nrmMesh;
	public final int[] rgbMesh;
	public final int quads;
	private VertexBuffer gpu;
	private boolean gpuFailed;

	private DsFigurineLit(float[] xyzMesh, float[] nrmMesh, int[] rgbMesh, int quads) {
		this.xyzMesh = xyzMesh;
		this.nrmMesh = nrmMesh;
		this.rgbMesh = rgbMesh;
		this.quads = quads;
	}

	public static void begin() {
		open = true;
		count = 0;
	}

	public static void abort() {
		open = false;
		count = 0;
	}

	public static DsFigurineLit end() {
		open = false;
		if (count <= 0) {
			return null;
		}
		int n = count;
		float[] xyzOut = new float[n * 12];
		float[] nrmOut = new float[n * 3];
		int[] rgbOut = new int[n];
		System.arraycopy(xyz, 0, xyzOut, 0, n * 12);
		System.arraycopy(nrm, 0, nrmOut, 0, n * 3);
		System.arraycopy(rgb, 0, rgbOut, 0, n);
		count = 0;
		return new DsFigurineLit(xyzOut, nrmOut, rgbOut, n);
	}

	static void capture(float x1, float y1, float z1, float x2, float y2, float z2,
			float x3, float y3, float z3, float x4, float y4, float z4, int r, int g, int b) {
		if (!open || count >= CAP) {
			return;
		}
		if (count >= rgb.length) {
			int next = Math.min(CAP, Math.max(rgb.length * 2, count + 1));
			xyz = grow(xyz, next * 12);
			nrm = grow(nrm, next * 3);
			rgb = grow(rgb, next);
		}
		int p = count * 12;
		xyz[p] = x1;
		xyz[p + 1] = y1;
		xyz[p + 2] = z1;
		xyz[p + 3] = x2;
		xyz[p + 4] = y2;
		xyz[p + 5] = z2;
		xyz[p + 6] = x3;
		xyz[p + 7] = y3;
		xyz[p + 8] = z3;
		xyz[p + 9] = x4;
		xyz[p + 10] = y4;
		xyz[p + 11] = z4;
		float ax = x2 - x1;
		float ay = y2 - y1;
		float az = z2 - z1;
		float bx = x3 - x1;
		float by = y3 - y1;
		float bz = z3 - z1;
		// 方块面的绕序用这个叉积会朝内，光影会把向阳的甲板算成背光。
		float nx = az * by - ay * bz;
		float ny = ax * bz - az * bx;
		float nz = ay * bx - ax * by;
		float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len < 1.0e-6f) {
			nx = 0f;
			ny = 1f;
			nz = 0f;
		} else {
			nx /= len;
			ny /= len;
			nz /= len;
		}
		int q = count * 3;
		nrm[q] = nx;
		nrm[q + 1] = ny;
		nrm[q + 2] = nz;
		rgb[count] = ((r & 255) << 16) | ((g & 255) << 8) | (b & 255);
		count++;
	}

	/** 网格只上传一次。亮度每帧改光照矩阵，搭方块、挖方块、昼夜变化都不再重传整艘船。 */
	public boolean draw(PoseStack pose, int light) {
		if (pose == null || quads <= 0 || gpuFailed) {
			return false;
		}
		if (shadowPass()) {
			return true;
		}
		if (gpu == null) {
			if (!upload()) {
				gpuFailed = true;
				return false;
			}
		}
		ensureWhite();
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		HULL.setupRenderState();
		gpu.bind();
		ShaderInstance shader = null;
		boolean applied = false;
		boolean steered = false;
		try {
			shader = RenderSystem.getShader();
			if (shader == null) {
				return false;
			}
			bindFrameUniforms(shader, pose.last().pose(), RenderSystem.getProjectionMatrix());
			shader.apply();
			applied = true;
			steered = steerLight(shader, light);
			if (!steered) {
				paintFromLightmap(light);
			}
			gpu.draw();
			return true;
		} catch (Throwable ex) {
			gpuFailed = true;
			return false;
		} finally {
			if (steered && shader != null) {
				restoreLight(shader);
			}
			if (applied && shader != null) {
				try {
					shader.clear();
				} catch (Throwable ignored) {
				}
			}
			VertexBuffer.unbind();
			HULL.clearRenderState();
		}
	}

	public void close() {
		if (gpu == null) {
			return;
		}
		try {
			gpu.close();
		} catch (Throwable ignored) {
		}
		gpu = null;
	}

	private boolean upload() {
		BufferBuilder buf = new BufferBuilder(Math.max(1024, quads * 4 * 36));
		try {
			buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
			int overlay = OverlayTexture.NO_OVERLAY;
			float[] pos = xyzMesh;
			float[] normals = nrmMesh;
			int[] colors = rgbMesh;
			for (int i = 0; i < quads; i++) {
				int p = i * 12;
				int c = colors[i];
				int q = i * 3;
				int r = (c >> 16) & 255;
				int g = (c >> 8) & 255;
				int b = c & 255;
				float nx = normals[q];
				float ny = normals[q + 1];
				float nz = normals[q + 2];
				buf.vertex(pos[p], pos[p + 1], pos[p + 2]).color(r, g, b, 255).uv(0.5f, 0.5f)
						.overlayCoords(overlay).uv2(FULL_LIGHT).normal(nx, ny, nz).endVertex();
				buf.vertex(pos[p + 3], pos[p + 4], pos[p + 5]).color(r, g, b, 255).uv(0.5f, 0.5f)
						.overlayCoords(overlay).uv2(FULL_LIGHT).normal(nx, ny, nz).endVertex();
				buf.vertex(pos[p + 6], pos[p + 7], pos[p + 8]).color(r, g, b, 255).uv(0.5f, 0.5f)
						.overlayCoords(overlay).uv2(FULL_LIGHT).normal(nx, ny, nz).endVertex();
				buf.vertex(pos[p + 9], pos[p + 10], pos[p + 11]).color(r, g, b, 255).uv(0.5f, 0.5f)
						.overlayCoords(overlay).uv2(FULL_LIGHT).normal(nx, ny, nz).endVertex();
			}
			if (gpu != null) {
				gpu.close();
				gpu = null;
			}
			VertexBuffer next = new VertexBuffer(VertexBuffer.Usage.STATIC);
			next.bind();
			next.upload(buf.end());
			VertexBuffer.unbind();
			gpu = next;
			return true;
		} catch (Throwable ex) {
			try {
				buf.discard();
			} catch (Throwable ignored) {
			}
			VertexBuffer.unbind();
			return false;
		}
	}

	/** 1.20.1 的光照参数写在 VertexBuffer 私有路径里，这里只补绘制需要的那几项。 */
	private static void bindFrameUniforms(ShaderInstance shader, org.joml.Matrix4f modelView, org.joml.Matrix4f projection) {
		for (int i = 0; i < 12; i++) {
			shader.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
		}
		if (shader.MODEL_VIEW_MATRIX != null) {
			shader.MODEL_VIEW_MATRIX.set(modelView);
		}
		if (shader.PROJECTION_MATRIX != null) {
			shader.PROJECTION_MATRIX.set(projection);
		}
		if (shader.INVERSE_VIEW_ROTATION_MATRIX != null) {
			shader.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
		}
		if (shader.COLOR_MODULATOR != null) {
			shader.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
		}
		if (shader.GLINT_ALPHA != null) {
			shader.GLINT_ALPHA.set(RenderSystem.getShaderGlintAlpha());
		}
		if (shader.FOG_START != null) {
			shader.FOG_START.set(RenderSystem.getShaderFogStart());
		}
		if (shader.FOG_END != null) {
			shader.FOG_END.set(RenderSystem.getShaderFogEnd());
		}
		if (shader.FOG_COLOR != null) {
			shader.FOG_COLOR.set(RenderSystem.getShaderFogColor());
		}
		if (shader.FOG_SHAPE != null) {
			shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
		}
		if (shader.TEXTURE_MATRIX != null) {
			shader.TEXTURE_MATRIX.set(RenderSystem.getTextureMatrix());
		}
		if (shader.GAME_TIME != null) {
			shader.GAME_TIME.set(RenderSystem.getShaderGameTime());
		}
		if (shader.SCREEN_SIZE != null) {
			com.mojang.blaze3d.platform.Window window = Minecraft.getInstance().getWindow();
			shader.SCREEN_SIZE.set((float) window.getWidth(), (float) window.getHeight());
		}
		RenderSystem.setupShaderLights(shader);
	}

	/**
	 * 顶点里的光是 240,240。Iris 的光照矩阵只上传一次，这里按当前方块光、天空光改缩放，
	 * 画完立刻改回满光，避免后面的生物沿用这艘船的亮度。
	 */
	private static boolean steerLight(ShaderInstance shader, int light) {
		int loc = lightLoc(shader);
		int block = (light >> 4) & 15;
		int sky = (light >> 20) & 15;
		if (!lightLogged) {
			lightLogged = true;
			DsNdjson.log("T", "DsFigurineLit.steerLight", "light",
					"{\"loc\":" + loc + ",\"block\":" + block + ",\"sky\":" + sky + ",\"packed\":" + light + "}");
		}
		if (loc < 0) {
			return false;
		}
		try {
			uploadMat(loc, block / 3840f, sky / 3840f);
			return true;
		} catch (Throwable ex) {
			return false;
		}
	}

	private static void restoreLight(ShaderInstance shader) {
		int loc = lightLoc(shader);
		if (loc < 0) {
			return;
		}
		try {
			uploadMat(loc, LIGHT_SCALE, LIGHT_SCALE);
		} catch (Throwable ignored) {
		}
	}

	private static void uploadMat(int loc, float sx, float sy) {
		for (int i = 0; i < 16; i++) {
			MAT[i] = 0f;
		}
		MAT[0] = sx;
		MAT[5] = sy;
		MAT[10] = LIGHT_SCALE;
		MAT[12] = LIGHT_BIAS;
		MAT[13] = LIGHT_BIAS;
		MAT[14] = LIGHT_BIAS;
		MAT[15] = 1f;
		GL20.glUniformMatrix4fv(loc, false, MAT);
	}

	private static int lightLoc(ShaderInstance shader) {
		int prog = shader.getId();
		if (prog != cachedProg) {
			cachedProg = prog;
			cachedLoc = GL20.glGetUniformLocation(prog, "iris_LightmapTextureMatrix");
		}
		return cachedLoc;
	}

	private static void ensureWhite() {
		if (lightTex == null) {
			NativeImage img = new NativeImage(1, 1, false);
			img.setPixelRGBA(0, 0, 0xFFFFFFFF);
			lightTex = new DynamicTexture(img);
			Minecraft.getInstance().getTextureManager().register(LIGHT, lightTex);
			texStamp = 0xFFFFFFFF;
			return;
		}
		if (texStamp == 0xFFFFFFFF) {
			return;
		}
		lightTex.getPixels().setPixelRGBA(0, 0, 0xFFFFFFFF);
		lightTex.upload();
		texStamp = 0xFFFFFFFF;
	}

	/** 光影没把光照矩阵暴露出来时，改读原版光贴图，昼夜变化才会进到这 1 像素上。 */
	private static void paintFromLightmap(int light) {
		if (lightTex == null) {
			ensureWhite();
		}
		int block = (light >> 4) & 15;
		int sky = (light >> 20) & 15;
		int pixel = 0xFFFFFFFF;
		try {
			AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(VANILLA_LIGHTMAP);
			if (tex instanceof DynamicTexture dyn && dyn.getPixels() != null) {
				pixel = dyn.getPixels().getPixelRGBA(block, sky);
			}
		} catch (Throwable ignored) {
		}
		if (pixel == texStamp) {
			return;
		}
		texStamp = pixel;
		lightTex.getPixels().setPixelRGBA(0, 0, pixel);
		lightTex.upload();
	}

	private static boolean shadowPass() {
		if (!shadowKnown) {
			shadowKnown = true;
			try {
				Class<?> cls = Class.forName("net.irisshaders.iris.shadows.ShadowRenderingState");
				shadowNow = cls.getMethod("areShadowsCurrentlyBeingRendered");
			} catch (Throwable ignored) {
				shadowNow = null;
			}
		}
		if (shadowNow == null) {
			return false;
		}
		try {
			Object v = shadowNow.invoke(null);
			return v instanceof Boolean on && on;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static float[] grow(float[] src, int n) {
		float[] next = new float[n];
		System.arraycopy(src, 0, next, 0, src.length);
		return next;
	}

	private static int[] grow(int[] src, int n) {
		int[] next = new int[n];
		System.arraycopy(src, 0, next, 0, src.length);
		return next;
	}
}
