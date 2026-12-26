function initializeCoreMod(){
 var O=Java.type('org.objectweb.asm.Opcodes');
 var Call=Java.type('org.objectweb.asm.tree.MethodInsnNode');
 var Insn=Java.type('org.objectweb.asm.tree.InsnNode');
 var Var=Java.type('org.objectweb.asm.tree.VarInsnNode');
 var Field=Java.type('org.objectweb.asm.tree.FieldInsnNode');
 var swap='io.homo.superresolution.common.presentation.vulkan.VulkanSwapchain';
 var vk='Lio/homo/superresolution/core/graphics/vulkan/';
 var pulse='haihou/frame/continuity/FramePulse';
 var handoff='haihou/frame/continuity/ResourceHandoff';
 var textureImpl='io/homo/superresolution/core/graphics/vulkan/VulkanTexture';
 var apiLog=Java.type('net.minecraftforge.coremod.api.ASMAPI');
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
 var snapshot=api+'ProviderInputSnapshot;';
 function gate(m,dispatch){
  var b=m.instructions;
  for(var a=b.getFirst();a!=null;a=a.getNext()){
   if(a.getOpcode()!=O.INVOKEVIRTUAL || a.owner!=vkRoot+'FrameGenerationWork' ||
      a.name!='providerInputSnapshot' || a.desc!='()'+snapshot)continue;
   b.insert(a,new Call(O.INVOKESTATIC,presentation,'admit','('+snapshot+'Z)'+snapshot,false));
   b.insert(a,new Insn(dispatch?O.ICONST_1:O.ICONST_0));
   m.maxStack=Math.max(m.maxStack,2);
   apiLog.log('INFO','[HaihouFrame] Guard generation work at '+m.name);
   break;
  }
  return m;
 }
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
  release_layout:{target:{type:'METHOD',class:'io.homo.superresolution.common.presentation.capture.FrameTextureResource',
   methodName:'awaitOwnedRelease',methodDesc:'()V'},transformer:function(m){
    var b=m.instructions,target=null,owner=root+'presentation/capture/FrameTextureResource';
    for(var a=b.getFirst();a!=null;a=a.getNext()){
     if(a.getOpcode()!=O.INVOKEVIRTUAL || a.name!='waitVulkanSignal' || a.desc!='([I[I[I)V')continue;
     if(target!=null){apiLog.log('WARN','[HaihouFrame] Ambiguous layout waits');return m;}
     target=a;
    }
    if(target==null){
     apiLog.log('WARN','[HaihouFrame] Unknown release layout path');return m;
    }
    // The single-element layout array is already on top of the stack here.
    // Labels and line numbers around its initializer vary across transformers.
    b.insertBefore(target,new Var(O.ALOAD,0));
    b.insertBefore(target,new Field(O.GETFIELD,owner,'vkTexture','L'+textureImpl+';'));
    b.insertBefore(target,new Call(O.INVOKEVIRTUAL,textureImpl,'getCurrentLayout','()I',false));
    b.insertBefore(target,new Call(O.INVOKESTATIC,handoff,'correct','([II)[I',false));
    m.maxStack=Math.max(m.maxStack,6);
    apiLog.log('INFO','[HaihouFrame] Shared texture layout handoff');
    return m;
  }},
  texture_retirement:{target:{type:'METHOD',class:textureImpl.split('/').join('.'),methodName:'destroy',methodDesc:'()V'},
   transformer:function(m){
    var b=m.instructions,actions=[],fields=[],viewTest=null;
    for(var a=b.getFirst();a!=null;a=a.getNext()){
     if(a.getOpcode()==O.GETFIELD && a.desc=='J' && a.getNext().getOpcode()==O.LSTORE)
      fields.push(a.name+':'+a.getNext()['var']);
     if(a.getOpcode()==O.LLOAD && a['var']==1 && a.getNext().getOpcode()==O.LCONST_0)viewTest=a;
     if(a.getOpcode()==O.INVOKEDYNAMIC && a.getNext().getOpcode()==O.INVOKEVIRTUAL &&
        a.getNext().name=='queueForDestroy' && a.getNext().desc=='(Ljava/lang/Runnable;)V')actions.push(a);
    }
    var prefix='(L'+textureImpl+';';
    if(fields.join(',')!='imageView:1,image:3,vmaAllocation:5,imageMemory:7,exportedHandle:9' ||
       viewTest==null || actions.length!=3 || actions[0].desc!=prefix+'J)Ljava/lang/Runnable;' ||
       actions[1].desc!=prefix+'JJ)Ljava/lang/Runnable;' || actions[2].desc!=actions[1].desc){
      apiLog.log('WARN','[HaihouFrame] Unknown texture destruction path');return m;
    }
    // Serialize handle extraction per texture only. Keep SR's deferred queue and
    // original view/VMA/raw-memory lambdas. No lock on the device or queue.
    m.access=m.access|O.ACC_SYNCHRONIZED;
    var before=viewTest.getNext();
    b.insertBefore(before,new Var(O.LLOAD,5));
    b.insertBefore(before,new Var(O.LLOAD,7));
    b.insertBefore(before,new Call(O.INVOKESTATIC,handoff,'standalone','(JJJ)J',false));
    for(var i=1;i<=2;i++){
     var submit=actions[i].getNext();
     b.insertBefore(submit,new Var(O.LLOAD,1));
     b.insertBefore(submit,new Var(O.ALOAD,0));
     b.insertBefore(submit,new Var(O.LLOAD,1));
     b.insertBefore(submit,actions[0].clone(null));
     b.insertBefore(submit,new Call(O.INVOKESTATIC,handoff,'ordered','(Ljava/lang/Runnable;JLjava/lang/Runnable;)Ljava/lang/Runnable;',false));
    }
    m.maxStack=Math.max(m.maxStack,8);
    apiLog.log('INFO','[HaihouFrame] Combined texture retirement');
    return m;
  }},
  resize_detail:{target:{type:'METHOD',class:swap,methodName:'recreateLocked',methodDesc:'()V'},transformer:function(m){
   var b=m.instructions;
   for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()!=O.INVOKEVIRTUAL || a.name!='waitForDedicatedPresentQueueIdle' || a.desc!='()V')continue;
    b.insert(a,new Call(O.INVOKESTATIC,detail,'release','()V',false));
    apiLog.log('INFO','[HaihouFrame] Release detail after swapchain drain');
    break;
   }
   return m;
  }},
  pulse_status:{target:{type:'METHOD',class:'haihou.frame.present.PresentedFrames',methodName:'append',methodDesc:'(Ljava/lang/String;)Ljava/lang/String;'},transformer:function(m){
   var b=m.instructions;
   for(var a=b.getFirst();a!=null;a=a.getNext())
    if(a.getOpcode()==O.ARETURN)b.insertBefore(a,new Call(O.INVOKESTATIC,pulse,'status','(Ljava/lang/String;)Ljava/lang/String;',false));
   apiLog.log('INFO','[HaihouFrame] Real frame HUD state');
   return m;
  }},
  pulse_present:{target:{type:'METHOD',class:'haihou.frame.present.PresentedFrames',methodName:'presented',methodDesc:'(IZ)V'},transformer:function(m){
   var b=m.instructions,first=b.getFirst();
   b.insertBefore(first,new Var(O.ILOAD,0));
   b.insertBefore(first,new Var(O.ILOAD,1));
   b.insertBefore(first,new Call(O.INVOKESTATIC,pulse,'present','(IZ)V',false));
   return m;
  }},
  real_retired:{target:{type:'METHOD',class:(vkRoot+'FrameGenerationWorker').split('/').join('.'),
    methodName:'releaseBatch',methodDesc:'(L'+vkRoot+'FrameGenerationWorker$RetiredBatch;)V'},
    transformer:function(m){
     var b=m.instructions, batch=vkRoot+'PresentImageBatch', slot=-1, released=false, exit=null;
     for(var a=b.getFirst();a!=null;a=a.getNext()){
      if(a.getOpcode()==O.INVOKEVIRTUAL && a.name=='batch' && a.desc=='()L'+batch+';' &&
          a.getNext().getOpcode()==O.ASTORE)slot=a.getNext()['var'];
      if(a.getOpcode()==O.INVOKEVIRTUAL && a.owner==vkRoot+'GpuReadyFences' && a.name=='release')released=true;
      if(a.getOpcode()==O.RETURN && released)exit=a;
     }
     if(slot<0 || exit==null){apiLog.log('WARN','[HaihouFrame] Unknown batch retirement; restart disabled');return m;}
     // Observe normal completion only. Do not move or repeat waits or releases.
     b.insertBefore(exit,new Var(O.ALOAD,slot));
     b.insertBefore(exit,new Call(O.INVOKEVIRTUAL,batch,'producerTimeNanos','()J',false));
     b.insertBefore(exit,new Call(O.INVOKESTATIC,presentation,'retired','(J)V',false));
     m.maxStack=Math.max(m.maxStack,2);
     apiLog.log('INFO','[HaihouFrame] Observe retired real frames');
     return m;
  }},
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
   transformer:function(m){
    var b=m.instructions;
    for(var a=b.getFirst();a!=null;a=a.getNext()){
     if(a.getOpcode()!=O.INVOKEVIRTUAL || a.owner!=vkRoot+'FrameQueue' ||
        a.name!='put' || a.desc!='(Ljava/lang/Object;)J')continue;
     // Only observe the wait returned by SR. Do not interrupt an enqueue or
     // change the real-frame ownership, capacity or excluded-wait accounting.
     b.insert(a,new Call(O.INVOKESTATIC,presentation,'queueWait','(JLjava/lang/String;)J',false));
     b.insert(a,new Field(O.GETFIELD,vkRoot+'AsyncFramePresenter','providerId','Ljava/lang/String;'));
     b.insert(a,new Var(O.ALOAD,0));
     m.maxStack=Math.max(m.maxStack,4);
     apiLog.log('INFO','[HaihouFrame] Observe generation queue wait');
     break;
    }
    return redirect('captureProviderInputSnapshotForFrame','(Ljava/lang/String;'+frame+')'+snapshot)(m);
  }},
  real_reserve:{target:{type:'METHOD',class:(vkRoot+'FrameGenerationWorker').split('/').join('.'),methodName:'runLoop',methodDesc:'()V'},
   transformer:function(m){return gate(m,false);}},
  real_dispatch:{target:{type:'METHOD',class:(vkRoot+'FrameGenerationWorker').split('/').join('.'),methodName:'dispatch',methodDesc:'(L'+vkRoot+'FrameGenerationWork;J)L'+vkRoot+'PresentImageBatch;'},
   transformer:function(m){
    gate(m,true);
    return redirect('dispatchAsync','('+api+'FrameGenerationDispatchInput;)'+api+'FrameGenerationDispatchResult;')(m);
   }},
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
    b.insertBefore(a,new Call(O.INVOKESTATIC,pulse,'beforeSleep','()V',false));
    b.insert(a,new Call(O.INVOKESTATIC,pulse,'afterSleep','()V',false));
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
     b.insertBefore(a,new Call(O.INVOKESTATIC,'haihou/frame/continuity/NativeInputs','release','()V',false));
     b.insert(a,new Call(O.INVOKESTATIC,root+'upscale/InteropResourcesPreprocessor','destroy','()V',false));
     b.insert(a,new Call(O.INVOKESTATIC,'io/homo/superresolution/core/gui/core/backends/nanovg/NanoVGBackend','destroy','()V',false));
     break;
    }
   }
   return m;
  }},
  direct_write:{target:{type:'METHOD',class:'io.homo.superresolution.common.presentation.capture.FrameTextureResource',methodName:'copyFrom',methodDesc:'('+texture+'Z)V'},transformer:function(m){
  var b=m.instructions,depth=null,motion=null;
  for(var a=b.getFirst();a!=null;a=a.getNext()){
    if(a.getOpcode()!=O.INVOKESTATIC || a.owner!='io/homo/superresolution/common/upscale/InteropResourcesPreprocessor' || a.desc!='('+texture+texture+')V') continue;
    if(a.name=='flipMotionVectorY')motion=a;
    if(a.name=='flipY')depth=a;
  }
  if(depth==null || motion==null){apiLog.log('WARN','[HaihouFrame] Direct capture unavailable');return m;}
  depth.owner=motion.owner='haihou/frame/continuity/NativeInputs';
  depth.name='flip';
  motion.name='flipMotion';
  apiLog.log('INFO','[HaihouFrame] Direct depth and motion outputs');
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
