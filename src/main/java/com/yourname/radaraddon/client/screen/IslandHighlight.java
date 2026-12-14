package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.vs2.IslandProfileRow;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class IslandHighlight {
    private static final MultiBufferSource.BufferSource buffer=MultiBufferSource.immediate(new BufferBuilder(65536));
    private static final Map<Long,Integer> colors=new LinkedHashMap<>();
    private static long until;
    private static Object connection;
    private IslandHighlight() {}
    static void show(IslandProfileRow selected,List<IslandProfileRow> rows) {
        colors.clear();
        for(var row:rows) colors.put(row.id(),row.peakMs()>=8?0xff695b:row.peakMs()>=2?0xffad40:0x5ed591);
        for(long id:selected.group()) colors.put(id,0xffad40);
        colors.put(selected.id(),0x66efff);
        until=System.nanoTime()+20_000_000_000L;
        var mc=Minecraft.getInstance();
        connection=mc.getConnection();
        if(mc.player!=null) mc.player.displayClientMessage(Component.literal("20 秒高亮 · 青色选中 · 橙色同岛或中负载 · 红色高负载 · 绿色低负载"),false);
    }
    @SubscribeEvent public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) {
        colors.clear(); connection=null;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if(colors.isEmpty() || e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc=Minecraft.getInstance();
        if(System.nanoTime()-until>=0 || mc.getConnection()!=connection) { colors.clear(); connection=null; return; }
        if(mc.level==null || mc.options.hideGui) return;
        var pos=e.getCamera().getPosition();
        for(var entry:colors.entrySet()) {
            var box=VsPhysics.worldBounds(VsPhysics.loadedShipById(mc.level,entry.getKey()));
            if(box==null) continue;
            int rgb=entry.getValue();
            LevelRenderer.renderLineBox(e.getPoseStack(),buffer.getBuffer(RenderType.lines()),
                    box.inflate(0.04).move(-pos.x,-pos.y,-pos.z),
                    ((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,1f);
        }
        buffer.endBatch(RenderType.lines());
    }
}
