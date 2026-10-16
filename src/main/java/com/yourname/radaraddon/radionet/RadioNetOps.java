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
                || state.is(RadarAddonMod.AIRBORNE_FCR_BLOCK.get());
    }

    public static boolean nearRadio(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) return false;
        if (!NetworkGuards.requireNearBlock(player, pos, RANGE)) return false;
        return isRadioStation(player.level().getBlockState(pos));
    }

    @Nullable
    public static RadioStationSnap findNear(ServerPlayer player) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return null;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return null;
        Vec3 p = player.position();
        RadioStationSnap best = null;
        double bestD = RANGE * RANGE;
        for (RadioStationSnap s : RadioNetIndex.all(sl)) {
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
        if (player == null || !(player.level() instanceof ServerLevel sl) || radio == null) return;
        RadioNetSavedData data = RadioNetSavedData.get(sl);
        data.prune(sl.getGameTime());
        RadioStationSnap self = RadioNetIndex.get(sl, radio);
        int iff = self == null ? 0 : self.iff;
        List<RadioStationSnap> stations = iff > 0 ? RadioNetIndex.sameIff(sl, iff) : List.of();
        List<RadioMarkSnap> marks = new ArrayList<>();
        List<RadioCallSnap> calls = new ArrayList<>();
        if (iff > 0) {
            for (RadioMarkSnap m : data.marks) {
                if (m.iff == iff) marks.add(m);
            }
            for (RadioCallSnap c : data.calls) {
                if (c.iff == iff) calls.add(c);
            }
        }
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new RadioNetSyncPacket(radio, self, stations, marks, calls, false));
    }

    public static void openGui(ServerPlayer player, BlockPos radio) {
        if (player == null || radio == null) return;
        RadioNetSavedData data = RadioNetSavedData.get(player.serverLevel());
        data.prune(player.serverLevel().getGameTime());
        RadioStationSnap self = RadioNetIndex.get(player.serverLevel(), radio);
        int iff = self == null ? 0 : self.iff;
        List<RadioStationSnap> stations = iff > 0 ? RadioNetIndex.sameIff(player.serverLevel(), iff) : List.of();
        List<RadioMarkSnap> marks = new ArrayList<>();
        List<RadioCallSnap> calls = new ArrayList<>();
        if (iff > 0) {
            for (RadioMarkSnap m : data.marks) {
                if (m.iff == iff) marks.add(m);
            }
            for (RadioCallSnap c : data.calls) {
                if (c.iff == iff) calls.add(c);
            }
        }
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player),
                new RadioNetSyncPacket(radio, self, stations, marks, calls, true));
    }

    public static void syncNearNet(ServerLevel sl, int iff) {
        if (sl == null || iff <= 0) return;
        for (ServerPlayer p : sl.players()) {
            RadioStationSnap n = findNear(p);
            if (n != null && n.iff == iff) sendSync(p, n.pos);
        }
    }

    public static String setIff(ServerPlayer player, BlockPos pos, int code) {
        if (!nearRadio(player, pos)) return "§c靠近电台/火控（10格）再设置 IFF";
        ServerLevel sl = player.serverLevel();
        net.minecraft.world.level.block.entity.BlockEntity raw = ExistingBlockEntities.get(sl, pos);
        if (raw instanceof TacticalRadioBlockEntity be) {
            be.setIffCode(code, player);
            sendSync(player, pos);
            syncNearNet(sl, be.getIffCode());
            return code == 0 ? "§eIFF 已清除" : String.format("§aIFF 已绑定 %04d", be.getIffCode());
        }
        if (raw instanceof AirborneFcrBlockEntity fcr) {
            RadioStationPublish.bindFcrIff(sl, fcr, code, player);
            int iff = RadioStationPublish.iffOfFcr(sl, fcr);
            sendSync(player, pos);
            if (iff > 0) syncNearNet(sl, iff);
            return code == 0 ? "§eIFF 已清除" : String.format("§aIFF 已绑定 %04d", iff);
        }
        return "§c不是战术电台或机载火控";
    }

    public static String setCallsign(ServerPlayer player, BlockPos pos, String name) {
        if (!nearRadio(player, pos)) return "§c靠近电台/火控再设代号";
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
        if (!nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控";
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
        byte aff = meta == 0 ? RadioMarkSnap.AFF_HOSTILE : RadioMarkSnap.affOf(meta);
        byte fn = meta == 0 ? RadioMarkSnap.FN_UNKNOWN : RadioMarkSnap.fnOf(meta);
        byte src = meta == 0 ? RadioMarkSnap.SRC_WALKIE : RadioMarkSnap.srcOf(meta);
        if (src == RadioMarkSnap.SRC_WALKIE && aff == RadioMarkSnap.AFF_HOSTILE && fn == RadioMarkSnap.FN_UNKNOWN) {
            aff = RadioMarkSnap.AFF_HOSTILE;
        }
        return placeMark(player, radio, x, y, z, aff, fn, src, false);
    }

    public static String markAt(ServerPlayer player, BlockPos radio, double x, double y, double z, int meta) {
        if (player == null || !(player.level() instanceof ServerLevel sl)) return "§c无效";
        if (radio == null || radio.equals(BlockPos.ZERO)) {
            RadioStationSnap near = findNear(player);
            if (near == null) return "§c附近 10 格需要电台或机载火控";
            radio = near.pos;
        }
        if (!nearRadio(player, radio)) return "§c附近 10 格需要电台或机载火控";
        if (!NetworkGuards.isFiniteVec(x, y, z)) return "§c落点无效";
        double max = 2100.0;
        if (player.position().distanceToSqr(x, y, z) > max * max) return "§c落点太远";
        byte aff = RadioMarkSnap.affOf(meta);
        byte fn = RadioMarkSnap.fnOf(meta);
        byte src = RadioMarkSnap.srcOf(meta);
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
        found.affiliation = RadioMarkSnap.affOf(meta);
        found.function = RadioMarkSnap.fnOf(meta);
        byte src = RadioMarkSnap.srcOf(meta);
        if (src != 0) found.source = src;
        data.setDirty();
        syncNearNet(sl, self.iff);
        sendSync(player, radio);
        return String.format("§a标记 %02d 已改为兵牌", code);
    }

    public static String call(ServerPlayer player, BlockPos fromRadio, BlockPos toRadio,
                             int mission, String phrases, String remark) {
        if (!nearRadio(player, fromRadio)) return "§c附近 10 格需要电台或机载火控";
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
        if (data.calls.size() >= RadioNetSavedData.MAX_CALLS) {
            data.calls.remove(0);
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
        if (c.mission == RadioCallSnap.AIR && hasLaserMark(data, player.getUUID(), self.iff)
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
        RadioCallSnap hit = findCall(data, self.iff, callId, radio, false);
        if (hit == null) return "§e没有待回复的呼叫";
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
        RadioCallSnap hit = findCall(data, self.iff, callId, radio, false);
        if (hit == null) return "§e没有待回读的呼叫";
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
        RadioCallSnap hit = findCall(data, self.iff, callId, radio, true);
        if (hit == null) return "§e没有可写 MTO 的呼叫";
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

    public static String openCop(ServerPlayer player, BlockPos radio) {
        if (player == null) return "§c无效";
        if (radio == null || radio.equals(BlockPos.ZERO)) {
            RadioStationSnap near = findNear(player);
            if (near == null) return "§c附近 10 格需要电台或机载火控";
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
            if (near == null) return "§c附近 10 格需要电台或机载火控";
            radio = near.pos;
        }
        if (!nearRadio(player, radio)) return "§c靠近电台或机载火控";
        if (!NetworkGuards.isFiniteVec(x, y, z)) return "§c坐标无效";
        if (player.position().distanceToSqr(x, y, z) > 2100.0 * 2100.0) return "§c落点太远";
        Vec3 point = new Vec3(x, y, z);
        if (dest == DEST_CIC) {
            BlockPos console = resolveCic(sl, player, radio);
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
        AirborneFcrBlockEntity fcr = resolveFcr(sl, player, radio);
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

    private static RadioCallSnap findCall(RadioNetSavedData data, int iff, int callId, BlockPos radio, boolean allowAcked) {
        if (callId > 0) {
            for (RadioCallSnap c : data.calls) {
                if (c.id == callId && c.iff == iff) return c;
            }
            return null;
        }
        RadioCallSnap hit = null;
        RadioCallSnap fallback = null;
        for (int i = data.calls.size() - 1; i >= 0; i--) {
            RadioCallSnap c = data.calls.get(i);
            if (c.iff != iff) continue;
            if (!allowAcked && c.status == RadioCallSnap.ACKED) continue;
            if (radio.equals(c.toRadio)) {
                hit = c;
                break;
            }
            if (fallback == null) fallback = c;
        }
        return hit != null ? hit : fallback;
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

    private static String sanitizePhrases(String csv) {
        if (csv == null || csv.isBlank()) return "";
        StringBuilder b = new StringBuilder();
        for (String part : csv.split(",")) {
            String id = part.trim();
            if (RadioNetPhrases.byId(id) == null) continue;
            if (b.length() > 0) b.append(',');
            b.append(id);
            if (b.length() > 200) break;
        }
        return b.toString();
    }
}
