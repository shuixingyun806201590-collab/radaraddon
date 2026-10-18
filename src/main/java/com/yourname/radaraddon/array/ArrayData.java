package com.yourname.radaraddon.array;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

public final class ArrayData {
    private ArrayData() {}
    public static void save(CompoundTag tag,ArrayPose p,boolean deployed) {
        CompoundTag a=new CompoundTag();
        a.putFloat("Yaw",p.yaw());a.putFloat("Pitch",p.pitch());a.putFloat("Roll",p.roll());
        a.putFloat("X",p.x());a.putFloat("Y",p.y());a.putFloat("Z",p.z());
        a.putFloat("Width",p.width());a.putFloat("Height",p.height());a.putBoolean("Deployed",deployed);
        a.putFloat("HeadYaw",p.headYaw());a.putFloat("HeadPitch",p.headPitch());
        tag.put("FixedArrayV1",a);
    }
    public static ArrayPose load(CompoundTag tag) {
        if(!tag.contains("FixedArrayV1",10))return ArrayPose.DEFAULT;
        CompoundTag a=tag.getCompound("FixedArrayV1");
        ArrayPose p=new ArrayPose(a.getFloat("Yaw"),a.getFloat("Pitch"),a.getFloat("Roll"),a.getFloat("X"),a.getFloat("Y"),a.getFloat("Z"),a.getFloat("Width"),a.getFloat("Height"),a.getFloat("HeadYaw"),a.contains("HeadPitch",99)?a.getFloat("HeadPitch"):15);
        return p.valid()?p:ArrayPose.DEFAULT;
    }
    public static boolean deployed(CompoundTag tag) {return !tag.contains("FixedArrayV1",10)||tag.getCompound("FixedArrayV1").getBoolean("Deployed");}
    public static void write(FriendlyByteBuf b,ArrayPose p) {
        b.writeFloat(p.yaw());b.writeFloat(p.pitch());b.writeFloat(p.roll());b.writeFloat(p.x());
        b.writeFloat(p.y());b.writeFloat(p.z());b.writeFloat(p.width());b.writeFloat(p.height());
        b.writeFloat(p.headYaw());b.writeFloat(p.headPitch());
    }
    public static ArrayPose read(FriendlyByteBuf b) {
        float yaw=b.readFloat(),pitch=b.readFloat(),roll=b.readFloat();
        float x=b.readFloat(),y=b.readFloat(),z=b.readFloat();
        float width=b.readFloat(),height=b.readFloat(),headYaw=b.readFloat(),headPitch=b.readFloat();
        return new ArrayPose(yaw,pitch,roll,x,y,z,width,height,headYaw,headPitch);
    }
}
