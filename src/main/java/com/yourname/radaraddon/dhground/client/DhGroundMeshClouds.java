package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;

/**
 * FAR-MESH ⑩ (PL-025 §8, plan agreed with Fable 11-24; meshClouds, off by default): a far cloud layer of our own, a flat ring at
 * the cloud base (meshCloudY) from beyond vanilla's clouds out to the mesh's edge, bent with the made-up planet like the mesh.
 * Its cover a made-up pattern (smooth value noise per pixel, far_cloud.fsh, the ground shadows' own: a shadow under its cloud),
 * drifting; lit by vanilla's cloud colour now, gone into the haze the farther. Drawn after the mesh, tested against its depth (mountains in front), not written. Vanilla's clouds are
 * left as they are (hiding them high up is a later step). Top-level (project rule); render thread.
 */
final class DhGroundMeshClouds {
	private DhGroundMeshClouds() {
	}

	static final int RINGS = 28, AROUND = 72;
	private static final double[] RADII=new double[RINGS+1], ACOS=new double[AROUND+1], ASIN=new double[AROUND+1];
	private static final float[] X=new float[(RINGS+1)*(AROUND+1)], Z=X.clone(), Y=new float[RINGS+1], ALPHA=Y.clone();
	private static double cachedInner=Double.NaN,cachedReach=Double.NaN;
	private static final boolean VBO_CACHE=!Boolean.getBoolean("radar.farmesh.opt.noCloudVbo");
	private static final DhGroundCloudKey PREPARED = new DhGroundCloudKey();
	private static final DhGroundCloudRows LIVE_ROWS = new DhGroundCloudRows(RINGS + 1);
	private static final DhGroundCloudRows PREVIOUS_ROWS = new DhGroundCloudRows(RINGS + 1);
	private static VertexBuffer cached, dynamic;
	static final boolean DYNAMIC_GPU=Boolean.getBoolean("radar.farmesh.opt.cloudGpu");
	private static double dynamicInner=Double.NaN,dynamicReach=Double.NaN;
	private static final float[] ROW_UNIFORMS=new float[(RINGS+1)*2];
	private static ShaderInstance dynamicUniformShader;
	private static int uRows;
	private static long dynamicDraws,dynamicBuilds;
	private static long hits,builds,streamed;
	static String status() { return "; cloud VBO hits/builds/streamed " + hits + "/" + builds + "/" + streamed + "; cloud GPU experiment " + DYNAMIC_GPU + ", draws/builds " + dynamicDraws + "/" + dynamicBuilds; }
	static {
		for(int k=0;k<=AROUND;k++) { double a=2*Math.PI*k/AROUND; ACOS[k]=Math.cos(a); ASIN[k]=Math.sin(a); }
	}
	private static void prepare(double inner,double fadeIn,double reach,double y,double curve,float rain) {
		if(inner!=cachedInner || reach!=cachedReach) {
			for(int i=0;i<=RINGS;i++) {
				double r=RADII[i]=ring(i,inner,reach);
				for(int k=0;k<=AROUND;k++) { int at=i*(AROUND+1)+k; X[at]=(float)(ACOS[k]*r); Z[at]=(float)(ASIN[k]*r); }
			}
			cachedInner=inner; cachedReach=reach;
		}
		for(int i=0;i<=RINGS;i++) {
			double r=RADII[i]; Y[i]=(float)(y-sink(r)*curve);
			ALPHA[i]=(float)(DhGroundMeshSky.smooth(inner,fadeIn,r)*(1-DhGroundMeshSky.smooth(0.85*reach,reach,r))*Math.min(1,0.85+0.3*rain));
		}
	}

	/** `cloudY` the base; `curve` the mesh's FarCurve (1 / 2R scaled); `reach` the mesh's edge; `haze` its colour, `hazeL` its length. */
	static void draw(Matrix4f pose, Matrix4f projection, double camX, double camY, double camZ, double cloudY, double curve, double reach,
		float[] fog, float[] haze, double hazeL, double time, float rain) {
		ShaderInstance gpu=DhGroundMeshShader.cloudDynamic();
		boolean parametric=DYNAMIC_GPU && gpu!=null;
		ShaderInstance sh=parametric?gpu:DhGroundMeshShader.cloud();
		var level = Minecraft.getInstance().level;
		if (sh == null || level == null) return;
		double inner = Math.max(256, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0), fadeIn = inner * 1.4;
		if (reach <= fadeIn) return;
		double y = cloudY - camY, cloudL = 2 * hazeL;
		// (AIRC 11-25, 0.1.6.9: soft edges, each cloud over its shadow: the cover per pixel in far_cloud.fsh from the ground shadows'
		// own pattern and place (DhGroundMesh.CLOUD_X / Z); lit as vanilla's clouds are now (Level.getCloudColor: dark at night,
		// grey in rain, the sunset's tint as vanilla gives it))
		net.minecraft.world.phys.Vec3 lit = level.getCloudColor(Minecraft.getInstance().getFrameTime());
		sh.safeGetUniform("FarCloud").set(DhGroundMesh.CLOUD_X, DhGroundMesh.CLOUD_Z, 0f, 0f);
		sh.safeGetUniform("CloudMacroOffset").set(DhGroundMesh.CLOUD_MACRO_X,DhGroundMesh.CLOUD_MACRO_Z);
		sh.safeGetUniform("CloudLight").set((float) lit.x, (float) lit.y, (float) lit.z);
		sh.safeGetUniform("CloudHaze").set(haze[0], haze[1], haze[2]);
		sh.safeGetUniform("CloudHazeL").set((float) cloudL, 0f);
		float air = level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? DhGroundHighAir.weight(camY-level.getSeaLevel()) : 0f;
		double aboveCloud = Math.max(0,camY-cloudY);
		double tangent = curve > 0 ? DhGroundHighAir.tangentDistance(aboveCloud, 1.0/(2.0*curve), curveFrom) : reach;
		float cloudEdge = (float)Math.min(reach,tangent);
		sh.safeGetUniform("CloudAir").set(air,(float)aboveCloud,Math.max(1f,cloudEdge),1f-rain);
		sh.safeGetUniform("CloudDebug").set(Boolean.getBoolean("radaraddon.farmesh.cloudDebug") ? 1f : 0f);
		RenderSystem.backupProjectionMatrix();
		RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
		RenderSystem.setShader(() -> sh);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		// The uniforms above use the current camera and weather on every draw.
		// Only reuse a buffer if every coordinate and alpha it would contain agrees.
		// A flat ring has one camera-relative height. Supply that exact float to the shader
		// so vertical camera motion can keep the same VBO. Resource packs without this
		// active uniform and the experimental row shader keep their baked vertex heights.
		Uniform flatHeight = parametric ? null : sh.getUniform("FlatCloudHeight");
		double vertexY = y;
		if (flatHeight != null && flatHeight.getLocation() >= 0
				&& flatHeight.getType() == Uniform.UT_FLOAT2 && flatHeight.getCount() == 2) {
			boolean flat = VBO_CACHE && curve == 0.0;
			flatHeight.set(flat ? 1f : 0f, flat ? (float) y : 0f);
			if (flat) vertexY = 0.0;
		}
		if (!PREPARED.matches(inner, reach, vertexY, curve, curveFrom, rain)) {
			prepare(inner, fadeIn, reach, vertexY, curve, rain);
			PREPARED.set(inner, reach, vertexY, curve, curveFrom, rain);
		}
		boolean cacheGeometry = !parametric && VBO_CACHE;
		boolean hit = cacheGeometry && cached != null && LIVE_ROWS.matches(inner, reach, Y, ALPHA);
		boolean promote = cacheGeometry && !hit && PREVIOUS_ROWS.matches(inner, reach, Y, ALPHA);
		BufferBuilder.RenderedBuffer data=null;
		if (!parametric && !hit) {
			BufferBuilder bb=Tesselator.getInstance().getBuilder();
			bb.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
			for(int i=0;i<RINGS;i++) for(int k=0;k<AROUND;k++) {
				vertex(bb,i,k); vertex(bb,i+1,k); vertex(bb,i+1,k+1); vertex(bb,i,k+1);
			}
			data=bb.end();
		}
		if (cacheGeometry) PREVIOUS_ROWS.set(inner, reach, Y, ALPHA);
		// (AIRC review 11-25: the vertices camera-relative in world axes (far_cloud.vsh adds FarCloud.xy to Position.xz for the
		// pattern), the view's turn in the model-view matrix, not on the CPU: the pattern then stays on the world as the head turns)
		var mvs = RenderSystem.getModelViewStack();
		mvs.pushPose();
		mvs.mulPoseMatrix(pose);
		RenderSystem.applyModelViewMatrix();
		try {
		if(parametric) drawDynamic(sh,projection,inner,reach);
		else if(hit || promote) {
			if(promote) {
				if(cached==null) cached=new VertexBuffer(VertexBuffer.Usage.STATIC);
				cached.bind();
				cached.upload(data);
				LIVE_ROWS.set(inner, reach, Y, ALPHA);
				builds++;
			} else { cached.bind(); hits++; }
			try { cached.drawWithShader(RenderSystem.getModelViewMatrix(),projection,sh); }
			finally { VertexBuffer.unbind(); }
		} else {
			BufferUploader.drawWithShader(data);
			streamed++;
		}
		} finally {
			mvs.popPose();
			RenderSystem.applyModelViewMatrix();
			RenderSystem.depthMask(true);
			RenderSystem.disableBlend();
			RenderSystem.enableCull();
			RenderSystem.restoreProjectionMatrix();
		}
	}

	/** Static X/Z plus radial-row index; update only 29 exact Y/alpha pairs.
	 * CPU computes legacy byte alpha, preserving its quantization.
	 */
	private static void drawDynamic(ShaderInstance sh,Matrix4f projection,double inner,double reach) {
		if(dynamic==null || dynamicInner!=inner || dynamicReach!=reach) {
			BufferBuilder bb=Tesselator.getInstance().getBuilder();
			bb.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
			for(int i=0;i<RINGS;i++) for(int k=0;k<AROUND;k++) {
				rowVertex(bb,i,k); rowVertex(bb,i+1,k); rowVertex(bb,i+1,k+1); rowVertex(bb,i,k+1);
			}
			if(dynamic==null) dynamic=new VertexBuffer(VertexBuffer.Usage.STATIC);
			dynamic.bind(); dynamic.upload(bb.end());
			dynamicInner=inner; dynamicReach=reach; dynamicBuilds++;
		} else dynamic.bind();
		for(int i=0;i<=RINGS;i++) {
			ROW_UNIFORMS[2*i]=Y[i];
			ROW_UNIFORMS[2*i+1]=((int)(ALPHA[i]*255f)&255)/255f;
		}
		try {
			if(sh.MODEL_VIEW_MATRIX!=null) sh.MODEL_VIEW_MATRIX.set(RenderSystem.getModelViewMatrix());
			if(sh.PROJECTION_MATRIX!=null) sh.PROJECTION_MATRIX.set(projection);
			sh.apply();
			if(dynamicUniformShader!=sh) {
				int program=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM);
				uRows=org.lwjgl.opengl.GL20.glGetUniformLocation(program,"CloudRows[0]");
				dynamicUniformShader=sh;
			}
			org.lwjgl.opengl.GL20.glUniform2fv(uRows,ROW_UNIFORMS);
			dynamic.draw(); dynamicDraws++;
		} finally { sh.clear(); VertexBuffer.unbind(); }
	}
	private static void rowVertex(BufferBuilder bb,int i,int k) {
		int at=i*(AROUND+1)+k;
		bb.vertex(X[at],i,Z[at]).color(255,255,255,255).endVertex();
	}

	/** Ring radii, closer together near (geometric from `inner` to `reach`). */
	static double ring(int i, double inner, double reach) {
		return inner * Math.pow(reach / inner, (double) i / RINGS);
	}

	/** Where the curve starts (blocks): DhGroundMesh.curveFrom on composite frames, 0 otherwise (as the mesh's FarCurveFrom). */
	static double curveFrom;

	private static double sink(double r) {
		if (curveFrom <= 0) return r * r;
		double past = Math.max(0, r - curveFrom);
		return past * past;
	}

	private static void vertex(BufferBuilder bb,int i,int k) {
		int at=i*(AROUND+1)+k;
		bb.vertex(X[at],Y[i],Z[at]).color(1f,1f,1f,ALPHA[i]).endVertex();
	}

	static void release() {
		if(cached!=null) { cached.close(); cached=null; }
		if(dynamic!=null) { dynamic.close(); dynamic=null; }
		dynamicInner=dynamicReach=Double.NaN; dynamicUniformShader=null;
		dynamicDraws=dynamicBuilds=0;
		PREPARED.clear(); LIVE_ROWS.clear(); PREVIOUS_ROWS.clear();
		cachedInner=cachedReach=Double.NaN;
		hits=builds=streamed=0;
	}
}
