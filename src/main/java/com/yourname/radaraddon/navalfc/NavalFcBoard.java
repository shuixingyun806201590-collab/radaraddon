package com.yourname.radaraddon.navalfc;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 一艘 VS 船一块射击板。 */
public final class NavalFcBoard {

    public static final byte NEW = 0;
    public static final byte DELETE = 1;
    public static final byte PAUSE = 2;
    public static final byte RESUME = 3;
    public static final byte START = 4;
    public static final byte TOGGLE_AUTO = 5;
    public static final byte SELECT = 6;
    public static final byte BIND_BANK = 7;
    public static final byte ADD_POINT = 8;
    public static final byte ADD_SHIP = 9;
    public static final byte UNDO_LEG = 10;
    public static final byte FIRE = 11;
    public static final byte SET_SHELL = 12;
    public static final byte SET_CUE_SHIP = 13;
    public static final byte SET_CUE_POINT = 14;
    public static final byte SELECT_BANK = 15;
    public static final byte TAKE_DESIGNATOR = 16;
    public static final byte TOGGLE_LINK = 17;
    public static final byte TOGGLE_TRAJ = 18;
    public static final byte SET_IFF = 19;
    public static final byte SET_QTY = 20;
    public static final byte SET_INTERVAL = 21;
    public static final byte SET_DELAY = 22;
    public static final byte TOGGLE_CREEP = 23;
    public static final byte SET_AIM_B = 24;
    public static final byte CANCEL = 25;
    public static final byte SET_SALVO = 26;
    public static final byte SET_STAGGER = 27;
    public static final byte TOGGLE_PYLON = 28;
    public static final byte SET_PATTERN = 29;
    /** 交还 / 接管 TAOV 视线火控。false=玩家视角瞄准，计算机不再拧炮。 */
    public static final byte TOGGLE_CIC_SLEW = 30;

    public final List<NavalFcMission> missions = new ArrayList<>();
    public byte selectedId;
    public BlockPos selectedBank = BlockPos.ZERO;
    public long cueShipId;
    public Vec3 cuePoint = Vec3.ZERO;
    public boolean cueIsShip;
    public final LinkedHashSet<String> seenShells = new LinkedHashSet<>();
    public final List<NavalFcBankView> banks = new ArrayList<>();
    public final List<NavalFcContact> contacts = new ArrayList<>();
    public String footer = "";
    public long ownShipId;
    public Vec3 ownWorld = Vec3.ZERO;
    public final LinkedHashSet<Long> linkedShips = new LinkedHashSet<>();
    /** true=高抛（高射界），false=低伸（低射界）。 */
    public boolean highAngle;
    /** 本舰 IFF（0=未设）。激光火箭只跟同码照射。 */
    public int iffCode;
    /**
     * true=射击计算机拧炮（有 CUE 时跟随）。false=交还 TAOV 玩家视线瞄准。
     * 客户端以 footer 前缀 CIC/LOS 为准。
     */
    public boolean cicSlew = true;

    @Nullable
    public NavalFcMission selected() {
        return get(selectedId);
    }

    @Nullable
    public NavalFcMission get(byte id) {
        for (NavalFcMission m : missions) {
            if (m.id == id) return m;
        }
        return null;
    }

    @Nullable
    public NavalFcMission primaryLive() {
        NavalFcMission sel = selected();
        if (sel != null && (sel.status == NavalFcMission.ACTIVE || sel.status == NavalFcMission.PAUSED)) {
            return sel;
        }
        for (NavalFcMission m : missions) {
            if (m.status == NavalFcMission.ACTIVE) return m;
        }
        return sel;
    }

    public boolean hasLive() {
        for (NavalFcMission m : missions) {
            if (m.status == NavalFcMission.ACTIVE || m.status == NavalFcMission.PAUSED) return true;
        }
        return false;
    }

    public boolean cueValid() {
        return cueIsShip ? cueShipId != 0L : cuePoint.lengthSqr() > 1;
    }

    /** 客户端读 footer 前缀；服务端读字段。 */
    public boolean cicSlewShown() {
        if (footer != null && footer.startsWith("LOS")) return false;
        if (footer != null && footer.startsWith("CIC")) return true;
        return cicSlew;
    }

    public static boolean isDatalinkName(String name) {
        return name != null && name.startsWith("DL");
    }

    byte allocId() {
        for (byte i = 1; i <= NavalFcMission.MAX_MISSIONS; i++) {
            if (get(i) == null) return i;
        }
        return 0;
    }

    @Nullable
    public NavalFcMission ensureSelected(byte id) {
        NavalFcMission m = get(id);
        if (m != null) {
            selectedId = id;
            return m;
        }
        m = selected();
        if (m != null) return m;
        byte nid = allocId();
        if (nid == 0) return null;
        m = new NavalFcMission(nid);
        missions.add(m);
        selectedId = nid;
        return m;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putByte("sel", selectedId);
        t.putLong("cueSid", cueShipId);
        t.putDouble("cx", cuePoint.x);
        t.putDouble("cy", cuePoint.y);
        t.putDouble("cz", cuePoint.z);
        t.putBoolean("cueShip", cueIsShip);
        t.putInt("sbx", selectedBank.getX());
        t.putInt("sby", selectedBank.getY());
        t.putInt("sbz", selectedBank.getZ());
        ListTag list = new ListTag();
        for (NavalFcMission m : missions) list.add(m.save());
        t.put("ms", list);
        ListTag shells = new ListTag();
        for (String s : seenShells) shells.add(StringTag.valueOf(s));
        t.put("seen", shells);
        ListTag lnk = new ListTag();
        int n = 0;
        for (long id : linkedShips) {
            if (n++ >= 8) break;
            lnk.add(LongTag.valueOf(id));
        }
        t.put("lnk", lnk);
        t.putBoolean("hiAng", highAngle);
        t.putInt("iff", iffCode);
        t.putBoolean("cicSlew", cicSlew);
        return t;
    }

    public static NavalFcBoard load(CompoundTag t) {
        NavalFcBoard b = new NavalFcBoard();
        b.selectedId = t.getByte("sel");
        b.cueShipId = t.getLong("cueSid");
        b.cuePoint = new Vec3(t.getDouble("cx"), t.getDouble("cy"), t.getDouble("cz"));
        b.cueIsShip = t.getBoolean("cueShip");
        b.selectedBank = new BlockPos(t.getInt("sbx"), t.getInt("sby"), t.getInt("sbz"));
        ListTag list = t.getList("ms", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && b.missions.size() < NavalFcMission.MAX_MISSIONS; i++) {
            b.missions.add(NavalFcMission.load(list.getCompound(i)));
        }
        ListTag shells = t.getList("seen", Tag.TAG_STRING);
        for (int i = 0; i < shells.size() && b.seenShells.size() < 32; i++) {
            b.seenShells.add(shells.getString(i));
        }
        ListTag lnk = t.getList("lnk", Tag.TAG_LONG);
        for (int i = 0; i < lnk.size() && b.linkedShips.size() < 8; i++) {
            long id = ((LongTag) lnk.get(i)).getAsLong();
            if (id != 0L) b.linkedShips.add(id);
        }
        b.highAngle = t.getBoolean("hiAng");
        b.iffCode = t.getInt("iff");
        b.cicSlew = !t.contains("cicSlew") || t.getBoolean("cicSlew");
        return b;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeLong(ownShipId);
        buf.writeByte(selectedId);
        buf.writeBlockPos(selectedBank);
        buf.writeLong(cueShipId);
        buf.writeDouble(cuePoint.x);
        buf.writeDouble(cuePoint.y);
        buf.writeDouble(cuePoint.z);
        buf.writeBoolean(cueIsShip);
        buf.writeUtf(footer == null ? "" : footer, 96);
        buf.writeByte(Math.min(NavalFcMission.MAX_MISSIONS, missions.size()));
        for (int i = 0; i < missions.size() && i < NavalFcMission.MAX_MISSIONS; i++) {
            missions.get(i).encode(buf);
        }
        buf.writeByte(Math.min(32, seenShells.size()));
        int n = 0;
        for (String s : seenShells) {
            if (n++ >= 32) break;
            buf.writeUtf(s, 64);
        }
        buf.writeByte(Math.min(24, banks.size()));
        for (int i = 0; i < banks.size() && i < 24; i++) banks.get(i).encode(buf);
        buf.writeByte(Math.min(32, contacts.size()));
        for (int i = 0; i < contacts.size() && i < 32; i++) contacts.get(i).encode(buf);
        buf.writeDouble(ownWorld == null ? 0 : ownWorld.x);
        buf.writeDouble(ownWorld == null ? 0 : ownWorld.y);
        buf.writeDouble(ownWorld == null ? 0 : ownWorld.z);
        buf.writeBoolean(highAngle);
        buf.writeVarInt(iffCode);
    }

    public static NavalFcBoard decode(FriendlyByteBuf buf) {
        NavalFcBoard b = new NavalFcBoard();
        b.ownShipId = buf.readLong();
        b.selectedId = buf.readByte();
        b.selectedBank = buf.readBlockPos();
        b.cueShipId = buf.readLong();
        b.cuePoint = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        b.cueIsShip = buf.readBoolean();
        b.footer = buf.readUtf(96);
        int nm = buf.readUnsignedByte();
        for (int i = 0; i < nm; i++) b.missions.add(NavalFcMission.decode(buf));
        int ns = buf.readUnsignedByte();
        for (int i = 0; i < ns; i++) b.seenShells.add(buf.readUtf(64));
        int nb = buf.readUnsignedByte();
        for (int i = 0; i < nb; i++) b.banks.add(NavalFcBankView.decode(buf));
        int nc = buf.readUnsignedByte();
        for (int i = 0; i < nc; i++) b.contacts.add(NavalFcContact.decode(buf));
        b.ownWorld = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        b.highAngle = buf.readBoolean();
        b.iffCode = buf.readVarInt();
        return b;
    }

    public static final class NavalFcBankView {
        public BlockPos pos = BlockPos.ZERO;
        public int guns;
        public String shell = "";
        public boolean green;
        public boolean maxRange;
        public boolean owned;
        public String status = "";
        public byte wpn;
        public float rangeM;
        public boolean laser;
        public float blastM;
        public int ready;
        public final java.util.List<NavalFcPylonView> pylons = new java.util.ArrayList<>();

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(pos);
            buf.writeVarInt(guns);
            buf.writeUtf(shell == null ? "" : shell, 64);
            buf.writeBoolean(green);
            buf.writeBoolean(maxRange);
            buf.writeBoolean(owned);
            buf.writeUtf(status == null ? "" : status, 48);
            buf.writeByte(wpn);
            buf.writeFloat(rangeM);
            buf.writeBoolean(laser);
            buf.writeFloat(blastM);
            buf.writeVarInt(ready);
            int pn = Math.min(NavalFcPylonView.MAX, pylons.size());
            buf.writeByte(pn);
            for (int i = 0; i < pn; i++) pylons.get(i).encode(buf);
        }

        public static NavalFcBankView decode(FriendlyByteBuf buf) {
            NavalFcBankView v = new NavalFcBankView();
            v.pos = buf.readBlockPos();
            v.guns = buf.readVarInt();
            v.shell = buf.readUtf(64);
            v.green = buf.readBoolean();
            v.maxRange = buf.readBoolean();
            v.owned = buf.readBoolean();
            v.status = buf.readUtf(48);
            v.wpn = buf.readByte();
            v.rangeM = buf.readFloat();
            v.laser = buf.readBoolean();
            v.blastM = buf.readFloat();
            v.ready = buf.readVarInt();
            int pn = buf.readUnsignedByte();
            int lim = Math.min(NavalFcPylonView.MAX, pn);
            for (int i = 0; i < lim; i++) v.pylons.add(NavalFcPylonView.decode(buf));
            for (int i = lim; i < pn; i++) NavalFcPylonView.decode(buf);
            return v;
        }
    }

    public static final class NavalFcContact {
        public long shipId;
        public double x, y, z;
        public String name = "";

        public void encode(FriendlyByteBuf buf) {
            buf.writeLong(shipId);
            buf.writeFloat((float) x);
            buf.writeFloat((float) y);
            buf.writeFloat((float) z);
            buf.writeUtf(name == null ? "" : name, 32);
        }

        public static NavalFcContact decode(FriendlyByteBuf buf) {
            NavalFcContact c = new NavalFcContact();
            c.shipId = buf.readLong();
            c.x = buf.readFloat();
            c.y = buf.readFloat();
            c.z = buf.readFloat();
            c.name = buf.readUtf(32);
            return c;
        }
    }
}
