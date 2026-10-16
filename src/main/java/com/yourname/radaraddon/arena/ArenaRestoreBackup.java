package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 对战赛前快照（背包/末影箱/经验 + 回程点/模式）的落盘备份，存在玩家 ForgeData。
 * 开赛写入，内存快照还原时删除；断线后对局结束、关服、崩溃时内存快照会丢，
 * 下次登录（且不在进行中的对局里）按备份还原。顶层类，无内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ArenaRestoreBackup {

    static final String TAG = "radaraddon_arena_restore";

    private ArenaRestoreBackup() {}

    public static void write(ServerPlayer sp, ArenaParticipant p) {
        if (sp == null || p == null || p.inventorySnapshot == null) return;
        CompoundTag t = new CompoundTag();
        t.put("Snap", p.inventorySnapshot.copy());
        GameType mode = p.previousGameMode != null ? p.previousGameMode : GameType.SURVIVAL;
        t.putInt("Mode", mode.getId());
        if (p.returnDim != null) t.putString("Dim", p.returnDim);
        if (p.returnPos != null) {
            t.putDouble("X", p.returnPos.x);
            t.putDouble("Y", p.returnPos.y);
            t.putDouble("Z", p.returnPos.z);
        }
        t.putFloat("YRot", p.returnYRot);
        t.putFloat("XRot", p.returnXRot);
        sp.getPersistentData().put(TAG, t);
    }

    public static void clear(ServerPlayer sp) {
        if (sp == null) return;
        sp.getPersistentData().remove(TAG);
    }

    /** 死亡重生会换新 ServerPlayer：ForgeData 顶层键默认不复制 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(TAG, Tag.TAG_COMPOUND)) {
            event.getEntity().getPersistentData().put(TAG, old.getCompound(TAG).copy());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        CompoundTag data = sp.getPersistentData();
        if (!data.contains(TAG, Tag.TAG_COMPOUND)) return;
        ArenaRoom room = ArenaRoom.get();
        ArenaParticipant p = room.get(sp.getUUID());
        // 赛中断线重连：内存快照仍在，继续比赛，结算时照常还原并删备份
        if (p != null && p.inventorySnapshot != null && room.isInMatch(sp.getUUID())) return;
        restore(sp, data.getCompound(TAG));
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        ArenaOps.onServerStopping(event.getServer());
    }

    private static void restore(ServerPlayer sp, CompoundTag t) {
        if (t.contains("Snap", Tag.TAG_COMPOUND)) {
            ArenaInventoryGuard.restore(sp, t.getCompound("Snap"));
        }
        ServerLevel home = ArenaOps.resolveLevel(sp.server, t.getString("Dim"));
        Vec3 pos = t.contains("X")
                ? new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z"))
                : home.getSharedSpawnPos().getCenter();
        sp.teleportTo(home, pos.x, pos.y, pos.z, t.getFloat("YRot"), t.getFloat("XRot"));
        sp.setGameMode(t.contains("Mode") ? GameType.byId(t.getInt("Mode")) : GameType.SURVIVAL);
        clear(sp);
        RadarAddonMod.LOGGER.info("[Arena] restored pre-match snapshot from player data for {}",
                sp.getGameProfile().getName());
    }
}
