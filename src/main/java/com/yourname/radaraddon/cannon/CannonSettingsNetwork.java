package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

public final class CannonSettingsNetwork {
    private static final String VERSION = "2";
    private static final SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("radaraddon", "cannon_settings"), () -> VERSION, VERSION::equals, VERSION::equals);
    // Server thread only, one use per player. No strong reference to players, chunks or gun entities.
    private static final Map<ServerPlayer, CannonSettingsSession> SESSIONS = new WeakHashMap<>();
    private static int serial;

    private CannonSettingsNetwork() {}

    public static void register() {
        NET.registerMessage(0, CannonSettingsData.class, CannonSettingsData::write, CannonSettingsData::read, (data, get) -> {
            var ctx = get.get();
            ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.CannonSettingsScreen",
                    "show", CannonSettingsData.class, data));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        NET.registerMessage(1, CannonSettingsEdit.class, (edit, buf) -> {
            buf.writeInt(edit.token());
            buf.writeInt(edit.meters());
        }, buf -> new CannonSettingsEdit(buf.readInt(), buf.readInt()), (edit, get) -> {
            var ctx = get.get();
            ctx.enqueueWork(() -> commit(ctx.getSender(), edit));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        MinecraftForge.EVENT_BUS.addListener(CannonSettingsNetwork::tick);
    }

    public static void finish(int token, int meters) {
        NET.sendToServer(new CannonSettingsEdit(token, meters));
    }

    public static void open(ServerPlayer player, AircraftCannonBlockEntity gun) {
        if (!allowed(player, gun)) {
            denied(player);
            return;
        }
        if (++serial == 0) ++serial;
        var data = snapshot(serial, true, gun);
        SESSIONS.put(player, new CannonSettingsSession(player.tickCount, new WeakReference<>(gun), data));
        NET.send(PacketDistributor.PLAYER.with(() -> player), data);
    }

    private static boolean allowed(ServerPlayer player, AircraftCannonBlockEntity gun) {
        var level = player.serverLevel();
        if (gun == null || gun.isRemoved() || gun.getLevel() != level || !VsPhysics.isLiveLevel(level)
                || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || !player.getMainHandItem().isEmpty()) return false;
        var pos = gun.getBlockPos();
        if (!level.hasChunkAt(pos) || ExistingBlockEntities.get(level, pos) != gun
                || !(gun.getBlockState().getBlock() instanceof AircraftCannonBlock) || !level.mayInteract(player, pos))
            return false;
        var center = Vec3.atCenterOf(pos);
        if (VsPhysics.isShipyardBlock(level, pos)) {
            var ship = VsPhysics.shipAt(level, pos);
            if (ship == null) return false;
            center = VsPhysics.pointToWorld(ship, center, false);
        }
        return center != null && VsPhysics.viewerPosition(player).distanceToSqr(center) <= 64;
    }

    private static CannonSettingsData snapshot(int token, boolean opening, AircraftCannonBlockEntity gun) {
        var profile = ((AircraftCannonBlock)gun.getBlockState().getBlock()).profile;
        var ammo = gun.nextAmmo();
        return new CannonSettingsData(token, opening, profile, gun.convergenceMeters(), gun.rounds(),
                ammo == null ? 0 : ammo.code, gun.heat(), gun.cooling(), gun.mounted(),
                gun.lateral(), gun.vertical(), gun.forwardOffset());
    }

    private static void denied(ServerPlayer player) {
        player.displayClientMessage(Component.translatable(CannonSettingsData.KEY + "denied"), true);
    }

    private static void commit(ServerPlayer player, CannonSettingsEdit edit) {
        if (player == null) return;
        var session = SESSIONS.get(player);
        if (session == null || edit.token() != session.data().token()) {
            if (edit.meters() != 0) denied(player);
            return;
        }
        SESSIONS.remove(player);
        if (edit.meters() == 0) return; // Cancel / Esc.
        var gun = session.gun().get();
        if (!CannonSettingsData.accepts(edit.meters()) || player.tickCount - session.opened() > 12000
                || !allowed(player, gun)) {
            denied(player);
            return;
        }
        gun.setConvergenceMeters(edit.meters());
        player.displayClientMessage(Component.translatable(CannonSettingsData.KEY + "saved", gun.convergenceMeters()), true);
    }

    // Ship offset, ammunition and heat can change while the panel is open. Never overwrite the slider.
    private static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.tickCount % 10 != 0 || SESSIONS.isEmpty()) return;
        var session = SESSIONS.get(player);
        if (session == null) return;
        var gun = session.gun().get();
        if (player.tickCount - session.opened() > 12000 || !allowed(player, gun)) {
            SESSIONS.remove(player);
            return;
        }
        var data = snapshot(session.data().token(), false, gun);
        if (data.equals(session.data())) return;
        SESSIONS.put(player, new CannonSettingsSession(session.opened(), session.gun(), data));
        NET.send(PacketDistributor.PLAYER.with(() -> player), data);
    }
}

record CannonSettingsSession(int opened, WeakReference<AircraftCannonBlockEntity> gun, CannonSettingsData data) {}
record CannonSettingsEdit(int token, int meters) {}
