package haihou.frame.continuity;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Standalone client attachment. Uses the runtime SRG names of Forge 1.20.1. */
@Mod("haihou_frame_continuity")
public final class NativeFrameMod {
    @Mod.EventBusSubscriber(modid="haihou_frame_continuity",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            if (ModList.get().isLoaded("super_resolution")) {
                event.enqueueWork(NativeInputs::enable);
            }
        }
    }

    @Mod.EventBusSubscriber(modid="haihou_frame_continuity",value=Dist.CLIENT)
    public static final class Client {
        private static boolean failed;
        private static Object world, camera, perspective;
        private static final boolean HAS_SR=ModList.get().isLoaded("super_resolution");

        @SubscribeEvent
        public static void warmup(ScreenEvent.Init.Post event) {
            if (HAS_SR && Minecraft.m_91087_().f_91073_==null) NativeInputs.warmup();
        }

        @SubscribeEvent(priority=EventPriority.LOWEST)
        public static void capture(RenderLevelStageEvent event) {
            if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            if (!HAS_SR || failed) {
                FramePulse.gate(!HAS_SR ? FramePulse.Gate.NO_SR : FramePulse.Gate.FAILED);
                return;
            }
            var mc=Minecraft.m_91087_();
            if (mc.f_91073_==null || event.getCamera()!=mc.f_91063_.m_109153_()) {
                FramePulse.gate(FramePulse.Gate.OTHER_VIEW);
                return;
            }
            try {
                var entity=event.getCamera().m_90592_();
                var view=mc.f_91066_.m_92176_();
                if (world!=mc.f_91073_ || camera!=entity || perspective!=view) {
                    NativeInputs.resetHistory();
                    world=mc.f_91073_;
                    camera=entity;
                    perspective=view;
                }
                var target=mc.m_91385_();
                NativeInputs.capture(target.m_83980_(),target.f_83915_,target.f_83916_,
                        event.getProjectionMatrix(),event.getCamera().m_253121_(),
                        event.getCamera().m_90583_());
            } catch (RuntimeException | LinkageError error) {
                failed=true;
                NativeInputs.disabled=true;
                NativeInputs.resetHistory();
                System.getLogger("HaihouFrame").log(System.Logger.Level.ERROR,"Native capture disabled",error);
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            world=camera=perspective=null;
            if (!HAS_SR) return;
            if (RenderSystem.isOnRenderThread()) NativeInputs.resetHistory();
            else RenderSystem.recordRenderCall(NativeInputs::resetHistory);
        }
    }
}
