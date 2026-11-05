package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 背负电台 = 跟着玩家走的电台站（BP-1，用户 11-05："GPT 做了一个玩家可以装备的电台，可以背在背上……做相关电台机制适配"）。
 * 背在胸甲槽时，本玩家在电台网里就有一个自己的站点（键 {@link RadioWornKey#of}），在哪都算"在电台旁"：对讲机、地图、呼叫、
 * 收件、队友机与场外支援全部照常用；IFF / 代号存在物品 NBT 里，摘下换人背也跟着走。
 * 别人离背的人 {@link #SHARE_RANGE} 米内也能用这台（对讲机有信号、右键他背上的电台开界面），但 IFF / 代号只有背的人能改。
 * 服务器线程。顶层类。
 */
public final class RadioWornStation {
    public static final String NOT_OWNER = "§c背负电台的 IFF / 代号只有背着它的人能改";
    /** 站点位置刷新与保活的节拍（tick）。 */
    public static final int REFRESH_TICKS = 20;
    public static final String NBT_IFF = "RadioIff", NBT_CALLSIGN = "RadioCallsign";
    /** 背的人身边多少米内，别人的对讲机也能接这台（用户 11-05："背它的玩家的半径 4m 内能给对讲机提供信号"）。 */
    public static final double SHARE_RANGE = 4.0;

    /** 已发布背负站点的玩家 → 所在维度（换维度时从旧维度索引里撤掉）。 */
    private static final Map<UUID, ResourceKey<Level>> LIVE = new ConcurrentHashMap<>();
    /** 每个玩家最后收到整份同步的那台电台（客户端的"本台"）。 */
    private static final Map<UUID, BlockPos> LAST = new ConcurrentHashMap<>();

    private RadioWornStation() {}

    /** 胸甲槽里的背负电台；没背 = null。 */
    @Nullable
    public static ItemStack worn(@Nullable ServerPlayer player) {
        if (player == null) return null;
        ItemStack s = player.getItemBySlot(EquipmentSlot.CHEST);
        return s != null && !s.isEmpty() && s.is(RadarAddonMod.BACKPACK_RADIO.get()) ? s : null;
    }

    /** {@code pos} 是本人的背负站点键，而且本人正背着电台。 */
    public static boolean own(@Nullable ServerPlayer player, @Nullable BlockPos pos) {
        return player != null && RadioWornKey.isKey(pos) && pos.equals(RadioWornKey.of(player.getUUID())) && worn(player) != null;
    }

    /** 本人背着的，或离背的人 {@link #SHARE_RANGE} 米内。 */
    public static boolean usable(@Nullable ServerPlayer player, @Nullable BlockPos pos) {
        if (own(player, pos)) return true;
        if (player == null || !RadioWornKey.isKey(pos)) return false;
        ServerPlayer w = wearer(player.serverLevel(), pos);
        return w != null && w != player && player.position().distanceToSqr(w.position()) <= SHARE_RANGE * SHARE_RANGE;
    }

    /** 别人右键点了 {@code wearer} 背上的电台：打开那台的界面；返回要提示的话（null = 已打开）。 */
    @Nullable
    public static String openFor(ServerPlayer viewer, ServerPlayer wearer) {
        RadioStationSnap s = station(wearer);
        if (s == null) return "§c对方没背背负电台";
        if (!usable(viewer, s.pos)) return "§c离背负电台太远（" + (int) SHARE_RANGE + " 米内）";
        RadioNetOps.openGui(viewer, s.pos);
        wearer.displayClientMessage(net.minecraft.network.chat.Component.literal("§e" + viewer.getGameProfile().getName() + " 在用你的背负电台"), true);
        return null;
    }

    public static int iff(@Nullable ItemStack stack) {
        CompoundTag t = stack == null ? null : stack.getTag();
        return t == null ? 0 : IffRegistry.clamp(t.getInt(NBT_IFF));
    }

    public static String callsign(@Nullable ItemStack stack) {
        CompoundTag t = stack == null ? null : stack.getTag();
        String cs = t == null ? "" : t.getString(NBT_CALLSIGN);
        return cs == null ? "" : cs;
    }

    /** 本人背着电台时返回（并刷新）他的站点快照；对讲机 / 地图优先接自己背的电台。 */
    @Nullable
    public static RadioStationSnap station(@Nullable ServerPlayer player) {
        ItemStack s = worn(player);
        if (s == null) return null;
        RadioStationSnap snap = snap(player, s);
        publish(player, snap);
        return snap;
    }

    static RadioStationSnap snap(ServerPlayer player, ItemStack stack) {
        RadioStationSnap s = new RadioStationSnap();
        s.pos = RadioWornKey.of(player.getUUID());
        s.iff = iff(stack);
        s.callsign = callsign(stack);
        Vec3 p = player.position();
        s.wx = p.x;
        s.wy = p.y + 1.0;
        s.wz = p.z;
        // 不挂船：背负电台是个人站，不代收船上电台的呼叫，也不撑 DS 编队链路。
        return s;
    }

    private static void publish(ServerPlayer player, RadioStationSnap snap) {
        ServerLevel sl = player.serverLevel();
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        ResourceKey<Level> was = LIVE.put(player.getUUID(), sl.dimension());
        if (was != null && !was.equals(sl.dimension())) RadioNetIndex.remove(was, snap.pos);
        RadioNetIndex.put(sl, snap);
    }

    /** 摘下 / 下线 / 死亡掉落：从电台网撤掉这个站点（发给它的旧呼叫留在收件箱，重新背上照收）。 */
    public static void retract(@Nullable ServerPlayer player) {
        if (player == null) return;
        ResourceKey<Level> was = LIVE.remove(player.getUUID());
        if (was != null) RadioNetIndex.remove(was, RadioWornKey.of(player.getUUID()));
    }

    /** 下线：撤站并忘掉他最后用的电台。 */
    public static void logout(@Nullable ServerPlayer player) {
        if (player == null) return;
        retract(player);
        LAST.remove(player.getUUID());
    }

    /** 玩家最后收到整份同步的那台电台；没有 = null。 */
    @Nullable
    public static BlockPos last(UUID player) {
        return player == null ? null : LAST.get(player);
    }

    /** {@code RadioNetOps} 每次给玩家发整份同步时记下那台电台（客户端此后按它发操作）。 */
    static void noteSent(UUID player, @Nullable BlockPos radio) {
        if (player == null) return;
        if (radio == null) LAST.remove(player);
        else LAST.put(player, radio.immutable());
    }

    /**
     * 每 {@link #REFRESH_TICKS} 一次（以及换装时）：背着就刷新位置并保持本网态势；没背就撤站。
     * 本人最后用的那台电台还够得着（站在方块电台旁、开着它的界面）就不打扰，只续态势订阅；够不着（走开了）或从没用过，
     * 就整份同步到背负站：客户端随之改用背负电台，对讲机标点 / 呼叫不再报"附近 10 格需要电台"。
     */
    public static void tick(@Nullable ServerPlayer player) {
        if (player == null) return;
        ItemStack s = worn(player);
        if (s == null) {
            retract(player);
            return;
        }
        RadioStationSnap snap = snap(player, s);
        publish(player, snap);
        ServerLevel sl = player.serverLevel();
        UUID id = player.getUUID();
        BlockPos cur = LAST.get(id);
        boolean onWorn = snap.pos.equals(cur);
        if (onWorn ? snap.iff <= 0 || RadioNetFeed.subscribedTo(id, snap.iff)
                : cur != null && RadioNetOps.nearRadio(player, cur)) {
            RadioNetFeed.touch(id, sl.getGameTime());
            return;
        }
        // 没用过电台 / 走开了 / 换了维度（旧订阅作废）：整份同步到背负站。
        RadioNetOps.sendSync(player, snap.pos);
    }

    /** 背负站点的主人（在线、在本维度、正背着）；没有 = null。 */
    @Nullable
    public static ServerPlayer wearer(@Nullable ServerLevel sl, @Nullable BlockPos key) {
        if (sl == null || !RadioWornKey.isKey(key)) return null;
        for (ServerPlayer p : sl.players()) {
            if (key.equals(RadioWornKey.of(p.getUUID())) && worn(p) != null) return p;
        }
        return null;
    }

    public static String setIff(ServerPlayer player, BlockPos key, int code) {
        if (!own(player, key)) return NOT_OWNER;
        ItemStack s = worn(player);
        if (s == null) return "§c没有背着背负电台";
        ServerLevel sl = player.serverLevel();
        int iff = IffRegistry.clamp(code);
        CompoundTag t = s.getOrCreateTag();
        t.putInt(NBT_IFF, iff);
        boolean dropped = false;
        String cs = callsign(s);
        if (!cs.isEmpty() && RadioNetOps.callsignTaken(sl, iff, cs, key)) {
            t.putString(NBT_CALLSIGN, "");
            dropped = true;
        }
        publish(player, snap(player, s));
        RadioNetOps.sendSync(player, key);
        if (iff > 0) RadioNetOps.syncNearNet(sl, iff);
        String msg = iff == 0 ? "§e背负电台 IFF 已清除" : String.format("§a背负电台 IFF 已绑定 %04d", iff);
        return dropped ? msg + " §e（新网里代号重名，已清除代号）" : msg;
    }

    public static String setCallsign(ServerPlayer player, BlockPos key, String name) {
        if (!own(player, key)) return NOT_OWNER;
        ItemStack s = worn(player);
        if (s == null) return "§c没有背着背负电台";
        ServerLevel sl = player.serverLevel();
        String cs = RadioNetOps.sanitizeCallsign(name);
        if (cs.isEmpty()) {
            s.getOrCreateTag().putString(NBT_CALLSIGN, "");
            publish(player, snap(player, s));
            RadioNetOps.sendSync(player, key);
            return "§e代号已清除";
        }
        int iff = iff(s);
        if (iff <= 0) return "§c先设置 IFF 再设代号";
        if (RadioNetOps.callsignTaken(sl, iff, cs, key)) return "§c这个代号已被同 IFF 电台占用";
        s.getOrCreateTag().putString(NBT_CALLSIGN, cs);
        publish(player, snap(player, s));
        RadioNetOps.sendSync(player, key);
        RadioNetOps.syncNearNet(sl, iff);
        return "§a代号 " + cs;
    }

    public static boolean live(UUID player) {
        return player != null && LIVE.containsKey(player);
    }

    public static void clear() {
        LIVE.clear();
        LAST.clear();
    }
}
