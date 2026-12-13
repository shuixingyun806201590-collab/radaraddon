package com.yourname.radaraddon.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 武器站自己的通道。瞄准和进炮不再走 radaraddon:main，
 * 专服上不会和机载雷达包抢同一条连接。
 */
public final class RcwsNetwork {

    /** 3: RcwsActionPacket ops 8-11 (world aim / stabiliser / lock offset, server-owned aim); op 0 retired. */
    // 4: exact moving-station menu identity and direct operation of the legacy green station.
    private static final String PROTOCOL = "4";
    public static String protocol() { return PROTOCOL; }
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "rcws"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals);
    private static int id = 0;
    private static boolean ready;

    private RcwsNetwork() {}

    public static void register() {
        if (ready) return;
        ready = true;
        CHANNEL.registerMessage(id++, RcwsActionPacket.class,
                RcwsActionPacket::encode, RcwsActionPacket::decode, RcwsActionPacket::handle);
        CHANNEL.registerMessage(id++, RequestEnterCannonTurretPacket.class,
                RequestEnterCannonTurretPacket::encode,
                RequestEnterCannonTurretPacket::decode,
                RequestEnterCannonTurretPacket::handle);
        CHANNEL.registerMessage(id++, RcwsShotPacket.class,
                RcwsShotPacket::encode, RcwsShotPacket::decode, RcwsShotPacket::handle);
        CHANNEL.registerMessage(id++, RcwsImpactPacket.class,
                RcwsImpactPacket::encode, RcwsImpactPacket::decode, RcwsImpactPacket::handle);
    }
}

