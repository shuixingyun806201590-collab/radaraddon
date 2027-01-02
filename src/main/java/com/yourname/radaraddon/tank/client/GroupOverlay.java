package com.yourname.radaraddon.tank.client;

import com.mojang.blaze3d.vertex.*;
import com.yourname.radaraddon.turret.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class GroupOverlay {
    private static final MultiBufferSource.BufferSource BUFFER=MultiBufferSource.immediate(new BufferBuilder(16384));
    private static final int[] COLORS={0x4edabb,0xff8553,0xbba0ff,0xf0cd59,0x62b1fd,0xec76a3};
    private static net.minecraft.nbt.CompoundTag last;
    private static java.util.List<PitchGroup> groups=java.util.List.of();
    @SubscribeEvent public static void draw(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || !(mc.player.getMainHandItem().getItem() instanceof TurretGroupTool))return;
        var tag=mc.player.getMainHandItem().getTag();
        if(tag==null || !tag.contains("Base") || !mc.level.dimension().location().toString().equals(tag.getString("World")))return;
        var origin=TurretGroupTool.origin(tag);
        var ship=VsPhysics.shipAt(mc.level,origin);
        var eye=event.getCamera().getPosition();
        var at=ship==null?Vec3.atLowerCornerOf(origin):VsPhysics.pointToWorld(ship,Vec3.atLowerCornerOf(origin),true);
        if(at==null || eye.distanceToSqr(at)>4096)return;
        PoseStack pose=event.getPoseStack();
        pose.pushPose();
        pose.translate(at.x-eye.x,at.y-eye.y,at.z-eye.z);
        if(ship!=null)pose.mulPose(new Quaternionf(VsPhysics.rotation(ship)));
        var lines=BUFFER.getBuffer(RenderType.lines());
        int i=0;
        if(last!=tag){
            last=tag;
            groups=PitchGroup.read(tag,net.minecraft.world.level.block.Rotation.NONE);
        }
        for(var group:groups){
            int color=COLORS[i++%COLORS.length];
            for(var p:group.cells)box(lines,pose,new AABB(p).inflate(.007),color);
            axis(lines,pose,group.pivot.add(.5,.5,.5));
        }
        for(long l:tag.getLongArray("Cells"))box(lines,pose,new AABB(BlockPos.of(l)).inflate(.012),0xffff77);
        if(mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK){
            var p=hit.getBlockPos().subtract(origin);
            if(p.distSqr(BlockPos.ZERO)<2500){
                if(tag.contains("Corner"))box(lines,pose,new AABB(p).minmax(new AABB(BlockPos.of(tag.getLong("Corner")).subtract(origin))).inflate(.02),0x51dcff);
                if(mc.player.isShiftKeyDown())axis(lines,pose,Vec3.atCenterOf(p));
            }
        }
        BUFFER.endBatch();
        pose.popPose();
    }
    private static void box(VertexConsumer v,PoseStack p,AABB b,int col){
        LevelRenderer.renderLineBox(p,v,b,(col>>16)/255f,(col>>8&255)/255f,(col&255)/255f,.84f);
    }
    private static void axis(VertexConsumer v,PoseStack p,Vec3 a){
        var b=new AABB(a,a).inflate(.02);
        box(v,p,b.inflate(1.5,0,0),0xff4444);
        box(v,p,b.inflate(0,1,0),0x44ff77);
        box(v,p,b.inflate(0,0,1.5),0x55aaff);
    }
}
