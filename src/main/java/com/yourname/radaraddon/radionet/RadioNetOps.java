package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.NavalFireComputerBlockEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.navalfc.NavalFcBoard;
import com.yourname.radaraddon.navalfc.NavalFcSavedData;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetSyncPacket;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public final class RadioNetOps {

    public static final double RANGE = 10.0;
    public static final int CALLSIGN_MAX = 16;
    public static final int REMARK_MAX = 40;

    public static final byte OP_OPEN = 0;
    public static final byte OP_SET_IFF = 1;
    public static final byte OP_SET_CALLSIGN = 2;
    public static final byte OP_MARK = 3;
    public static final byte OP_CLEAR = 4;
    public static final byte OP_CALL = 5;
    public static final byte OP_ACK = 6;
    public static final byte OP_MARK_AT = 7;
    public static final byte OP_READBACK = 8;
    public static final byte OP_MTO = 9;
    public static final byte OP_HANDOFF = 10;
    public static final byte OP_GUI = 11;
    public static final byte OP_UNMARK = 12;
    public static final byte OP_PATCH = 13;

    public static final int DEST_FCR = 0;
    public static final int DEST_CIC = 1;

    private RadioNetOps() {}

    public static boolean isRadioStation(net.minecraft.world.level.block.state.BlockState state) {
        if (state == null) return false;
        return state.is(RadarAddonMod.TACTICAL_RADIO.get())
                || state.is(RadarAddonMod.AIRBORNE_FCR_BLOCK.get())
                || state.is(RadarAddonMod.BACKPACK_RADIO_BLOCK.get()); // BP-1：放在地上的背负电台
    }

    public static boolean nearRadio(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) return false;
        // BP-1：背负电台的虚拟键：背着的本人在哪都算"在电台旁"，别人要在背的人 4 米内。
        if (RadioWornKey.isKey(pos)) return RadioWornStation.usable(player, pos);
        if (!NetworkGuards.requireNearBlock(player, pos, RANGE)) return false;
        return isRadioStation(player.level().getBlockState(pos));
    }

    @Nullable
    public static RadioStationSnap findNear(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return null;
        // 背着电台：对讲机 / 地图优先接自己背的那台（方块电台右键照旧用方块那台）。
        RadioStationSnap worn = RadioWornStation.station(player);
        if (worn != null) return worn;
        return findNear(player, RadioNetIndex.all(sl));
    }

    @Nullable
    private static RadioStationSnap findNear(ServerPlayer player, List<RadioStationSnap> candidates) {
        if (player == null || candidates == null || candidates.isEmpty()) return null;
        Vec3 p = player.position();
        RadioStationSnap best = null;
        double bestD = RANGE * RANGE;
        for (RadioStationSnap s : candidates) {
            if (RadioWornKey.isKey(s.pos) && RadioWornStation.own(player, s.pos)) return s; // 自己背的电台优先
            double dx = s.wx - p.x;
            double dy = s.wy - p.y;
            double dz = s.wz - p.z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d <= bestD && nearRadio(player, s.pos)) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    public static String sanitizeCallsign(String raw) {
        if (raw == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < raw.length() && b.length() < CALLSIGN_MAX; i++) {
            char c = raw.charAt(i);
            boolean ok = (c >= '0' && c <= '9')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= 0x4E00 && c <= 0x9FFF);
            if (!ok) continue;
            b.append(c);
        }
        return b.toString().trim();
    }

    public static String sanitizeRemark(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.length() > REMARK_MAX) t = t.substring(0, REMARK_MAX);
        return t;
    }

    public static boolean callsignTaken(ServerLevel sl, int iff, String callsign, BlockPos self) {
        if (iff <= 0 || callsign == null || callsign.isBlank()) return false;
        for (RadioStationSnap s : RadioNetIndex.sameIff(sl, iff)) {
            if (self != null && s.pos.equals(self)) continue;
            if (callsign.equalsIgnoreCase(s.callsign)) return true;
        }
        return false;
    }

    public static void sendSync(ServerPlayer player, BlockPos radio) {
        send(player, radio, false);
    }

    /** The handheld flight map carries no station data or access to a distant radio. */
    public static boolean openCabinMap(ServerPlayer player){
        if(!com.yourname.radaraddon.campaign.AirTaxi.aboard(player))return false;
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new RadioNetSyncPacket(BlockPos.ZERO,null,List.of(),List.of(),List.of(),true));
        return true;
    }

    public static void openGui(ServerPlayer player, BlockPos radio) {
        send(player, radio, true);
    }

    /** 唯一同步出口：同网、有界（{@link RadioNetView}），线格式不变。 */
    private static void send(ServerPlayer player, BlockPos radio, boolean openGui) {
        if (player == null || radio == null || !(player.level() instanceof ServerLevel sl)) return;
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        int iff = self == null ? 0 : self.iff;
        List<RadioStationSnap> stations = iff > 0 ? RadioNetView.stations(RadioNetIndex.sameIff(sl, iff), self, iff) : List.of();
        List<RadioMarkSnap> marks = RadioNetView.marks(data.marks, iff, player.getUUID());
        List<RadioCallSnap> calls = RadioNetView.calls(data.calls, iff, radio);
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new RadioNetSyncPacket(radio, self, stations, marks, calls, openGui));
        RadioWornStation.noteSent(player.getUUID(), radio);
        // R2/D5：用过本网电台的玩家 5 分钟内离开电台也收增量态势；以这次全量为基准。
        RadioNetFeed.subscribed(player, sl, radio, iff, stations, marks);
    }

    /**
     * 通知"站在本网电台旁"的玩家。全维站点只取一次（旧实现每个玩家各遍历一遍）。
     * BP-1：玩家最后用的那台还够得着就同步那台，不按"最近"换台（背着电台站在方块电台旁开着界面，不被背负站顶掉）。
     */
    public static void syncNearNet(ServerLevel sl, int iff) {
        if (sl == null || iff <= 0) return;
        List<RadioStationSnap> all = RadioNetIndex.all(sl);
        if (all.isEmpty()) return;
        boolean any = false;
        for (RadioStationSnap s : all) {
            if (s.iff == iff) {
                any = true;
                break;
            }
        }
        if (!any) return;
        for (ServerPlayer p : sl.players()) {
            RadioStationSnap n = current(p, all);
            if (n != null && n.iff == iff) sendSync(p, n.pos);
        }
    }

    @Nullable
    private static RadioStationSnap current(ServerPlayer p, List<RadioStationSnap> all) {
        BlockPos last = RadioWornStation.last(p.getUUID());
        if (last != null && nearRadio(p, last)) {
            for (RadioStationSnap s : all) {
                if (last.equals(s.pos)) return s;
            }
        }
        return findNear(p, all);
    }

    public static String setIff(ServerPlayer player, BlockPos pos, int code) {
        if (!nearRadio(player, pos)) return "§c靠近电台/火控（10格）再设置 IFF";
        if (RadioWornKey.isKey(pos)) return RadioWornStation.setIff(player, pos, code);
        ServerLevel sl = player.serverLevel();
        if (com.yourname.radaraddon.eventplatform.air.EventAir.lockedCode(sl,
                com.yourname.radaraddon.radar.ScanContext.ownShipId(sl,pos)) != 0) return "§e活动阵营识别码已锁定";
        net.minecraft.world.level.block.entity.BlockEntity raw = ExistingBlockEntities.get(sl, pos);
        if (raw instanceof TacticalRadioBlockEntity be) {
            be.setIffCode(code, player);
            boolean dropped = false;
            if (!be.getCallsign().isEmpty() && callsignTaken(sl, be.getIffCode(), be.getCallsign(), pos)) {
                be.setCallsign("");
                dropped = true;
            }
            sendSync(player, pos);
            syncNearNet(sl, be.getIffCode());
            String msg = code == 0 ? "§eIFF 已清除" : String.format("§aIFF 已绑定 %04d", be.getIffCode());
            return dropped ? msg + " §e（新网里代号重名，已清除代号）" : msg;
        }
        if (raw instanceof AirborneFcrBlockEntity fcr) {
            RadioStationPublish.bindFcrIff(sl, fcr, code, player);
            int iff = RadioStationPublish.iffOfFcr(sl, fcr);
            String cs = fcr.getRadioCallsign();
            if (cs != null && !cs.isEmpty() && callsignTaken(sl, iff, cs, pos)) {
                fcr.setRadioCallsign("");
                RadioStationPublish.fromFcr(sl, fcr);
            }
            sendSync(player, pos);
            if (iff > 0) syncNearNet(sl, iff);
            return code == 0 ? "§eIFF 已清除" : String.format("§aIFF 已绑定 %04d", iff);
        }
        return "§c不是战术电台或机载火控";
    }

    public static String setCallsign(ServerPlayer player, BlockPos pos, String name) {
        if (!nearRadio(player, pos)) return "§c靠近电台/火控再设代号";
        if (RadioWornKey.isKey(pos)) return RadioWornStation.setCallsign(player, pos, name);
        ServerLevel sl = player.serverLevel();
        net.minecraft.world.level.block.entity.BlockEntity raw = ExistingBlockEntities.get(sl, pos);
        String cs = sanitizeCallsign(name);
        if (raw instanceof TacticalRadioBlockEntity be) {
            if (cs.isEmpty()) {
                be.setCallsign("");
                sendSync(player, pos);
                return "§e代号已清除";
            }
            int iff = be.getIffCode();
            if (iff <= 0) return "§c先设置 IFF 再设代号";
            if (callsignTaken(sl, iff, cs, pos)) return "§c这个代号已被同 IFF 电台占用";
            be.setCallsign(cs);
            sendSync(player, pos);
            syncNearNet(sl, iff);
            return "§a代号 " + cs;
        }
        if (raw instanceof AirborneFcrBlockEntity fcr) {
            if (cs.isEmpty()) {
                fcr.setRadioCallsign("");
                RadioStationPublish.fromFcr(sl, fcr);
                sendSync(player, pos);
                return "§e代号已清除";
            }
            int iff = RadioStationPublish.iffOfFcr(sl, fcr);
            if (iff <= 0) return "§c先设置 IFF 再设代号";
            if (callsignTaken(sl, iff, cs, pos)) return "§c这个代号已被同 IFF 电台占用";
            fcr.setRadioCallsign(cs);
            RadioStationPublish.fromFcr(sl, fcr);
            sendSync(player, pos);
            syncNearNet(sl, iff);
            return "§a代号 " + cs;
        }
        return "§c不是战术电台或机载火控";
    }

    public static String mark(ServerPlayer player, BlockPos radio, double x, double y, double z) {
        return mark(player, radio, x, y, z, 0);
    }

    public static String mark(ServerPlayer player, BlockPos radio, double x, double y, double z, int meta) {
        if (!nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        ServerLevel sl = player.serverLevel();
        HitResult hr = player.pick(160.0, 0f, false);
        if (hr != null && hr.getType() != HitResult.Type.MISS) {
            if (hr instanceof BlockHitResult bhr) {
                Vec3 w = VsShipCache.getBlockWorldPos(sl, bhr.getBlockPos());
                x = w.x;
                y = w.y;
                z = w.z;
            } else {
                Vec3 loc = hr.getLocation();
                x = loc.x;
                y = loc.y;
                z = loc.z;
            }
        }
        byte aff = meta == 0 ? RadioMarkSnap.AFF_HOSTILE : RadioNetRules.affiliation(RadioMarkSnap.affOf(meta));
        byte fn = meta == 0 ? RadioMarkSnap.FN_UNKNOWN : RadioNetRules.function(RadioMarkSnap.fnOf(meta));
        // 准星标记不经激光校验，来源只能是对讲机。
        byte src = RadioMarkSnap.SRC_WALKIE;
        return placeMark(player, radio, x, y, z, aff, fn, src, false);
    }

    public static String markAt(ServerPlayer player, BlockPos radio, double x, double y, double z, int meta) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return "§c无效";
        if (radio == null || radio.equals(BlockPos.ZERO)) {
            RadioStationSnap near = findNear(player);
            if (near == null) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
            radio = near.pos;
        }
        if (!nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        if (!NetworkGuards.isFiniteVec(x, y, z)) return "§c落点无效";
        double max = 2100.0;
        if (player.position().distanceToSqr(x, y, z) > max * max) return "§c落点太远";
        byte aff = RadioNetRules.affiliation(RadioMarkSnap.affOf(meta));
        byte fn = RadioNetRules.function(RadioMarkSnap.fnOf(meta));
        byte src = RadioNetRules.source(RadioMarkSnap.srcOf(meta));
        if (src == RadioMarkSnap.SRC_LASER) {
            net.minecraft.world.item.ItemStack lp = com.yourname.radaraddon.item.LaserPointerOps.held(player);
            if (lp == null || !com.yourname.radaraddon.item.LaserPointerOps.isOn(lp)) {
                return "§c先开启激光指示器";
            }
            int liff = com.yourname.radaraddon.item.LaserPointerOps.iff(lp);
            if (liff <= 0) return "§e先 SET 激光 IFF";
            RadioStationSnap self = RadioNetIndex.get(sl, radio);
            if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
            if (liff != self.iff) return "§c激光 IFF 与电台不一致";
            if (fn == RadioMarkSnap.FN_UNKNOWN) fn = RadioMarkSnap.FN_LASER;
            if (aff == RadioMarkSnap.AFF_HOSTILE) aff = RadioMarkSnap.AFF_UNKNOWN;
        }
        return placeMark(player, radio, x, y, z, aff, fn, src, true);
    }

    private static String placeMark(ServerPlayer player, BlockPos radio, double x, double y, double z,
                                    byte aff, byte fn, byte src, boolean trusted) {
        if (!NetworkGuards.isFiniteVec(x, y, z)) return "§c准星没有打到地面/船体";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        UUID id = player.getUUID();
        int mine = 0;
        for (RadioMarkSnap m : data.marks) {
            if (m.iff == self.iff && id.equals(m.owner)) mine++;
        }
        if (mine >= RadioNetSavedData.MAX_MARKS_PER_PLAYER) {
            return "§c每人最多 3 个标记，先清除再标";
        }
        int code = allocCode(data, self.iff, sl.random);
        if (code < 0) return "§c标记代号用尽";
        RadioMarkSnap m = new RadioMarkSnap();
        m.owner = id;
        m.ownerName = player.getGameProfile().getName();
        m.iff = self.iff;
        m.code = code;
        m.x = x;
        m.y = y;
        m.z = z;
        m.createdTick = sl.getGameTime();
        m.affiliation = aff;
        m.function = fn;
        m.source = src;
        data.marks.add(m);
        data.setDirty();
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        String tag = src == RadioMarkSnap.SRC_LASER ? "激光" : (trusted ? "" : "");
        return String.format("§a标记 %02d  %s (%.0f, %.0f, %.0f)", code, tag, x, y, z);
    }

    public static String clearMarks(ServerPlayer player, BlockPos radio) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        int iff = self == null ? 0 : self.iff;
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        UUID id = player.getUUID();
        int n = 0;
        Iterator<RadioMarkSnap> it = data.marks.iterator();
        while (it.hasNext()) {
            RadioMarkSnap m = it.next();
            if (id.equals(m.owner) && (iff == 0 || m.iff == iff)) {
                it.remove();
                n++;
            }
        }
        if (n > 0) data.setDirty();
        if (iff > 0) syncNearNet(sl, iff);
        sendSync(player, radio);
        return n == 0 ? "§e没有自己的标记" : "§a已清除 " + n + " 个标记";
    }

    public static String unmark(ServerPlayer player, BlockPos radio, int code) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        UUID id = player.getUUID();
        Iterator<RadioMarkSnap> it = data.marks.iterator();
        boolean hit = false;
        while (it.hasNext()) {
            RadioMarkSnap m = it.next();
            if (m.code != code || m.iff != self.iff) continue;
            if (!id.equals(m.owner)) return "§c只能删自己的标记";
            it.remove();
            hit = true;
            break;
        }
        if (!hit) return "§e没有这个标记";
        data.setDirty();
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return String.format("§a已删除标记 %02d", code);
    }

    public static String patch(ServerPlayer player, BlockPos radio, int packed) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        int code = packed & 0xFF;
        int meta = packed >>> 8;
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先打开电台/火控设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        UUID id = player.getUUID();
        RadioMarkSnap found = null;
        for (RadioMarkSnap m : data.marks) {
            if (m.code == code && m.iff == self.iff) {
                found = m;
                break;
            }
        }
        if (found == null) return "§e没有这个标记";
        if (!id.equals(found.owner)) return "§c只能改自己的标记";
        found.affiliation = RadioNetRules.affiliation(RadioMarkSnap.affOf(meta));
        found.function = RadioNetRules.function(RadioMarkSnap.fnOf(meta));
        found.source = RadioNetRules.patchedSource(found.source, RadioMarkSnap.srcOf(meta));
        data.setDirty();
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return String.format("§a标记 %02d 已改为兵牌", code);
    }

    public static String call(ServerPlayer player, BlockPos fromRadio, BlockPos toRadio,
                             int mission, String phrases, String remark) {
        if (!nearRadio(player, fromRadio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, fromRadio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioStationSnap dest = RadioNetIndex.get(sl, toRadio);
        if (dest == null || dest.iff != self.iff) return "§c呼叫对象不在同 IFF 网";
        if (toRadio == null || toRadio.equals(BlockPos.ZERO)) return "§c先选呼叫对象";
        if (toRadio.equals(fromRadio)) return "§c不能呼叫自己的电台";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        String codes = ownMarkCodes(data, player.getUUID(), self.iff);
        if (codes.isEmpty()) return "§c先标记至少一个点";
        return placeCall(player, sl, data, self, dest, fromRadio, toRadio, mission, phrases, remark, codes,
                hasLaserMark(data, player.getUUID(), self.iff));
    }

    /**
     * D7 选点呼叫：带指定的网内标记（任何人标的都行，最多 {@link RadioNetRules#MAX_CALL_MARKS} 个），地图"呼叫支援"走这里。
     */
    public static String callMarks(ServerPlayer player, BlockPos fromRadio, BlockPos toRadio, int mission,
                                   int[] markCodes, String phrases, String remark) {
        if (fromRadio == null || BlockPos.ZERO.equals(fromRadio)) {
            RadioStationSnap near = findNear(player);
            if (near == null) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
            fromRadio = near.pos;
        }
        if (!nearRadio(player, fromRadio)) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, fromRadio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioStationSnap dest = RadioNetIndex.get(sl, toRadio);
        if (dest == null || dest.iff != self.iff) return "§c呼叫对象不在同 IFF 网";
        if (toRadio.equals(fromRadio)) return "§c不能呼叫自己的电台";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        StringBuilder codes = new StringBuilder();
        boolean laser = false;
        int n = 0;
        if (markCodes != null) {
            for (int want : markCodes) {
                if (n >= RadioNetRules.MAX_CALL_MARKS) break;
                if (RadioNetPhrases.containsId(codes.toString(), String.format("%02d", want))) continue;
                for (RadioMarkSnap m : data.marks) {
                    if (m.iff != self.iff || m.code != want) continue;
                    if (codes.length() > 0) codes.append(',');
                    codes.append(String.format("%02d", m.code));
                    laser |= m.source == RadioMarkSnap.SRC_LASER;
                    n++;
                    break;
                }
            }
        }
        if (n == 0) return "§c所选标记已不存在";
        return placeCall(player, sl, data, self, dest, fromRadio, toRadio, mission, phrases, remark, codes.toString(), laser);
    }

    private static String placeCall(ServerPlayer player, ServerLevel sl, RadioNetSavedData data, RadioStationSnap self,
                                    RadioStationSnap dest, BlockPos fromRadio, BlockPos toRadio, int mission,
                                    String phrases, String remark, String codes, boolean laserMark) {
        if (RadioNetRules.openCalls(data.calls, player.getUUID(), self.iff) >= RadioNetRules.MAX_OPEN_CALLS_PER_PLAYER) {
            return "§c你已有 " + RadioNetRules.MAX_OPEN_CALLS_PER_PLAYER + " 条呼叫未被收到，等对方回复或 15 分钟过期";
        }
        if (data.calls.size() >= RadioNetSavedData.MAX_CALLS) {
            int victim = RadioNetRules.evictIndex(data.calls);
            if (victim < 0) return "§c收件箱已满（进行中的联合任务），稍后再呼叫";
            if (!RadioNetRules.tryCallSlot(player.getUUID(), sl.getGameTime())) return "§e呼叫太快，稍等一秒";
            data.calls.remove(victim);
        } else if (!RadioNetRules.tryCallSlot(player.getUUID(), sl.getGameTime())) {
            return "§e呼叫太快，稍等一秒";
        }
        RadioCallSnap c = new RadioCallSnap();
        c.id = data.nextCallId++;
        if (data.nextCallId <= 0) data.nextCallId = 1;
        c.iff = self.iff;
        c.from = player.getUUID();
        c.fromName = player.getGameProfile().getName();
        c.fromCallsign = self.callsign;
        c.fromRadio = fromRadio.immutable();
        c.toRadio = toRadio.immutable();
        c.toCallsign = dest.callsign;
        c.mission = Math.max(0, Math.min(2, mission));
        c.phrases = sanitizePhrases(phrases);
        c.remark = sanitizeRemark(remark);
        c.markCodes = codes;
        c.status = RadioCallSnap.PENDING;
        c.phase = RadioCallSnap.PENDING;
        c.mto = "";
        c.createdTick = sl.getGameTime();
        if (c.mission == RadioCallSnap.AIR && laserMark
                && !RadioNetPhrases.containsId(c.phrases, "lzr")) {
            c.phrases = c.phrases.isEmpty() ? "lzr" : c.phrases + ",lzr";
        }
        data.calls.add(c);
        data.setDirty();
        ring(sl, toRadio);
        syncNearNet(sl, self.iff);
        sendSync(player, fromRadio);
        return "§a已呼叫 " + dest.label() + " · " + c.missionLabel() + " · 点 " + codes;
    }

    public static String ack(ServerPlayer player, BlockPos radio) {
        return ack(player, radio, 0, "");
    }

    public static String ack(ServerPlayer player, BlockPos radio, int callId, String phrase) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioCallSnap hit = findCall(sl, data, self, callId, false);
        if (hit == null) return "§e没有待回复的呼叫";
        if (!answerable(sl, self, hit)) return "§c这条呼叫不是发给本台的";
        if (hit.closed()) return "§e这条呼叫已" + hit.statusLabel().substring(1);
        String pid = phrase == null ? "" : phrase.trim();
        if ("say".equals(pid)) {
            ring(sl, hit.fromRadio);
            sendSync(player, radio);
            return "§e已请对方再说一遍";
        }
        hit.status = RadioCallSnap.ACKED;
        hit.phase = RadioCallSnap.ACKED;
        if (RadioNetPhrases.byId(pid) != null) {
            if (hit.phrases == null || hit.phrases.isBlank()) hit.phrases = pid;
            else if (!RadioNetPhrases.containsId(hit.phrases, pid)) hit.phrases = hit.phrases + "," + pid;
        }
        data.setDirty();
        ring(sl, hit.fromRadio);
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        String ackZh = RadioNetPhrases.byId(pid) != null ? RadioNetPhrases.byId(pid).zh : "收到";
        return "§a已回复 " + hit.fromName + "：" + ackZh + " " + hit.missionLabel();
    }

    public static String readback(ServerPlayer player, BlockPos radio, int callId) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioCallSnap hit = findCall(sl, data, self, callId, false);
        if (hit == null) return "§e没有待回读的呼叫";
        if (!answerable(sl, self, hit)) return "§c这条呼叫不是发给本台的";
        if (hit.closed()) return "§e这条呼叫已" + hit.statusLabel().substring(1);
        if (hit.status == RadioCallSnap.ACKED) return "§e这份已经收到了";
        hit.status = RadioCallSnap.READBACK;
        hit.phase = RadioCallSnap.READBACK;
        data.setDirty();
        ring(sl, hit.fromRadio);
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return "§a已回读六要素 · " + hit.missionLabel() + " · 点 " + hit.markCodes;
    }

    public static String mto(ServerPlayer player, BlockPos radio, int callId) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioCallSnap hit = findCall(sl, data, self, callId, true);
        if (hit == null) return "§e没有可写 MTO 的呼叫";
        if (!answerable(sl, self, hit)) return "§c这条呼叫不是发给本台的";
        if (hit.closed()) return "§e这条呼叫已" + hit.statusLabel().substring(1);
        hit.mto = "MTO · 收到呼叫 · 待观察（无弹道）";
        if (hit.status == RadioCallSnap.PENDING) {
            hit.status = RadioCallSnap.READBACK;
            hit.phase = RadioCallSnap.READBACK;
        }
        data.setDirty();
        ring(sl, hit.fromRadio);
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return "§a已发 MTO（象征报文，无弹道）";
    }

    /** D7：收件站（或同船站点）把一条呼叫标为"已完成"。 */
    public static String complete(ServerPlayer player, BlockPos radio, int callId) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioCallSnap hit = callId > 0 ? findCall(sl, data, self, callId, true) : null;
        if (hit == null) return "§e没有这条呼叫";
        if (!answerable(sl, self, hit)) return "§c这条呼叫不是发给本台的";
        if (hit.closed()) return "§e这条呼叫已" + hit.statusLabel().substring(1);
        hit.status = RadioCallSnap.DONE;
        hit.phase = RadioCallSnap.DONE;
        data.setDirty();
        ring(sl, hit.fromRadio);
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return "§a已标记完成 · " + hit.missionLabel();
    }

    /** D7：发起人撤销自己的呼叫（在本网任一电台旁）。 */
    public static String cancel(ServerPlayer player, BlockPos radio, int callId) {
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        ServerLevel sl = player.serverLevel();
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        if (self == null || self.iff <= 0) return "§c先设置 IFF";
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioCallSnap hit = callId > 0 ? findCall(sl, data, self, callId, true) : null;
        if (hit == null || hit.joint != null) return "§e没有这条呼叫";
        if (!player.getUUID().equals(hit.from)) return "§c只能撤销自己发的呼叫";
        if (hit.closed()) return "§e这条呼叫已" + hit.statusLabel().substring(1);
        hit.status = RadioCallSnap.CANCELLED;
        hit.phase = RadioCallSnap.CANCELLED;
        data.setDirty();
        ring(sl, hit.toRadio);
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return "§a已撤销呼叫 · " + hit.missionLabel();
    }

    public static String openCop(ServerPlayer player, BlockPos radio) {
        if (player == null) return "§c无效";
        if (radio == null || radio.equals(BlockPos.ZERO)) {
            RadioStationSnap near = findNear(player);
            if (near == null) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
            radio = near.pos;
        }
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        openGui(player, radio);
        return null;
    }

    public static String handoff(ServerPlayer player, BlockPos radio, int dest, double x, double y, double z) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return "§c无效";
        if (radio == null || radio.equals(BlockPos.ZERO)) {
            RadioStationSnap near = findNear(player);
            if (near == null) return "§c附近 10 格需要电台或机载火控，或背上背负电台";
            radio = near.pos;
        }
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        if (!NetworkGuards.isFiniteVec(x, y, z)) return "§c坐标无效";
        if (player.position().distanceToSqr(x, y, z) > 2100.0 * 2100.0) return "§c落点太远";
        Vec3 point = new Vec3(x, y, z);
        // 背负电台没有方块：按人脚下找同船的射击计算机 / 机载火控。
        BlockPos anchor = RadioWornKey.isKey(radio) ? player.blockPosition() : radio;
        if (dest == DEST_CIC) {
            BlockPos console = resolveCic(sl, player, anchor);
            if (console == null) return "§c同船没有射击计算机";
            long own = NavalFcSlewBridge.shipIdAt(sl, console);
            if (own == 0L) return "§c计算机必须装在 VS 船上";
            if (NavalFcSlewBridge.aimOnOwnShip(sl, own, point)) {
                return "§cGPS 落在本船上，请标远处或敌舰";
            }
            NavalFcSavedData data = NavalFcSavedData.get(sl);
            NavalFcBoard board = data.board(own);
            board.ownShipId = own;
            board.cueIsShip = false;
            board.cueShipId = 0L;
            board.cuePoint = point;
            data.setDirty();
            sendSync(player, radio);
            return String.format("§a已送射击计算机  %.0f %.0f %.0f", x, y, z);
        }
        AirborneFcrBlockEntity fcr = resolveFcr(sl, player, anchor);
        if (fcr == null) return "§c同船没有机载火控";
        fcr.setGpsPoint(point, 0L);
        fcr.forceClientSync();
        sendSync(player, radio);
        return String.format("§a已送机载火控 GPS  %.0f %.0f %.0f", x, y, z);
    }

    @Nullable
    private static AirborneFcrBlockEntity resolveFcr(ServerLevel sl, ServerPlayer player, BlockPos radio) {
        net.minecraft.world.level.block.entity.BlockEntity atRadio = ExistingBlockEntities.get(sl, radio);
        if (atRadio instanceof AirborneFcrBlockEntity fcr) return fcr;
        AirborneFcrBlockEntity fromRadio = AirborneCrewBus.findFcr(sl, radio);
        if (fromRadio != null) return fromRadio;
        AirborneFcrBlockEntity fromPlayer = AirborneCrewBus.findFcr(sl, player.blockPosition());
        if (fromPlayer != null) return fromPlayer;
        BlockPos op = AirborneFcrBlockEntity.GPS_OPERATORS.get(player.getUUID());
        if (op != null) {
            net.minecraft.world.level.block.entity.BlockEntity be = ExistingBlockEntities.get(sl, op);
            if (be instanceof AirborneFcrBlockEntity fcr) return fcr;
        }
        BlockPos found = findOnShip(sl, radio, AirborneFcrBlockEntity.class);
        if (found == null) found = findOnShip(sl, player.blockPosition(), AirborneFcrBlockEntity.class);
        if (found == null) return null;
        net.minecraft.world.level.block.entity.BlockEntity be = ExistingBlockEntities.get(sl, found);
        return be instanceof AirborneFcrBlockEntity fcr ? fcr : null;
    }

    @Nullable
    private static BlockPos resolveCic(ServerLevel sl, ServerPlayer player, BlockPos radio) {
        long sid = ScanContext.ownShipId(sl, radio);
        if (sid == 0L) sid = ScanContext.ownShipId(sl, player.blockPosition());
        BlockPos hint = NavalFcSlewBridge.consolePos(sid);
        if (hint != null) {
            net.minecraft.world.level.block.entity.BlockEntity be = ExistingBlockEntities.get(sl, hint);
            if (be instanceof NavalFireComputerBlockEntity) return hint;
        }
        BlockPos found = findOnShip(sl, radio, NavalFireComputerBlockEntity.class);
        if (found == null) found = findOnShip(sl, player.blockPosition(), NavalFireComputerBlockEntity.class);
        return found;
    }

    @Nullable
    private static BlockPos findOnShip(ServerLevel sl, BlockPos from, Class<?> type) {
        if (sl == null || from == null || type == null) return null;
        long sid = ScanContext.ownShipId(sl, from);
        Object ship = VS2ReflectionHelper.isVS2Present()
                ? VS2ReflectionHelper.getShipManagingPos(sl, from) : null;
        net.minecraft.world.phys.AABB box = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        final BlockPos[] hit = {null};
        if (box == null) {
            ExistingBlockEntities.forEach(sl, from, 48, 48, 48, be -> {
                if (hit[0] != null || be == null || !type.isInstance(be)) return;
                hit[0] = be.getBlockPos().immutable();
            });
            return hit[0];
        }
        ExistingBlockEntities.forEachBox(sl,
                (int) Math.floor(box.minX), (int) Math.floor(box.minY), (int) Math.floor(box.minZ),
                (int) Math.ceil(box.maxX), (int) Math.ceil(box.maxY), (int) Math.ceil(box.maxZ),
                be -> {
                    if (hit[0] != null || be == null || !type.isInstance(be)) return;
                    if (sid != 0L && ScanContext.ownShipId(sl, be.getBlockPos()) != sid) return;
                    hit[0] = be.getBlockPos().immutable();
                });
        return hit[0];
    }

    /**
     * callId&gt;0：按编号取同网呼叫（是否可回由 {@link #answerable} 判）。
     * callId=0（轮盘"收到"）：最新一条发给本台的，其次发给同船站点的；不再回落到同网任意呼叫。
     */
    @Nullable
    private static RadioCallSnap findCall(ServerLevel sl, RadioNetSavedData data, RadioStationSnap self,
                                          int callId, boolean allowAcked) {
        if (callId > 0) {
            for (RadioCallSnap c : data.calls) {
                if (c.id == callId && c.iff == self.iff) return c;
            }
            return null;
        }
        RadioCallSnap sameShip = null;
        for (int i = data.calls.size() - 1; i >= 0; i--) {
            RadioCallSnap c = data.calls.get(i);
            if (c.iff != self.iff || c.closed()) continue;
            if (!allowAcked && c.status == RadioCallSnap.ACKED) continue;
            if (self.pos.equals(c.toRadio) && RadioNetRules.canAnswer(c, self, null)) return c;
            if (sameShip == null && RadioNetRules.canAnswer(c, self, RadioNetIndex.get(sl, c.toRadio))) sameShip = c;
        }
        return sameShip;
    }

    private static boolean answerable(ServerLevel sl, RadioStationSnap self, RadioCallSnap call) {
        return RadioNetRules.canAnswer(call, self, RadioNetIndex.get(sl, call.toRadio));
    }

    private static boolean hasLaserMark(RadioNetSavedData data, UUID owner, int iff) {
        for (RadioMarkSnap m : data.marks) {
            if (m.iff == iff && owner.equals(m.owner) && m.source == RadioMarkSnap.SRC_LASER) return true;
        }
        return false;
    }

    public static void ring(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return;
        SoundEvent sfx = MianbaosModernwarfareModSounds.RADIO.get();
        if (sfx == null) return;
        if (RadioWornKey.isKey(pos)) {
            // 背负电台：在背的人身上响，提示只给他；没背 / 不在线就只留在收件箱。
            ServerPlayer w = RadioWornStation.wearer(sl, pos);
            if (w == null) return;
            Vec3 at = w.position();
            sl.playSound(null, at.x, at.y + 1.0, at.z, sfx, SoundSource.NEUTRAL, 0.8f, 1.15f);
            w.displayClientMessage(Component.literal("§c■ 背负电台来报"), true);
            return;
        }
        Vec3 o = VsShipCache.getBlockWorldPos(sl, pos);
        sl.playSound(null, o.x, o.y, o.z, sfx, SoundSource.NEUTRAL, 0.8f, 1.15f);
        for (ServerPlayer p : sl.players()) {
            if (NetworkGuards.isPlayerNear(p, sl, pos, RANGE * 2)) {
                p.displayClientMessage(Component.literal("§c■ 电台来报"), true);
            }
        }
    }

    private static String ownMarkCodes(RadioNetSavedData data, UUID owner, int iff) {
        StringBuilder b = new StringBuilder();
        for (RadioMarkSnap m : data.marks) {
            if (m.iff == iff && owner.equals(m.owner)) {
                if (b.length() > 0) b.append(',');
                b.append(String.format("%02d", m.code));
            }
        }
        return b.toString();
    }

    private static int allocCode(RadioNetSavedData data, int iff, RandomSource rng) {
        boolean[] used = new boolean[100];
        for (RadioMarkSnap m : data.marks) {
            if (m.iff == iff && m.code >= 11 && m.code <= 99) used[m.code] = true;
        }
        for (int tries = 0; tries < 40; tries++) {
            int c = 11 + rng.nextInt(89);
            if (!used[c]) return c;
        }
        for (int c = 11; c <= 99; c++) {
            if (!used[c]) return c;
        }
        return -1;
    }

    static String sanitizePhrases(String csv) {
        if (csv == null || csv.isBlank()) return "";
        StringBuilder b = new StringBuilder();
        for (String part : csv.split(",")) {
            String id = part.trim();
            if (RadioNetPhrases.byId(id) == null) continue;
            if (RadioNetPhrases.containsId(b.toString(), id)) continue;
            if (b.length() > 0) b.append(',');
            b.append(id);
            if (b.length() > 200) break;
        }
        return b.toString();
    }
}
