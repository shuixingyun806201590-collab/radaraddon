package com.yourname.radaraddon.farshell;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import java.util.Arrays;
import java.util.BitSet;

public final class GroundWireCheck {
    public static void main(String[] args) {
        var world=new ResourceLocation("minecraft","overworld");
        FriendlyByteBuf bytes=new FriendlyByteBuf(Unpooled.buffer());
        for (int size : new int[]{0,1,64}) {
            var img=new GroundImage(world,new long[size],new byte[size]);
            for (int i=0;i<size;++i) {
                img.roots()[i]=BlockPos.asLong(129-i,64+i,-37);
                img.appearance()[i]=GroundImage.vehicleSkin(i%6,i%4,i/4%4,i%6>=2 && i%12>=6);
            }
            GroundImage.encode(img,bytes);
            int len=bytes.readableBytes();
            var copy=GroundImage.decode(bytes);
            if (!Arrays.equals(img.roots(),copy.roots())||!Arrays.equals(img.appearance(),copy.appearance())||
                    !copy.dimension().equals(world)||bytes.readableBytes()!=0)throw new AssertionError("ground");
            System.out.println(size+" roots "+len+" bytes");
        }
        for(int value:new int[]{6,7,128,129,255}){
            bytes.writeResourceLocation(world);bytes.writeByte(1);bytes.writeLong(0);bytes.writeByte(value);
            try {GroundImage.decode(bytes);throw new AssertionError("bad skin "+value);}catch(IllegalArgumentException expected) {}
        }
        bytes.writeResourceLocation(world);bytes.writeByte(65);
        try {GroundImage.decode(bytes);throw new AssertionError("overflow");}catch(IllegalArgumentException expected) {}
        for (int visual=0;visual<=GroundImage.TANK;visual++) {
            var packet=new ShellPacket(ShellPacket.SPAWN,world);
            packet.token=199;packet.visual=visual;packet.lost=new BitSet();packet.lost.set(645);
            ShellPacket.encode(packet,bytes);
            var copy=ShellPacket.decode(bytes);
            if(copy.visual!=visual||!copy.lost.equals(packet.lost))throw new AssertionError("spawn");
        }
        for(int i=0;i<256;++i){
            var pose=new FarProxyPosePacket(4,net.minecraft.world.phys.Vec3.ZERO,new org.joml.Quaternionf(),
                    net.minecraft.world.phys.Vec3.ZERO,i);
            FarProxyPosePacket.encode(pose,bytes);
            if(bytes.readableBytes()!=31||FarProxyPosePacket.decode(bytes).flags()!=i)throw new AssertionError("flags");
        }
        bytes.release();
    }
}
