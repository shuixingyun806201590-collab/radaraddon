package com.yourname.radaraddon.blueprint;

import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ControlCraft（vscontrolcraft）集成：
 * <ul>
 *   <li>{@code compact_flap} / wing_controller：Create 风格 contraption，入库只存实体 NBT、出库还原</li>
 *   <li>{@code servo} / joint / slider：附属 VS 船 + 约束，入库时一并捕获附属船体</li>
 *   <li>出库后走 ICopyableBlock remap + {@code PostMotorReadVModCompact} 重连</li>
 * </ul>
 */
public final class BlueprintControlCraft {

    private BlueprintControlCraft() {}

    /** 附属船体片段（相对主船世界 COM 的偏移 + 船坞方块） */
    public static final class CompanionPart {
        public long oldShipId;
        public double srcCx, srcCy, srcCz;
        public double worldRelX, worldRelY, worldRelZ;
        public int sizeX, sizeY, sizeZ;
        public final List<AircraftBlueprint.BlockEntry> blocks = new ArrayList<>();
        public final List<BlueprintShipEntities.EntityEntry> glue = new ArrayList<>();
        /** VMod 同款：已组装 Contraption 只存实体，不拆成方块 */
        public final List<BlueprintShipEntities.EntityEntry> assembled = new ArrayList<>();
        /** 入库时拆开过的机械轴承/活塞，相对方块原点。出库只重组这些。 */
        public final List<BlockPos> hullAssembleRel = new ArrayList<>();

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("sid", oldShipId);
            t.putDouble("cx", srcCx);
            t.putDouble("cy", srcCy);
            t.putDouble("cz", srcCz);
            t.putDouble("rx", worldRelX);
            t.putDouble("ry", worldRelY);
            t.putDouble("rz", worldRelZ);
            t.putInt("sx", sizeX);
            t.putInt("sy", sizeY);
            t.putInt("sz", sizeZ);
            ListTag list = new ListTag();
            for (AircraftBlueprint.BlockEntry e : blocks) {
                CompoundTag b = new CompoundTag();
                b.putInt("x", e.x());
                b.putInt("y", e.y());
                b.putInt("z", e.z());
                b.put("state", NbtUtils.writeBlockState(e.state()));
                if (e.beTag() != null && !e.beTag().isEmpty()) b.put("be", e.beTag());
                list.add(b);
            }
            t.put("blocks", list);
            if (!glue.isEmpty()) {
                t.put("glue", BlueprintShipEntities.saveList(glue));
            }
            if (!assembled.isEmpty()) {
                t.put("ents", BlueprintShipEntities.saveList(assembled));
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
                t.put("hullAsm", hull);
            }
            return t;
        }

        public static CompanionPart load(CompoundTag t) {
            if (t == null || t.isEmpty()) return null;
            CompanionPart p = new CompanionPart();
            p.oldShipId = t.getLong("sid");
            p.srcCx = t.getDouble("cx");
            p.srcCy = t.getDouble("cy");
            p.srcCz = t.getDouble("cz");
            p.worldRelX = t.getDouble("rx");
            p.worldRelY = t.getDouble("ry");
            p.worldRelZ = t.getDouble("rz");
            p.sizeX = t.getInt("sx");
            p.sizeY = t.getInt("sy");
            p.sizeZ = t.getInt("sz");
            ListTag list = t.getList("blocks", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag b = list.getCompound(i);
                BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), b.getCompound("state"));
                if (state == null || state.isAir()) continue;
                CompoundTag be = b.contains("be", Tag.TAG_COMPOUND) ? b.getCompound("be").copy() : null;
                p.blocks.add(new AircraftBlueprint.BlockEntry(b.getInt("x"), b.getInt("y"), b.getInt("z"), state, be));
            }
            if (p.sizeX <= 0 || p.sizeY <= 0 || p.sizeZ <= 0) {
                int maxX = 0, maxY = 0, maxZ = 0;
                for (AircraftBlueprint.BlockEntry e : p.blocks) {
                    maxX = Math.max(maxX, e.x() + 1);
                    maxY = Math.max(maxY, e.y() + 1);
                    maxZ = Math.max(maxZ, e.z() + 1);
                }
                p.sizeX = Math.max(1, maxX);
                p.sizeY = Math.max(1, maxY);
                p.sizeZ = Math.max(1, maxZ);
            }
            if (t.contains("hullAsm", Tag.TAG_LIST)) {
                ListTag hull = t.getList("hullAsm", Tag.TAG_COMPOUND);
                for (int i = 0; i < hull.size(); i++) {
                    CompoundTag h = hull.getCompound(i);
                    p.hullAssembleRel.add(new BlockPos(h.getInt("x"), h.getInt("y"), h.getInt("z")));
                }
            }
            if (t.contains("glue", Tag.TAG_LIST)) {
                p.glue.addAll(BlueprintShipEntities.loadList(t.getList("glue", Tag.TAG_COMPOUND)));
            }
            if (t.contains("ents", Tag.TAG_LIST)) {
                p.assembled.addAll(BlueprintShipEntities.loadList(t.getList("ents", Tag.TAG_COMPOUND)));
            }
            return p.blocks.isEmpty() ? null : p;
        }
    }

    public static boolean isControlCraftPresent() {
        try {
            Class.forName("com.verr1.controlcraft.content.blocks.ShipConnectorBlockEntity");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /** 控制学集成襟翼 / 襟翼轴承：组装后翼面只活在 Contraption 里，入库必须先拆回船体。 */
    public static boolean looksLikeControlCraftFlap(BlockEntity be) {
        return looksLikeHullContraption(be);
    }

    /**
     * 组装后会把方块收进 Contraption、出库实体对不上控制器就会消失的结构。
     * 不含 CBC/TAOV 炮塔（那些走实体快照）。不含 Clockwork 物理轴承（那是附属 VS 船）。
     */
    public static boolean looksLikeHullContraption(BlockEntity be) {
        if (be == null) return false;
        if (looksLikeCannonMount(be) || looksLikeShiptraptionController(be)) return false;
        String n = be.getClass().getName();
        return n.contains("CompactFlap")
                || n.contains("FlapBearing")
                || n.contains("KineticFlap")
                || n.contains("PropellerBearing")
                || n.contains("MechanicalBearing")
                || n.contains("WindmillBearing")
                || n.contains("ClockworkBearing")
                || n.contains("MechanicalPiston")
                || n.contains("PulleyBlockEntity")
                || n.contains("HosePulley")
                || n.contains("GantryCarriage")
                || n.contains("ElevatorPulley")
                || n.contains("PumpjackBearing")
                // PL-023：激活的炮塔座圈 / 装了炮的耳轴，入库前收起、放出后重新激活（isAssembled / disassemble / assemble）
                || n.contains("TurretRingBlockEntity")
                || n.contains("TurretTrunnionBlockEntity");
    }

    public static boolean looksLikeCannonMount(BlockEntity be) {
        if (be == null) return false;
        String n = be.getClass().getName();
        return n.contains("CannonMount")
                || n.contains("FixedCannonMount")
                || n.contains("CannonCompanion")
                || n.contains("AntennaBlockEntity")
                || n.contains("radar_antenna");
    }

    /** CBC / CBCMS / CBCAT 都坐在 CBC 炮座上（不含 yaw 接口/延长座/TAOV 天线）。入库要拆回船体再扫体素。 */
    public static boolean looksLikeCbcCannonMount(BlockEntity be) {
        if (be == null) return false;
        String n = be.getClass().getName();
        if (n.contains("CannonMountInterface") || n.contains("CannonMountExtension")
                || n.contains("CannonMountPoint") || n.contains("CannonCompanion")
                || n.contains("AntennaBlockEntity")) {
            return false;
        }
        return n.endsWith("CannonMountBlockEntity")
                || n.contains("FixedCannonMountBlockEntity");
    }

    /** Clockwork 物理轴承 / 灌注器：转出去的是另一艘 VS 船。 */
    public static boolean looksLikeShiptraptionController(BlockEntity be) {
        if (be == null) return false;
        String n = be.getClass().getName();
        return n.contains("PhysBearing") || n.contains("PhysicsInfuser");
    }

    /** Trackwork / Gearwork：方块留在船上，出库后要重新 summon 物理实体。 */
    public static boolean looksLikePhysSummon(BlockEntity be) {
        if (be == null) return false;
        String n = be.getClass().getName();
        if (n.contains("PhysEntityTrack") || n.contains("SuspensionTrack")
                || n.contains("LandingGear") || n.contains("GearworkWheel")
                || n.contains("SmallSimpleWheel")
                || n.contains("StickerBlockEntity")) {
            return true;
        }
        return (n.contains("trackwork") || n.contains("gearwork"))
                && n.contains("WheelBlockEntity");
    }

    /** Create 风格可拆装（襟翼 / 轴承 / 炮座 / TAOV 雷达天线） */
    public static boolean looksLikeCreateStyleAssemblable(BlockEntity be) {
        if (be == null) return false;
        String n = be.getClass().getName();
        return looksLikeHullContraption(be)
                || looksLikeCannonMount(be)
                || n.contains("BearingBlockEntity")
                || n.contains("PulleyBlockEntity")
                || n.contains("GantryCarriage")
                || (n.contains("contraption") && hasMethod(be.getClass(), "disassemble"));
    }

    /** 伺服 / 滑块 / 铰接：有附属船，不在入库时 destroyConstraints */
    public static boolean looksLikeShipConnector(BlockEntity be) {
        if (be == null) return false;
        for (Class<?> c = be.getClass(); c != null; c = c.getSuperclass()) {
            String n = c.getName();
            if (n.contains("ShipConnectorBlockEntity")
                    || n.contains("AbstractMotor")
                    || n.contains("AbstractSlider")
                    || n.contains("AbstractJointBlockEntity")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 收集全服当前仍被连接器引用的附属船 id（一趟扫描，供回收站跳过）。
     */
    public static Set<Long> collectAllReferencedCompanionIds(MinecraftServer server) {
        Set<Long> out = new HashSet<>();
        if (server == null) return out;
        try {
            for (ServerLevel level : server.getAllLevels()) {
                for (Object other : VS2ReflectionHelper.getAllShips(level)) {
                    if (other == null) continue;
                    long oid = VS2ReflectionHelper.getShipId(other);
                    if (oid <= 0) continue;
                    AABB yard = VS2ReflectionHelper.getShipyardAABB(other);
                    if (yard == null) continue;
                    ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(other, level);
                    if (yardLevel == null) yardLevel = level;
                    out.addAll(discoverCompanionShipIds(yardLevel, yard, oid, other));
                }
            }
        } catch (Throwable t) {
            System.err.println("[ControlCraft] collectAllReferencedCompanionIds failed: " + t.getMessage());
        }
        return out;
    }

    /** @see #collectAllReferencedCompanionIds */
    public static boolean isReferencedAsCompanion(MinecraftServer server, long shipId) {
        if (server == null || shipId <= 0) return false;
        return collectAllReferencedCompanionIds(server).contains(shipId);
    }

    /** 从主船船坞扫描 connector，收集 companion ship id */
    public static Set<Long> discoverCompanionShipIds(ServerLevel yardLevel, AABB yardAabb, long parentShipId) {
        return discoverCompanionShipIds(yardLevel, yardAabb, parentShipId, null);
    }

    /**
     * 从主船船坞扫描 connector，收集 companion ship id。
     * 传入 parentShip 时只用其 chunk claim 内的方块，避免船坞 AABB 与旁边小船重叠时读到别人的连接器。
     */
    public static Set<Long> discoverCompanionShipIds(ServerLevel yardLevel, AABB yardAabb, long parentShipId,
                                                     Object parentShip) {
        Set<Long> out = new LinkedHashSet<>();
        if (yardLevel == null || yardAabb == null) return out;
        int minX = (int) Math.floor(yardAabb.minX);
        int minY = (int) Math.floor(yardAabb.minY);
        int minZ = (int) Math.floor(yardAabb.minZ);
        int maxX = (int) Math.ceil(yardAabb.maxX) - 1;
        int maxY = (int) Math.ceil(yardAabb.maxY) - 1;
        int maxZ = (int) Math.ceil(yardAabb.maxZ) - 1;
        if (maxX < minX || maxY < minY || maxZ < minZ) return out;
        // 只遍历已加载区块里已存在的 BE（不逐格 getBlockEntity，避免新建 BE 与逐体素反射开销）
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                ChunkAccess now = yardLevel.getChunkSource().getChunkNow(cx, cz);
                if (!(now instanceof LevelChunk chunk)) continue;
                List<BlockEntity> bes = new ArrayList<>(chunk.getBlockEntities().values());
                for (BlockEntity be : bes) {
                    if (be == null) continue;
                    BlockPos pos = be.getBlockPos();
                    if (pos.getX() < minX || pos.getX() > maxX) continue;
                    if (pos.getY() < minY || pos.getY() > maxY) continue;
                    if (pos.getZ() < minZ || pos.getZ() > maxZ) continue;
                    boolean connector = looksLikeShipConnector(be);
                    boolean controller = looksLikeShiptraptionController(be);
                    if (!connector && !controller) continue;
                    if (parentShip != null
                            && !BlueprintShipEntities.voxelBelongsToShip(yardLevel, pos, parentShip)) {
                        continue;
                    } else if (parentShip == null && parentShipId > 0) {
                        Object occupying = VS2ReflectionHelper.getShipManagingPos(yardLevel, pos);
                        if (occupying == null || VS2ReflectionHelper.getShipId(occupying) != parentShipId) {
                            continue;
                        }
                    }
                    if (connector) {
                        long cid = readCompanionShipId(be);
                        if (cid > 0 && cid != parentShipId) out.add(cid);
                    }
                    if (controller) {
                        long cid = readConnectedShipId(be);
                        if (cid > 0 && cid != parentShipId) out.add(cid);
                    }
                }
            }
        }
        return out;
    }

    public static long readCompanionShipId(BlockEntity be) {
        if (be == null) return -1;
        try {
            Method m = findMethod(be.getClass(), "getCompanionShipID");
            if (m == null) m = findMethod(be.getClass(), "getCompanionShipId");
            if (m != null) {
                m.setAccessible(true);
                Object r = m.invoke(be);
                if (r instanceof Number n) return n.longValue();
            }
        } catch (Exception ignored) {}
        try {
            var f = findField(be.getClass(), "companionShipID");
            if (f == null) f = findField(be.getClass(), "companionShipId");
            if (f != null) {
                f.setAccessible(true);
                return f.getLong(be);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    /** Clockwork PhysBearing / PhysicsInfuser：{@code getConnectedShip()}。 */
    public static long readConnectedShipId(BlockEntity be) {
        if (be == null) return -1;
        try {
            Method m = findMethod(be.getClass(), "getConnectedShip");
            if (m != null) {
                m.setAccessible(true);
                Object ship = m.invoke(be);
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id > 0) return id;
            }
        } catch (Exception ignored) {}
        try {
            Method m = findMethod(be.getClass(), "getConnectedShipID");
            if (m == null) m = findMethod(be.getClass(), "getConnectedShipId");
            if (m != null) {
                m.setAccessible(true);
                Object r = m.invoke(be);
                if (r instanceof Number n) return n.longValue();
            }
        } catch (Exception ignored) {}
        long fallback = readCompanionShipId(be);
        return fallback > 0 ? fallback : -1;
    }

    /**
     * 捕获附属船方块。预算为剩余方块配额。
     * @return null 表示超限应中止
     */
    public static List<CompanionPart> captureCompanions(ServerLevel level, Object parentShip,
                                                        Set<Long> companionIds, int remainingBudget,
                                                        BlueprintBlockNbt.CaptureCtx parentCtx) {
        return captureCompanions(level, parentShip, companionIds, remainingBudget, parentCtx, false);
    }

    public static List<CompanionPart> captureCompanions(ServerLevel level, Object parentShip,
                                                        Set<Long> companionIds, int remainingBudget,
                                                        BlueprintBlockNbt.CaptureCtx parentCtx,
                                                        boolean restoreFlaps) {
        List<CompanionPart> out = new ArrayList<>();
        if (companionIds == null || companionIds.isEmpty()) return out;
        Vec3 parentWorld = VS2ReflectionHelper.getShipPos(parentShip);
        if (parentWorld == null) parentWorld = Vec3.ZERO;

        long parentId = VS2ReflectionHelper.getShipId(parentShip);
        LinkedHashSet<Long> allIds = new LinkedHashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        for (long cid : companionIds) {
            if (cid > 0 && cid != parentId && allIds.add(cid)) queue.add(cid);
        }
        while (!queue.isEmpty()) {
            long cid = queue.poll();
            Object nested = VS2ReflectionHelper.getShipById(level, cid);
            if (nested == null) continue;
            AABB nYard = VS2ReflectionHelper.getShipyardAABB(nested);
            if (nYard == null) continue;
            ServerLevel nYardLevel = VS2ReflectionHelper.resolveShipyardLevel(nested, level);
            if (nYardLevel == null) nYardLevel = level;
            for (long nid : discoverCompanionShipIds(nYardLevel, nYard, cid, nested)) {
                if (nid > 0 && nid != parentId && allIds.add(nid)) queue.add(nid);
            }
        }

        Map<Long, Object> shipObjs = new HashMap<>();
        Map<Long, Vector3d> centers = new HashMap<>();
        List<Object> allShips = new ArrayList<>();
        if (parentShip != null) {
            allShips.add(parentShip);
            if (parentId > 0 && parentCtx != null) {
                centers.put(parentId, new Vector3d(parentCtx.centerX(), parentCtx.centerY(), parentCtx.centerZ()));
            }
        }

        int used = 0;
        for (long cid : allIds) {
            Object cShip = VS2ReflectionHelper.getShipById(level, cid);
            if (cShip == null) continue;
            shipObjs.put(cid, cShip);
            allShips.add(cShip);
            BlueprintBlockNbt.CaptureCtx cCtx = BlueprintBlockNbt.CaptureCtx.ofShip(cShip);
            centers.put(cid, new Vector3d(cCtx.centerX(), cCtx.centerY(), cCtx.centerZ()));
        }

        BlueprintBlockNbt.CaptureCtx multiCtx = parentCtx == null ? null
                : parentCtx.withShips(allShips, centers);

        for (long cid : allIds) {
            Object cShip = shipObjs.get(cid);
            if (cShip == null) continue;
            CompanionPart part = captureOneCompanion(level, parentWorld, cShip, multiCtx,
                    remainingBudget - used, restoreFlaps);
            if (part == null) continue;
            used += part.blocks.size();
            out.add(part);
        }
        return out;
    }

    private static CompanionPart captureOneCompanion(ServerLevel level, Vec3 parentWorld,
                                                     Object cShip, BlueprintBlockNbt.CaptureCtx ctx,
                                                     int budget, boolean restoreFlaps) {
        AABB yard = VS2ReflectionHelper.getShipyardAABB(cShip);
        if (yard == null) return null;
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(cShip, level);
        if (yardLevel == null) yardLevel = level;

        int minX = (int) Math.floor(yard.minX);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxZ = (int) Math.ceil(yard.maxZ);
        for (int cx = minX >> 4; cx <= (maxX - 1) >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= (maxZ - 1) >> 4; cz++) {
                yardLevel.getChunk(cx, cz);
            }
        }

        AABB cannonOcc = BlueprintContraptionPrep.occupiedMountedCannonYard(level, yardLevel, cShip);
        yard = BlueprintContraptionPrep.expandYardForMountedCannons(yard, cannonOcc);
        AABB cannonExtent = cannonOcc == null ? null : cannonOcc.inflate(1.0);
        minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        minZ = (int) Math.floor(yard.minZ);
        maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        maxZ = (int) Math.ceil(yard.maxZ);
        for (int cx = minX >> 4; cx <= (maxX - 1) >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= (maxZ - 1) >> 4; cz++) {
                yardLevel.getChunk(cx, cz);
            }
        }

        Set<BlockPos> hullRestored = new HashSet<>();
        Set<BlockPos> cbcRestored = new HashSet<>();
        int flaps = BlueprintContraptionPrep.disassembleControlCraftFlaps(level, cShip, yardLevel, yard, hullRestored);
        BlueprintContraptionPrep.disassembleCbcMountedCannons(level, cShip, yardLevel, yard, cbcRestored);
        AABB after = VS2ReflectionHelper.getShipyardAABB(cShip);
        if (after != null) {
            yard = yard.minmax(after);
            minX = (int) Math.floor(yard.minX);
            minY = (int) Math.floor(yard.minY);
            minZ = (int) Math.floor(yard.minZ);
            maxX = (int) Math.ceil(yard.maxX);
            maxY = (int) Math.ceil(yard.maxY);
            maxZ = (int) Math.ceil(yard.maxZ);
        }

        CompanionPart part = new CompanionPart();
        part.oldShipId = VS2ReflectionHelper.getShipId(cShip);
        BlueprintBlockNbt.CaptureCtx cCtx = BlueprintBlockNbt.CaptureCtx.ofShip(cShip);
        part.srcCx = cCtx.centerX();
        part.srcCy = cCtx.centerY();
        part.srcCz = cCtx.centerZ();
        Vec3 cWorld = VS2ReflectionHelper.getShipPos(cShip);
        if (cWorld == null) cWorld = Vec3.ZERO;
        part.worldRelX = cWorld.x - parentWorld.x;
        part.worldRelY = cWorld.y - parentWorld.y;
        part.worldRelZ = cWorld.z - parentWorld.z;
        part.sizeX = Math.max(1, maxX - minX);
        part.sizeY = Math.max(1, maxY - minY);
        part.sizeZ = Math.max(1, maxZ - minZ);
        for (BlockPos p : hullRestored) {
            if (p == null) continue;
            part.hullAssembleRel.add(new BlockPos(p.getX() - minX, p.getY() - minY, p.getZ() - minZ));
        }

        BlueprintBlockNbt.CaptureCtx useCtx = ctx != null ? ctx : cCtx;
        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = yardLevel.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (!BlueprintShipEntities.voxelBelongsToShipOrCannonExtent(
                            yardLevel, pos, cShip, cannonExtent)) continue;
                    // No hard size limit — capture every solid block
                    BlockEntity be = yardLevel.getBlockEntity(pos);
                    CompoundTag beTag = BlueprintBlockNbt.captureBeTag(yardLevel, pos, state, be, cShip, useCtx);
                    part.blocks.add(new AircraftBlueprint.BlockEntry(
                            x - minX, y - minY, z - minZ, state, beTag));
                }
            }
        }
        List<BlueprintShipEntities.EntityEntry> assembled =
                BlueprintShipEntities.captureAssembledAbsolute(level, cShip, yardLevel, yard, !restoreFlaps);
        part.assembled.addAll(assembled);
        part.glue.addAll(BlueprintShipEntities.captureGlueOnly(level, cShip, yardLevel, yard, minX, minY, minZ));
        if (restoreFlaps && !hullRestored.isEmpty()) {
            BlueprintContraptionPrep.tryReassembleControlCraftFlaps(yardLevel, cShip, hullRestored);
            BlueprintContraptionPrep.tryReassemblePhysSummons(yardLevel, cShip);
        } else if (restoreFlaps && flaps > 0) {
            BlueprintContraptionPrep.tryReassemblePhysSummons(yardLevel, cShip);
        }
        if (restoreFlaps && !cbcRestored.isEmpty()) {
            BlueprintContraptionPrep.tryReassembleCbcMounts(yardLevel, cShip, cbcRestored);
        }
        System.out.println("[ControlCraft] companion #" + part.oldShipId
                + " blocks=" + part.blocks.size()
                + " assembled=" + assembled.size()
                + " contra=" + BlueprintShipEntities.countContraptionEntries(assembled)
                + " glue=" + part.glue.size());
        return part.blocks.isEmpty() ? null : part;
    }

    /** 出库：放置附属船，返回 oldShipId → newShip */
    public static Map<Long, Object> deployCompanions(ServerLevel level, Object parentShip,
                                                     List<CompanionPart> companions,
                                                     Rotation rot,
                                                     Map<Long, Long> oldToNew,
                                                     Map<Long, Object> centers) {
        Map<Long, Object> deployed = new HashMap<>();
        if (companions == null || companions.isEmpty() || parentShip == null) return deployed;
        if (rot == null) rot = Rotation.NONE;

        Vec3 parentWorld = VS2ReflectionHelper.getShipPos(parentShip);
        if (parentWorld == null) parentWorld = Vec3.ZERO;

        for (CompanionPart part : companions) {
            if (part == null || part.blocks.isEmpty()) continue;
            Vec3 rel = rotateRel(part.worldRelX, part.worldRelY, part.worldRelZ, rot);
            int sx = Math.max(1, part.sizeX);
            int sz = Math.max(1, part.sizeZ);
            int outSx = BlueprintIO.sizeXAfter(sx, sz, rot);
            int outSz = BlueprintIO.sizeZAfter(sx, sz, rot);
            double cx = parentWorld.x + rel.x;
            double cy = parentWorld.y + rel.y;
            double cz = parentWorld.z + rel.z;
            BlockPos origin = BlockPos.containing(cx - outSx / 2.0, cy - part.sizeY / 2.0, cz - outSz / 2.0);

            List<BlockPos> placed = new ArrayList<>();
            List<BlockState> states = new ArrayList<>();
            List<AircraftBlueprint.BlockEntry> entries = new ArrayList<>();
            for (AircraftBlueprint.BlockEntry e : part.blocks) {
                BlockPos local = BlueprintIO.rotateLocal(e.x(), e.y(), e.z(), sx, sz, rot);
                BlockPos p = origin.offset(local);
                placed.add(p);
                states.add(e.state().rotate(rot));
                entries.add(e);
                level.getChunk(p);
            }
            for (int i = 0; i < placed.size(); i++) {
                BlueprintBlockNbt.placeWithBe(level, placed.get(i), states.get(i), entries.get(i).beTag(), true);
            }
            BlockPos center = placed.get(placed.size() / 2);
            Object cShip = VS2ShipOps.createShipWithBlocks(level, center, placed);
            if (cShip == null) {
                for (BlockPos q : placed) level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
                System.err.println("[ControlCraft] companion deploy failed for oldId=" + part.oldShipId);
                continue;
            }
            // 精确对齐相对位置
            VS2ShipOps.teleportShip(level, cShip, new Vec3(cx, cy, cz));

            long newId = VS2ReflectionHelper.getShipId(cShip);
            if (part.oldShipId > 0 && newId > 0) oldToNew.put(part.oldShipId, newId);
            ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(cShip, level);
            if (yard == null) yard = level;
            Object pair = makeCenterPair(part.srcCx, part.srcCy, part.srcCz, cShip);
            if (pair != null && part.oldShipId > 0) centers.put(part.oldShipId, pair);

            double[] oldC = new double[]{part.srcCx, part.srcCy, part.srcCz};
            for (int i = 0; i < placed.size(); i++) {
                AircraftBlueprint.BlockEntry e = entries.get(i);
                if (e.beTag() == null || e.beTag().isEmpty()) continue;
                BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(cShip, center, placed.get(i));
                BlueprintBlockNbt.loadBeAfterShip(yard, yardPos, states.get(i), e.beTag(),
                        cShip, part.oldShipId, oldC, rot, oldToNew, centers);
            }
            boolean restored = BlueprintShipEntities.hasAssembledContraption(part.assembled);
            if (!part.assembled.isEmpty() || !part.glue.isEmpty()) {
                List<BlueprintShipEntities.EntityEntry> ents = new ArrayList<>();
                ents.addAll(part.assembled);
                ents.addAll(part.glue);
                if (restored) {
                    BlueprintShipEntities.deploy(level, cShip, yard, ents, center, origin,
                            outSx, outSz, rot, 0, 0, 0);
                    BlueprintContraptionPrep.pinAssembledMounts(yard, cShip);
                } else {
                    BlueprintShipEntities.deployGlueOnly(level, cShip, yard, ents, center, origin,
                            outSx, outSz, rot);
                    BlueprintContraptionPrep.tryReassembleAfterDeploy(yard, cShip);
                }
            } else {
                BlueprintContraptionPrep.tryReassembleAfterDeploy(yard, cShip);
            }
            BlueprintContraptionPrep.tryReassembleCbcMounts(yard, cShip);
            BlueprintShipEntities.scheduleDiscardUnattachedCbcGhosts(level.getServer(), level, yard, cShip);
            BlueprintContraptionPrep.tryReassembleControlCraftFlaps(yard, cShip,
                    BlueprintContraptionPrep.yardControllers(
                            cShip, center, origin, rot, sx, sz, part.hullAssembleRel));
            BlueprintContraptionPrep.tryReassemblePhysSummons(yard, cShip);
            deployed.put(part.oldShipId, cShip);
        }
        return deployed;
    }

    /** 主船 BE 灌完后：对电机调用 PostMotorReadVModCompact；滑块/铰接走 assemble 回退 */
    public static void postMotorReconnect(ServerLevel yardLevel, Object ship,
                                          List<AircraftBlueprint.BlockEntry> entries,
                                          List<BlockPos> worldPlaced, BlockPos assemblyCenter,
                                          Map<Long, Long> oldToNew, Map<Long, Object> centers) {
        if (yardLevel == null || ship == null || entries == null) return;
        for (int i = 0; i < entries.size(); i++) {
            AircraftBlueprint.BlockEntry e = entries.get(i);
            if (e.beTag() == null) continue;
            boolean hasCompact = e.beTag().contains("compact", Tag.TAG_COMPOUND);
            boolean hasSave = e.beTag().contains("saveloads", Tag.TAG_COMPOUND);
            if (!hasCompact && !hasSave) continue;
            if (i >= worldPlaced.size()) continue;
            BlockPos worldP = worldPlaced.get(i);
            BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, assemblyCenter, worldP);
            BlockEntity be = yardLevel.getBlockEntity(yardPos);
            if (be == null || !looksLikeShipConnector(be)) continue;

            CompoundTag tag = e.beTag().copy();
            sanitizeStaleCompanionIds(tag, oldToNew);

            try {
                Method pre = Class.forName("com.verr1.controlcraft.content.compact.vmod.VSchematicCompactCenter")
                        .getMethod("PreMotorReadVModCompact",
                                ServerLevel.class, Map.class, Map.class, CompoundTag.class);
                Object r = pre.invoke(null, yardLevel, oldToNew, centers, tag);
                if (r instanceof CompoundTag ct) tag = ct;
            } catch (Exception ignored) {}

            boolean done = false;
            try {
                Class<?> motorClz = Class.forName("com.verr1.controlcraft.content.blocks.motor.AbstractMotor");
                if (motorClz.isInstance(be) && hasCompact) {
                    Method post = Class.forName("com.verr1.controlcraft.content.compact.vmod.VSchematicCompactCenter")
                            .getMethod("PostMotorReadVModCompact", motorClz, CompoundTag.class);
                    post.invoke(null, be, tag);
                    done = true;
                }
            } catch (Exception ignored) {}

            if (!done) {
                // 滑块 / 铰接 / Post 失败：清 companion 后 assemble 或 brute connect
                tryClearCompanion(be);
                try {
                    Method asm = findMethod(be.getClass(), "assemble");
                    if (asm != null) {
                        asm.setAccessible(true);
                        asm.invoke(be);
                        done = true;
                    }
                } catch (Exception ignored) {}
            }
            if (!done) {
                tryBruteReconnect(be, tag);
            }
        }
    }

    /** 把 saveloads 里旧 companion id 清成 -1，避免指向已删船；compact.o_comp_ID 留给 PreMotor 重映射 */
    public static void sanitizeStaleCompanionIds(CompoundTag tag, Map<Long, Long> oldToNew) {
        if (tag == null || !tag.contains("saveloads", Tag.TAG_COMPOUND)) return;
        CompoundTag sl = tag.getCompound("saveloads");
        // NetworkHandler 端口结构因版本而异：尽量清常见 long 键
        for (String key : new String[]{"companion", "Companion", "companion_ship", "companionShipID"}) {
            if (sl.contains(key)) {
                try {
                    long old = sl.getLong(key);
                    if (old > 0 && (oldToNew == null || !oldToNew.containsKey(old))) {
                        sl.putLong(key, -1L);
                    } else if (oldToNew != null && oldToNew.containsKey(old)) {
                        sl.putLong(key, oldToNew.get(old));
                    }
                } catch (Exception ignored) {}
            }
        }
        tag.put("saveloads", sl);
    }

    private static void tryClearCompanion(BlockEntity be) {
        try {
            Method m = findMethod(be.getClass(), "setCompanionShipID");
            if (m != null) {
                m.setAccessible(true);
                m.invoke(be, -1L);
            }
        } catch (Exception ignored) {}
        try {
            Method m = findMethod(be.getClass(), "clearCompanionShipInfo");
            if (m != null) {
                m.setAccessible(true);
                m.invoke(be);
            }
        } catch (Exception ignored) {}
    }

    private static void tryBruteReconnect(BlockEntity be, CompoundTag tag) {
        try {
            Method ctx = findMethod(be.getClass(), "blockConnectContext");
            if (ctx == null) return;
            ctx.setAccessible(true);
            Object posObj = ctx.invoke(be);
            if (!(posObj instanceof BlockPos connectPos)) return;
            Direction align = Direction.UP;
            if (tag != null && tag.contains("compact", Tag.TAG_COMPOUND)) {
                CompoundTag c = tag.getCompound("compact");
                // direction 可能是枚举 NBT；失败则用 getCompanionShipAlign
            }
            try {
                Method ga = findMethod(be.getClass(), "getCompanionShipAlign");
                if (ga != null) {
                    ga.setAccessible(true);
                    Object d = ga.invoke(be);
                    if (d instanceof Direction dir) align = dir;
                }
            } catch (Exception ignored) {}
            Method brute = findMethod(be.getClass(), "bruteDirectionalConnectWith");
            if (brute == null) return;
            brute.setAccessible(true);
            brute.invoke(be, connectPos, Direction.UP, align);
        } catch (Exception ignored) {}
    }

    public static void deleteCompanionShips(ServerLevel level, List<CompanionPart> companions) {
        deleteCompanionShips(level, companions, ShipLostReason.UNKNOWN);
    }

    public static void deleteCompanionShips(ServerLevel level, List<CompanionPart> companions, ShipLostReason reason) {
        if (level == null || companions == null) return;
        Set<Long> done = new HashSet<>();
        for (CompanionPart p : companions) {
            if (p == null || p.oldShipId <= 0 || !done.add(p.oldShipId)) continue;
            VS2ShipOps.deleteShipById(level, p.oldShipId, reason == null ? ShipLostReason.UNKNOWN : reason);
        }
    }

    private static Vec3 rotateRel(double x, double y, double z, Rotation rot) {
        if (rot == null || rot == Rotation.NONE) return new Vec3(x, y, z);
        return switch (rot) {
            case CLOCKWISE_90 -> new Vec3(-z, y, x);
            case CLOCKWISE_180 -> new Vec3(-x, y, -z);
            case COUNTERCLOCKWISE_90 -> new Vec3(z, y, -x);
            default -> new Vec3(x, y, z);
        };
    }

    private static Object makeCenterPair(double ox, double oy, double oz, Object newShip) {
        try {
            AABB na = VS2ReflectionHelper.getShipyardAABB(newShip);
            Vector3d oldC = new Vector3d(ox, oy, oz);
            Vector3d newC = na == null ? new Vector3d(oldC)
                    : new Vector3d((na.maxX - na.minX) / 2.0 + na.minX,
                    (na.maxY - na.minY) / 2.0 + na.minY,
                    (na.maxZ - na.minZ) / 2.0 + na.minZ);
            Class<?> pairClz = Class.forName("kotlin.Pair");
            return pairClz.getConstructor(Object.class, Object.class).newInstance(oldC, newC);
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean hasMethod(Class<?> clz, String name) {
        return findMethod(clz, name) != null;
    }

    private static Method findMethod(Class<?> clz, String name) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod(name);
            } catch (NoSuchMethodException ignored) {}
            try {
                return c.getMethod(name);
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    private static java.lang.reflect.Field findField(Class<?> clz, String name) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }
}
