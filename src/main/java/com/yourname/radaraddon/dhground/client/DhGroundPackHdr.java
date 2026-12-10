package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;
import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.util.Map;
import java.util.Set;

/**
 * Experimental pre-composite sky only. Explicit opt-in certifies that colortex0
 * contains linear scene radiance in this specific shader pack, NOT material data.
 * No texture allocation or feedback read of the destination. Never changes pack
 * alpha, depth, other attachments, or the existing after-pack terrain renderer.
 */
public final class DhGroundPackHdr {
    private static final String CERTIFIED_PACK=System.getProperty("radar.farmesh.hdrPackName","").trim();
    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("radar.farmesh.hdrLinearColortex0","true"))
            && !Boolean.getBoolean("radar.farmesh.opt.noPackSkyGrade");
    private static final DhGroundGlState STATE = new DhGroundGlState();
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final Matrix4f INV = new Matrix4f();
    private static int program, vao, fbo, sampler, uScene,uLive,uOpaque,uDh,uDhOpaque,uHasDh,uInv,uParams,uFog,uSun;
    private static final int[] OLD_SAMPLERS=new int[5], DEPTHS=new int[5];
    private static boolean applied, failed;
    private static java.lang.ref.WeakReference<Object> authorizedPack;
    private static Object lastPipeline;
    private static long frames;
    private static String reason = ENABLED ? "waiting for compatibility probe" : "disabled";
    private DhGroundPackHdr() {}
    static void frameStart() { applied = false; }
    static boolean applied() { return applied; }
    static String status() { return "HDR pre-composite sky: " + reason + ", frames " + frames; }
    private static Object field(Object o, String name) throws ReflectiveOperationException {
        Field f = o.getClass().getDeclaredField(name);
        if (!f.trySetAccessible()) throw new IllegalAccessException(name);
        return f.get(o);
    }
    private static Object call(Object o, String name) throws ReflectiveOperationException {
        return o.getClass().getMethod(name).invoke(o);
    }
    private static int number(Object o, String name) throws ReflectiveOperationException {
        return ((Number)call(o,name)).intValue();
    }
    public static void beforeComposite(Object pipeline) {
        if (!ENABLED || applied || (failed && lastPipeline==pipeline)) return;

        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level.dimension() != Level.OVERWORLD || !DhGroundConfig.legacyTerrain() || !DhGroundConfig.mesh()
                || !DhGroundConfig.meshWithShaders() || !DhGroundConfig.meshSky()
                || !"blend".equals(DhGroundConfig.meshShaderClouds()) || !DhGroundConfig.meshCurvature()) return;
        RenderTarget main = mc.getMainRenderTarget();
        if (!DhGroundMeshAfterPack.hdrFrameReady(main)) { reason="no same-frame depth"; return; }
        var cam = mc.gameRenderer.getMainCamera().getPosition();
        double height = cam.y-level.getSeaLevel();
        float weight=DhGroundHighAir.skyWeight(height);
        if (weight<=0 || !Double.isFinite(height)) return;
        try {
            // A certificate for one pack must never silently transfer to
            // another pack, or a reloaded/modified instance of the same pack.
            Class<?> iris=Class.forName("net.irisshaders.iris.Iris");
            Object name=iris.getMethod("getCurrentPackName").invoke(null);
            Object value=iris.getMethod("getCurrentPack").invoke(null);
            if(!(name instanceof String activeName) || !(value instanceof java.util.Optional<?> opt) || opt.isEmpty()){
                reason="no active pack";return;
            }
            Object current=opt.get();
            boolean certified=!CERTIFIED_PACK.isEmpty() && CERTIFIED_PACK.equals(activeName);
            if(certified){
                if(authorizedPack==null) authorizedPack=new java.lang.ref.WeakReference<>(current);
                if(authorizedPack.get()!=current){reason="pack reloaded; restart required to recertify";return;}
            }
            if(lastPipeline!=pipeline){lastPipeline=pipeline;failed=false;}
            if(failed)return;
            if (!GL.getCapabilities().OpenGL40) { reason="indexed blend unavailable"; return; }
            if(GL11.glIsEnabled(GL11.GL_STENCIL_TEST)||GL11.glIsEnabled(GL11.GL_COLOR_LOGIC_OP)
                    ||GL11.glIsEnabled(GL13.GL_SAMPLE_ALPHA_TO_COVERAGE)
                    ||GL11.glIsEnabled(GL13.GL_SAMPLE_COVERAGE)
                    ||GL11.glIsEnabled(GL13.GL_SAMPLE_ALPHA_TO_ONE)
                    ||GL11.glIsEnabled(GL32.GL_SAMPLE_MASK)){
                reason="unsupported raster state"; return;
            }
            // A wireframe or point polygon mode would leave part of the sky
            // untouched while marking the whole HDR stage successful.
            try(var stack=org.lwjgl.system.MemoryStack.stackPush()){
                var polygon=stack.mallocInt(2);
                GL11.glGetIntegerv(GL11.GL_POLYGON_MODE,polygon);
                if(polygon.get(0)!=GL11.GL_FILL || polygon.get(1)!=GL11.GL_FILL){
                    reason="non-fill polygon mode";return;
                }
            }
            Object manager=iris.getMethod("getPipelineManager").invoke(null);
            if(manager==null||call(manager,"getPipelineNullable")!=pipeline){reason="not active pipeline";return;}
            Object targets=field(pipeline,"renderTargets");
            Object directives=field(pipeline,"packDirectives");
            if(!Boolean.FALSE.equals(call(directives,"getConcurrentCompute"))){
                reason="concurrent compute unsupported"; return;
            }
            Object flips=call(pipeline,"getFlippedAfterTranslucent");
            Object pre=directives.getClass().getMethod("getExplicitFlips",String.class).invoke(directives,"composite_pre");
            if (!(flips instanceof Set<?> set) || !(pre instanceof Map<?,?> map) || Boolean.TRUE.equals(map.get(0))) {
                reason="unsupported composite_pre flip"; return;
            }
            Object target=targets.getClass().getMethod("get",int.class).invoke(targets,0);
            if (target==null || number(target,"getWidth")!=main.width || number(target,"getHeight")!=main.height
                    || number(targets,"getDepthTexture")!=main.getDepthTextureId()) { reason="target/depth mismatch"; return; }
            String format=String.valueOf(call(target,"getInternalFormat"));
            int expectedFormat=switch(format){
                case "RGBA16F" -> GL30.GL_RGBA16F;
                case "RGBA32F" -> GL30.GL_RGBA32F;
                case "RGB16F" -> GL30.GL_RGB16F;
                case "RGB32F" -> GL30.GL_RGB32F;
                case "R11F_G11F_B10F" -> GL30.GL_R11F_G11F_B10F;
                default -> 0;
            };
            if(expectedFormat==0){reason="non-float colortex0: "+format;return;}
            // The default probe is read-only. Float storage is not proof of
            // linear radiance (some packs encode material data or sqrt RGB).
            if(!certified){reason="detected "+activeName+" / "+format+"; radiance encoding unverified, using after-pack";return;}
            int dest=number(target,set.contains(0)?"getAltTexture":"getMainTexture");
            int scene=DhGroundMeshAfterPack.hdrSceneDepth(), live=main.getDepthTextureId();
            int opaque=DhGroundMeshAfterPack.sceneOpaqueDepth(main);
            boolean hasDh=ModList.get().isLoaded("distanthorizons");
            int dh=hasDh?DhGroundMeshAfterPack.dhDepth():0;
            int dhOpaque=hasDh?DhGroundMeshAfterPack.dhOpaqueDepth(dh):0;
            if(opaque<=0 || (hasDh && (dh<=0 || dhOpaque<=0))) { reason="required opaque depth unavailable"; return; }
            DEPTHS[0]=scene; DEPTHS[1]=live; DEPTHS[2]=opaque;
            DEPTHS[3]=hasDh?dh:scene; DEPTHS[4]=hasDh?dhOpaque:scene;
            if(dest<=0 || !GL11.glIsTexture(dest)) { reason="invalid color attachment"; return; }
            for(int id:DEPTHS) if(id<=0 || id==dest || !GL11.glIsTexture(id)) { reason="invalid depth attachment"; return; }
            INV.set(DhGroundMeshAfterPack.projection()).mul(DhGroundMeshAfterPack.view());
            float det=INV.determinant();
            if (!Float.isFinite(det) || Math.abs(det)<1e-12f) return;
            INV.invert().get(MATRIX);
            for(int i=0;i<16;i++) if(!Float.isFinite(MATRIX.get(i))) return;
            float pt=mc.getFrameTime();
            double bend=DhGroundMeshSky.smooth(500,5000,height);
            double planet=DhGroundHighAir.visualRadius(DhGroundConfig.meshPlanetKm()*1000.0,height);
            double radius=planet/bend;
            if(!Double.isFinite(radius) || radius<=0) return;
            // Only the upper sky; retain lower curved background in the established pass.
            double start=DhGroundConfig.meshComposite() && DhGroundComposite.packPrime && DhGroundComposite.primeReady()
                    ? DhGroundMesh.curveFrom(pt) : 0;
            double dip=DhGroundMesh.dipFor(height,bend,planet,start);
            dip+=(DhGroundHighAir.tangentDip(height,radius,start)-dip)*weight;
            if(!Double.isFinite(dip)){reason="invalid horizon";return;}
            var packSun=DhGroundPackSun.direction(level);
            if(packSun==null){reason="unknown pack solar orbit";return;}
            var fog=level.getSkyColor(cam,pt);
            float dry=1f-Math.max(level.getRainLevel(pt),level.getThunderLevel(pt));
            STATE.save();
            for(int i=0;i<5;i++) OLD_SAMPLERS[i]=GL30.glGetIntegeri(GL33.GL_SAMPLER_BINDING,i);
            try {
                // Verify driver storage, not only the pack's metadata.
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D,dest);
                if(GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_INTERNAL_FORMAT)!=expectedFormat
                        ||GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_WIDTH)!=main.width
                        ||GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_HEIGHT)!=main.height){
                    reason="actual HDR storage mismatch";return;
                }
                if (!ready()) return;
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,fbo);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,dest,0);
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
                if(GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER)!=GL30.GL_FRAMEBUFFER_COMPLETE) { reason="incomplete HDR target"; return; }
                for(int i=0;i<5;i++){
                    GL13.glActiveTexture(GL13.GL_TEXTURE0+i);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D,DEPTHS[i]);
                    if(GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_WIDTH)!=main.width
                            || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_HEIGHT)!=main.height
                            || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL14.GL_TEXTURE_DEPTH_SIZE)<=0) {
                        reason="depth storage mismatch"; return;
                    }
                    GL33.glBindSampler(i,sampler);
                }
                GL11.glViewport(0,0,main.width,main.height);
                GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false);
                GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL11.glDisable(GL30.GL_RASTERIZER_DISCARD);
                for(int i=0;i<8;i++) if((STATE.clipBits & (1<<i))!=0) GL11.glDisable(GL30.GL_CLIP_DISTANCE0+i);
                GL30.glEnablei(GL11.GL_BLEND,0);
                GL40.glBlendEquationSeparatei(0,GL14.GL_FUNC_ADD,GL14.GL_FUNC_ADD);
                GL40.glBlendFuncSeparatei(0,GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA,GL11.GL_ZERO,GL11.GL_ONE);
                GL30.glColorMaski(0,true,true,true,false);
                GL20.glUseProgram(program); GL30.glBindVertexArray(vao);
                GL20.glUniform1i(uScene,0); GL20.glUniform1i(uLive,1); GL20.glUniform1i(uOpaque,2);
                GL20.glUniform1i(uDh,3); GL20.glUniform1i(uDhOpaque,4); GL20.glUniform1i(uHasDh,hasDh?1:0);
                GL20.glUniformMatrix4fv(uInv,false,MATRIX);
                GL20.glUniform4f(uParams,(float)height,(float)dip,weight,dry);
                GL20.glUniform3f(uFog,(float)fog.x,(float)fog.y,(float)fog.z);
                GL20.glUniform3f(uSun,packSun.x,packSun.y,packSun.z);
                GL11.glDrawArrays(GL11.GL_TRIANGLES,0,3);
                applied=true; frames++; reason="experimental active ("+format+")";
            } finally {
                for(int i=0;i<5;i++) GL33.glBindSampler(i,OLD_SAMPLERS[i]);
                if(fbo!=0) { GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,fbo); GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER,GL30.GL_COLOR_ATTACHMENT0,GL11.GL_TEXTURE_2D,0,0); }
                STATE.restore(true); // raw GL only; do not rewrite the pack's cached MRT state
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            failed=true; lastPipeline=pipeline; reason="fallback: "+ex.getClass().getSimpleName();
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[DhGround] experimental HDR disabled",ex);
        }
    }
    private static boolean ready() {
        if(program!=0) return true;
        int vs=0,fs=0,p=0;
        try {
            vs=DhGroundMeshAfterPack.shader(GL20.GL_VERTEX_SHADER,VSH);
            fs=DhGroundMeshAfterPack.shader(GL20.GL_FRAGMENT_SHADER,FSH);
            p=GL20.glCreateProgram(); GL20.glAttachShader(p,vs); GL20.glAttachShader(p,fs); GL20.glLinkProgram(p);
            if(GL20.glGetProgrami(p,GL20.GL_LINK_STATUS)==0) throw new IllegalStateException(GL20.glGetProgramInfoLog(p));
            uScene=GL20.glGetUniformLocation(p,"Scene"); uLive=GL20.glGetUniformLocation(p,"Live"); uOpaque=GL20.glGetUniformLocation(p,"Opaque");
            uDh=GL20.glGetUniformLocation(p,"Dh"); uDhOpaque=GL20.glGetUniformLocation(p,"DhOpaque");
            uHasDh=GL20.glGetUniformLocation(p,"HasDh"); uInv=GL20.glGetUniformLocation(p,"Inv");
            uParams=GL20.glGetUniformLocation(p,"Params"); uFog=GL20.glGetUniformLocation(p,"Fog"); uSun=GL20.glGetUniformLocation(p,"Sun");
            if(uScene<0||uLive<0||uOpaque<0||uDh<0||uDhOpaque<0||uHasDh<0||uInv<0||uParams<0||uFog<0||uSun<0) throw new IllegalStateException("missing HDR uniform");
            vao=GL30.glGenVertexArrays(); fbo=GL30.glGenFramebuffers(); sampler=GL33.glGenSamplers();
            if(vao==0||fbo==0||sampler==0) throw new IllegalStateException("HDR object allocation failed");
            GL33.glSamplerParameteri(sampler,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_NEAREST);
            GL33.glSamplerParameteri(sampler,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_NEAREST);
            GL33.glSamplerParameteri(sampler,GL14.GL_TEXTURE_COMPARE_MODE,GL11.GL_NONE);
            program=p; p=0; return true;
        } finally {
            if(vs!=0) GL20.glDeleteShader(vs);
            if(fs!=0) GL20.glDeleteShader(fs);
            if(p!=0) GL20.glDeleteProgram(p);
            if(program==0) deleteObjects();
        }
    }
    private static void deleteObjects() {
        if(program!=0) GL20.glDeleteProgram(program);
        if(vao!=0) GL30.glDeleteVertexArrays(vao);
        if(fbo!=0) GL30.glDeleteFramebuffers(fbo);
        if(sampler!=0) GL33.glDeleteSamplers(sampler);
        program=vao=fbo=sampler=0;
    }
    static void release() {
        deleteObjects();
        applied=false; failed=false; lastPipeline=null;
        // Keep authorizedPack across release: switching packs is not recertification.
        reason=ENABLED?"waiting for compatibility probe":"disabled";
    }
    private static final String VSH="#version 150\nout vec2 uv; void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);uv=p;gl_Position=vec4(p*2.0-1.0,0.0,1.0);}";
    private static final String FSH="""
        #version 150
        in vec2 uv; out vec4 o;
        uniform sampler2D Scene,Live,Opaque,Dh,DhOpaque; uniform int HasDh; uniform mat4 Inv;
        uniform vec4 Params; uniform vec3 Fog,Sun;
        float airColumn(float h, float dip, float elev) {
            const float H = 8000.0;
            float cd = cos(clamp(dip, 0.0, 1.4));
            float R = clamp(h * cd / max(1.0 - cd, 0.000001), 100000.0, 6371000.0);
            float y = sin(clamp(max(elev, -dip), -1.5707963, 1.5707963));
            float curvature = sqrt(H / R);
            float local = exp(-h / H) / (abs(y) + curvature);
            float tangent = sqrt(max(0.0, 1.0 - y*y));
            // Stable form of (R+h)*sqrt(1-y*y)-R, avoiding large subtraction.
            float low = max(0.0, h - (R+h)*y*y / (1.0+tangent));
            float chord = max(-y, 0.0) / curvature;
            float inward = 2.0 * exp(-low/H) * (1.0-exp(-chord)) / curvature;
            return local + inward;
        }
        
        float atmosphereOpacity(float elev, float dip, float sunY) {
            // At twilight the analytic sky owns the whole sky. At deep night keep
            // vanilla stars/moon overhead; mask the vanilla flat lower sky smoothly.
            float twilight = smoothstep(-0.30,-0.12,sunY + sin(dip)*0.45);
            float lower = 1.0-smoothstep(0.015,0.16,elev);
            return mix(lower,1.0,twilight);
        }
        vec3 atmosphereColour(float h, float dip, float elev, vec3 fog, vec3 ray, vec3 sun, float dry) {
            float day = smoothstep(0.12,0.50,sun.y);
            float scatter = 1.0-exp(-0.14*airColumn(h,dip,elev));
            float density = exp(-max(h-6000.0,0.0)/6500.0);
            float space = smoothstep(35000.0,80000.0,h);
            vec3 top = vec3(0.006,0.012,0.028)*mix(1.0,0.25,space)+vec3(0.13,0.30,0.58)*density;
            vec3 rim = mix(fog,min(vec3(1.0),fog*vec3(0.76,0.94,1.08)),0.7);
            float joinWidth = mix(0.035,0.007,smoothstep(8000.0,50000.0,h));
            vec3 noon = mix(fog,mix(top,rim,scatter),smoothstep(-joinWidth,0.0,elev+dip));
            // Sun elevation is frame-uniform: skip the twilight lobes at noon.
            // Match the old weather desaturation exactly.
            if (day >= 1.0) {
                float grey = dot(noon,vec3(0.2126,0.7152,0.0722));
                return mix(vec3(grey)*vec3(0.85,0.92,1.0),noon,mix(0.28,1.0,dry));
            }
            // Layered twilight, a bounded display-space approximation rather than a LUT.
            // Tilt the local solar elevation toward the viewed limb, with less
            // displacement overhead. The antisolar limb enters shadow earlier.
            float sunAlt = asin(clamp(sun.y,-1.0,1.0));
            float mu = clamp(dot(ray,sun),-1.0,1.0);
            float hz = length(ray.xz)*length(sun.xz);
            // Azimuth is undefined at either pole. Fade the directional term
            // over a small angular neighbourhood instead of amplifying noise.
            float azimuth = clamp(dot(ray.xz,sun.xz)/max(hz,0.0001),-1.0,1.0)
                * smoothstep(0.0,0.035,hz);
            float above = max(elev+dip,0.0);
            float limb = exp(-above/0.075);
            float localSun = sunAlt+dip*azimuth*limb;
            float nightGate = smoothstep(-0.50,-0.35,sunAlt);
            float lit = smoothstep(-0.25,0.10,localSun)*nightGate;
            float dusk = 1.0-smoothstep(0.03,0.43,sunAlt);
            // Broad Rayleigh-like lobe, narrower aerosol forward lobe, and weak
            // antisolar rose band (an artistic absorption-inspired tint).
            float rayleigh = 0.75*(1.0+mu*mu);
            float forward = pow(0.5+0.5*mu,5.0);
            float aerosol = exp(-above/0.038);
            float aerosolLit = smoothstep(-0.12,0.04,localSun)*nightGate;
            float upperLit = smoothstep(-0.30,-0.04,localSun+0.06)*nightGate;
            float roseHeight = (above-0.055)/0.05;
            float rose = exp(-roseHeight*roseHeight);
            float anti = 0.5-0.5*azimuth;
            float twilightWindow = smoothstep(-0.28,-0.12,sunAlt)*(1.0-smoothstep(-0.04,0.14,sunAlt));
            vec3 dark = vec3(0.004,0.007,0.016)+vec3(0.025,0.051,0.12)*lit;
            vec3 cool = vec3(0.12,0.24,0.43)*upperLit*scatter*rayleigh;
            vec3 warm = vec3(0.81,0.30,0.085)*aerosolLit*dusk*aerosol*(0.08+0.92*forward);
            vec3 roseLight = vec3(0.18,0.075,0.14)*rose*anti*twilightWindow*upperLit*scatter;
            vec3 twilightColour = clamp(dark+cool+warm+roseLight,0.0,1.0);
            vec3 under = mix(vec3(0.009,0.013,0.027),vec3(0.19,0.23,0.30),lit)
                + vec3(0.19,0.065,0.02)*aerosolLit*dusk*forward;
            twilightColour = mix(under,twilightColour,smoothstep(-joinWidth,0.0,elev+dip));
            vec3 c = mix(twilightColour,noon,day);
            // Rain desaturates rather than exposing the original flat sky boundary.
            float grey = dot(c,vec3(0.2126,0.7152,0.0722));
            return mix(vec3(grey)*vec3(0.85,0.92,1.0),c,mix(0.28,1.0,dry));
        }
        void main(){
            ivec2 p=ivec2(gl_FragCoord.xy);
            if(!(texelFetch(Scene,p,0).r>=0.999999) || !(texelFetch(Live,p,0).r>=0.999999)
                    || !(texelFetch(Opaque,p,0).r>=0.99999)) discard;
            if(HasDh==1 && (!(texelFetch(Dh,p,0).r>=0.99999)
                    || !(texelFetch(DhOpaque,p,0).r>=0.99999))) discard;
            vec4 q=Inv*vec4(uv*2.0-1.0,0.0,1.0);
            float len2=dot(q.xyz,q.xyz);
            if(!(len2>1e-12)) discard;
            vec3 ray=q.xyz*inversesqrt(len2)*(q.w<0.0?-1.0:1.0);
            float elev=asin(clamp(ray.y,-1.0,1.0)), above=elev+Params.y;
            float solar=smoothstep(0.9902681,0.9986295,dot(ray,Sun));
            float a=0.55*Params.z*atmosphereOpacity(elev,Params.y,Sun.y)*(1.0-solar)*smoothstep(0.0,0.035,above);
            if(!(a>0.0)) discard;
            // Palette is display-space; approximate linear radiance only for
            // explicitly certified linear colortex0 packs, not arbitrary G-buffers.
            vec3 neutralRay=vec3(0.0,sin(elev),cos(elev));
            vec3 neutralSun=vec3(sqrt(max(0.0,1.0-Sun.y*Sun.y)),Sun.y,0.0);
            vec3 c=clamp(atmosphereColour(Params.x,Params.y,elev,Fog,neutralRay,neutralSun,Params.w),0.0,1.0);
            o=vec4(pow(c,vec3(2.2)),a);
        }
        """;
}
