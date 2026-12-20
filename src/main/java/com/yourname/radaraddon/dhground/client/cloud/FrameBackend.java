package com.yourname.radaraddon.dhground.client.cloud;

import java.lang.reflect.Method;
import java.util.Arrays;

final class FrameBackend {
    private static final String ROOT="io.homo.superresolution.";
    private static Class<?> type(String name)throws ClassNotFoundException{
        return Class.forName(ROOT+name,false,FrameBridge.class.getClassLoader());
    }
    final Class<?> api=type("api.SuperResolutionAPI");
    final Class<?> fg=type("common.framegeneration.FrameGeneration");
    final Class<?> presentation=type("common.presentation.PresentationBackendManager");
    final Class<?> mode=type("common.framegeneration.FrameGenerationMode");
    final Class<?> presenter=type("common.presentation.api.PresentationBackend");
    final Method clear=type("api.AbstractAlgorithm").getMethod("invalidateHistory");
    final Method clearFrames=fg.getMethod("invalidateHistory");
    FrameBackend()throws ReflectiveOperationException{}
    private Object get(Class<?> owner,String name)throws ReflectiveOperationException{
        return owner.getMethod(name).invoke(null);
    }
    // Do not force a ratio, download NGX, change presenters or bypass the
    // provider's graphics-path checks. Switching upscalers is user initiated.
    private String upscale(boolean enable)throws ReflectiveOperationException{
        Class<?> config=type("common.config.SuperResolutionConfig");
        Method toggle=config.getMethod("setEnableUpscale",boolean.class);
        if(!enable)return Boolean.TRUE.equals(toggle.invoke(null,false))?"":"超分关闭失败";
        Object dlss=type("common.upscale.AlgorithmDescriptions").getField("DLSS").get(null);
        Class<?> description=type("api.registry.AlgorithmDescription");
        Method supported=type("api.registry.AlgorithmRegistry").getMethod("isAlgorithmSupported",description);
        if(dlss==null || !Boolean.TRUE.equals(supported.invoke(null,dlss)))
            return "当前图形路径或资源不支持 DLSS，未修改设置";
        Object previous=get(config,"getUpscaleAlgorithm");
        Method select=config.getMethod("setUpscaleAlgorithm",description);
        if(!Boolean.TRUE.equals(select.invoke(null,dlss)))return "Super Resolution 未接受 DLSS 请求";
        if(!Boolean.TRUE.equals(toggle.invoke(null,true))){
            if(previous!=null && previous!=dlss)select.invoke(null,previous);
            return "超分工作模式不可用，请检查 Super Resolution 设置";
        }
        return "";
    }
    String run(String action)throws ReflectiveOperationException{
        if(action.equals("reset")){
            Object algorithm=get(api,"getCurrentAlgorithm");
            if(algorithm!=null)clear.invoke(algorithm);
            if(Boolean.TRUE.equals(get(fg,"isFrameGenerationEnabled")))clearFrames.invoke(null);
            return "已重置云层及当前超分、补帧历史";
        }
        Object active=get(presentation,"backend");
        String path=active==null?"未初始化":((Enum<?>)presenter.getMethod("type").invoke(active)).name();
        Class<?> config=type("common.config.SuperResolutionConfig");
        if(action.equals("dlss") || action.equals("native")){
            if(action.equals("native") && Boolean.TRUE.equals(get(fg,"isFrameGenerationEnabled")))
                fg.getMethod("setFrameGenerationMode",mode).invoke(null,mode.getField("OFF").get(null));
            String problem=upscale(action.equals("dlss"));
            if(!problem.isEmpty())return problem;
        }else if(action.equals("x2")){
            // The tested Forge backend still advertises X2 without SR but
            // returns generated_count=0 for every dispatch in that state.
            if(!Boolean.TRUE.equals(get(config,"isEnableUpscale")) || get(api,"getCurrentAlgorithm")==null)
                return "请先用 /radar_frames dlss 开启超分，等待世界画面恢复后再启用 X2";
            Object requested=mode.getField("X2").get(null);
            if(!path.equals("VULKAN") || !Boolean.TRUE.equals(presenter.getMethod("isInitialized").invoke(active))
                    || !Boolean.TRUE.equals(get(fg,"isSupported"))
                    || !Arrays.asList((Object[])get(fg,"availableModes")).contains(requested))
                return "当前画面输出或补帧后端不支持 X2，未修改设置。请先检查 Super Resolution 的 Vulkan 输出及资源";
            fg.getMethod("setFrameGenerationMode",mode).invoke(null,requested);
        }else if(action.equals("off")){
            fg.getMethod("setFrameGenerationMode",mode).invoke(null,mode.getField("OFF").get(null));
        }
        Object algorithm=get(api,"getCurrentAlgorithm");
        boolean enabled=Boolean.TRUE.equals(get(config,"isEnableUpscale"));
        String name=!enabled?"关闭":algorithm==null?"待初始化":algorithm.getClass().getSimpleName();
        return "超分 "+name+" "+get(api,"getRenderWidth")+"×"+get(api,"getRenderHeight")
                +" → "+get(api,"getScreenWidth")+"×"+get(api,"getScreenHeight")
                +"，输出 "+path+"，补帧 "+get(fg,"activeId")+" "+get(fg,"displayedMode")
                +"，后端启用 "+get(fg,"isFrameGenerationEnabled")+"（非送显计数）";
    }
}
