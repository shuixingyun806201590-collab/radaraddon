package com.yourname.radaraddon.contraption.weapon;

import java.util.Optional;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Separate versioned channel; C2S identifies a cell and is independently checked before any mutation. */
public final class WeaponNetwork {
    private static final String PROTOCOL="2"; // 2 adds UUID-bound interaction and its exact structure-local hit point.
    private static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(
        new ResourceLocation("radaraddon","contraption_weapons"),()->PROTOCOL,PROTOCOL::equals,PROTOCOL::equals);
    private static boolean registered;
    private WeaponNetwork() {}
    public static void register() {
        if(registered)return;registered=true;
        CHANNEL.registerMessage(0,WeaponSnapshot.class,WeaponSnapshot::encode,WeaponSnapshot::decode,
            WeaponSnapshot::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1,WeaponClick.class,WeaponClick::encode,WeaponClick::decode,
            WeaponClick::handle,Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void tracking(AbstractContraptionEntity entity,WeaponSnapshot snapshot) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(()->entity),snapshot);
    }
    static void player(ServerPlayer player,WeaponSnapshot snapshot) {
        CHANNEL.send(PacketDistributor.PLAYER.with(()->player),snapshot);
    }
    static void click(WeaponClick click) {CHANNEL.sendToServer(click);}
}

