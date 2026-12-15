package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.network.IslandHeatPacket;
import com.yourname.radaraddon.vs2.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class IslandHeatOverlay {
    private static final MultiBufferSource.BufferSource buffer=MultiBufferSource.immediate(new BufferBuilder(131072));
    private static final int[] colors={0,0x39ff74,0xffdc22,0xff3027};
    private static long sequence,token,shipId,until;
    private static Object level;
    private static IslandHeatPacket snapshot;
    private IslandHeatOverlay() {}

    static long begin(long id) {
        IslandHighlight.clear();
        level=Minecraft.getInstance().level;
        shipId=id;
        snapshot=null;
        token=++sequence;
        until=System.nanoTime()+20_000_000_000L;
        message("正在采样 #"+id+" 的方块更新 · 红重 黄中 绿轻");
        return token;
    }

    private static void message(String text) {
        var player=Minecraft.getInstance().player;
        if(player!=null) player.displayClientMessage(Component.literal(text),true);
    }

    static void clear() { token=0; snapshot=null; level=null; }

    static boolean active() {
        if(token==0) return false;
        if(level==null || level!=Minecraft.getInstance().level || System.nanoTime()-until>=0) clear();
        return token!=0;
    }

    public static void accept(IslandHeatPacket p) {
        if(!active() || token!=p.token() || shipId!=p.shipId()
                || snapshot!=null && snapshot.ticks()>=p.ticks()) return;
        snapshot=p;
        until=System.nanoTime()+20_000_000_000L;
        String prefix="#"+shipId+(p.limited()?" 部分":"")+" · "+p.ticks()+"t ";
        if(p.spots().isEmpty()) {
            message(prefix+"未测到明显的方块更新热点");
            if(p.ticks()==100) clear();
            return;
        }
        int[] count=new int[4];
        for(var h:p.spots()) count[h.tier()]++;
        var first=p.spots().get(0);
        String name=BuiltInRegistries.BLOCK.byId(first.blockId()).getName().getString();
        String result=prefix+"§c红 "+count[3]+" §e黄 "+count[2]+" §a绿 "+count[1]+"§r · 最高 "+name
                +String.format(Locale.ROOT," %.3f ms/t",first.totalNs()/1e6/p.ticks());
        if(VsPhysics.loadedShipById(Minecraft.getInstance().level,shipId)==null) result+=" · 请靠近目标船";
        else if(p.ticks()==100) result+=" · 显示 20 秒";
        message(result);
    }

    @SubscribeEvent public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || !active()
                || snapshot==null || snapshot.spots().isEmpty()) return;
        var mc=Minecraft.getInstance();
        if(mc.options.hideGui || mc.level==null) return;
        Object ship=VsPhysics.loadedShipById(mc.level,shipId);
        if(ship==null) return;
        // Build one interpolated basis near the first block. Keep large shipyard coordinates in doubles.
        Vec3 base=Vec3.atLowerCornerOf(snapshot.spots().get(0).pos());
        Vec3 o=VsPhysics.pointToWorld(ship,base,true);
        Vec3 x=VsPhysics.pointToWorld(ship,base.add(1,0,0),true);
        Vec3 y=VsPhysics.pointToWorld(ship,base.add(0,1,0),true);
        Vec3 z=VsPhysics.pointToWorld(ship,base.add(0,0,1),true);
        if(o==null || x==null || y==null || z==null) return;
        x=x.subtract(o); y=y.subtract(o); z=z.subtract(o);
        var basis=new Matrix4f().m00((float)x.x).m01((float)x.y).m02((float)x.z)
                .m10((float)y.x).m11((float)y.y).m12((float)y.z)
                .m20((float)z.x).m21((float)z.y).m22((float)z.z);
        if(!basis.isFinite() || Math.abs(basis.determinant3x3())<1e-12f) return;
        var delta=o.subtract(event.getCamera().getPosition());
        PoseStack pose=event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(delta.x,delta.y,delta.z);
            pose.mulPoseMatrix(basis);
            pose.last().normal().mul(new Matrix3f(basis).invert().transpose());
            List<IslandHotspot> visible=new ArrayList<>(snapshot.spots().size());
            for(var h:snapshot.spots()) {
                if(mc.level.hasChunkAt(h.pos()) && BuiltInRegistries.BLOCK.getId(mc.level.getBlockState(h.pos()).getBlock())==h.blockId())
                    visible.add(h);
            }
            if(visible.isEmpty()) return;
            draw(pose,base,visible,IslandHeatRenderType.FILL,0.20f);
            draw(pose,base,visible,IslandHeatRenderType.BEHIND,0.38f);
            draw(pose,base,visible,RenderType.lines(),1f);
        } finally {
            pose.popPose();
        }
    }

    private static void draw(PoseStack pose,Vec3 base,List<IslandHotspot> visible,RenderType type,float alpha) {
        var out=buffer.getBuffer(type);
        for(var h:visible) {
            double x=h.pos().getX()-base.x,y=h.pos().getY()-base.y,z=h.pos().getZ()-base.z;
            int rgb=colors[h.tier()];
            float r=(rgb>>16)/255f,g=((rgb>>8)&255)/255f,b=(rgb&255)/255f;
            if(type==IslandHeatRenderType.FILL)
                LevelRenderer.addChainedFilledBoxVertices(pose,out,x-.012,y-.012,z-.012,x+1.012,y+1.012,z+1.012,r,g,b,alpha);
            else LevelRenderer.renderLineBox(pose,out,x-.02,y-.02,z-.02,x+1.02,y+1.02,z+1.02,r,g,b,alpha);
        }
        buffer.endBatch(type);
    }
}
