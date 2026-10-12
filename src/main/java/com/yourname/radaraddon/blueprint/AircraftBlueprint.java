package com.yourname.radaraddon.blueprint;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 椋炴満钃濆浘锛氱浉瀵瑰潗鏍囨柟鍧楀垪琛?+ 淇/渚ц鍗犵敤涓庡僵鑹插浘绾搁瑙堛€? */
public final class AircraftBlueprint {

    /** 淇棰勮鍒嗚鲸鐜囷紙128脳96锛岀害 1.5KB 鍗犵敤 + ~24KB 鑹插浘/瑙嗗浘锛?*/
    public static final int PREVIEW_W = 128;
    public static final int PREVIEW_H = 96;
    public static final int PREVIEW_BITS = PREVIEW_W * PREVIEW_H;
    public static final int PREVIEW_BYTES = (PREVIEW_BITS + 7) / 8;
    /** RGB565 色图字节数（每像素 2B） */
    public static final int PREVIEW_RGB_BYTES = PREVIEW_BITS * 2;
    /** 每像素 1B：相对高度 / 图层分类 */
    public static final int PREVIEW_MAP_BYTES = PREVIEW_BITS;
    public static final int MAX_BLOCKS = 2500;

    public final UUID id;
    public String name;
    public int sizeX, sizeY, sizeZ;
    public int blockCount;
    /**
     * 鏀剁撼鏃舵満澶村湪涓栫晫涓殑姘村钩鏈濆悜锛堣摑鍥惧眬閮ㄩ粯璁ら蓟灏栨部姝よ酱锛夈€?     * 鏃ц摑鍥剧己鐪?SOUTH锛?Z锛夈€?     */
    public net.minecraft.core.Direction nose = net.minecraft.core.Direction.SOUTH;
    /** 涓栫晫姘村钩鍋忚埅锛堝姬搴︼紝鐩稿 +Z锛夛紱NaN 琛ㄧず鏃ц摑鍥炬湭瀛?*/
    public double yawRad = Double.NaN;
    /** 鎹曡幏鏃朵笘鐣屽潗鏍囷紙鐢ㄤ簬鎺掗殰鍘熶綅鏀惧嚭锛?*/
    public double captureWorldX = Double.NaN;
    public double captureWorldY = Double.NaN;
    public double captureWorldZ = Double.NaN;
    /** 淇 + 渚ц鍗犵敤棰勮 */
    public byte[] previewSide = new byte[PREVIEW_BYTES];
    public byte[] previewTop = new byte[PREVIEW_BYTES];
    public byte[] previewEnd = new byte[PREVIEW_BYTES];
    public byte[] previewBack = new byte[PREVIEW_BYTES];
    /** top(XZ) / side(XY) / front(+X) / back(-X) RGB565; nose aligned to +X */
    public byte[] previewTopRgb = new byte[PREVIEW_RGB_BYTES];
    public byte[] previewSideRgb = new byte[PREVIEW_RGB_BYTES];
    public byte[] previewEndRgb = new byte[PREVIEW_RGB_BYTES];
    public byte[] previewBackRgb = new byte[PREVIEW_RGB_BYTES];
    /** 俯视/侧视相对高度 0..254，255=空（用于点击联动高亮） */
    public byte[] previewTopElev = new byte[PREVIEW_MAP_BYTES];
    public byte[] previewSideElev = new byte[PREVIEW_MAP_BYTES];
    /** 俯视/侧视图层：0结构 1动力 2武器 3功能 */
    public byte[] previewTopLayer = new byte[PREVIEW_MAP_BYTES];
    public byte[] previewSideLayer = new byte[PREVIEW_MAP_BYTES];
    /** 俯视单门火炮 ID（1..N，0=无）；用于邻炮分界描边 */
    public byte[] previewTopGunId = new byte[PREVIEW_MAP_BYTES];
    public final List<BlockEntry> blocks = new ArrayList<>();
    /** Create 寮哄姏鑳?/ 宸茬粍瑁?Contraption锛堝惈 TAOV 鐐锛?*/
    public final List<BlueprintShipEntities.EntityEntry> entities = new ArrayList<>();

    /** ControlCraft 浼烘湇绛夐檮灞?VS 鑸逛綋锛堜笌涓昏埞涓€骞朵繚瀛橈級 */
    public final List<BlueprintControlCraft.CompanionPart> companions = new ArrayList<>();

    /** 图纸标注（俯视/侧视笔迹），随蓝图入库/上架 */
    public BlueprintSchematicNotes notes = new BlueprintSchematicNotes();

    /** 鎹曡幏鏃惰埞 ID / 鑸瑰潪涓績锛岀敤浜?ControlCraft ICopyableBlock remapping */
    public long sourceShipId;
    public double sourceCenterX, sourceCenterY, sourceCenterZ;

    /** DriveByWire 鏁磋埞绾跨綉锛堢浉瀵?wireOrigin 灞€閮ㄥ潗鏍囧簭鍒楀寲锛?*/
    public CompoundTag wireNetwork;
    public int wireOriginX, wireOriginY, wireOriginZ;
    public boolean hasWireNetwork;

    /** TAOV 港口注册 / 船舵浮子计数，随蓝图迁到新船 ID */
    public CompoundTag taovShipData;

    /** VMod 工具枪约束（绳/铰接/滑块），随蓝图 remap 船 id */
    public ListTag vmodVEntities;

    /**
     * 入库时真正拆开过的机械轴承/活塞/绳轮等，相对方块原点。
     * 出库只重组这些。旧蓝图没有这份名单时不要整船 assemble，否则会把没在转的机械动力结构吸掉。
     */
    public final List<BlockPos> hullAssembleRel = new ArrayList<>();

    public AircraftBlueprint(UUID id, String name) {
        this.id = id == null ? UUID.randomUUID() : id;
        this.name = name == null || name.isBlank() ? "Aircraft" : name;
    }

    public record BlockEntry(int x, int y, int z, BlockState state, CompoundTag beTag) {}

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        tag.putInt("sx", sizeX);
        tag.putInt("sy", sizeY);
        tag.putInt("sz", sizeZ);
        tag.putInt("count", blockCount);
        tag.putString("nose", nose.getSerializedName());
        if (!Double.isNaN(yawRad)) tag.putDouble("yaw", yawRad);
        if (!Double.isNaN(captureWorldX)) {
            tag.putDouble("cwx", captureWorldX);
            tag.putDouble("cwy", captureWorldY);
            tag.putDouble("cwz", captureWorldZ);
        }
        tag.putInt("pvW", PREVIEW_W);
        tag.putInt("pvH", PREVIEW_H);
        tag.putByteArray("pvTop", previewTop);
        tag.putByteArray("pvSide", previewSide);
        tag.putByteArray("pvEnd", previewEnd != null ? previewEnd : new byte[PREVIEW_BYTES]);
        tag.putByteArray("pvBack", previewBack != null ? previewBack : new byte[PREVIEW_BYTES]);
        tag.putByteArray("pvTopRgb", previewTopRgb != null ? previewTopRgb : new byte[PREVIEW_RGB_BYTES]);
        tag.putByteArray("pvSideRgb", previewSideRgb != null ? previewSideRgb : new byte[PREVIEW_RGB_BYTES]);
        tag.putByteArray("pvEndRgb", previewEndRgb != null ? previewEndRgb : new byte[PREVIEW_RGB_BYTES]);
        tag.putByteArray("pvBackRgb", previewBackRgb != null ? previewBackRgb : new byte[PREVIEW_RGB_BYTES]);
        if (sourceShipId != 0) {
            tag.putLong("srcShip", sourceShipId);
            tag.putDouble("srcCx", sourceCenterX);
            tag.putDouble("srcCy", sourceCenterY);
            tag.putDouble("srcCz", sourceCenterZ);
        }
        if (hasWireNetwork && wireNetwork != null && !wireNetwork.isEmpty()) {
            tag.put("wireNet", wireNetwork);
            tag.putInt("wireOx", wireOriginX);
            tag.putInt("wireOy", wireOriginY);
            tag.putInt("wireOz", wireOriginZ);
        }
        if (taovShipData != null && !taovShipData.isEmpty()) {
            tag.put("taovShip", taovShipData);
        }
        if (vmodVEntities != null && !vmodVEntities.isEmpty()) {
            tag.put("vmodVEnts", vmodVEntities);
        }
        if (!hullAssembleRel.isEmpty()) {
            ListTag hull = new ListTag();
            for (BlockPos p : hullAssembleRel) {
                if (p == null) continue;
                CompoundTag h = new CompoundTag();
                h.putInt("x", p.getX());
                h.putInt("y", p.getY());
                h.putInt("z", p.getZ());
                hull.add(h);
            }
            tag.put("hullAsm", hull);
        }
        ListTag list = new ListTag();
        for (BlockEntry e : blocks) {
            CompoundTag t = new CompoundTag();
            t.putInt("x", e.x());
            t.putInt("y", e.y());
            t.putInt("z", e.z());
            t.put("state", NbtUtils.writeBlockState(e.state()));
            if (e.beTag() != null && !e.beTag().isEmpty()) {
                t.put("be", e.beTag());
            }
            list.add(t);
        }
        tag.put("blocks", list);
        if (!entities.isEmpty()) {
            tag.put("entities", BlueprintShipEntities.saveList(entities));
        }
        if (!companions.isEmpty()) {
            ListTag comps = new ListTag();
            for (BlueprintControlCraft.CompanionPart c : companions) {
                if (c != null) comps.add(c.save());
            }
            tag.put("ccCompanions", comps);
        }
        if (notes != null && !notes.isEmpty()) {
            tag.put("schemNotes", notes.save());
        }
        return tag;
    }

    public static AircraftBlueprint load(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) return null;
        UUID id = tag.hasUUID("id") ? tag.getUUID("id") : UUID.randomUUID();
        AircraftBlueprint bp = new AircraftBlueprint(id, tag.getString("name"));
        bp.sizeX = tag.getInt("sx");
        bp.sizeY = tag.getInt("sy");
        bp.sizeZ = tag.getInt("sz");
        bp.blockCount = tag.getInt("count");
        if (tag.contains("nose", Tag.TAG_STRING)) {
            net.minecraft.core.Direction d = net.minecraft.core.Direction.byName(tag.getString("nose"));
            if (d != null && d.getAxis().isHorizontal()) bp.nose = d;
        }
        if (tag.contains("yaw")) bp.yawRad = tag.getDouble("yaw");
        if (tag.contains("cwx")) {
            bp.captureWorldX = tag.getDouble("cwx");
            bp.captureWorldY = tag.getDouble("cwy");
            bp.captureWorldZ = tag.getDouble("cwz");
        }
        if (tag.contains("srcShip")) {
            bp.sourceShipId = tag.getLong("srcShip");
            bp.sourceCenterX = tag.getDouble("srcCx");
            bp.sourceCenterY = tag.getDouble("srcCy");
            bp.sourceCenterZ = tag.getDouble("srcCz");
        }
        if (tag.contains("wireNet", Tag.TAG_COMPOUND)) {
            bp.wireNetwork = tag.getCompound("wireNet").copy();
            bp.wireOriginX = tag.getInt("wireOx");
            bp.wireOriginY = tag.getInt("wireOy");
            bp.wireOriginZ = tag.getInt("wireOz");
            bp.hasWireNetwork = !bp.wireNetwork.isEmpty();
        }
        if (tag.contains("taovShip", Tag.TAG_COMPOUND)) {
            bp.taovShipData = tag.getCompound("taovShip").copy();
        }
        if (tag.contains("vmodVEnts", Tag.TAG_LIST)) {
            bp.vmodVEntities = tag.getList("vmodVEnts", Tag.TAG_COMPOUND).copy();
        }
        if (tag.contains("hullAsm", Tag.TAG_LIST)) {
            ListTag hull = tag.getList("hullAsm", Tag.TAG_COMPOUND);
            for (int i = 0; i < hull.size(); i++) {
                CompoundTag h = hull.getCompound(i);
                bp.hullAssembleRel.add(new BlockPos(h.getInt("x"), h.getInt("y"), h.getInt("z")));
            }
        }
        readPreview(bp, tag);
        ListTag list = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), t.getCompound("state"));
            if (state == null || state.isAir()) continue;
            CompoundTag be = t.contains("be", Tag.TAG_COMPOUND) ? t.getCompound("be").copy() : null;
            bp.blocks.add(new BlockEntry(t.getInt("x"), t.getInt("y"), t.getInt("z"), state, be));
        }
        if (tag.contains("entities", Tag.TAG_LIST)) {
            bp.entities.addAll(BlueprintShipEntities.loadList(tag.getList("entities", Tag.TAG_COMPOUND)));
        }
        if (tag.contains("ccCompanions", Tag.TAG_LIST)) {
            ListTag comps = tag.getList("ccCompanions", Tag.TAG_COMPOUND);
            for (int i = 0; i < comps.size(); i++) {
                BlueprintControlCraft.CompanionPart c = BlueprintControlCraft.CompanionPart.load(comps.getCompound(i));
                if (c != null) bp.companions.add(c);
            }
        }
        if (tag.contains("schemNotes", Tag.TAG_COMPOUND)) {
            bp.notes = BlueprintSchematicNotes.load(tag.getCompound("schemNotes"));
        }
        if (bp.blockCount <= 0 || bp.blockCount != bp.blocks.size()) {
            bp.blockCount = bp.blocks.size();
        }
        // 鏈夋柟鍧楁椂鎸夊綋鍓嶅垎杈ㄧ巼閲嶇畻锛屾棫 32脳24 棰勮鑷姩鍗囩骇
        if (!bp.blocks.isEmpty()) {
            bp.rebuildPreview();
        }
        return bp;
    }

    /** 浠呭悓姝ョ敤鐨勮交閲忓厓鏁版嵁锛堝惈淇+渚ц棰勮锛?*/
    public CompoundTag saveMeta() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        tag.putInt("sx", sizeX);
        tag.putInt("sy", sizeY);
        tag.putInt("sz", sizeZ);
        tag.putInt("count", blockCount);
        tag.putString("nose", nose.getSerializedName());
        tag.putInt("pvW", PREVIEW_W);
        tag.putInt("pvH", PREVIEW_H);
        ensurePreview();
        tag.putByteArray("pvTop", previewTop);
        tag.putByteArray("pvSide", previewSide);
        tag.putByteArray("pvEnd", previewEnd != null ? previewEnd : new byte[PREVIEW_BYTES]);
        tag.putByteArray("pvBack", previewBack != null ? previewBack : new byte[PREVIEW_BYTES]);
        tag.putByteArray("pvTopRgb", previewTopRgb != null ? previewTopRgb : new byte[PREVIEW_RGB_BYTES]);
        tag.putByteArray("pvSideRgb", previewSideRgb != null ? previewSideRgb : new byte[PREVIEW_RGB_BYTES]);
        tag.putByteArray("pvEndRgb", previewEndRgb != null ? previewEndRgb : new byte[PREVIEW_RGB_BYTES]);
        tag.putByteArray("pvBackRgb", previewBackRgb != null ? previewBackRgb : new byte[PREVIEW_RGB_BYTES]);
        return tag;
    }

    public static AircraftBlueprint loadMeta(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) return null;
        UUID id = tag.hasUUID("id") ? tag.getUUID("id") : UUID.randomUUID();
        AircraftBlueprint bp = new AircraftBlueprint(id, tag.getString("name"));
        bp.sizeX = tag.getInt("sx");
        bp.sizeY = tag.getInt("sy");
        bp.sizeZ = tag.getInt("sz");
        bp.blockCount = tag.getInt("count");
        if (tag.contains("nose", Tag.TAG_STRING)) {
            net.minecraft.core.Direction d = net.minecraft.core.Direction.byName(tag.getString("nose"));
            if (d != null && d.getAxis().isHorizontal()) bp.nose = d;
        }
        readPreview(bp, tag);
        return bp;
    }

    private static void readPreview(AircraftBlueprint bp, CompoundTag tag) {
        bp.previewTop = new byte[PREVIEW_BYTES];
        bp.previewSide = new byte[PREVIEW_BYTES];
        bp.previewEnd = new byte[PREVIEW_BYTES];
        bp.previewBack = new byte[PREVIEW_BYTES];
        bp.previewTopRgb = new byte[PREVIEW_RGB_BYTES];
        bp.previewSideRgb = new byte[PREVIEW_RGB_BYTES];
        bp.previewEndRgb = new byte[PREVIEW_RGB_BYTES];
        bp.previewBackRgb = new byte[PREVIEW_RGB_BYTES];
        if (tag.contains("pvTop", Tag.TAG_BYTE_ARRAY)) {
            byte[] t = tag.getByteArray("pvTop");
            int w = tag.contains("pvW") ? tag.getInt("pvW") : PREVIEW_W;
            int h = tag.contains("pvH") ? tag.getInt("pvH") : PREVIEW_H;
            if (w == PREVIEW_W && h == PREVIEW_H && t.length == PREVIEW_BYTES) {
                bp.previewTop = t;
            }
        }
        if (tag.contains("pvSide", Tag.TAG_BYTE_ARRAY)) {
            byte[] s = tag.getByteArray("pvSide");
            if (s.length == PREVIEW_BYTES) bp.previewSide = s;
        }
        if (tag.contains("pvEnd", Tag.TAG_BYTE_ARRAY)) {
            byte[] e = tag.getByteArray("pvEnd");
            if (e.length == PREVIEW_BYTES) bp.previewEnd = e;
        }
        if (tag.contains("pvTopRgb", Tag.TAG_BYTE_ARRAY)) {
            byte[] t = tag.getByteArray("pvTopRgb");
            if (t.length == PREVIEW_RGB_BYTES) bp.previewTopRgb = t;
        }
        if (tag.contains("pvSideRgb", Tag.TAG_BYTE_ARRAY)) {
            byte[] s = tag.getByteArray("pvSideRgb");
            if (s.length == PREVIEW_RGB_BYTES) bp.previewSideRgb = s;
        }
        if (tag.contains("pvEndRgb", Tag.TAG_BYTE_ARRAY)) {
            byte[] e = tag.getByteArray("pvEndRgb");
            if (e.length == PREVIEW_RGB_BYTES) bp.previewEndRgb = e;
        }
        if (tag.contains("pvBack", Tag.TAG_BYTE_ARRAY)) {
            byte[] b = tag.getByteArray("pvBack");
            if (b.length == PREVIEW_BYTES) bp.previewBack = b;
        }
        if (tag.contains("pvBackRgb", Tag.TAG_BYTE_ARRAY)) {
            byte[] b = tag.getByteArray("pvBackRgb");
            if (b.length == PREVIEW_RGB_BYTES) bp.previewBackRgb = b;
        }
    }

    /** Rebuild whenever full block list is present. */
    public void ensurePreview() {
        if (!blocks.isEmpty()) {
            rebuildPreview();
            return;
        }
        if (previewTop == null || previewTop.length != PREVIEW_BYTES) previewTop = new byte[PREVIEW_BYTES];
        if (previewSide == null || previewSide.length != PREVIEW_BYTES) previewSide = new byte[PREVIEW_BYTES];
        if (previewEnd == null || previewEnd.length != PREVIEW_BYTES) previewEnd = new byte[PREVIEW_BYTES];
        if (previewBack == null || previewBack.length != PREVIEW_BYTES) previewBack = new byte[PREVIEW_BYTES];
        if (previewTopRgb == null || previewTopRgb.length != PREVIEW_RGB_BYTES) previewTopRgb = new byte[PREVIEW_RGB_BYTES];
        if (previewSideRgb == null || previewSideRgb.length != PREVIEW_RGB_BYTES) previewSideRgb = new byte[PREVIEW_RGB_BYTES];
        if (previewEndRgb == null || previewEndRgb.length != PREVIEW_RGB_BYTES) previewEndRgb = new byte[PREVIEW_RGB_BYTES];
        if (previewBackRgb == null || previewBackRgb.length != PREVIEW_RGB_BYTES) previewBackRgb = new byte[PREVIEW_RGB_BYTES];
        if (previewTopElev == null || previewTopElev.length != PREVIEW_MAP_BYTES) previewTopElev = new byte[PREVIEW_MAP_BYTES];
        if (previewSideElev == null || previewSideElev.length != PREVIEW_MAP_BYTES) previewSideElev = new byte[PREVIEW_MAP_BYTES];
        if (previewTopLayer == null || previewTopLayer.length != PREVIEW_MAP_BYTES) previewTopLayer = new byte[PREVIEW_MAP_BYTES];
        if (previewSideLayer == null || previewSideLayer.length != PREVIEW_MAP_BYTES) previewSideLayer = new byte[PREVIEW_MAP_BYTES];
        if (previewTopGunId == null || previewTopGunId.length != PREVIEW_MAP_BYTES) previewTopGunId = new byte[PREVIEW_MAP_BYTES];
    }

    private static boolean isBlank(byte[] bits) {
        if (bits == null) return true;
        for (byte b : bits) if (b != 0) return false;
        return true;
    }

    private static boolean isBlankRgb(byte[] rgb) {
        if (rgb == null) return true;
        for (byte b : rgb) if (b != 0) return false;
        return true;
    }

    public static void setBit(byte[] bits, int col, int row, int gw) {
        if (col < 0 || row < 0 || col >= gw) return;
        int i = row * gw + col;
        if (i < 0 || (i >> 3) >= bits.length) return;
        bits[i >> 3] |= (byte) (1 << (i & 7));
    }

    public static boolean getBit(byte[] bits, int col, int row, int gw) {
        if (bits == null || bits.length == 0) return false;
        if (col < 0 || row < 0 || col >= gw) return false;
        int i = row * gw + col;
        if (i < 0 || i >= bits.length * 8) return false;
        return (bits[i >> 3] & (1 << (i & 7))) != 0;
    }

    /** 鎵撳寘 ARGB 鈫?RGB565锛涘叏閫忔槑鍐欐垚 0锛涚函榛戝啓鎴?1 浠ュ厤涓庣┖娣锋穯 */
    public static byte[] packRgb565(int[] argb) {
        byte[] out = new byte[PREVIEW_RGB_BYTES];
        if (argb == null) return out;
        int n = Math.min(PREVIEW_BITS, argb.length);
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            if ((c >>> 24) == 0) continue;
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            int v = ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3);
            if (v == 0) v = 1;
            out[i * 2] = (byte) (v >> 8);
            out[i * 2 + 1] = (byte) v;
        }
        return out;
    }

    public static int[] unpackRgb565(byte[] rgb) {
        int[] out = new int[PREVIEW_BITS];
        if (rgb == null || rgb.length < PREVIEW_RGB_BYTES) return out;
        for (int i = 0; i < PREVIEW_BITS; i++) {
            int v = ((rgb[i * 2] & 0xFF) << 8) | (rgb[i * 2 + 1] & 0xFF);
            if (v == 0) continue;
            int r = ((v >> 11) & 31) * 255 / 31;
            int g = ((v >> 5) & 63) * 255 / 63;
            int b = (v & 31) * 255 / 31;
            out[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        return out;
    }

    public static int peekRgb565(byte[] rgb, int col, int row) {
        if (rgb == null || rgb.length < PREVIEW_RGB_BYTES) return 0;
        if (col < 0 || row < 0 || col >= PREVIEW_W || row >= PREVIEW_H) return 0;
        int i = row * PREVIEW_W + col;
        int v = ((rgb[i * 2] & 0xFF) << 8) | (rgb[i * 2 + 1] & 0xFF);
        if (v == 0) return 0;
        int r = ((v >> 11) & 31) * 255 / 31;
        int g = ((v >> 5) & 63) * 255 / 63;
        int b = (v & 31) * 255 / 31;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * Nose-aligned +X orthographic top/side/front/back with functional tint,
     * elevation maps (click highlight) and layer maps (structure/power/weapon/func).
     */
    public void rebuildPreview() {
        previewTop = new byte[PREVIEW_BYTES];
        previewSide = new byte[PREVIEW_BYTES];
        previewEnd = new byte[PREVIEW_BYTES];
        previewBack = new byte[PREVIEW_BYTES];
        previewTopRgb = new byte[PREVIEW_RGB_BYTES];
        previewSideRgb = new byte[PREVIEW_RGB_BYTES];
        previewEndRgb = new byte[PREVIEW_RGB_BYTES];
        previewBackRgb = new byte[PREVIEW_RGB_BYTES];
        previewTopElev = new byte[PREVIEW_MAP_BYTES];
        previewSideElev = new byte[PREVIEW_MAP_BYTES];
        previewTopLayer = new byte[PREVIEW_MAP_BYTES];
        previewSideLayer = new byte[PREVIEW_MAP_BYTES];
        previewTopGunId = new byte[PREVIEW_MAP_BYTES];
        Arrays.fill(previewTopElev, (byte) 0xFF);
        Arrays.fill(previewSideElev, (byte) 0xFF);
        if (blocks.isEmpty()) return;

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        int solid = 0;
        int[] xs = new int[blocks.size()];
        int[] ys = new int[blocks.size()];
        int[] zs = new int[blocks.size()];
        int[] colors = new int[blocks.size()];
        byte[] layers = new byte[blocks.size()];
        BlueprintShipClassify.Kind[] kinds = new BlueprintShipClassify.Kind[blocks.size()];
        boolean[] gunBarrel = new boolean[blocks.size()];
        boolean[] gunMount = new boolean[blocks.size()];
        boolean[] turretArmor = new boolean[blocks.size()];
        boolean[] thinRoof = new boolean[blocks.size()];
        int n = 0;
        for (BlockEntry e : blocks) {
            if (e.state() == null || e.state().isAir()) continue;
            int[] o = orientNoseToPlusX(e.x(), e.y(), e.z(), nose);
            xs[n] = o[0];
            ys[n] = o[1];
            zs[n] = o[2];
            BlueprintShipClassify.Classified cl = BlueprintShipClassify.classify(e.state());
            String previewMat = null;
            if (e.beTag() != null && e.beTag().contains("previewMaterial", Tag.TAG_STRING)) {
                previewMat = e.beTag().getString("previewMaterial");
            }
            if ((previewMat == null || previewMat.isEmpty()) && e.beTag() != null) {
                var mats = CopycatMaterialNbt.parse(e.beTag());
                var primary = CopycatMaterialNbt.primaryOf(mats);
                if (primary != null && !primary.isAir()) {
                    var mid = BuiltInRegistries.BLOCK.getKey(primary.getBlock());
                    if (mid != null) previewMat = mid.toString();
                }
            }
            int base = blockPreviewColor(e.state(), previewMat);
            colors[n] = base;
            kinds[n] = cl.kind();
            layers[n] = BlueprintShipClassify.previewLayerId(cl);
            gunBarrel[n] = BlueprintShipClassify.isGunBarrelBlock(e.state());
            gunMount[n] = !BlueprintShipClassify.isGunTubeBlock(e.state())
                    && BlueprintShipClassify.isGunMountBlock(e.state());
            thinRoof[n] = BlueprintShipClassify.isThinRoofBlock(e.state());
            // 实心炮塔装甲：不含薄顶盖 / 甲板暖色（薄顶会糊切角；橙板是甲板不能洪水）
            boolean deckWarm = BlueprintShipClassify.isDeckWarmBlock(e.state())
                    || (previewMat != null && BlueprintShipClassify.isDeckWarmPath(
                    previewMat.contains(":") ? previewMat.substring(previewMat.indexOf(':') + 1) : previewMat));
            turretArmor[n] = !deckWarm && BlueprintShipClassify.isTurretArmorBlock(e.state()) && !thinRoof[n];
            String path = BuiltInRegistries.BLOCK.getKey(e.state().getBlock()).getPath().toLowerCase(java.util.Locale.ROOT);
            if (!turretArmor[n] && !deckWarm && !thinRoof[n] && path.contains("stair")) {
                turretArmor[n] = true;
            }
            minX = Math.min(minX, o[0]);
            maxX = Math.max(maxX, o[0]);
            minY = Math.min(minY, o[1]);
            maxY = Math.max(maxY, o[1]);
            minZ = Math.min(minZ, o[2]);
            maxZ = Math.max(maxZ, o[2]);
            n++;
            solid++;
        }
        if (solid == 0) return;

        // 只沿炮管洪水填 ID（1..253）；254=炮塔装甲 255=底座
        int[] gunOf = assignGunIds(xs, ys, zs, gunBarrel, gunBarrel, n);
        int[] turretOf = assignTurretIds(xs, ys, zs, gunMount, gunBarrel, turretArmor, thinRoof, n);
        int spanX = Math.max(1, maxX - minX + 1);
        int spanY = Math.max(1, maxY - minY + 1);
        int spanZ = Math.max(1, maxZ - minZ + 1);

        // 俯视：整数格（每方块 cell×cell 像素）——炮管等宽、1 格空隙不丢
        int topCell = Math.max(1, Math.min(PREVIEW_W / spanX, PREVIEW_H / spanZ));
        int topUsedW = spanX * topCell;
        int topUsedH = spanZ * topCell;
        int topOffC = Math.max(0, (PREVIEW_W - topUsedW) / 2);
        int topOffR = Math.max(0, (PREVIEW_H - topUsedH) / 2);
        // 侧视/端视仍用浮点铺满
        double scale = Math.min(PREVIEW_W / (double) spanX, PREVIEW_H / (double) Math.max(spanY, spanZ));
        int sideOffC = (int) Math.floor((PREVIEW_W - spanX * scale) * 0.5);
        int sideOffR = (int) Math.floor((PREVIEW_H - spanY * scale) * 0.5);
        int endOffC = (int) Math.floor((PREVIEW_W - spanZ * scale) * 0.5);
        int endOffR = (int) Math.floor((PREVIEW_H - spanY * scale) * 0.5);

        int[] topY = new int[PREVIEW_BITS];
        int[] sideZ = new int[PREVIEW_BITS];
        int[] endX = new int[PREVIEW_BITS];
        int[] backX = new int[PREVIEW_BITS];
        int[] topArgb = new int[PREVIEW_BITS];
        int[] sideArgb = new int[PREVIEW_BITS];
        int[] endArgb = new int[PREVIEW_BITS];
        int[] backArgb = new int[PREVIEW_BITS];
        boolean[] topThin = new boolean[PREVIEW_BITS];
        Arrays.fill(topY, Integer.MIN_VALUE);
        Arrays.fill(sideZ, Integer.MIN_VALUE);
        Arrays.fill(endX, Integer.MIN_VALUE);
        Arrays.fill(backX, Integer.MAX_VALUE);

        // 俯视两遍：①船体/炮塔（薄顶不盖切角）②炮管黄铜
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                boolean barrel = gunBarrel[i];
                if (pass == 0 && barrel) continue;
                if (pass == 1 && !barrel) continue;

                int lx = xs[i] - minX;
                int ly = ys[i] - minY;
                int lz = zs[i] - minZ;
                int base = colors[i];
                byte layer = layers[i];
                byte elev = (byte) Math.min(254, Math.max(0, ly * 254 / Math.max(1, spanY - 1)));
                int gunId = gunOf[i];
                boolean thin = thinRoof[i];
                boolean mount = gunMount[i];
                boolean armor = turretOf[i] > 0; // 洪水已排除薄顶

                int c0 = topOffC + lx * topCell;
                int c1 = c0 + topCell;
                int r0 = topOffR + lz * topCell;
                int r1 = r0 + topCell;
                if (c0 >= PREVIEW_W || r0 >= PREVIEW_H || c1 <= 0 || r1 <= 0) continue;
                c0 = Math.max(0, c0);
                c1 = Math.min(PREVIEW_W, c1);
                r0 = Math.max(0, r0);
                r1 = Math.min(PREVIEW_H, r1);
                if (c1 <= c0 || r1 <= r0) continue;

                float yShade = 0.88f + 0.12f * (ly / (float) Math.max(1, spanY));
                int topBase = base;
                if (barrel && gunId > 0) {
                    topBase = BlueprintShipClassify.blendTint(base, 0xFFE8C050, 0.92f);
                    yShade = Math.min(1.05f, yShade + 0.06f);
                } else if (armor) {
                    // 炮塔近白浅灰：对照 VS 木甲板上的浅灰炮塔房
                    topBase = 0xFFE4EAF0;
                    yShade = Math.min(1.04f, yShade + 0.04f);
                }
                int topCol = applyShade(topBase, yShade);
                for (int c = c0; c < c1; c++) {
                    for (int r = r0; r < r1; r++) {
                        int idx = r * PREVIEW_W + c;
                        int curY = topY[idx];
                        int curGun = previewTopGunId[idx] & 0xFF;
                        boolean curThin = topThin[idx];
                        boolean win;
                        if (pass == 1) {
                            win = ys[i] >= curY || curGun == 0 || curGun == 255 || curGun == 254;
                            if (curGun > 0 && curGun < 254 && ys[i] < curY) win = false;
                        } else if (ys[i] > curY) {
                            // 薄顶盖不压过紧挨着的实心装甲（保留切角外形）
                            win = !(thin && !curThin && ys[i] <= curY + 2);
                        } else if (ys[i] < curY) {
                            // 实心装甲可顶替上方 1~2 格薄顶
                            win = !thin && curThin && ys[i] >= curY - 2;
                        } else {
                            win = !thin && curThin;
                        }
                        if (win) {
                            topY[idx] = ys[i];
                            topArgb[idx] = topCol;
                            topThin[idx] = thin;
                            previewTopElev[idx] = elev;
                            previewTopLayer[idx] = layer;
                            if (barrel && gunId > 0) {
                                previewTopGunId[idx] = (byte) (Math.min(253, gunId) & 0xFF);
                            } else if (mount) {
                                previewTopGunId[idx] = (byte) 0xFF;
                            } else if (armor) {
                                previewTopGunId[idx] = (byte) 254;
                            } else {
                                previewTopGunId[idx] = 0;
                            }
                            setBit(previewTop, c, r, PREVIEW_W);
                        }
                    }
                }
            }
        }

        // ③强制炮塔俯视脚印（对照 offline y+1）：实心装甲压过薄顶盖，否则炮塔被 copycat 盖住只剩炮管
        final int turretForce = 0xFFE4EAF0;
        for (int i = 0; i < n; i++) {
            if (turretOf[i] <= 0 || thinRoof[i] || gunBarrel[i]) continue;
            int lx = xs[i] - minX;
            int ly = ys[i] - minY;
            int lz = zs[i] - minZ;
            int c0 = topOffC + lx * topCell;
            int c1 = c0 + topCell;
            int r0 = topOffR + lz * topCell;
            int r1 = r0 + topCell;
            if (c0 >= PREVIEW_W || r0 >= PREVIEW_H || c1 <= 0 || r1 <= 0) continue;
            c0 = Math.max(0, c0);
            c1 = Math.min(PREVIEW_W, c1);
            r0 = Math.max(0, r0);
            r1 = Math.min(PREVIEW_H, r1);
            if (c1 <= c0 || r1 <= r0) continue;
            float yShade = 0.92f + 0.08f * (ly / (float) Math.max(1, spanY));
            int topCol = applyShade(turretForce, yShade);
            byte elev = (byte) Math.min(254, Math.max(0, ly * 254 / Math.max(1, spanY - 1)));
            for (int c = c0; c < c1; c++) {
                for (int r = r0; r < r1; r++) {
                    int idx = r * PREVIEW_W + c;
                    int curGun = previewTopGunId[idx] & 0xFF;
                    if (curGun > 0 && curGun < 254) continue; // 保留炮管
                    topY[idx] = Math.max(topY[idx], ys[i] + 1);
                    topArgb[idx] = topCol;
                    topThin[idx] = false;
                    previewTopElev[idx] = elev;
                    previewTopGunId[idx] = (byte) 254;
                    setBit(previewTop, c, r, PREVIEW_W);
                }
            }
        }

        for (int i = 0; i < n; i++) {
            int lx = xs[i] - minX;
            int ly = ys[i] - minY;
            int lz = zs[i] - minZ;
            int base = colors[i];
            byte layer = layers[i];
            byte elev = (byte) Math.min(254, Math.max(0, ly * 254 / Math.max(1, spanY - 1)));

            // side XY
            int sc0 = projectLo(sideOffC, lx, scale, PREVIEW_W);
            int sc1 = projectHi(sideOffC, lx + 1, scale, PREVIEW_W, sc0);
            int sr0 = projectLo(sideOffR, spanY - (ly + 1), scale, PREVIEW_H);
            int sr1 = projectHi(sideOffR, spanY - ly, scale, PREVIEW_H, sr0);
            float zShade = 0.58f + 0.42f * (lz / (float) spanZ);
            int sideCol = applyShade(base, zShade);
            for (int c = sc0; c < sc1; c++) {
                for (int r = sr0; r < sr1; r++) {
                    int idx = r * PREVIEW_W + c;
                    if (zs[i] >= sideZ[idx]) {
                        sideZ[idx] = zs[i];
                        sideArgb[idx] = sideCol;
                        previewSideElev[idx] = elev;
                        previewSideLayer[idx] = layer;
                        setBit(previewSide, c, r, PREVIEW_W);
                    }
                }
            }

            // front ZY (+X)
            int ec0 = projectLo(endOffC, lz, scale, PREVIEW_W);
            int ec1 = projectHi(endOffC, lz + 1, scale, PREVIEW_W, ec0);
            int er0 = projectLo(endOffR, spanY - (ly + 1), scale, PREVIEW_H);
            int er1 = projectHi(endOffR, spanY - ly, scale, PREVIEW_H, er0);
            float xShade = 0.58f + 0.42f * (lx / (float) spanX);
            int endCol = applyShade(base, xShade);
            for (int c = ec0; c < ec1; c++) {
                for (int r = er0; r < er1; r++) {
                    int idx = r * PREVIEW_W + c;
                    if (xs[i] >= endX[idx]) {
                        endX[idx] = xs[i];
                        endArgb[idx] = endCol;
                        setBit(previewEnd, c, r, PREVIEW_W);
                    }
                }
            }

            // back ZY (-X)
            int bc0 = projectLo(endOffC, spanZ - (lz + 1), scale, PREVIEW_W);
            int bc1 = projectHi(endOffC, spanZ - lz, scale, PREVIEW_W, bc0);
            float backShade = 0.58f + 0.42f * ((spanX - 1 - lx) / (float) spanX);
            int backCol = applyShade(base, backShade);
            for (int c = bc0; c < bc1; c++) {
                for (int r = er0; r < er1; r++) {
                    int idx = r * PREVIEW_W + c;
                    if (xs[i] <= backX[idx]) {
                        backX[idx] = xs[i];
                        backArgb[idx] = backCol;
                        setBit(previewBack, c, r, PREVIEW_W);
                    }
                }
            }
        }

        // 透视穿层：船舵/动力/火控/危重配重写图层标记（不改船体 RGB，便于开关）
        for (int i = 0; i < n; i++) {
            if (!BlueprintShipClassify.isSparseMarker(kinds[i])) continue;
            int lx = xs[i] - minX;
            int ly = ys[i] - minY;
            int lz = zs[i] - minZ;
            byte layer = layers[i];
            byte elev = (byte) Math.min(254, Math.max(0, ly * 254 / Math.max(1, spanY - 1)));

            int c0 = Math.max(0, topOffC + lx * topCell);
            int c1 = Math.min(PREVIEW_W, topOffC + (lx + 1) * topCell);
            int r0 = Math.max(0, topOffR + lz * topCell);
            int r1 = Math.min(PREVIEW_H, topOffR + (lz + 1) * topCell);
            // expand 1px so single-block helm is easier to spot
            c0 = Math.max(0, c0 - 1);
            c1 = Math.min(PREVIEW_W, c1 + 1);
            r0 = Math.max(0, r0 - 1);
            r1 = Math.min(PREVIEW_H, r1 + 1);
            for (int c = c0; c < c1; c++) {
                for (int r = r0; r < r1; r++) {
                    int idx = r * PREVIEW_W + c;
                    previewTopElev[idx] = elev;
                    if ((layer & BlueprintShipClassify.WEAKNESS_FLAG) != 0) {
                        previewTopLayer[idx] = (byte) ((previewTopLayer[idx] & 0xFF)
                                | BlueprintShipClassify.WEAKNESS_FLAG);
                    } else {
                        previewTopLayer[idx] = layer;
                    }
                    setBit(previewTop, c, r, PREVIEW_W);
                }
            }

            int sc0 = projectLo(sideOffC, lx, scale, PREVIEW_W);
            int sc1 = projectHi(sideOffC, lx + 1, scale, PREVIEW_W, sc0);
            int sr0 = projectLo(sideOffR, spanY - (ly + 1), scale, PREVIEW_H);
            int sr1 = projectHi(sideOffR, spanY - ly, scale, PREVIEW_H, sr0);
            sc0 = Math.max(0, sc0 - 1);
            sc1 = Math.min(PREVIEW_W, sc1 + 1);
            sr0 = Math.max(0, sr0 - 1);
            sr1 = Math.min(PREVIEW_H, sr1 + 1);
            for (int c = sc0; c < sc1; c++) {
                for (int r = sr0; r < sr1; r++) {
                    int idx = r * PREVIEW_W + c;
                    previewSideElev[idx] = elev;
                    if ((layer & BlueprintShipClassify.WEAKNESS_FLAG) != 0) {
                        previewSideLayer[idx] = (byte) ((previewSideLayer[idx] & 0xFF)
                                | BlueprintShipClassify.WEAKNESS_FLAG);
                    } else {
                        previewSideLayer[idx] = layer;
                    }
                    setBit(previewSide, c, r, PREVIEW_W);
                }
            }
        }

        previewTopRgb = packRgb565(topArgb);
        previewSideRgb = packRgb565(sideArgb);
        previewEndRgb = packRgb565(endArgb);
        previewBackRgb = packRgb565(backArgb);
    }

    /**
     * 真剖面：只取刀口平面上的体素投影（能看到舱壁/空舱，不是高度挤出）。
     * axis: 0纵剖定Z→XY；1横剖定X→ZY；2水平定Y→XZ。
     * pos: 0..254 表示俯视预览像素刀口（与红线同一套），再投影到体素。
     * @return [0]=RGB565, [1]=layer map；失败则空数组
     */
    public byte[][] renderTrueSection(int axis, int pos) {
        byte[] rgb = new byte[PREVIEW_RGB_BYTES];
        byte[] layerOut = new byte[PREVIEW_MAP_BYTES];
        if (blocks.isEmpty()) return new byte[][]{rgb, layerOut};

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        int[] xs = new int[blocks.size()];
        int[] ys = new int[blocks.size()];
        int[] zs = new int[blocks.size()];
        int[] colors = new int[blocks.size()];
        byte[] layers = new byte[blocks.size()];
        int n = 0;
        for (BlockEntry e : blocks) {
            if (e.state() == null || e.state().isAir()) continue;
            int[] o = orientNoseToPlusX(e.x(), e.y(), e.z(), nose);
            xs[n] = o[0];
            ys[n] = o[1];
            zs[n] = o[2];
            BlueprintShipClassify.Classified cl = BlueprintShipClassify.classify(e.state());
            colors[n] = blockPreviewColor(e.state());
            layers[n] = BlueprintShipClassify.previewLayerId(cl);
            minX = Math.min(minX, o[0]);
            maxX = Math.max(maxX, o[0]);
            minY = Math.min(minY, o[1]);
            maxY = Math.max(maxY, o[1]);
            minZ = Math.min(minZ, o[2]);
            maxZ = Math.max(maxZ, o[2]);
            n++;
        }
        if (n == 0) return new byte[][]{rgb, layerOut};

        int spanX = Math.max(1, maxX - minX + 1);
        int spanY = Math.max(1, maxY - minY + 1);
        int spanZ = Math.max(1, maxZ - minZ + 1);
        pos = Math.max(0, Math.min(254, pos));
        axis = axis & 3;

        // 刀口与俯视预览共用投影，避免「红线」和剖面错位
        double topScale = Math.min(PREVIEW_W / (double) spanX, PREVIEW_H / (double) Math.max(spanY, spanZ));
        int topOffC = (int) Math.floor((PREVIEW_W - spanX * topScale) * 0.5);
        int topOffR = (int) Math.floor((PREVIEW_H - spanZ * topScale) * 0.5);
        int cutPix = axis == 1
                ? pos * (PREVIEW_W - 1) / 254
                : (axis == 0 ? pos * (PREVIEW_H - 1) / 254 : -1);
        int cutY = axis == 2 ? minY + pos * (spanY - 1) / 254 : 0;

        // 剖面图自身的投影（侧/端/俯）
        double scale = Math.min(PREVIEW_W / (double) (axis == 2 ? spanX : (axis == 0 ? spanX : spanZ)),
                PREVIEW_H / (double) (axis == 2 ? spanZ : spanY));
        int offC, offR, spanV;
        if (axis == 0) { // XY like side
            spanV = spanY;
            offC = (int) Math.floor((PREVIEW_W - spanX * scale) * 0.5);
            offR = (int) Math.floor((PREVIEW_H - spanY * scale) * 0.5);
        } else if (axis == 1) { // ZY like end
            spanV = spanY;
            offC = (int) Math.floor((PREVIEW_W - spanZ * scale) * 0.5);
            offR = (int) Math.floor((PREVIEW_H - spanY * scale) * 0.5);
        } else { // XZ like top
            spanV = spanZ;
            offC = (int) Math.floor((PREVIEW_W - spanX * scale) * 0.5);
            offR = (int) Math.floor((PREVIEW_H - spanZ * scale) * 0.5);
        }

        int[] argb = new int[PREVIEW_BITS];
        int[] depth = new int[PREVIEW_BITS];
        Arrays.fill(depth, Integer.MAX_VALUE);

        for (int i = 0; i < n; i++) {
            int lx = xs[i] - minX;
            int ly = ys[i] - minY;
            int lz = zs[i] - minZ;

            int dist;
            if (axis == 2) {
                dist = Math.abs(ys[i] - cutY);
                if (dist > 1) continue;
            } else {
                // 俯视像素落在刀口线上的块才进剖面（与红线一致）
                int tc0 = projectLo(topOffC, lx, topScale, PREVIEW_W);
                int tc1 = projectHi(topOffC, lx + 1, topScale, PREVIEW_W, tc0);
                int tr0 = projectLo(topOffR, lz, topScale, PREVIEW_H);
                int tr1 = projectHi(topOffR, lz + 1, topScale, PREVIEW_H, tr0);
                boolean hit;
                if (axis == 0) {
                    hit = cutPix >= tr0 - 1 && cutPix < tr1 + 1;
                    dist = Math.min(Math.abs(cutPix - tr0), Math.abs(cutPix - (tr1 - 1)));
                    if (cutPix >= tr0 && cutPix < tr1) dist = 0;
                } else {
                    hit = cutPix >= tc0 - 1 && cutPix < tc1 + 1;
                    dist = Math.min(Math.abs(cutPix - tc0), Math.abs(cutPix - (tc1 - 1)));
                    if (cutPix >= tc0 && cutPix < tc1) dist = 0;
                }
                if (!hit) continue;
            }

            int u, vv;
            if (axis == 0) {
                u = lx;
                vv = ly;
            } else if (axis == 1) {
                u = lz;
                vv = ly;
            } else {
                u = lx;
                vv = lz;
            }

            int c0 = projectLo(offC, u, scale, PREVIEW_W);
            int c1 = projectHi(offC, u + 1, scale, PREVIEW_W, c0);
            int r0, r1;
            if (axis == 2) {
                r0 = projectLo(offR, vv, scale, PREVIEW_H);
                r1 = projectHi(offR, vv + 1, scale, PREVIEW_H, r0);
            } else {
                r0 = projectLo(offR, spanV - (vv + 1), scale, PREVIEW_H);
                r1 = projectHi(offR, spanV - vv, scale, PREVIEW_H, r0);
            }

            float shade = 0.62f + 0.38f * (1f - Math.min(1f, dist / 2f));
            if (layers[i] != 0) shade = Math.min(1.2f, shade + 0.12f);
            int col = applyShade(colors[i], shade);
            byte lay = layers[i];

            for (int c = c0; c < c1; c++) {
                for (int r = r0; r < r1; r++) {
                    int idx = r * PREVIEW_W + c;
                    if (dist <= depth[idx]) {
                        depth[idx] = dist;
                        argb[idx] = col;
                        layerOut[idx] = lay;
                    }
                }
            }
        }

        return new byte[][]{packRgb565(argb), layerOut};
    }

    /**
     * 从炮闩/炮尾种子出发，6-连通洪水填充管体方块 → 每门炮一个 ID。
     * 底座/偏航不参与连通，并排三根炮会得到 3 个 ID。
     */
    private static int[] assignGunIds(int[] xs, int[] ys, int[] zs,
                                      boolean[] tube, boolean[] seed, int n) {
        int[] gunOf = new int[n];
        java.util.HashMap<Long, Integer> at = new java.util.HashMap<>(Math.max(16, n * 2));
        for (int i = 0; i < n; i++) {
            if (!tube[i]) continue;
            at.put(packPos(xs[i], ys[i], zs[i]), i);
        }
        int next = 1;
        int[] stack = new int[Math.max(8, n)];
        for (int s = 0; s < n; s++) {
            if (!seed[s] || !tube[s] || gunOf[s] != 0) continue;
            if (next > 253) break;
            int gid = next++;
            int top = 0;
            stack[top++] = s;
            gunOf[s] = gid;
            while (top > 0) {
                int i = stack[--top];
                int x = xs[i], y = ys[i], z = zs[i];
                for (int f = 0; f < 6; f++) {
                    int nx = x + (f == 0 ? 1 : f == 1 ? -1 : 0);
                    int ny = y + (f == 2 ? 1 : f == 3 ? -1 : 0);
                    int nz = z + (f == 4 ? 1 : f == 5 ? -1 : 0);
                    Integer j = at.get(packPos(nx, ny, nz));
                    if (j == null || gunOf[j] != 0 || !tube[j]) continue;
                    gunOf[j] = gid;
                    stack[top++] = j;
                }
            }
        }
        // 无炮闩的孤立管体：各自连通域
        for (int s = 0; s < n; s++) {
            if (!tube[s] || gunOf[s] != 0) continue;
            if (next > 253) break;
            int gid = next++;
            int top = 0;
            stack[top++] = s;
            gunOf[s] = gid;
            while (top > 0) {
                int i = stack[--top];
                int x = xs[i], y = ys[i], z = zs[i];
                for (int f = 0; f < 6; f++) {
                    int nx = x + (f == 0 ? 1 : f == 1 ? -1 : 0);
                    int ny = y + (f == 2 ? 1 : f == 3 ? -1 : 0);
                    int nz = z + (f == 4 ? 1 : f == 5 ? -1 : 0);
                    Integer j = at.get(packPos(nx, ny, nz));
                    if (j == null || gunOf[j] != 0 || !tube[j]) continue;
                    gunOf[j] = gid;
                    stack[top++] = j;
                }
            }
        }
        return gunOf;
    }

    /**
     * 炮塔装甲洪水：从 cannon_mount 簇出发，只走实心装甲/楼梯（不含薄 copycat 顶盖）。
     * 避免薄顶把外形糊成长方形；距离限制防 locometal 甲板吞船。
     */
    private static int[] assignTurretIds(int[] xs, int[] ys, int[] zs,
                                         boolean[] mount, boolean[] barrel,
                                         boolean[] armor, boolean[] thin, int n) {
        int[] tid = new int[n];
        java.util.ArrayList<Integer> mounts = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (mount[i]) mounts.add(i);
        }
        if (mounts.isEmpty()) return tid;

        java.util.HashMap<Long, Integer> at = new java.util.HashMap<>(Math.max(16, n * 2));
        for (int i = 0; i < n; i++) {
            if (barrel[i] || thin[i]) continue;
            if (mount[i] || armor[i]) {
                at.put(packPos(xs[i], ys[i], zs[i]), i);
            }
        }

        // 合并邻近炮座（双联共用一座炮塔外形）
        java.util.ArrayList<java.util.ArrayList<Integer>> clusters = new java.util.ArrayList<>();
        boolean[] used = new boolean[n];
        int[] stack = new int[Math.max(8, n)];
        for (int s : mounts) {
            if (used[s]) continue;
            java.util.ArrayList<Integer> cl = new java.util.ArrayList<>();
            int top = 0;
            stack[top++] = s;
            used[s] = true;
            while (top > 0) {
                int i = stack[--top];
                cl.add(i);
                for (int j : mounts) {
                    if (used[j]) continue;
                    int reach = Math.max(Math.abs(xs[i] - xs[j]),
                            Math.max(Math.abs(ys[i] - ys[j]), Math.abs(zs[i] - zs[j])));
                    if (reach <= 2) {
                        used[j] = true;
                        stack[top++] = j;
                    }
                }
            }
            clusters.add(cl);
        }

        final int MAX_REACH = 6;
        int next = 1;
        for (java.util.ArrayList<Integer> cl : clusters) {
            if (next > 200) break;
            int id = next++;
            int sx = 0, sy = 0, sz = 0;
            for (int i : cl) {
                sx += xs[i];
                sy += ys[i];
                sz += zs[i];
                tid[i] = id;
            }
            sx /= cl.size();
            sy /= cl.size();
            sz /= cl.size();
            int top = 0;
            for (int i : cl) stack[top++] = i;
            int filled = cl.size();
            while (top > 0 && filled < 80) {
                int i = stack[--top];
                int x = xs[i], y = ys[i], z = zs[i];
                for (int f = 0; f < 6; f++) {
                    int nx = x + (f == 0 ? 1 : f == 1 ? -1 : 0);
                    int ny = y + (f == 2 ? 1 : f == 3 ? -1 : 0);
                    int nz = z + (f == 4 ? 1 : f == 5 ? -1 : 0);
                    int reach = Math.max(Math.abs(nx - sx), Math.max(Math.abs(ny - sy), Math.abs(nz - sz)));
                    if (reach > MAX_REACH) continue;
                    Integer j = at.get(packPos(nx, ny, nz));
                    if (j == null || tid[j] != 0) continue;
                    tid[j] = id;
                    stack[top++] = j;
                    filled++;
                }
            }
        }
        return tid;
    }

    private static long packPos(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFFFFF) << 22) | (long) (z & 0x3FFFFF);
    }

    private static int gunTint(int gunId, int baseTint) {
        // 邻炮强色差：琥珀 / 铜 / 钢蓝 / 锈红 轮换
        int[] palette = {
                0xFFE8A040, 0xFFD07038, 0xFFC88850, 0xFFB85828,
                0xFFE0B060, 0xFFA07040, 0xFFD49838, 0xFF8A6040
        };
        int pick = palette[Math.floorMod(gunId - 1, palette.length)];
        return BlueprintShipClassify.blendTint(baseTint == 0 ? pick : baseTint, pick, 0.65f);
    }

    /** 灏嗛蓟灏栨柟鍚戞棆鍒?+X锛堥瑙堝彸鏂癸級 */
    private static int[] orientNoseToPlusX(int x, int y, int z, net.minecraft.core.Direction nose) {
        return switch (nose == null ? net.minecraft.core.Direction.SOUTH : nose) {
            case EAST -> new int[]{x, y, z};
            case WEST -> new int[]{-x, y, -z};
            case SOUTH -> new int[]{z, y, -x};   // +Z 鈫?+X
            case NORTH -> new int[]{-z, y, x};  // -Z 鈫?+X
            default -> new int[]{x, y, z};
        };
    }

    private static int projectLo(int offset, int blockCoord, double scale, int limit) {
        int v = offset + (int) Math.floor(blockCoord * scale);
        return Math.max(0, Math.min(limit - 1, v));
    }

    private static int projectHi(int offset, int blockCoordExclusive, double scale, int limit, int lo) {
        int v = offset + (int) Math.ceil(blockCoordExclusive * scale);
        return Math.max(lo + 1, Math.min(limit, v));
    }

    private static int mapColorRgb(BlockState state) {
        try {
            MapColor mc = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (mc == null || mc == MapColor.NONE) return 0;
            return mc.col & 0xFFFFFF;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** MapColor + copycat 外观材质；橙色板材按甲板木色（对照 VS 俯视）。 */
    private static int blockPreviewColor(BlockState state) {
        return blockPreviewColor(state, null);
    }

    private static int blockPreviewColor(BlockState state, String previewMaterial) {
        int rgb = mapColorRgb(state);
        if (rgb == 0) rgb = 0x7A7A7A;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        int hash = id == null ? 0 : id.toString().hashCode();
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = clamp8(r + ((hash) & 7) - 3);
        g = clamp8(g + ((hash >> 3) & 7) - 3);
        b = clamp8(b + ((hash >> 6) & 7) - 3);

        String path = id == null ? "" : id.getPath().toLowerCase(java.util.Locale.ROOT);
        String matPath = "";
        if (previewMaterial != null && !previewMaterial.isEmpty()) {
            int colon = previewMaterial.indexOf(':');
            matPath = (colon >= 0 ? previewMaterial.substring(colon + 1) : previewMaterial)
                    .toLowerCase(java.util.Locale.ROOT);
        }
        String look = !matPath.isEmpty() ? matPath : path;

        // 甲板：强制木色（IE 橙板 MapColor 常是灰，对照 VS 俯视）
        MapColor mc = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        boolean mapWarm = mc == MapColor.WOOD || mc == MapColor.COLOR_ORANGE
                || mc == MapColor.TERRACOTTA_ORANGE || mc == MapColor.TERRACOTTA_BROWN
                || mc == MapColor.TERRACOTTA_YELLOW || mc == MapColor.PODZOL;
        if (mapWarm || BlueprintShipClassify.isDeckWarmPath(look) || BlueprintShipClassify.isDeckWarmPath(path)
                || isDeckWarm(look) || isDeckWarm(path)) {
            r = 214;
            g = 172;
            b = 108;
        } else if (isStoneGrayish(look, r, g, b) || isStoneGrayish(path, r, g, b)) {
            r = clamp8((int) (r * 0.35f + 185 * 0.65f));
            g = clamp8((int) (g * 0.35f + 190 * 0.65f));
            b = clamp8((int) (b * 0.35f + 198 * 0.65f));
        } else if (isWoodish(look, r, g, b) || isWoodish(path, r, g, b)) {
            r = clamp8((int) (r * 0.45f + 198 * 0.55f));
            g = clamp8((int) (g * 0.45f + 158 * 0.55f));
            b = clamp8((int) (b * 0.45f + 98 * 0.55f));
        } else {
            r = clamp8((int) (r * 1.06f));
            g = clamp8((int) (g * 1.04f));
            b = clamp8((int) (b * 1.02f));
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static boolean isDeckWarm(String path) {
        if (path == null || path.isEmpty()) return false;
        if (path.contains("sheetmetal_colored_orange") || (path.contains("sheetmetal") && path.contains("orange"))) {
            return true;
        }
        return path.contains("brown_") && path.contains("locometal");
    }

    private static boolean isWoodish(String path, int r, int g, int b) {
        if (path.contains("plank") || path.contains("log") || path.contains("wood")
                || path.contains("oak") || path.contains("spruce") || path.contains("birch")
                || path.contains("jungle") || path.contains("acacia") || path.contains("dark_oak")
                || path.contains("mangrove") || path.contains("cherry") || path.contains("bamboo")
                || path.contains("crimson") || path.contains("warped") || path.contains("stripped")) {
            return true;
        }
        return r > 90 && g > 60 && b < 90 && r >= g && g > b + 15;
    }

    private static boolean isStoneGrayish(String path, int r, int g, int b) {
        if (path.contains("locometal") || path.contains("riveted") || path.contains("boilershaft")
                || path.contains("sheetmetal") || path.contains("sheet_metal")) {
            return true;
        }
        if (path.contains("stone") || path.contains("andesite") || path.contains("diorite")
                || path.contains("granite") || path.contains("deepslate") || path.contains("basalt")
                || path.contains("cobble") || path.contains("brick") || path.contains("concrete")
                || path.contains("terracotta") || path.contains("iron") || path.contains("steel")
                || path.contains("sheet") || path.contains("copycat") || path.contains("cut_")) {
            if (path.contains("plank") || path.contains("log")) return false;
            return true;
        }
        int mx = Math.max(r, Math.max(g, b));
        int mn = Math.min(r, Math.min(g, b));
        return mx - mn < 28 && mx >= 70 && mx <= 180;
    }

    private static int applyShade(int argb, float shade) {
        int r = clamp8((int) (((argb >> 16) & 0xFF) * shade));
        int g = clamp8((int) (((argb >> 8) & 0xFF) * shade));
        int b = clamp8((int) ((argb & 0xFF) * shade));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int clamp8(int v) {
        return Math.max(0, Math.min(255, v));
    }

    public static BlockState safeState(ResourceLocation id) {
        var b = BuiltInRegistries.BLOCK.get(id);
        return b == null ? Blocks.STONE.defaultBlockState() : b.defaultBlockState();
    }
}
