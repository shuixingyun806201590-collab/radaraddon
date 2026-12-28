package haihou.frame.continuity;

import haihou.frame.continuity.FramePulse.Gate;

import io.homo.superresolution.common.upscale.InteropResourcesPreprocessor;
import io.homo.superresolution.common.framegeneration.FrameGeneration;
import io.homo.superresolution.common.presentation.capture.FrameCaptureManager;
import io.homo.superresolution.core.graphics.impl.texture.*;
import io.homo.superresolution.common.presentation.window.PresentationWindowState;
import io.homo.superresolution.common.minecraft.B3DVulkanBridge;
import io.homo.superresolution.common.framegeneration.constants.*;
import io.homo.superresolution.common.minecraft.MinecraftUtils;
import io.homo.superresolution.common.minecraft.GameFrameIndex;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4d;
import static org.lwjgl.opengl.GL43.*;

/**
 * SR 0.9.3 alpha 2 only. World colour and HUD are still rendered by Minecraft.
 * SR owns the two output images and their GL/Vulkan transfer fences.
 */
public final class NativeInputs {
 private NativeInputs() {}
 private static final System.Logger LOG=System.getLogger("HaihouFrame");
 private static int writes;
 private static volatile boolean ready;

 private record Snapshot(int id,FrameGenerationConstants data,int decision,boolean reset) {}
 private static final RealFramePolicy budget=new RealFramePolicy();
 private static boolean producing, producingNgx;
 private static long lastCapture;
 private static int lastSample;
 private static boolean sampled, needsColour=true;
 // Only suppress the pre-HUD copy after the corresponding render callback
 // made a decision. The final (real) colour is always captured by SR.
 public static boolean needsHudless(boolean requested) {
  return requested && (needsColour || !sampled || GameFrameIndex.current()!=lastSample);
 }
 static boolean reset(int id) {
  Snapshot s=frames.get(id&15);
  return s==null || s.id()!=id || s.reset();
 }
 static int decision(int id) {
  Snapshot s=frames.get(id&15);
  return s!=null && s.id()==id?s.decision():RealFramePolicy.REAL;
 }
 private static void stopCapture() {
  NativeFrameWatch.NGX.idle();
  moving=false;last=null;camera=null;
  if(producing){
   if(producingNgx){
    long now=System.nanoTime();
    budget.confirmStop(now);
    GenerationGuard.NGX.cut(now);
    FramePulse.switched();
   }
   producing=producingNgx=false;
   LOG.log(System.Logger.Level.INFO,"Real frames only at frame "+lastSample);
  }
 }
 private static final java.util.concurrent.atomic.AtomicReferenceArray<Snapshot> frames=new java.util.concurrent.atomic.AtomicReferenceArray<>(16);
 private static FGConstantsBuilder.CameraFrame camera;
 public static FrameGenerationConstants lookup(FrameGenerationConstants input,int id) {
  if(input!=null || disabled)return input;
  Snapshot s=frames.get(id&15);
  return s!=null && s.id()==id?s.data():null;
 }
 public static boolean available() {
  return unavailable()==null;
 }
 private static Gate unavailable() {
  if(!ready)return Gate.NOT_READY;
  if(disabled)return Gate.DISABLED;
  if(io.homo.superresolution.common.config.SuperResolutionConfig.isEnableUpscale())return Gate.UPSCALE;
  var state=io.homo.superresolution.common.workmode.SRWorkModeManager.getCurrentState();
  if(state==null)return Gate.NO_STATE;
  if(state.shaderPackLoading())return Gate.SHADER_LOADING;
  return state.shaderPackInUse()?Gate.SHADER_ACTIVE:null;
 }
 // Keep Reflex queue control. Multi-frame output on this provider can repeat
 // the driver's interval wait, so schedule one deadline per real frame.
 private static volatile int capMicros;
 static volatile boolean moving;
 private static int lastPeriod;
 private static long deadline;
 public static int interval(int intervalUs,int multiplier) {
  boolean pace=multiplier>=2 && intervalUs>0 && available() && "wisteria:ngx".equals(FrameGeneration.activeId());
  capMicros=pace?RealFramePolicy.realInterval(intervalUs,multiplier):0;
  return pace?0:intervalUs;
 }
 public static void pace() {
  int period=capMicros;
  long now=System.nanoTime(),step=period*1000L;
  if(period==0 || period!=lastPeriod || now-deadline>step/2 || deadline-now>step) {
   lastPeriod=period;
   deadline=now+step;
   return;
  }
  while(deadline-now>0 && !Thread.currentThread().isInterrupted() && capMicros==period){
   java.util.concurrent.locks.LockSupport.parkNanos(Math.min(deadline-now,8_000_000L));
   now=System.nanoTime();
  }
  deadline+=step;
 }
 static volatile boolean disabled;
 private static int program,copyProgram,w,h,skips,source,observedWidth,observedHeight,observedDepth;
 private static CaptureInput depth,motion;
 private static long programContext;
 private static volatile boolean direct;
 private static final Matrix4d previous=new Matrix4d();
 private static Vec3 last;

 private static final int[] saved=new int[6];
 private static final int[] queries={GL_IMAGE_BINDING_NAME,GL_IMAGE_BINDING_LEVEL,GL_IMAGE_BINDING_LAYERED,GL_IMAGE_BINDING_LAYER,GL_IMAGE_BINDING_ACCESS,GL_IMAGE_BINDING_FORMAT};
 private static final float[] matrix=new float[16];
 private static final String SOURCE="""
 #version 430
 layout(local_size_x=16,local_size_y=16) in;
 layout(binding=0) uniform sampler2D sourceDepth;
 #ifdef COPY_Z
 layout(binding=0,r32f) writeonly uniform image2D result;
 #else
 layout(binding=0,rg16f) writeonly uniform image2D result;
 #endif
 layout(location=0) uniform mat4 history;
 void main(){
   ivec2 p=ivec2(gl_GlobalInvocationID.xy), n=imageSize(result);
   if(any(greaterThanEqual(p,n)))return;
   float d=texelFetch(sourceDepth,p,0).r;
   ivec2 dst=ivec2(p.x,n.y-1-p.y);
   #ifdef COPY_Z
   imageStore(result,dst,vec4(d));
   #else
   vec2 uv=(vec2(p)+.5)/vec2(n);
   vec4 q=history*vec4(uv*2.-1.,d*2.-1.,1.);
   vec2 v=q.w>1.e-5 ? q.xy*(.5/q.w)+.5-uv:vec2(0);
   imageStore(result,dst,vec4(clamp(vec2(v.x,-v.y),-1.,1.),0,0));
   #endif
 }
 """;
 static int compile(String shader){
  int program;

  int s=glCreateShader(GL_COMPUTE_SHADER);
  glShaderSource(s,shader);glCompileShader(s);
  if(glGetShaderi(s,GL_COMPILE_STATUS)==0){
   String error=glGetShaderInfoLog(s);glDeleteShader(s);throw new IllegalStateException(error);
  }
  program=glCreateProgram();glAttachShader(program,s);glLinkProgram(program);glDeleteShader(s);
  if(glGetProgrami(program,GL_LINK_STATUS)==0){
   String error=glGetProgramInfoLog(program);glDeleteProgram(program);throw new IllegalStateException(error);
  }
  return program;
 }
 // Only intercept the two private inputs while our capture is on the stack.
 // All wait/signal pairs and ownership transitions remain in FrameTextureResource.
 public static void flip(ITexture input,ITexture output){
  if(source!=0 && input==depth)write(output,true);
  else {
   InteropResourcesPreprocessor.flipY(input,output);
   // A regular colour transfer has exercised our paired GL hooks. Until
   // then never hand SR a metadata-only texture (including on B3D Vulkan).
   direct=true;
  }
 }
 public static void flipMotion(ITexture input,ITexture output){
  if(source!=0 && input==motion)write(output,false);
  else InteropResourcesPreprocessor.flipMotionVectorY(input,output);
 }
 private static void write(ITexture output,boolean z){
  if(output.getWidth()!=w||output.getHeight()!=h)throw new IllegalStateException("Capture dimensions changed");
  int old=glGetInteger(GL_CURRENT_PROGRAM),unit=glGetInteger(GL_ACTIVE_TEXTURE);
  glActiveTexture(GL_TEXTURE0);
  int tex=glGetInteger(GL_TEXTURE_BINDING_2D),sampler=glGetIntegeri(GL_SAMPLER_BINDING,0);
  for(int j=0;j<queries.length;j++)saved[j]=glGetIntegeri(queries[j],0);
  try{
   glUseProgram(z?copyProgram:program);
   if(!z)glUniformMatrix4fv(0,false,matrix);
   glBindSampler(0,0);glBindTexture(GL_TEXTURE_2D,source);
   glBindImageTexture(0,(int)output.handle(),0,false,0,GL_WRITE_ONLY,z?GL_R32F:GL_RG16F);
   glDispatchCompute((w+15)/16,(h+15)/16,1);
   glMemoryBarrier(GL_TEXTURE_FETCH_BARRIER_BIT|GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);
   writes|=z?1:2;
  } finally {
   glBindImageTexture(0,saved[0],saved[1],saved[2]!=0,saved[3],saved[4],saved[5]);
   glBindTexture(GL_TEXTURE_2D,tex);glBindSampler(0,sampler);glActiveTexture(unit);glUseProgram(old);
  }
 }
 private static final Matrix4d vp=new Matrix4d(),delta=new Matrix4d(),inv=new Matrix4d(),rotation=new Matrix4d();
 private static final org.joml.Quaternionf conjugate=new org.joml.Quaternionf();
 private static final Matrix4f gpu=new Matrix4f();
 static void enable() {
  ready=org.lwjgl.opengl.GL.getCapabilities().OpenGL43;
  warmup();
 }
 static void warmup() {
  if(!ready || disabled || B3DVulkanBridge.isB3DVulkanBackend())return;
  long gl=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();
  if(!PresentationWindowState.isRender(gl) || programContext==gl)return;
  // Program names belong to the render context, not a camera or a world.
  // Never delete stale names after a context change.
  long start=System.nanoTime();
  int reprojection=0;
  try {
   reprojection=compile(SOURCE);
   copyProgram=compile(SOURCE.replace("#version 430","#version 430\n#define COPY_Z"));
   program=reprojection;
   programContext=gl;
  } catch(RuntimeException | LinkageError error) {
   if(reprojection!=0)glDeleteProgram(reprojection);
   disabled=true;
   LOG.log(System.Logger.Level.ERROR,"Native compute warmup failed",error);
   return;
  }
  LOG.log(System.Logger.Level.INFO,"Native compute programs ready in "+(System.nanoTime()-start)/1000+" us");
 }
 static void resetHistory(){
  stopCapture();budget.clear();sampled=false;source=0;needsColour=true;
  for(int i=0;i<frames.length();i++)frames.set(i,null);
  FramePulse.reset();
 }
 public static void release(){
  resetHistory();
  direct=false;capMicros=lastPeriod=0;
  if(programContext!=0 && programContext==org.lwjgl.glfw.GLFW.glfwGetCurrentContext()){
   glDeleteProgram(program);
   glDeleteProgram(copyProgram);
  }
  depth=motion=null;
  programContext=0;
  program=copyProgram=w=h=observedWidth=observedHeight=observedDepth=0;
 }
 static void capture(int src,int width,int height,Matrix4f proj,org.joml.Quaternionf view,Vec3 eye){
  Gate reject=unavailable();
  if(reject==null){
   if(!FrameCaptureManager.isInitialized())reject=Gate.NO_MANAGER;
   else if(!FrameGeneration.isFrameGenerationEnabled())reject=Gate.FG_OFF;
   else if(width<2||height<2||src<=0||!proj.isFinite()||!view.isFinite())reject=Gate.INVALID_INPUT;
   else if(net.minecraft.client.Minecraft.m_91087_().f_91080_!=null)reject=Gate.GUI;
  }
  if(reject!=null){
   FramePulse.gate(reject);
   stopCapture();budget.clear();sampled=false;FramePulse.reset();return;
  }
  int id=GameFrameIndex.current();
  if(sampled && lastSample==id){FramePulse.gate(Gate.DUPLICATE);return;}
  // A resize can replace the main depth texture before the external capture
  // ring has switched. Restart history even when the pixel dimensions coincide.
  if(width!=observedWidth || height!=observedHeight || src!=observedDepth){
   observedWidth=width;observedHeight=height;observedDepth=src;
   stopCapture();budget.clear();FramePulse.reset();
  }
  sampled=true;lastSample=id;needsColour=true;
  boolean ngx="wisteria:ngx".equals(FrameGeneration.activeId());
  long now=System.nanoTime();
  if(producing && (producingNgx!=ngx || (ngx && GenerationGuard.NGX.failed())))stopCapture();
  if(ngx && NativeFrameWatch.NGX.blocked()){
   FramePulse.gate(Gate.WATCHDOG);
   if(producing)stopCapture();
   needsColour=false;
   return;
  }
  int choice=ngx?budget.sample(id,now,MinecraftUtils.getFramerateLimit(),
      GenerationGuard.NGX.pressure(now),GenerationGuard.NGX.ready(now)):RealFramePolicy.PRESENT;
  if(ngx){
   FramePulse.render(now,budget.state(),choice,budget.cooldownSkip());
   if(budget.softSkip())choice=RealFramePolicy.SKIP;
  }else FramePulse.reset();
  if(choice==RealFramePolicy.REAL){
   FramePulse.policyGate(budget.state());
   needsColour=false;
   if(producing)stopCapture();
   return;
  }
  // Depth is copied at source resolution, motion at SR render resolution.
  // Reject the pair before signalling either semaphore during window changes.
  long gl=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();
  if(!direct || B3DVulkanBridge.isB3DVulkanBackend() || !PresentationWindowState.isRender(gl)
    || width!=io.homo.superresolution.common.minecraft.handler.RenderHandlerManager.getRenderWidth()
    || height!=io.homo.superresolution.common.minecraft.handler.RenderHandlerManager.getRenderHeight()
    || !glIsTexture(src)){
   stopCapture();budget.clear();needsColour=false;FramePulse.mismatch();FramePulse.gate(Gate.MISMATCH);return;
  }
  if(programContext!=gl){
   FramePulse.gate(Gate.CONTEXT);
   resetHistory();
   warmup();
   return;
  }
  if(width!=w||height!=h||depth==null||motion==null){
   w=width;h=height;last=null;
   depth=CaptureInput.of("HaihouDepth",TextureFormat.R32F,w,h);
   motion=CaptureInput.of("HaihouMotion",TextureFormat.RG16F,w,h);
  }
  // A discontinuity must not reproject across a level change or a camera cut.
  boolean motionRejected=false;
  if(camera==null || camera.frameIndex()+1!=id)last=null;
  // Match MinecraftCameraState. The pose stack can be reset by AFTER_LEVEL.
  vp.set(proj).mul(rotation.rotation(view.conjugate(conjugate)));
  if(last!=null && !(ngx ? RealFramePolicy.teleport(eye.m_82554_(last),now-lastCapture) : eye.m_82554_(last)>=64)){
   delta.set(previous).translate(eye.f_82479_-last.f_82479_,eye.f_82480_-last.f_82480_,eye.f_82481_-last.f_82481_).mul(vp.invert(inv));
   // The centre ray at the far clip measures rotation in screen pixels.
   // A stationary view already has sharp native detail.
   double dx=(delta.m20()+delta.m30())*width,dy=(delta.m21()+delta.m31())*height;
   double roll=delta.m01()*height*.5;
   moving=dx*dx+dy*dy+roll*roll>4.0 || eye.m_82554_(last)>.0004;
   if(delta.m22()+delta.m32()<=0 || (!ngx && (Math.abs(dx)>.55*width || Math.abs(dy)>.55*height))){
    camera=null;moving=false;delta.identity();
   }else if(ngx && choice==RealFramePolicy.PRESENT &&
        !RealFramePolicy.safeMotion(dx/width,dy/height,delta.m01(),delta.m23()+delta.m33(),delta.m00())){
    // Feed the new viewpoint to NGX without presenting a smeared midpoint.
    choice=RealFramePolicy.SKIP;
    motionRejected=true;FramePulse.motionSkip();
   }
  }else {moving=false;camera=null;delta.identity();}
  if(ngx && producing && camera==null){
   FramePulse.gate(Gate.CUT);
   // Never pass a cut into the same history or reinitialize in the cut frame.
   stopCapture();needsColour=false;return;
  }
  previous.set(vp);last=eye;lastCapture=now;
  gpu.set(delta).get(matrix);
  if(!delta.isFinite()||!gpu.isFinite()){FramePulse.gate(Gate.INVALID_CAMERA);moving=false;last=null;return;}
  var shot=MinecraftCameraState.capture(id,proj,MinecraftUtils.getCameraNear(),MinecraftUtils.getCameraFar(),
       FGConstantsBuilder.resolveAspectRatio(proj,w,h));
  boolean reset=camera==null||camera.frameIndex()+1!=id;
  FrameGenerationConstants values;
  try {values=FGConstantsBuilder.build(shot,reset?null:camera,reset,false,false,0f,0f,1f,1f);}
  catch(IllegalArgumentException e){
   camera=null;last=null;
   FramePulse.gate(Gate.INVALID_CAMERA);
   if(++skips==1||skips==60)LOG.log(System.Logger.Level.WARNING,"Skipped invalid camera frame "+id,e);
   return;
  }
  if(reset)choice=RealFramePolicy.HISTORY;
  camera=shot;
  source=src;
  writes=0;
  try{
   long begin=System.nanoTime();
   if(ngx)NativeFrameWatch.NGX.capture(begin,id,width,height);
   var frame=FrameCaptureManager.captureCopiedVulkanInputs(id,depth,motion);
   FramePulse.copied(System.nanoTime()-begin);
   if(frame==null){
    FramePulse.gate(Gate.EMPTY);
    if(ngx){stopCapture();budget.stopped(System.nanoTime());}
    else {camera=null;moving=false;}
    return;
   }
   if(writes!=3)throw new IllegalStateException("Missing native depth or motion attachment");
   frames.set(id&15,new Snapshot(id,values,choice,reset));
   FramePulse.gate(!ngx?Gate.OTHER_PROVIDER:choice==RealFramePolicy.HISTORY?Gate.HISTORY:
       motionRejected?Gate.MOTION_SKIP:choice==RealFramePolicy.SKIP?Gate.SOFT_SKIP:Gate.REQUEST);
   if(!producing){
    producing=true;
    producingNgx=ngx;
    if(ngx)FramePulse.switched();
    LOG.log(System.Logger.Level.INFO,"Starting native history at frame "+id);
   }
  }finally{source=0;}
 }
}
