package com.yourname.radaraddon.tank;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Edge actions occupy separate bits so a quick click survives a network burst. Angles are world-space MC degrees. */
public record TankInputPacket(int token, int keys, float yaw, float pitch, float viewYaw, float viewPitch,
        int primaryIdx, int secondaryIdx) {
    public static final int FORWARD=1, BACK=2, LEFT=4, RIGHT=8, BRAKE=16, UP=32, DOWN=64, FREE=128,
            CITV=256, SLEW=512, LASE=1024, FIRE=2048, SECONDARY=4096, AMMO1=8192, AMMO2=16384,
            AMMO3=32768, AMMO4=65536, SMOKE=131072, SCOPE=262144, EXIT=524288;
    static final int PULSES=UP|DOWN|SLEW|LASE|AMMO1|AMMO2|AMMO3|AMMO4|SMOKE|EXIT;

    public TankInputPacket(int token, int keys, float yaw, float pitch, float viewYaw, float viewPitch) {
        this(token, keys, yaw, pitch, viewYaw, viewPitch, 0, 0);
    }

    boolean valid() {
        return token != 0 && (keys & ~((EXIT << 1)-1)) == 0 && Math.abs(yaw)<=360 && Math.abs(viewYaw)<=360
                && Math.abs(pitch)<=90 && Math.abs(viewPitch)<=90 && primaryIdx >= 0 && primaryIdx < 16 && secondaryIdx >= 0 && secondaryIdx < 16;
    }

    public static void encode(TankInputPacket p,FriendlyByteBuf b) {
        b.writeInt(p.token);
        b.writeVarInt(p.keys);
        b.writeFloat(p.yaw).writeFloat(p.pitch).writeFloat(p.viewYaw).writeFloat(p.viewPitch);
        b.writeByte(p.primaryIdx & 0xFF);
        b.writeByte(p.secondaryIdx & 0xFF);
    }
    public static TankInputPacket decode(FriendlyByteBuf b) {
        return new TankInputPacket(b.readInt(),b.readVarInt(),b.readFloat(),b.readFloat(),b.readFloat(),b.readFloat(),
                b.readUnsignedByte(),b.readUnsignedByte());
    }
    public static void handle(TankInputPacket p,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null && p.valid()) ctx.enqueueWork(()->TankSeatSessions.input(player,p));
        ctx.setPacketHandled(true);
    }
}
