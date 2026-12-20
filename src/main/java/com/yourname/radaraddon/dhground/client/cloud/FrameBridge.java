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

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event){
        var root=Commands.literal("radar_frames");
        root.executes(c->{
            String message=command("status");
            c.getSource().sendSuccess(()->Component.literal(message),false);
            return 1;
        });
        for(String action:new String[]{"reset","dlss","native","x2","off"})root.then(Commands.literal(action).executes(c->{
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
        if(VIEW.changed(System.identityHashCode(mc.level),System.identityHashCode(camera.getEntity()),
                mc.options.getCameraType().ordinal(),target.width,target.height,
                p.x,p.y,p.z,camera.getYRot(),camera.getXRot(),event.getProjectionMatrix().m11())){
            command("reset");
        }
    }

    private static String command(String action){
        if(action.equals("reset"))CumulusRenderer.invalidateView();
        try{
            if(!tried){
                tried=true;
                if(ModList.get().isLoaded("super_resolution"))backend=new FrameBackend();
            }
            if(backend!=null){
                if((action.equals("x2") || action.equals("dlss")) && WorldLighting.external())
                    return "外部光影接管中，未修改设置。请在 Super Resolution 中配置兼容模式";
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
