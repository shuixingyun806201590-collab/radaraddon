package com.yourname.radaraddon.dhground.client.cloud;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Optional Super Resolution 0.9.3 OpenGL bridge. The provider owns the GPU
 * resources, HUD-less capture, Reflex and presentation. No server dependency. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class FrameBridge {
    private static boolean tried;
    private static FrameBackend backend;
    private static String status="未加载 Super Resolution，海猴使用原渲染路径";
    private static final ViewHistory VIEW=new ViewHistory();

    static boolean terrainShadows=true;
    static final String REQUIREMENTS = "DLSS 超分需 GeForce RTX 20 系列起（桌面 RTX 2060）。"
            +"X2 帧生成需 RTX 40 系列起（桌面 RTX 4060，笔记本 RTX 4050）。";
    private static final String HELP = REQUIREMENTS
            +"\n这是功能门槛，不保证整包流畅。GTX、AMD 和 Intel 可用原生渲染。"
            +"\n需要兼容驱动、Super Resolution 及 HaihouFrame。X2 另需 Wisteria、Vulkan 输出和 Reflex。"
            +"\n/radar_frames dlss 开超分，x2 开补帧，off 关补帧，native 关补帧及超分。"
            +"\n开发机 RTX 5060 笔记本实测，X2 增加输出帧但可能降低真实帧，瞄准优先建议关补帧。"
            +"\n补帧不会增加 TPS 或输入频率。后端状态不代表已成功送显。";


    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event){
        var root=Commands.literal("radar_frames");
        root.executes(c->{
            String message=command("status")+"\n"+REQUIREMENTS+"\n/radar_frames help 查看配置与切换方式";
            c.getSource().sendSuccess(()->Component.literal(message),false);
            return 1;
        });
        for(String action:new String[]{"help","reset","dlss","native","x2","off"})root.then(Commands.literal(action).executes(c->{
            String message=command(action);
            c.getSource().sendSuccess(()->Component.literal(message),false);
            return 1;
        }));
        var shadows=Commands.literal("shadows");
        for(String setting:new String[]{"normal","no_cloud","no_terrain","off"}){
            shadows.then(Commands.literal(setting).executes(c->{
                CloudGroundShadow.allowed=!setting.equals("off") && !setting.equals("no_cloud");
                terrainShadows=!setting.equals("off") && !setting.equals("no_terrain");
                command("reset");
                String result="本次运行阴影测试 "+setting+"，normal 恢复已有配置";
                c.getSource().sendSuccess(()->Component.literal(result),false);
                return 1;
            }));
        }
        event.getDispatcher().register(root.then(shadows));
    }

    static void begin(RenderLevelStageEvent event){
        var mc=Minecraft.getInstance();
        if(mc.level==null || !VS2ReflectionHelper.isLiveMinecraftLevel(mc.level))return;
        var camera=event.getCamera();
        var p=camera.getPosition();
        var target=mc.getMainRenderTarget();
        FrameTarget.begin(target);
        if(VIEW.changed(System.identityHashCode(mc.level),System.identityHashCode(camera.getEntity()),
                mc.options.getCameraType().ordinal(),target.width,target.height,
                p.x,p.y,p.z,camera.getYRot(),camera.getXRot(),event.getProjectionMatrix().m11())){
            command("reset");
        }
    }

    private static String command(String action){
        if(action.equals("help"))return HELP;
        if(action.equals("reset"))CumulusRenderer.invalidateView();
        try{
            if(!tried){
                tried=true;
                if(ModList.get().isLoaded("super_resolution"))backend=new FrameBackend();
            }
            if(backend!=null){
                if((action.equals("x2") || action.equals("dlss")) && !FrameTarget.ownPack())
                    return "请先在光影设置中启用 HaihouFrame。其他光影请用 Super Resolution 单独配置";
                return backend.run(action);
            }
            return (action.equals("reset")?"云层历史已重置。":"")+status;
        }catch(ReflectiveOperationException|LinkageError|RuntimeException failure){
            backend=null;
            LogUtils.getLogger().warn("[FrameBridge] optional integration unavailable",failure);
            return status="无法调用外部超分接口，海猴已停止联动。请在 Super Resolution 中检查状态";
        }
    }

}
