package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Render-thread view of the terrain depth belonging to this camera and frame. */
public final class FarFxDepth {
    static ShaderInstance soldier, color, tex, particle, smoke, model;
    private static int depth, legacy, width, height, demand;
    private static float near, far;
    private static float solidNear, solidFar;
    private static boolean solidSaved, weaponPass;
    private static int cloudGround;
    private static float groundNear, groundFar;
    private static ClientLevel level;
    private FarFxDepth() {}

    static void beginFrame() {
        if (com.yourname.radaraddon.client.ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        depth = cloudGround = 0;
        solidNear = solidFar = 0;
        solidSaved = weaponPass = false;
        dhTaken = false;
        level = Minecraft.getInstance().level;
        if (demand > 0) demand--;
    }
    static void publishCloudGround(int texture, float n, float f) {
        cloudGround = texture;
        groundNear = n;
        groundFar = f;
    }
    static void endCloudGround() { cloudGround = 0; }

    /** Only G owns this image before W re-primes it with translucent depths. */
    public static int cloudGroundTexture() {
        return level != null && level == Minecraft.getInstance().level ? cloudGround : 0;
    }
    public static float cloudGroundNear() { return groundNear; }
    public static float cloudGroundFar() { return groundFar; }

    static void publish(int texture, float nearPlane, float farPlane) {
        if (com.yourname.radaraddon.client.ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        depth = texture;
        near = nearPlane;
        far = farPlane;
    }
    public static boolean available() {
        return depth != 0 && color != null && tex != null && particle != null && smoke != null && near > 0 && far > near
            && level != null && level == Minecraft.getInstance().level;
    }
    public static boolean enabled() {
        return color != null && tex != null && particle != null && smoke != null && DhGroundMesh.on()
            && !com.yourname.radaraddon.client.ParticleWaterDepth.skipFrame() && !ShaderPipelineCompat.shadowPass();
    }
    public static boolean shadersReady() {
        return color != null && tex != null && particleReady();
    }

    // The water pass primes the same attachment again using translucent scene depth.
    // Preserve terrain before that happens, only if a weapon pass will actually draw.
    static void opaqueGround(float n, float f) { solidNear = n; solidFar = f; }

    public static void saveWeaponGround() {
        if (solidSaved || solidNear <= 0 || solidFar <= solidNear || level != Minecraft.getInstance().level) return;
        copyDepth(DhGroundComposite.terrainFramebuffer(), DhGroundComposite.width(), DhGroundComposite.height());
        solidSaved = true;
    }

    public static void weaponPass(boolean active) { weaponPass = active; }

    public static void request() { demand = 3; }

    /** Clouds remain depth-tested against DH when the independent mesh switch is off. */
    public static void captureCloudFallback(float partial) {
        if (depth == 0 && !DhGroundMesh.on() && DhGroundMeshDh.ready(partial))
            publish(DhGroundMeshDh.depthTex, DhGroundMeshDh.near, DhGroundMeshDh.far);
    }

    /**
     * User 12-02 ("DH 和我们的云层没有找到正确的层级关系"): with the far mesh on, {@link #texture} is the mesh's depth only,
     * so Distant Horizons' terrain never hid the clouds - a low cloud bank was drawn over DH's mountains. The clouds now
     * also read DH's own depth (its planes), this frame's, whatever the mesh switch.
     */
    public static void captureDh(float partial) {
        boolean ok = !com.yourname.radaraddon.client.ParticleWaterDepth.skipFrame() && !ShaderPipelineCompat.shadowPass() && DhGroundMeshDh.ready(partial);
        dhTex = ok ? DhGroundMeshDh.depthTex : 0;
        dhNear = ok ? DhGroundMeshDh.near : 0;
        dhFar = ok ? DhGroundMeshDh.far : 0;
        dhLevel = Minecraft.getInstance().level;
        dhTaken = true;
    }
    public static int dhTexture() { return dhTex != 0 && dhFar > dhNear && dhNear > 0 && dhLevel != null && dhLevel == Minecraft.getInstance().level ? dhTex : 0; }
    public static float dhNear() { return dhNear; }
    public static float dhFar() { return dhFar; }
    private static int dhTex;
    private static float dhNear, dhFar;
    private static ClientLevel dhLevel;
    private static boolean dhTaken;

    static int currentDh(float partial) {
        if (!dhTaken) captureDh(partial);
        return dhTexture();
    }

    public static int texture() { return available() ? depth : 0; }
    public static float nearPlane() { return near; }
    public static float farPlane() { return far; }

    /** Legacy terrain is drawn to the main target and then clears its depth. Only copy for visible effects. */
    static void keepLegacyDepth(float n, float f) {
        if (demand == 0 || !enabled()) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        copyDepth(main.frameBufferId, main.width, main.height);
        publish(legacy, n, f);
    }

    // Legacy direct terrain and the two-pass composite are mutually exclusive.
    private static void copyDepth(int framebuffer, int w, int h) {
        int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
            if (legacy == 0) legacy = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, legacy);
            if (width != w || height != h) {
                width = w; height = h;
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glCopyTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT24, 0, 0, width, height, 0);
            } else GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTex);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
        }
    }
    static void release() {
        depth = cloudGround = 0;
        solidNear = solidFar = 0;
        solidSaved = weaponPass = false;
        level = null; demand = 0; dhTex = 0; dhLevel = null;
        if (legacy != 0) GL11.glDeleteTextures(legacy);
        legacy = width = height = 0;
    }
    public static void shader(boolean textured, float cutoff) {
        bind(textured ? tex : color, cutoff);
    }
    public static boolean particleReady() { return particle != null && smoke != null; }
    public static void particleShader(boolean translucent) { bind(translucent ? smoke : particle, .1f); }
    public static void modelShader(float modelNear,float modelFar) {
        bind(model,0);
        model.safeGetUniform("ModelPlanes").set(modelNear,modelFar);
    }
    public static boolean modelsEnabled() { return model!=null && enabled(); }
    static void soldierShader() {
        // A nested feed owns a different projection and depth buffer.
        if (!com.yourname.radaraddon.client.ParticleWaterDepth.skipFrame()) {
            bind(soldier,0);
            // The entity pass precedes water's publish(). Opaque terrain still owns this attachment.
            if (depth==0 && level==Minecraft.getInstance().level && solidNear>0 && solidFar>solidNear) {
                int ground=DhGroundComposite.terrainDepth();
                if (ground!=0) {
                    RenderSystem.setShaderTexture(1,ground);
                    soldier.safeGetUniform("MeshPlanes").set(solidNear,solidFar);
                }
            }
            return;
        }
        RenderSystem.setShader(() -> soldier);
        RenderSystem.setShaderTexture(1,0);
        soldier.setSampler("DhDepth",0);
        soldier.safeGetUniform("MeshPlanes").set(0f,0f);
        soldier.safeGetUniform("DhPlanes").set(0f,0f);
        soldier.safeGetUniform("AlphaCutoff").set(0f);
        atmosphere(soldier);
    }
    private static void atmosphere(ShaderInstance sh) {
        var mc=Minecraft.getInstance();
        var air=com.yourname.radaraddon.weather.client.WeatherAtmosphere.distant();
        float rain=mc.level==null?0:mc.level.getRainLevel(mc.getFrameTime());
        float weight=Math.max(air.rainWeight,rain*.88f);
        if(air.rainWeight>0){
            sh.safeGetUniform("RainFog").set(air.red,air.green,air.blue,weight);
            sh.safeGetUniform("RainGrade").set(air.near,air.far,air.saturation,air.brightness);
        }else{
            float[] fog=RenderSystem.getShaderFogColor();
            sh.safeGetUniform("RainFog").set(fog[0],fog[1],fog[2],weight);
            sh.safeGetUniform("RainGrade").set(42f,380f,1f-rain*.2f,1f-rain*.12f);
        }
        float end=RenderSystem.getShaderFogEnd();
        boolean open=end<4096 && end>=mc.gameRenderer.getRenderDistance()-.1f && RenderSystem.getShaderFogStart()>=end*.65f;
        sh.safeGetUniform("FieldHorizon").set(open?Math.max(768f,end*2f):0f);
    }
    private static void bind(ShaderInstance shader, float cutoff) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        RenderSystem.setShader(() -> shader);
        com.yourname.radaraddon.dhground.client.cloud.CloudPrefixVolume.bind(shader);
        if (shader == particle || shader == smoke)
            shader.safeGetUniform("OpaqueSceneTest").set(weaponPass ? 1 : 0);
        boolean solid = weaponPass && solidSaved;
        int mesh = solid ? legacy : texture();
        RenderSystem.setShaderTexture(1, mesh);
        shader.safeGetUniform("MeshPlanes").set(solid ? solidNear : mesh != 0 ? near : 0f,
                solid ? solidFar : mesh != 0 ? far : 0f);
        shader.safeGetUniform("FxViewport").set((float)main.viewWidth, (float)main.viewHeight);
        shader.safeGetUniform("AlphaCutoff").set(cutoff);
        if(shader==soldier || shader==color || shader==tex)atmosphere(shader);
        // user 12-02: DH's terrain hides far effects too (this frame's DH depth, taken once a frame)
        if (!dhTaken) captureDh(Minecraft.getInstance().getFrameTime());
        int dh = dhTexture();
        shader.setSampler("DhDepth", dh != 0 ? dh : mesh);
        shader.safeGetUniform("DhPlanes").set(dh != 0 ? dhNear : 0f, dh != 0 ? dhFar : 0f);
    }
}
