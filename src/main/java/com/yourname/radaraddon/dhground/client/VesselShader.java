package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.io.IOException;

@Mod.EventBusSubscriber(value=Dist.CLIENT,modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.MOD)
public final class VesselShader {
    static ShaderInstance program;
    @SubscribeEvent public static void register(RegisterShadersEvent e) throws IOException {
        e.registerShader(new ShaderInstance(e.getResourceProvider(),new ResourceLocation("radaraddon","vessel_lod"),
                DefaultVertexFormat.POSITION_COLOR),s->{ program=s; VesselRenderer.reset(); });
    }
    // The VS 2.3 vanilla backend exposes the exact list for one layer between these two events.
    // Embeddium instead uses ShipFaceCull. Never mutate the persistent section or its compiled mesh.
    private static final java.util.ArrayList<Object> saved=new java.util.ArrayList<>();
    private static Object owner;
    @SubscribeEvent public static void clientSetup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(()->{
            var hooks=org.valkyrienskies.mod.common.hooks.VSGameEvents.INSTANCE;
            hooks.getRenderShip().on((e,handler)->{
                if (owner!=null || !VesselRenderer.replaces(e.getShip().getId())) return;
                java.util.List<?> chunks=e.getChunks();
                if (chunks.isEmpty() || chunks.size()>16384) return;
                owner=e;
                saved.addAll(chunks);
                chunks.clear();
            });
            hooks.getPostRenderShip().on((e,handler)->{
                if (owner!=e) return;
                restore(e.getChunks());
                saved.clear();
                owner=null;
            });
        });
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private static void restore(java.util.List chunks) { chunks.addAll(saved); }
    private VesselShader() {}
}
