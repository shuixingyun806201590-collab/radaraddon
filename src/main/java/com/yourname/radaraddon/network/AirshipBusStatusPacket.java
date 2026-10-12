package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ship.AirshipForceBus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务器 → 客户端：飞艇总线状态（墙屏 HELM / 驾驶台）。 */
public class AirshipBusStatusPacket {
    public final long shipId;
    public final float power;
    public final float thrustCmd;
    public final float pivotCmd;
    public final float liftKN;
    public final float thrustKN;
    public final int rotors;
    public final float targetAlt;
    public final float currentAlt;
    public final boolean altAuto;
    public final float altForceKN;
    public final float collective;
    public final int autoRotors;
    public final float liftMargin;
    public final float eccentricity;
    public final float stressSU;
    public final boolean stabilize;
    public final boolean boost;
    public final float integrityAvg;

    public AirshipBusStatusPacket(long shipId, float power, float thrustCmd, float pivotCmd,
                                  float liftKN, float thrustKN, int rotors,
                                  float targetAlt, float currentAlt, boolean altAuto, float altForceKN,
                                  float collective, int autoRotors,
                                  float liftMargin, float eccentricity, float stressSU,
                                  boolean stabilize, boolean boost, float integrityAvg) {
        this.shipId = shipId;
        this.power = power;
        this.thrustCmd = thrustCmd;
        this.pivotCmd = pivotCmd;
        this.liftKN = liftKN;
        this.thrustKN = thrustKN;
        this.rotors = rotors;
        this.targetAlt = targetAlt;
        this.currentAlt = currentAlt;
        this.altAuto = altAuto;
        this.altForceKN = altForceKN;
        this.collective = collective;
        this.autoRotors = autoRotors;
        this.liftMargin = liftMargin;
        this.eccentricity = eccentricity;
        this.stressSU = stressSU;
        this.stabilize = stabilize;
        this.boost = boost;
        this.integrityAvg = integrityAvg;
    }

    public static AirshipBusStatusPacket from(AirshipForceBus.Snapshot s) {
        return new AirshipBusStatusPacket(s.shipId, s.power, s.thrustCmd, s.pivotCmd,
                s.liftKN, s.thrustKN, s.rotors,
                s.targetAlt, s.currentAlt, s.altAuto, s.altForceKN,
                s.collective, s.autoRotors,
                s.liftMargin, s.eccentricity, s.stressSU,
                s.stabilize, s.boost, s.integrityAvg);
    }

    public static void encode(AirshipBusStatusPacket p, FriendlyByteBuf b) {
        b.writeLong(p.shipId);
        b.writeFloat(p.power);
        b.writeFloat(p.thrustCmd);
        b.writeFloat(p.pivotCmd);
        b.writeFloat(p.liftKN);
        b.writeFloat(p.thrustKN);
        b.writeVarInt(p.rotors);
        b.writeFloat(p.targetAlt);
        b.writeFloat(p.currentAlt);
        b.writeBoolean(p.altAuto);
        b.writeFloat(p.altForceKN);
        b.writeFloat(p.collective);
        b.writeVarInt(p.autoRotors);
        b.writeFloat(p.liftMargin);
        b.writeFloat(p.eccentricity);
        b.writeFloat(p.stressSU);
        b.writeBoolean(p.stabilize);
        b.writeBoolean(p.boost);
        b.writeFloat(p.integrityAvg);
    }

    public static AirshipBusStatusPacket decode(FriendlyByteBuf b) {
        return new AirshipBusStatusPacket(b.readLong(), b.readFloat(), b.readFloat(), b.readFloat(),
                b.readFloat(), b.readFloat(), b.readVarInt(),
                b.readFloat(), b.readFloat(), b.readBoolean(), b.readFloat(),
                b.readFloat(), b.readVarInt(),
                b.readFloat(), b.readFloat(), b.readFloat(),
                b.readBoolean(), b.readBoolean(), b.readFloat());
    }

    public static void handle(AirshipBusStatusPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> AirshipForceBus.putClientSnapshot(new AirshipForceBus.Snapshot(
                p.shipId, p.power, p.thrustCmd, p.pivotCmd, p.liftKN, p.thrustKN, p.rotors,
                p.targetAlt, p.currentAlt, p.altAuto, p.altForceKN,
                p.collective, p.autoRotors,
                p.liftMargin, p.eccentricity, p.stressSU,
                p.stabilize, p.boost, p.integrityAvg,
                System.currentTimeMillis() + 2000L)));
        ctx.get().setPacketHandled(true);
    }
}
