package com.yourname.radaraddon.array;

import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Independent two-packet channel; does not consume main-channel discriminators. */
public final class ArrayNetwork {
    public static final String PROTOCOL="3";
    public static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(ArrayContent.id("fixed_array"),()->PROTOCOL,PROTOCOL::equals,PROTOCOL::equals);
    private ArrayNetwork(){}
    public static void register(){
        CHANNEL.registerMessage(0,ArrayEditPacket.class,ArrayEditPacket::encode,ArrayEditPacket::decode,ArrayEditPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,ArraySyncPacket.class,ArraySyncPacket::encode,ArraySyncPacket::decode,ArraySyncPacket::handle,java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static Vec3 worldCenter(BlockEntity be){
        Vec3 center=Vec3.atCenterOf(be.getBlockPos());Object ship=VsPhysics.shipAt(be.getLevel(),be.getBlockPos());
        if(ship==null)return center;return VsPhysics.pointToWorld(ship,center,false);
    }
    public static boolean mayEdit(ServerPlayer p,BlockPos pos){
        if(p==null||!p.isAlive()||p.isSpectator()||!p.getAbilities().mayBuild||!VsPhysics.isLiveLevel(p.serverLevel()))return false;
        BlockEntity be=AntennaIndex.existingBlockEntity(p.serverLevel(),pos);
        if(!(be instanceof ArrayPart)||!p.serverLevel().mayInteract(p,pos))return false;
        Vec3 w=worldCenter(be);return w!=null&&p.getEyePosition().distanceToSqr(w)<=64;
    }
    public static void changed(BlockEntity be){
        if(!(be.getLevel() instanceof net.minecraft.server.level.ServerLevel sl)||!VsPhysics.isLiveLevel(sl))return;
        ArrayPart part=(ArrayPart)be;
        ArraySyncPacket packet=be instanceof ArrayCoreEntity core
                ?new ArraySyncPacket(sl.dimension().location(),be.getBlockPos(),part.pose(),part.deployed(),core.rawCallsign(),core.commandYaw(),core.commandPitch(),core.volumeScan())
                :new ArraySyncPacket(sl.dimension().location(),be.getBlockPos(),part.pose(),part.deployed());
        // Edits and steering changes only, never tick broadcasts; only players tracking the block's chunk.
        // Shipyard chunks are tracked like any other chunk, so this also covers arrays on VS ships.
        var chunk=sl.getChunkSource().getChunkNow(be.getBlockPos().getX()>>4,be.getBlockPos().getZ()>>4);
        if(chunk!=null)CHANNEL.send(PacketDistributor.TRACKING_CHUNK.with(()->chunk),packet);
    }
}
