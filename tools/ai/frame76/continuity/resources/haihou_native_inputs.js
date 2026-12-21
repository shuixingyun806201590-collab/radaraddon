function initializeCoreMod(){
 var O=Java.type('org.objectweb.asm.Opcodes');
 var Call=Java.type('org.objectweb.asm.tree.MethodInsnNode');
 var Insn=Java.type('org.objectweb.asm.tree.InsnNode');
 var Var=Java.type('org.objectweb.asm.tree.VarInsnNode');
 var Field=Java.type('org.objectweb.asm.tree.FieldInsnNode');
 var swap='io.homo.superresolution.common.presentation.vulkan.VulkanSwapchain';
 var vk='Lio/homo/superresolution/core/graphics/vulkan/';
 var detail='haihou/frame/continuity/GeneratedDetail';
 var constants='Lio/homo/superresolution/common/framegeneration/constants/FrameGenerationConstants;';
 var texture='Lio/homo/superresolution/core/graphics/impl/texture/ITexture;';
 var root='io/homo/superresolution/common/';
 var trace=root+'perf/FramePacingTrace';
 var sr=root+'SuperResolution';
 var mode='L'+root+'framegeneration/FrameGenerationMode;';
 var presentation='haihou/frame/continuity/RealPresentation';
 var frame='L'+root+'presentation/capture/FrameResources;';
 var vkRoot=root+'presentation/vulkan/';
 var api='Lio/homo/superresolution/api/registry/framegeneration/';
 function redirect(name,desc) {
  return function(m){
   for(var a=m.instructions.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()!=O.INVOKESTATIC || a.owner!=root+'framegeneration/FrameGeneration' ||
        a.name!=name || a.desc!=desc)continue;
    a.owner=presentation;
    a.name=name=='dispatchAsync'?'dispatch':'snapshot';
    Java.type('net.minecraftforge.coremod.api.ASMAPI').log('INFO','[HaihouFrame] Real frame scheduling '+name);
    break;
   }
   return m;
  };
 }
 return {
  history_tracking:{target:{type:'METHOD',class:(vkRoot+'FrameGenerationWorker').split('/').join('.'),
    methodName:'buildPresentImageBatch',methodDesc:'(L'+vkRoot+'FrameGenerationWork;JL'+vkRoot+'VulkanSwapchain$PresentationConfiguration;J'+api+'FrameGenerationDispatchResult;L'+vkRoot+'GpuReadyFences;)L'+vkRoot+'PresentImageBatch;'},
    transformer:function(m){
     var b=m.instructions;
     for(var a=b.getFirst();a!=null;a=a.getNext()){
      if(a.getOpcode()!=O.INVOKEVIRTUAL || a.owner!=vkRoot+'FramePacingEstimator' || a.name!='onBatchResult')continue;
      if(a.desc!='(I'+api+'FrameGenerationDispatchResult$HistoryDisposition;)Z')break;
      // Stack is (estimator, int, disposition). Keep line numbers / frame nodes untouched.
      b.insertBefore(a,new Insn(O.SWAP));
      b.insertBefore(a,new Var(O.ALOAD,7));
      b.insertBefore(a,new Call(O.INVOKESTATIC,presentation,'historyCount','(I'+api+'FrameGenerationDispatchResult;)I',false));
      b.insertBefore(a,new Insn(O.SWAP));
      Java.type('net.minecraftforge.coremod.api.ASMAPI').log('INFO','[HaihouFrame] Real frame history tracking');
      break;
     }
     return m;
  }},
  real_mode:{target:{type:'METHOD',class:'io.homo.superresolution.common.framegeneration.FrameGeneration',
    methodName:'displayedModeWith',methodDesc:'('+api+'FrameGenerationProvider;)'+mode},transformer:function(m){
    var b=m.instructions;
    for(var a=b.getFirst();a!=null;a=a.getNext()){
     if(a.getOpcode()!=O.INVOKESTATIC || a.owner!=root+'config/SuperResolutionConfig' ||
         a.name!='getFrameGenerationMode' || a.desc!='()'+mode)continue;
     b.insert(a,new Call(O.INVOKESTATIC,presentation,'supportedMode','('+mode+api+'FrameGenerationProvider;)'+mode,false));
     b.insert(a,new Var(O.ALOAD,0));
     Java.type('net.minecraftforge.coremod.api.ASMAPI').log('INFO','[HaihouFrame] Native X2 budget');
     break;
    }
    return m;
  }},
  skip_hudless:{target:{type:'METHOD',class:'io.homo.superresolution.common.presentation.capture.FrameCaptureManager',
    methodName:'captureHudlessColor',methodDesc:'()V'},transformer:function(m){
    var b=m.instructions;
    for(var a=b.getFirst();a!=null;a=a.getNext()){
     if(a.getOpcode()!=O.INVOKESTATIC || a.owner!=root+'framegeneration/FrameGeneration' ||
         a.name!='needsCapturedInputs' || a.desc!='()Z')continue;
     b.insert(a,new Call(O.INVOKESTATIC,'haihou/frame/continuity/NativeInputs','needsHudless','(Z)Z',false));
     Java.type('net.minecraftforge.coremod.api.ASMAPI').log('INFO','[HaihouFrame] Conditional pre-HUD capture');
     break;
    }
    return m;
  }},
  real_capture:{target:{type:'METHOD',class:(vkRoot+'AsyncFramePresenter').split('/').join('.'),methodName:'enqueue',methodDesc:'('+frame+'Z)Z'},
   transformer:redirect('captureProviderInputSnapshotForFrame','(Ljava/lang/String;'+frame+')'+api+'ProviderInputSnapshot;')},
  real_dispatch:{target:{type:'METHOD',class:(vkRoot+'FrameGenerationWorker').split('/').join('.'),methodName:'dispatch',methodDesc:'(L'+vkRoot+'FrameGenerationWork;J)L'+vkRoot+'PresentImageBatch;'},
   transformer:redirect('dispatchAsync','('+api+'FrameGenerationDispatchInput;)'+api+'FrameGenerationDispatchResult;')},
  detail:{target:{type:'METHOD',class:swap,methodName:'recordBlit',methodDesc:'('+vk+'VulkanCommandBuffer;'+vk+'VulkanTexture;IZ)V'},transformer:function(m){
   var b=m.instructions,handle=null;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()==O.INVOKEVIRTUAL && a.name=='handle' && a.desc=='()J')handle=a;
    if(a.getOpcode()!=O.INVOKESTATIC || a.name!='vkCmdBlitImage' || handle==null)continue;
    if(handle.owner!='io/homo/superresolution/core/graphics/vulkan/VulkanTexture')break;
    Java.type('net.minecraftforge.coremod.api.ASMAPI').log('INFO','[HaihouFrame] Generated detail hook active');
    b.insertBefore(handle,new Var(O.ALOAD,0));
    b.insertBefore(handle,new Field(O.GETFIELD,swap.split('.').join('/'),'device',vk+'VulkanDevice;'));
    b.insertBefore(handle,new Var(O.ALOAD,5));
    b.insertBefore(handle,new Var(O.ILOAD,4));
    b.set(handle,new Call(O.INVOKESTATIC,detail,'select','('+vk+'VulkanTexture;'+vk+'VulkanDevice;Lorg/lwjgl/vulkan/VkCommandBuffer;Z)J',false));
    break;
   }
   return m;
  }},
  release_detail:{target:{type:'METHOD',class:swap,methodName:'destroy',methodDesc:'()V'},transformer:function(m){
   var b=m.instructions,stop=null;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()==O.INVOKEVIRTUAL && a.name=='waitForDedicatedPresentQueueIdle')stop=a;
   }
   if(stop!=null)b.insert(stop,new Call(O.INVOKESTATIC,detail,'release','()V',false));
   return m;
  }},
  trace_start:{target:{type:'METHOD',class:trace.replace(/\//g,'.'),methodName:'start',methodDesc:'()Z'},transformer:function(m){
   // Publish after the first event. Workers can see the volatile recording
   // without holding the state lock and must not race ArrayList's first grow.
   var b=m.instructions, field=null;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()==O.PUTFIELD && a.owner==trace && a.name=='recording')field=a;
    if(field==null || a.getOpcode()!=O.INVOKEVIRTUAL || a.owner!=trace+'$Recording' || a.name!='addInstantLocked')continue;
    var value=field.getPrevious(),self=value.getPrevious();
    if(value.getOpcode()!=O.ALOAD || value['var']!=2 || self.getOpcode()!=O.ALOAD || self['var']!=0)break;
    b.remove(self);b.remove(value);b.remove(field);
    b.insert(a,field);b.insert(a,value);b.insert(a,self);
    break;
   }
   return m;
  }},
  pacing:{target:{type:'METHOD',class:'io.homo.superresolution.common.lowlatency.nv.NVIDIAReflexVulkanProvider',methodName:'userRealFrameIntervalUs',methodDesc:'()I'},transformer:function(m){
   var b=m.instructions;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()!=O.IRETURN)continue;
    if(a.getPrevious().getOpcode()==O.L2I)b.insertBefore(a,new Var(O.ILOAD,1));
    else b.insertBefore(a,new Insn(O.ICONST_0));
    b.insertBefore(a,new Call(O.INVOKESTATIC,'haihou/frame/continuity/NativeInputs','interval','(II)I',false));
   }
   return m;
  }},
  hold:{target:{type:'METHOD',class:'io.homo.superresolution.common.lowlatency.nv.NVIDIAReflexVulkanProvider',methodName:'sleep',methodDesc:'()V'},transformer:function(m){
   var b=m.instructions;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()!=O.INVOKESTATIC || a.name!='sleep' || a.desc!='()V')continue;
    b.insert(a,new Call(O.INVOKESTATIC,'haihou/frame/continuity/NativeInputs','pace','()V',false));
    break;
   }
   return m;
  }},
  early_cleanup:{target:{type:'METHOD',class:sr.replace(/\//g,'.'),methodName:'onClientStopping',methodDesc:'()V'},transformer:function(m){
   // Drop the GL caches before Window.close. Keep the render context for
   // Forge logout and vanilla shutdown. Both caches are empty at final teardown.
   var b=m.instructions;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()==O.INVOKEVIRTUAL && a.owner==sr && a.name=='destroy' && a.desc=='()V'){
     b.insert(a,new Call(O.INVOKESTATIC,root+'upscale/InteropResourcesPreprocessor','destroy','()V',false));
     b.insert(a,new Call(O.INVOKESTATIC,'io/homo/superresolution/core/gui/core/backends/nanovg/NanoVGBackend','destroy','()V',false));
     break;
    }
   }
   return m;
  }},
  direct_write:{target:{type:'METHOD',class:'io.homo.superresolution.common.presentation.capture.FrameTextureResource',methodName:'copyFrom',methodDesc:'('+texture+'Z)V'},transformer:function(m){
  var b=m.instructions;
  for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()!=O.INVOKESTATIC || a.owner!='io/homo/superresolution/common/upscale/InteropResourcesPreprocessor' || a.desc!='('+texture+texture+')V') continue;
    if(a.name=='flipMotionVectorY'||a.name=='flipY'){
     a.owner='haihou/frame/continuity/NativeInputs';
     a.name=a.name=='flipY'?'flip':'flipMotion';
    }
  }
  return m;
 }},camera_source:{target:{type:'METHOD',class:'io.homo.superresolution.common.framegeneration.constants.FGConstantsFeature',methodName:'getConstants',methodDesc:'(I)'+constants},transformer:function(m){
  var b=m.instructions;
  for(var a=b.getFirst();a!=null;a=a.getNext())if(a.getOpcode()==O.ARETURN){
   b.insertBefore(a,new Var(O.ILOAD,0));
   b.insertBefore(a,new Call(O.INVOKESTATIC,'haihou/frame/continuity/NativeInputs','lookup','('+constants+'I)'+constants,false));
  }
  return m;
 }},haihou_native:{target:{type:'METHOD',class:'io.homo.superresolution.common.framegeneration.FrameGeneration',methodName:'isShaderEnvironmentCompatible',methodDesc:'()Z'},transformer:function(m){
  var b=m.instructions;
  for(var a=b.getFirst();a!=null;a=a.getNext())if(a.getOpcode()==O.IRETURN){
    b.insertBefore(a,new Call(O.INVOKESTATIC,'haihou/frame/continuity/NativeInputs','available','()Z',false));
    b.insertBefore(a,new Insn(O.IOR));
  }
  return m;
 }}};
}
