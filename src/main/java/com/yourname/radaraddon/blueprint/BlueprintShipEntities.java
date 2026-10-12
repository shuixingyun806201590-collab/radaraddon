package com.yourname.radaraddon.blueprint;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.client.AgentDebugLog;
import com.yourname.radaraddon.compat.create.CreateKineticRedeploy;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 船实体存取：Create 强力胶、已组装机械结构 / TAOV 炮塔（AbstractContraptionEntity）。
 * 坐标相对捕获时船坞 AABB min；Contraption.Anchor 同样改相对，放出时再加回新船坞原点。
 */
public final class BlueprintShipEntities {

    /** Soft ceiling for glue entities; shipyard capture no longer aborts when exceeded. */
    public static final int MAX_ENTITIES = 65536;
    /** VMod CreateContraptionsCompat：实体坐标/Anchor 相对船坞 AABB 中心 */
    public static final String NBT_VMOD_SCHEM = "radarVModSchem";

    private BlueprintShipEntities() {}

    public record EntityEntry(double relX, double relY, double relZ, CompoundTag nbt) {
        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putDouble("rx", relX);
            t.putDouble("ry", relY);
            t.putDouble("rz", relZ);
            if (nbt != null) t.put("e", nbt);
            return t;
        }

        public static EntityEntry load(CompoundTag t) {
            if (t == null || !t.contains("e", Tag.TAG_COMPOUND)) return null;
            return new EntityEntry(t.getDouble("rx"), t.getDouble("ry"), t.getDouble("rz"), t.getCompound("e").copy());
        }
    }

    /**
     * 拆装完成后只收集强力胶。返回 null 表示超过上限应中止入库。
     */
    public static List<EntityEntry> captureGlueOnly(ServerLevel worldLevel, Object ship,
                                                    ServerLevel yardLevel, AABB yardAabb,
                                                    int minX, int minY, int minZ) {
        return captureGlueOnly(worldLevel, ship, yardLevel, yardAabb, minX, minY, minZ, true);
    }

    public static List<EntityEntry> captureGlueOnly(ServerLevel worldLevel, Object ship,
                                                    ServerLevel yardLevel, AABB yardAabb,
                                                    int minX, int minY, int minZ, boolean consumeWorld) {
        List<EntityEntry> out = new ArrayList<>();
        if (ship == null || yardAabb == null) return out;

        Set<UUID> seen = new HashSet<>();
        List<Entity> toDiscard = new ArrayList<>();
        boolean[] truncated = {false};

        collectGlueFromLevel(yardLevel, yardAabb.inflate(8.0), ship, true,
                minX, minY, minZ, seen, out, toDiscard, truncated);
        AABB worldAabb = VS2ReflectionHelper.getShipAABB(ship);
        if (worldAabb != null && !truncated[0]) {
            collectGlueFromLevel(worldLevel, worldAabb.inflate(16.0), ship, false,
                    minX, minY, minZ, seen, out, toDiscard, truncated);
        }

        if (consumeWorld) {
            for (Entity e : toDiscard) {
                try { e.discard(); } catch (Exception ignored) {}
            }
        }
        // Prefer partial glue over aborting an entire large-ship store
        if (truncated[0]) {
            System.err.println("[BlueprintShipEntities] glue truncated at " + out.size()
                    + " (MAX_ENTITIES=" + MAX_ENTITIES + ")");
        }
        return out;
    }

    /**
     * 画框 / 画 / 盔甲架等挂在船上的装饰实体。删船前不抓就会直接消失。
     */
    public static List<EntityEntry> captureDecorOnly(ServerLevel worldLevel, Object ship,
                                                     ServerLevel yardLevel, AABB yardAabb,
                                                     int minX, int minY, int minZ) {
        return captureDecorOnly(worldLevel, ship, yardLevel, yardAabb, minX, minY, minZ, true);
    }

    public static List<EntityEntry> captureDecorOnly(ServerLevel worldLevel, Object ship,
                                                     ServerLevel yardLevel, AABB yardAabb,
                                                     int minX, int minY, int minZ, boolean consumeWorld) {
        List<EntityEntry> out = new ArrayList<>();
        if (ship == null || yardAabb == null) return out;
        Set<UUID> seen = new HashSet<>();
        List<Entity> toDiscard = new ArrayList<>();
        boolean[] truncated = {false};
        collectDecorFromLevel(yardLevel, yardAabb.inflate(8.0), ship, true,
                minX, minY, minZ, seen, out, toDiscard, truncated);
        AABB worldAabb = VS2ReflectionHelper.getShipAABB(ship);
        if (worldAabb != null && !truncated[0]) {
            collectDecorFromLevel(worldLevel, worldAabb.inflate(16.0), ship, false,
                    minX, minY, minZ, seen, out, toDiscard, truncated);
        }
        if (consumeWorld) {
            for (Entity e : toDiscard) {
                try { e.discard(); } catch (Exception ignored) {}
            }
        }
        if (truncated[0]) {
            System.err.println("[BlueprintShipEntities] decor truncated at " + out.size()
                    + " (MAX_ENTITIES=" + MAX_ENTITIES + ")");
        }
        return out;
    }

    /**
     * VMod {@code SchematicActionsQueue} + {@code CreateContraptionsCompat}：
     * 不拆 Contraption，只 {@code Entity.save}；坐标和 Anchor 相对船坞 AABB 中心。
     * rel 暂存相对中心，放出时加回新船中心。
     */
    public static List<EntityEntry> captureAssembledAbsolute(ServerLevel worldLevel, Object ship,
                                                             ServerLevel yardLevel, AABB yardAabb) {
        return captureAssembledAbsolute(worldLevel, ship, yardLevel, yardAabb, null, false);
    }

    public static List<EntityEntry> captureAssembledAbsolute(ServerLevel worldLevel, Object ship,
                                                             ServerLevel yardLevel, AABB yardAabb,
                                                             boolean consumeWorld) {
        return captureAssembledAbsolute(worldLevel, ship, yardLevel, yardAabb, null, consumeWorld);
    }

    /**
     * @param occupiedAbsOut 保留参数（旧调用方）；VMod 路径不再剥体素，忽略
     */
    public static List<EntityEntry> captureAssembledAbsolute(ServerLevel worldLevel, Object ship,
                                                             ServerLevel yardLevel, AABB yardAabb,
                                                             List<BlockPos> occupiedAbsOut) {
        return captureAssembledAbsolute(worldLevel, ship, yardLevel, yardAabb, occupiedAbsOut, false);
    }

    public static List<EntityEntry> captureAssembledAbsolute(ServerLevel worldLevel, Object ship,
                                                             ServerLevel yardLevel, AABB yardAabb,
                                                             List<BlockPos> occupiedAbsOut,
                                                             boolean consumeWorld) {
        List<EntityEntry> out = new ArrayList<>();
        if (ship == null) return out;
        Set<UUID> seen = new HashSet<>();
        boolean[] truncated = {false};
        int[] worldSeen = {0};
        int[] liveBlocks = {0};
        List<Entity> toDiscard = consumeWorld ? new ArrayList<>() : null;
        if (yardAabb != null) {
            collectStructuresFromLevel(yardLevel, yardAabb.inflate(128.0), ship, true,
                    0, 0, 0, seen, out, truncated, null, occupiedAbsOut, liveBlocks, toDiscard);
        }
        AABB worldAabb = VS2ReflectionHelper.getShipAABB(ship);
        if (worldAabb != null && !truncated[0]) {
            collectStructuresFromLevel(worldLevel, worldAabb.inflate(128.0), ship, false,
                    0, 0, 0, seen, out, truncated, worldSeen, occupiedAbsOut, liveBlocks, toDiscard);
        }
        if (consumeWorld && toDiscard != null) {
            for (Entity e : toDiscard) {
                try { e.discard(); } catch (Exception ignored) {}
            }
        }
        if (truncated[0]) {
            System.err.println("[BlueprintShipEntities] assembled truncated at " + out.size()
                    + " (MAX_ENTITIES=" + MAX_ENTITIES + ")");
        }
        System.out.println("[BlueprintShipEntities] assembled capture n=" + out.size()
                + " contra=" + countContraptionEntries(out)
                + " vmodCenter=" + (vmodShipyardCenter(ship) != null)
                + " worldBox=" + worldSeen[0]
                + " discard=" + (toDiscard == null ? 0 : toDiscard.size()));
        return out;
    }

    public static List<EntityEntry> rebaseToOrigin(List<EntityEntry> entries, int minX, int minY, int minZ) {
        List<EntityEntry> out = new ArrayList<>();
        if (entries == null) return out;
        for (EntityEntry e : entries) {
            if (e == null || e.nbt() == null) continue;
            CompoundTag nbt = e.nbt().copy();
            makeAnchorRelative(nbt, minX, minY, minZ);
            out.add(new EntityEntry(e.relX() - minX, e.relY() - minY, e.relZ() - minZ, nbt));
        }
        return out;
    }

    public static boolean hasAssembledContraption(List<EntityEntry> entries) {
        return countContraptionEntries(entries) > 0;
    }

    public static int countContraptionEntries(List<EntityEntry> entries) {
        if (entries == null) return 0;
        int n = 0;
        for (EntityEntry e : entries) {
            if (e != null && e.nbt() != null && isContraptionNbt(e.nbt())) n++;
        }
        return n;
    }

    public static int countLiveContraptions(ServerLevel worldLevel, ServerLevel yardLevel, Object ship) {
        if (ship == null) return 0;
        Set<UUID> seen = new HashSet<>();
        collectLive(worldLevel, VS2ReflectionHelper.getShipAABB(ship), ship, false, seen);
        if (yardLevel != null && yardLevel != worldLevel) {
            collectLive(yardLevel, VS2ReflectionHelper.getShipyardAABB(ship), ship, true, seen);
        } else if (worldLevel != null) {
            collectLive(worldLevel, VS2ReflectionHelper.getShipyardAABB(ship), ship, true, seen);
        }
        return seen.size();
    }

    /**
     * 蓝图体素里删掉 Contraption NBT 占用的相对格（挂座本身通常不在 Blocks 里，会留下）。
     * 不删的话放出时实体+方块叠两份，炮管会挤开船体。
     */
    public static int removeOccupiedVoxels(List<AircraftBlueprint.BlockEntry> blocks, List<EntityEntry> assembled) {
        if (blocks == null || blocks.isEmpty() || assembled == null || assembled.isEmpty()) return 0;
        Set<BlockPos> occ = new HashSet<>();
        int nbtBlocks = 0;
        String sampleKeys = "";
        String blocksFmt = "";
        for (EntityEntry e : assembled) {
            if (e == null || e.nbt() == null || !isContraptionNbt(e.nbt())) continue;
            if (sampleKeys.isEmpty() && e.nbt().contains("Contraption", Tag.TAG_COMPOUND)) {
                sampleKeys = String.join(",", e.nbt().getCompound("Contraption").getAllKeys());
                blocksFmt = contraptionBlocksDebug(e.nbt());
            }
            List<BlockPos> locals = contraptionOccupiedLocals(e.nbt());
            nbtBlocks += locals.size();
            occ.addAll(locals);
        }
        if (occ.isEmpty()) {
            AgentDebugLog.emit("Y0", "BlueprintShipEntities.removeOccupiedVoxels", "strip",
                    "{\"occ\":0,\"nbtBlocks\":" + nbtBlocks
                            + ",\"fmt\":\"" + blocksFmt.replace("\"", "'")
                            + "\",\"keys\":\"" + sampleKeys.replace("\"", "'") + "\"}", true);
            return 0;
        }
        int before = blocks.size();
        blocks.removeIf(b -> b != null && occ.contains(new BlockPos(b.x(), b.y(), b.z())));
        int removed = before - blocks.size();
        AgentDebugLog.emit("Y0", "BlueprintShipEntities.removeOccupiedVoxels", "strip",
                "{\"occ\":" + occ.size() + ",\"removed\":" + removed
                        + ",\"nbtBlocks\":" + nbtBlocks
                        + ",\"fmt\":\"" + blocksFmt.replace("\"", "'")
                        + "\",\"keys\":\"" + sampleKeys.replace("\"", "'") + "\"}", true);
        return removed;
    }

    /** 活体占用格（船坞绝对 → 相对蓝图原点）从体素里删掉。 */
    public static int removeOccupiedRelative(List<AircraftBlueprint.BlockEntry> blocks,
                                             List<BlockPos> occupiedAbs, int minX, int minY, int minZ) {
        if (blocks == null || blocks.isEmpty() || occupiedAbs == null || occupiedAbs.isEmpty()) return 0;
        Set<BlockPos> occ = new HashSet<>();
        for (BlockPos p : occupiedAbs) {
            if (p != null) occ.add(p.offset(-minX, -minY, -minZ));
        }
        int before = blocks.size();
        blocks.removeIf(b -> b != null && occ.contains(new BlockPos(b.x(), b.y(), b.z())));
        int removed = before - blocks.size();
        AgentDebugLog.emit("Y0", "BlueprintShipEntities.removeOccupiedRelative", "strip",
                "{\"liveOcc\":" + occ.size() + ",\"removed\":" + removed + "}", true);
        return removed;
    }

    /**
     * Anchor 已是相对蓝图原点时：Blocks 相对 Anchor，相加即体素相对格。
     * Create 0.5.1.j 把方块写成 {@code Blocks} 复合标签（Palette + BlockList，Pos 为 long），
     * 不是旧版的 {@code Blocks} 列表；只认列表时占用格为 0，炮管会当船体素留下。
     */
    public static List<BlockPos> contraptionOccupiedLocals(CompoundTag entityNbt) {
        List<BlockPos> out = new ArrayList<>();
        if (entityNbt == null || !entityNbt.contains("Contraption", Tag.TAG_COMPOUND)) return out;
        CompoundTag c = entityNbt.getCompound("Contraption");
        BlockPos anchor = readNbtPos(c, "Anchor");
        if (anchor == null) return out;
        ListTag blocks = extractContraptionBlockList(c);
        if (blocks == null) return out;
        for (int i = 0; i < blocks.size(); i++) {
            BlockPos rel = readStructureBlockPos(blocks.getCompound(i));
            if (rel == null) continue;
            out.add(anchor.offset(rel));
        }
        return out;
    }

    @javax.annotation.Nullable
    private static ListTag extractContraptionBlockList(CompoundTag contraption) {
        if (contraption == null) return null;
        if (contraption.contains("Blocks", Tag.TAG_LIST)) {
            return contraption.getList("Blocks", Tag.TAG_COMPOUND);
        }
        if (contraption.contains("blocks", Tag.TAG_LIST)) {
            return contraption.getList("blocks", Tag.TAG_COMPOUND);
        }
        if (contraption.contains("BlockList", Tag.TAG_LIST)) {
            return contraption.getList("BlockList", Tag.TAG_COMPOUND);
        }
        if (contraption.contains("Blocks", Tag.TAG_COMPOUND)) {
            CompoundTag blocks = contraption.getCompound("Blocks");
            Tag raw = blocks.get("BlockList");
            if (raw instanceof ListTag lt) return lt;
            raw = blocks.get("Blocks");
            if (raw instanceof ListTag lt) return lt;
            raw = blocks.get("blocks");
            if (raw instanceof ListTag lt) return lt;
        }
        return null;
    }

    private static String contraptionBlocksDebug(CompoundTag entityNbt) {
        if (entityNbt == null || !entityNbt.contains("Contraption", Tag.TAG_COMPOUND)) return "none";
        CompoundTag c = entityNbt.getCompound("Contraption");
        if (!c.contains("Blocks")) return "blocks=missing";
        Tag t = c.get("Blocks");
        int id = t == null ? -1 : t.getId();
        if (id == Tag.TAG_LIST) {
            return "blocks=list,n=" + c.getList("Blocks", Tag.TAG_COMPOUND).size();
        }
        if (id == Tag.TAG_COMPOUND) {
            CompoundTag b = c.getCompound("Blocks");
            ListTag list = extractContraptionBlockList(c);
            int n = list == null ? 0 : list.size();
            String posKind = "";
            if (list != null && n > 0) {
                CompoundTag item = list.getCompound(0);
                if (item.contains("Pos", Tag.TAG_LONG)) posKind = "long";
                else if (item.contains("Pos", Tag.TAG_COMPOUND)) posKind = "compound";
                else if (item.contains("Pos", Tag.TAG_INT_ARRAY)) posKind = "int[]";
                else posKind = "keys=" + String.join(",", item.getAllKeys());
            }
            return "blocks=compound,n=" + n + ",pos=" + posKind
                    + ",sub=" + String.join(",", b.getAllKeys());
        }
        return "blocks=tag" + id;
    }

    @javax.annotation.Nullable
    private static BlockPos readNbtPos(CompoundTag parent, String key) {
        if (parent == null || key == null || !parent.contains(key)) return null;
        Tag t = parent.get(key);
        if (t instanceof CompoundTag ct) return readPosTag(ct);
        if (t != null && t.getId() == Tag.TAG_LONG) return BlockPos.of(parent.getLong(key));
        if (t != null && t.getId() == Tag.TAG_INT_ARRAY) {
            int[] a = parent.getIntArray(key);
            if (a.length >= 3) return new BlockPos(a[0], a[1], a[2]);
        }
        return null;
    }

    @javax.annotation.Nullable
    private static BlockPos readPosTag(CompoundTag t) {
        if (t == null || t.isEmpty()) return null;
        if (t.contains("X", Tag.TAG_INT) || t.contains("x", Tag.TAG_INT)) {
            int x = t.contains("X") ? t.getInt("X") : t.getInt("x");
            int y = t.contains("Y") ? t.getInt("Y") : t.getInt("y");
            int z = t.contains("Z") ? t.getInt("Z") : t.getInt("z");
            return new BlockPos(x, y, z);
        }
        try {
            return NbtUtils.readBlockPos(t);
        } catch (Exception e) {
            return null;
        }
    }

    @javax.annotation.Nullable
    private static BlockPos readStructureBlockPos(CompoundTag item) {
        if (item == null) return null;
        if (item.contains("Pos", Tag.TAG_LONG)) return BlockPos.of(item.getLong("Pos"));
        if (item.contains("pos", Tag.TAG_LONG)) return BlockPos.of(item.getLong("pos"));
        if (item.contains("Pos", Tag.TAG_INT_ARRAY)) {
            int[] a = item.getIntArray("Pos");
            if (a.length >= 3) return new BlockPos(a[0], a[1], a[2]);
        }
        if (item.contains("Pos", Tag.TAG_COMPOUND)) return readPosTag(item.getCompound("Pos"));
        if (item.contains("pos", Tag.TAG_COMPOUND)) return readPosTag(item.getCompound("pos"));
        if (item.contains("BlockPos", Tag.TAG_COMPOUND)) return readPosTag(item.getCompound("BlockPos"));
        if (item.contains("X") || item.contains("x")) return readPosTag(item);
        return null;
    }

    private static int stripWorldBlocksFromNbt(CompoundTag entityNbt, ServerLevel level) {
        if (entityNbt == null || level == null) return 0;
        List<BlockPos> at = contraptionOccupiedLocals(entityNbt);
        int n = 0;
        for (BlockPos p : at) {
            n += stripOccupiedIfPresent(level, p);
        }
        return n;
    }

    private static boolean looksLikeMountBe(BlockEntity be) {
        String n = be.getClass().getName();
        return n.contains("CannonMount") || n.contains("FixedCannonMount")
                || n.contains("BearingBlockEntity") || n.contains("CannonCompanion")
                || n.contains("AntennaBlockEntity") || n.contains("CompactFlap")
                || n.contains("FlapBearing") || n.contains("PulleyBlockEntity");
    }

    private static void collectLive(ServerLevel level, AABB box, Object ship, boolean shipyard,
                                    Set<UUID> seen) {
        if (level == null || box == null) return;
        try {
            List<Entity> list = level.getEntitiesOfClass(Entity.class, box.inflate(48),
                    e -> isShipStructureEntity(e) && !isGlueEntity(e));
            for (Entity e : list) {
                if (e == null || seen.contains(e.getUUID())) continue;
                if (!belongsToShip(e, ship, level, shipyard)) continue;
                seen.add(e.getUUID());
            }
        } catch (Exception ignored) {}
    }

    /** @deprecated 用 {@link #captureGlueOnly} */
    public static List<EntityEntry> capture(ServerLevel worldLevel, Object ship,
                                            ServerLevel yardLevel, AABB yardAabb,
                                            int minX, int minY, int minZ) {
        List<EntityEntry> r = captureGlueOnly(worldLevel, ship, yardLevel, yardAabb, minX, minY, minZ);
        return r == null ? List.of() : r;
    }

    private static void collectGlueFromLevel(ServerLevel level, AABB query, Object ship, boolean alreadyShipyard,
                                             int minX, int minY, int minZ,
                                             Set<UUID> seen, List<EntityEntry> out, List<Entity> toDiscard,
                                             boolean[] truncated) {
        if (level == null || query == null) return;
        List<Entity> list;
        try {
            list = new ArrayList<>(level.getEntitiesOfClass(SuperGlueEntity.class, query));
        } catch (Throwable t) {
            try {
                list = level.getEntitiesOfClass(Entity.class, query, BlueprintShipEntities::isGlueEntity);
            } catch (Exception e) {
                return;
            }
        }
        for (Entity ent : list) {
            if (ent == null || seen.contains(ent.getUUID())) continue;
            if (out.size() >= MAX_ENTITIES) {
                truncated[0] = true;
                break;
            }
            captureOne(ent, ship, alreadyShipyard, minX, minY, minZ, seen, out, toDiscard);
        }
    }

    private static void collectDecorFromLevel(ServerLevel level, AABB query, Object ship, boolean alreadyShipyard,
                                              int minX, int minY, int minZ,
                                              Set<UUID> seen, List<EntityEntry> out, List<Entity> toDiscard,
                                              boolean[] truncated) {
        if (level == null || query == null) return;
        List<Entity> list;
        try {
            list = level.getEntitiesOfClass(Entity.class, query, BlueprintShipEntities::isDecorEntity);
        } catch (Exception e) {
            return;
        }
        for (Entity ent : list) {
            if (ent == null || seen.contains(ent.getUUID())) continue;
            if (out.size() >= MAX_ENTITIES) {
                truncated[0] = true;
                break;
            }
            captureOne(ent, ship, alreadyShipyard, minX, minY, minZ, seen, out, toDiscard);
        }
    }

    private static void collectStructuresFromLevel(ServerLevel level, AABB query, Object ship, boolean alreadyShipyard,
                                                   int minX, int minY, int minZ,
                                                   Set<UUID> seen, List<EntityEntry> out, boolean[] truncated) {
        collectStructuresFromLevel(level, query, ship, alreadyShipyard, minX, minY, minZ, seen, out, truncated,
                null, null, null, null);
    }

    private static void collectStructuresFromLevel(ServerLevel level, AABB query, Object ship, boolean alreadyShipyard,
                                                   int minX, int minY, int minZ,
                                                   Set<UUID> seen, List<EntityEntry> out, boolean[] truncated,
                                                   int[] worldSeen, List<BlockPos> occupiedAbs, int[] liveBlocks) {
        collectStructuresFromLevel(level, query, ship, alreadyShipyard, minX, minY, minZ, seen, out, truncated,
                worldSeen, occupiedAbs, liveBlocks, null);
    }

    private static void collectStructuresFromLevel(ServerLevel level, AABB query, Object ship, boolean alreadyShipyard,
                                                   int minX, int minY, int minZ,
                                                   Set<UUID> seen, List<EntityEntry> out, boolean[] truncated,
                                                   int[] worldSeen, List<BlockPos> occupiedAbs, int[] liveBlocks,
                                                   List<Entity> toDiscard) {
        if (level == null || query == null) return;
        List<Entity> list = new ArrayList<>();
        try {
            list.addAll(level.getEntitiesOfClass(AbstractContraptionEntity.class, query));
        } catch (Exception ignored) {}
        try {
            list.addAll(level.getEntitiesOfClass(Entity.class, query, e ->
                    isAssembledCandidate(e) && !(e instanceof AbstractContraptionEntity)));
        } catch (Exception e) {
            if (list.isEmpty()) return;
        }
        if (worldSeen != null) worldSeen[0] += list.size();
        for (Entity ent : list) {
            if (ent == null || seen.contains(ent.getUUID())) continue;
            if (out.size() >= MAX_ENTITIES) {
                truncated[0] = true;
                break;
            }
            captureOne(ent, ship, alreadyShipyard, minX, minY, minZ, seen, out, toDiscard, occupiedAbs, liveBlocks);
        }
    }

    /** 已组装炮/襟翼等；不含胶和装饰（那些另表收）。 */
    private static boolean isAssembledCandidate(Entity e) {
        if (e == null || e instanceof Player || e.isRemoved()) return false;
        if (isGlueEntity(e) || isDecorEntity(e) || isPhysicsEntity(e)) return false;
        if (e instanceof AbstractContraptionEntity) return true;
        return isShipStructureEntity(e);
    }

    private static boolean isPhysicsEntity(Entity e) {
        if (e == null) return false;
        String cn = e.getClass().getName();
        return cn.contains("VSPhysicsEntity") || cn.contains("physics.entity");
    }

    public static boolean isGlueEntity(Entity e) {
        if (e == null || e instanceof Player || e.isRemoved()) return false;
        String cn = e.getClass().getName();
        if (cn.contains("SuperGlueEntity")) return true;
        try {
            ResourceLocation id = EntityType.getKey(e.getType());
            if (id != null && id.toString().contains("super_glue")) return true;
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * 强力胶悬在两格之间，脚下方块常是空气；不能走 Contraption 那套 belongsToShip。
     * 盒子任一角在本船体素/claim 上即收下。
     */
    public static boolean glueBelongsToShip(Entity e, Object ship, Level level, boolean shipyardSpace) {
        if (e == null || ship == null) return false;
        if (level == null) level = e.level();
        long want = VS2ReflectionHelper.getShipId(ship);
        if (want <= 0) return false;
        AABB bb = e.getBoundingBox();
        Vec3 c = bb.getCenter();
        BlockPos[] pts = {
                BlockPos.containing(bb.minX + 0.01, bb.minY + 0.01, bb.minZ + 0.01),
                BlockPos.containing(bb.maxX - 0.01, bb.maxY - 0.01, bb.maxZ - 0.01),
                BlockPos.containing(c.x, c.y, c.z),
                e.blockPosition()
        };
        for (BlockPos p : pts) {
            if (voxelBelongsToShip(level, p, ship)) return true;
            Object managing = VS2ReflectionHelper.getShipManagingPos(level, p);
            if (managing != null && VS2ReflectionHelper.getShipId(managing) == want) return true;
        }
        if (shipyardSpace) {
            return VS2ReflectionHelper.chunkClaimContains(ship, e.blockPosition().getX() >> 4, e.blockPosition().getZ() >> 4);
        }
        Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, e.getX(), e.getY(), e.getZ());
        if (yard == null) return false;
        return VS2ReflectionHelper.chunkClaimContains(ship, (int) Math.floor(yard.x) >> 4, (int) Math.floor(yard.z) >> 4);
    }

    private static AABB glueYardBox(Entity ent, Object ship, boolean alreadyShipyard) {
        AABB bb = ent.getBoundingBox();
        if (alreadyShipyard) return bb;
        Vec3 a = VS2ReflectionHelper.worldPosToShipyard(ship, bb.minX, bb.minY, bb.minZ);
        Vec3 b = VS2ReflectionHelper.worldPosToShipyard(ship, bb.maxX, bb.maxY, bb.maxZ);
        if (a == null || b == null) return null;
        return new AABB(a, b);
    }

    private static void stampGlueBox(CompoundTag nbt, AABB yardBox, int minX, int minY, int minZ) {
        CompoundTag g = new CompoundTag();
        g.putDouble("minX", yardBox.minX - minX);
        g.putDouble("minY", yardBox.minY - minY);
        g.putDouble("minZ", yardBox.minZ - minZ);
        g.putDouble("maxX", yardBox.maxX - minX);
        g.putDouble("maxY", yardBox.maxY - minY);
        g.putDouble("maxZ", yardBox.maxZ - minZ);
        nbt.put("radarGlue", g);
        if (!nbt.contains("id", Tag.TAG_STRING) || nbt.getString("id").isEmpty()) {
            nbt.putString("id", "create:super_glue");
        }
    }

    private static boolean spawnGlue(ServerLevel level, CompoundTag nbt, BlockPos yardOrigin,
                                     int sx, int sz, Rotation rot) {
        if (level == null || nbt == null || !nbt.contains("radarGlue", Tag.TAG_COMPOUND)) return false;
        CompoundTag g = nbt.getCompound("radarGlue");
        AABB rel = new AABB(
                g.getDouble("minX"), g.getDouble("minY"), g.getDouble("minZ"),
                g.getDouble("maxX"), g.getDouble("maxY"), g.getDouble("maxZ"));
        Vec3 a = rotateRel(rel.minX, rel.minY, rel.minZ, sx, sz, rot);
        Vec3 b = rotateRel(rel.maxX, rel.maxY, rel.maxZ, sx, sz, rot);
        AABB box = new AABB(
                yardOrigin.getX() + a.x, yardOrigin.getY() + a.y, yardOrigin.getZ() + a.z,
                yardOrigin.getX() + b.x, yardOrigin.getY() + b.y, yardOrigin.getZ() + b.z);
        try {
            SuperGlueEntity glue = new SuperGlueEntity(level, box);
            return level.addFreshEntity(glue);
        } catch (Throwable t) {
            System.err.println("[ShipEntities] super glue spawn failed: " + t.getMessage());
            return false;
        }
    }

    public static boolean isDecorEntity(Entity e) {
        if (e == null || e instanceof Player || e.isRemoved()) return false;
        if (e instanceof HangingEntity || e instanceof ArmorStand) return true;
        String cn = e.getClass().getName();
        return cn.contains("SeatEntity") && !cn.contains("Contraption");
    }

    public static void deployGlueOnly(ServerLevel worldLevel, Object newShip, ServerLevel yardLevel,
                                      List<EntityEntry> entries, BlockPos assemblyCenter,
                                      BlockPos deployOrigin, int sizeX, int sizeZ, Rotation rot) {
        if (entries == null || entries.isEmpty()) return;
        List<EntityEntry> glue = new ArrayList<>();
        for (EntityEntry e : entries) {
            if (e == null || e.nbt() == null) continue;
            if (isContraptionNbt(e.nbt())) continue; // 旧蓝图里的 Contraption 跳过，靠方块+reassemble
            glue.add(e);
        }
        deploy(worldLevel, newShip, yardLevel, glue, assemblyCenter, deployOrigin, sizeX, sizeZ, rot, 0, 0, 0);
    }

    private static void captureOne(Entity ent, Object ship, boolean alreadyShipyard,
                                   int minX, int minY, int minZ,
                                   Set<UUID> seen, List<EntityEntry> out, List<Entity> toDiscard) {
        captureOne(ent, ship, alreadyShipyard, minX, minY, minZ, seen, out, toDiscard, null, null);
    }

    private static void captureOne(Entity ent, Object ship, boolean alreadyShipyard,
                                   int minX, int minY, int minZ,
                                   Set<UUID> seen, List<EntityEntry> out, List<Entity> toDiscard,
                                   List<BlockPos> occupiedAbs, int[] liveBlocks) {
        if (ent == null || seen.contains(ent.getUUID()) || out.size() >= MAX_ENTITIES) return;
        boolean glue = isGlueEntity(ent);
        if (glue) {
            if (!glueBelongsToShip(ent, ship, ent.level(), alreadyShipyard)) return;
        } else if (!belongsToShip(ent, ship, ent.level(), alreadyShipyard)
                && !cannonContraptionOnShip(ent, ship, ent.level(), alreadyShipyard)) {
            return;
        }

        AABB glueYard = glue ? glueYardBox(ent, ship, alreadyShipyard) : null;
        if (glue && glueYard == null) return;

        Vec3 yardPos;
        if (glue) {
            yardPos = new Vec3(glueYard.getCenter().x, glueYard.minY, glueYard.getCenter().z);
        } else if (alreadyShipyard) {
            yardPos = ent.position();
            // VS 常把船上实体的 getX/Y/Z 报成世界坐标；当脚不在 chunk claim 里时折回船坞。
            if (!VS2ReflectionHelper.chunkClaimContains(ship,
                    (int) Math.floor(yardPos.x) >> 4, (int) Math.floor(yardPos.z) >> 4)) {
                Vec3 converted = VS2ReflectionHelper.worldPosToShipyard(ship, ent.getX(), ent.getY(), ent.getZ());
                if (converted != null) yardPos = converted;
            }
        } else {
            yardPos = VS2ReflectionHelper.worldPosToShipyard(ship, ent.getX(), ent.getY(), ent.getZ());
            if (yardPos == null) {
                yardPos = null;
                try {
                    CompoundTag tmp = new CompoundTag();
                    if (ent.save(tmp) && tmp.contains("Contraption", Tag.TAG_COMPOUND)) {
                        CompoundTag a = tmp.getCompound("Contraption").getCompound("Anchor");
                        if (!a.isEmpty()) {
                            yardPos = new Vec3(a.getInt("X") + 0.5, a.getInt("Y") + 0.5, a.getInt("Z") + 0.5);
                        }
                    }
                } catch (Exception ignored) {}
                if (yardPos == null) return;
            }
        }

        CompoundTag nbt = new CompoundTag();
        if (!ent.save(nbt)) {
            if (!glue) return;
            nbt.putString("id", "create:super_glue");
        }

        int liveN = stampFullContraption(ent, nbt);
        if (liveBlocks != null) liveBlocks[0] += liveN;
        appendLiveOccupied(ent, occupiedAbs);
        stampControllerRelativeToShipyard(ent, ship, yardPos, nbt);

        Vec3 vmodCenter = vmodShipyardCenter(ship);
        if (!glue && vmodCenter != null) {
            vmodOnEntityCopy(nbt, vmodCenter);
            nbt.putBoolean(NBT_VMOD_SCHEM, true);
            nbt.remove("UUID");
            nbt.remove("UUIDMost");
            nbt.remove("UUIDLeast");
            CreateKineticRedeploy.sanitizeNbt(nbt);
            out.add(new EntityEntry(
                    yardPos.x - vmodCenter.x,
                    yardPos.y - vmodCenter.y,
                    yardPos.z - vmodCenter.z,
                    nbt));
            seen.add(ent.getUUID());
            if (toDiscard != null) toDiscard.add(ent);
            return;
        }

        nbt.remove("UUID");
        nbt.remove("UUIDMost");
        nbt.remove("UUIDLeast");
        CreateKineticRedeploy.sanitizeNbt(nbt);
        makeAnchorRelative(nbt, minX, minY, minZ);
        if (glue && glueYard != null) {
            stampGlueBox(nbt, glueYard, minX, minY, minZ);
        }

        out.add(new EntityEntry(yardPos.x - minX, yardPos.y - minY, yardPos.z - minZ, nbt));
        seen.add(ent.getUUID());
        if (toDiscard != null) toDiscard.add(ent);
    }

    /** Entity.save 有时只带进几格；直接 writeNBT(false) 才是完整炮管。 */
    private static int stampFullContraption(Entity ent, CompoundTag nbt) {
        if (ent == null || nbt == null) return 0;
        try {
            if (!(ent instanceof AbstractContraptionEntity ace)) return 0;
            Contraption c = ace.getContraption();
            if (c == null) return 0;
            CompoundTag written = c.writeNBT(false);
            if (written != null && !written.isEmpty()) {
                nbt.put("Contraption", written);
            }
            return c.getBlocks() == null ? 0 : c.getBlocks().size();
        } catch (Throwable t) {
            return 0;
        }
    }

    private static void appendLiveOccupied(Entity ent, List<BlockPos> occupiedAbs) {
        if (ent == null || occupiedAbs == null) return;
        try {
            if (!(ent instanceof AbstractContraptionEntity ace)) return;
            Contraption c = ace.getContraption();
            if (c == null || c.getBlocks() == null || c.anchor == null) return;
            for (StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
                if (info == null || info.pos() == null) continue;
                occupiedAbs.add(c.anchor.offset(info.pos()));
            }
        } catch (Throwable ignored) {}
    }

    /** CBC 挂座在船坞、实体在世界时，ControllerRelative 会混用两套坐标。 */
    private static void stampControllerRelativeToShipyard(Entity ent, Object ship, Vec3 yardPos, CompoundTag nbt) {
        if (ent == null || ship == null || yardPos == null || nbt == null) return;
        BlockPos ctrl = null;
        try {
            Class<?> cl = ent.getClass();
            while (cl != null && ctrl == null) {
                try {
                    java.lang.reflect.Field f = cl.getDeclaredField("controllerPos");
                    f.setAccessible(true);
                    Object v = f.get(ent);
                    if (v instanceof BlockPos bp) ctrl = bp;
                } catch (NoSuchFieldException ignored) {}
                cl = cl.getSuperclass();
            }
        } catch (Throwable ignored) {}
        if (ctrl == null && nbt.contains("ControllerRelative", Tag.TAG_COMPOUND)) {
            try {
                BlockPos rel = NbtUtils.readBlockPos(nbt.getCompound("ControllerRelative"));
                ctrl = ent.blockPosition().offset(rel);
            } catch (Exception ignored) {}
        }
        if (ctrl == null) return;
        BlockPos yardCtrl = ctrl;
        if (!VS2ReflectionHelper.chunkClaimContains(ship, ctrl.getX() >> 4, ctrl.getZ() >> 4)) {
            Vec3 y = VS2ReflectionHelper.worldPosToShipyard(ship,
                    ctrl.getX() + 0.5, ctrl.getY() + 0.5, ctrl.getZ() + 0.5);
            if (y != null) yardCtrl = BlockPos.containing(y.x, y.y, y.z);
        }
        BlockPos yardEnt = BlockPos.containing(yardPos.x, yardPos.y, yardPos.z);
        nbt.put("ControllerRelative", NbtUtils.writeBlockPos(yardCtrl.subtract(yardEnt)));
    }

    private static void collectFromLevel(ServerLevel level, AABB query, Object ship, boolean alreadyShipyard,
                                         int minX, int minY, int minZ,
                                         Set<UUID> seen, List<EntityEntry> out, List<Entity> toDiscard) {
        if (level == null || query == null) return;
        List<Entity> list;
        try {
            list = level.getEntitiesOfClass(Entity.class, query, BlueprintShipEntities::isShipStructureEntity);
        } catch (Exception e) {
            return;
        }
        for (Entity ent : list) {
            if (ent == null || seen.contains(ent.getUUID())) continue;
            if (out.size() >= MAX_ENTITIES) break;
            captureOne(ent, ship, alreadyShipyard, minX, minY, minZ, seen, out, toDiscard);
        }
    }

    /**
     * 船坞体素是否属于 {@code ship}。AABB 会包到旁边船的区块，必须按占用船 / chunk claim 过滤。
     */
    public static boolean voxelBelongsToShip(Level level, BlockPos pos, Object ship) {
        if (level == null || pos == null || ship == null) return false;
        long want = VS2ReflectionHelper.getShipId(ship);
        if (want <= 0) return false;
        Object occupying = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (occupying != null) {
            long id = VS2ReflectionHelper.getShipId(occupying);
            if (id > 0) return id == want;
        }
        return VS2ReflectionHelper.chunkClaimContains(ship, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /**
     * 刚拆回的 CBCMS/CBCAT 长炮管可能还没进 VS claim。占用盒内、且没有别的船占用的实心块也收。
     */
    public static boolean voxelBelongsToShipOrCannonExtent(Level level, BlockPos pos, Object ship, AABB cannonExtent) {
        if (voxelBelongsToShip(level, pos, ship)) return true;
        if (cannonExtent == null || pos == null) return false;
        if (!cannonExtent.intersects(pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)) {
            return false;
        }
        Object occupying = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (occupying == null) return true;
        long id = VS2ReflectionHelper.getShipId(occupying);
        long want = VS2ReflectionHelper.getShipId(ship);
        return id > 0 && id == want;
    }

    /**
     * 入库范围盒会 inflate 几十格（炮管伸出船体）。必须用船身份过滤，
     * 否则附近小船的 TAOV/CBC 炮塔 Contraption 会被拆掉、写进大船蓝图。
     */
    public static boolean belongsToShip(Entity e, Object ship, Level level) {
        return belongsToShip(e, ship, level, false);
    }

    public static boolean belongsToShip(Entity e, Object ship, Level level, boolean shipyardSpace) {
        if (e == null || ship == null) return false;
        long want = VS2ReflectionHelper.getShipId(ship);
        if (want <= 0) return false;
        if (level == null) level = e.level();

        // 挂载关系最准。炮管 AABB 伸进旁边小船时，不要因为扫到别人就当成外船。
        Object mounted = shipMountedTo(e);
        if (mounted != null) {
            long id = VS2ReflectionHelper.getShipId(mounted);
            if (id > 0) return id == want;
        }

        // CBC/Create 组装炮活在世界空气里：脚下没有船体，getShipManagingPos 经常是 null。
        // Contraption.Anchor 是船坞坐标，claim 能对上才是本船的炮（别人的 Anchor 在别的船坞区）。
        BlockPos anchor = liveContraptionAnchor(e);
        if (anchor != null) {
            return VS2ReflectionHelper.chunkClaimContains(ship, anchor.getX() >> 4, anchor.getZ() >> 4);
        }

        Object atOrigin = VS2ReflectionHelper.getShipManagingPos(level, e.blockPosition());
        if (atOrigin != null) {
            long id = VS2ReflectionHelper.getShipId(atOrigin);
            if (id > 0) return id == want;
        }

        boolean ours = false;
        boolean foreign = false;
        for (Vec3 p : entityShipProbes(e)) {
            Object managing = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(p.x, p.y, p.z));
            if (managing == null) continue;
            long id = VS2ReflectionHelper.getShipId(managing);
            if (id <= 0) continue;
            if (id == want) ours = true;
            else foreign = true;
        }
        if (ours) return true;
        if (foreign) return false;

        if (!shipyardSpace) return false;
        BlockPos feet = e.blockPosition();
        return VS2ReflectionHelper.chunkClaimContains(ship, feet.getX() >> 4, feet.getZ() >> 4);
    }

    /**
     * CBC / CBCMS / CBCAT 组装炮：Anchor 经常是世界坐标，{@link #belongsToShip} 会直接否决。
     * 挂座 {@code controllerPos} 在本船 claim / 占用里才算本船的炮。
     */
    public static boolean cannonContraptionOnShip(Entity e, Object ship, Level level, boolean shipyardSpace) {
        if (e == null || ship == null) return false;
        if (belongsToShip(e, ship, level, shipyardSpace)) return true;
        long want = VS2ReflectionHelper.getShipId(ship);
        if (want <= 0) return false;
        if (level == null) level = e.level();
        BlockPos ctrl = null;
        try {
            Class<?> cl = e.getClass();
            while (cl != null && ctrl == null) {
                try {
                    java.lang.reflect.Field f = cl.getDeclaredField("controllerPos");
                    f.setAccessible(true);
                    Object v = f.get(e);
                    if (v instanceof BlockPos bp) ctrl = bp;
                } catch (NoSuchFieldException ignored) {}
                cl = cl.getSuperclass();
            }
        } catch (Throwable ignored) {}
        if (ctrl == null) return false;
        if (VS2ReflectionHelper.chunkClaimContains(ship, ctrl.getX() >> 4, ctrl.getZ() >> 4)) return true;
        Object managing = VS2ReflectionHelper.getShipManagingPos(level, ctrl);
        if (managing != null && VS2ReflectionHelper.getShipId(managing) == want) return true;
        if (level.isLoaded(ctrl)) {
            BlockEntity be = level.getBlockEntity(ctrl);
            if (BlueprintControlCraft.looksLikeCbcCannonMount(be) && voxelBelongsToShip(level, ctrl, ship)) {
                return true;
            }
        }
        return false;
    }

    @javax.annotation.Nullable
    private static BlockPos liveContraptionAnchor(Entity e) {
        try {
            if (e instanceof AbstractContraptionEntity ace) {
                Contraption c = ace.getContraption();
                if (c != null && c.anchor != null) return c.anchor;
            } else {
                return null;
            }
        } catch (Throwable ignored) {}
        try {
            CompoundTag tmp = new CompoundTag();
            if (e.save(tmp) && tmp.contains("Contraption", Tag.TAG_COMPOUND)) {
                return readNbtPos(tmp.getCompound("Contraption"), "Anchor");
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Vec3[] entityShipProbes(Entity e) {
        AABB bb = e.getBoundingBox();
        Vec3 pos = e.position();
        Vec3 mid = bb.getCenter();
        return new Vec3[]{
                pos,
                mid,
                new Vec3(pos.x, bb.minY + 0.1, pos.z),
                new Vec3(mid.x, bb.minY + 0.1, mid.z)
        };
    }

    @javax.annotation.Nullable
    private static Object shipMountedTo(Entity e) {
        try {
            Class<?> kt = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt");
            try {
                return kt.getMethod("getShipMountedTo", Entity.class).invoke(null, e);
            } catch (NoSuchMethodException ignored) {}
            try {
                Object data = kt.getMethod("getShipMountedToData", Entity.class).invoke(null, e);
                if (data == null) return null;
                for (String n : new String[]{"getShip", "ship"}) {
                    try {
                        var m = data.getClass().getMethod(n);
                        Object r = m.invoke(data);
                        if (r != null) return r;
                    } catch (ReflectiveOperationException ignored) {}
                }
            } catch (NoSuchMethodException ignored) {}
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean isShipStructureEntity(Entity e) {
        if (e == null || e instanceof Player || e.isRemoved()) return false;
        String cn = e.getClass().getName();
        if (cn.contains("SuperGlueEntity")) return true;
        if (cn.contains("AbstractContraptionEntity") || cn.contains("ContraptionEntity")) return true;
        if (cn.contains("PitchOrientedContraption")) return true;
        if (cn.contains("FlapContraption")) return true;
        try {
            ResourceLocation id = EntityType.getKey(e.getType());
            if (id != null) {
                String s = id.toString();
                if (s.contains("super_glue") || s.contains("contraption") || s.contains("cannon_comp")
                        || s.contains("pitch_contraption") || s.contains("flap_contraption")) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) {
            String n = c.getName();
            if (n.endsWith("AbstractContraptionEntity") || n.endsWith("SuperGlueEntity")
                    || n.endsWith("OrientedContraptionEntity")) return true;
        }
        return false;
    }

    public static void deploy(ServerLevel worldLevel, Object newShip, ServerLevel yardLevel,
                              List<EntityEntry> entries, BlockPos assemblyCenter,
                              BlockPos deployOrigin, int sizeX, int sizeZ, Rotation rot,
                              int captureMinX, int captureMinY, int captureMinZ) {
        if (entries == null || entries.isEmpty() || newShip == null || deployOrigin == null) return;
        if (rot == null) rot = Rotation.NONE;
        if (yardLevel == null) yardLevel = worldLevel;
        if (assemblyCenter == null) assemblyCenter = deployOrigin;

        int sx = Math.max(1, sizeX);
        int sz = Math.max(1, sizeZ);

        // 新船坞原点：用组装公式把 deployOrigin 映射过去（与方块一致，不受 AABB 边距影响）
        BlockPos yardOrigin = VS2ReflectionHelper.assemblyWorldToShipyard(newShip, assemblyCenter, deployOrigin);

        Vec3 vmodCenter = vmodShipyardCenter(newShip);
        int ok = 0, fail = 0, glueN = 0, contra = 0, empty = 0;
        for (EntityEntry entry : entries) {
            if (entry == null || entry.nbt() == null || entry.nbt().isEmpty()) continue;
            try {
                CompoundTag nbt = entry.nbt().copy();
                boolean vmod = nbt.getBoolean(NBT_VMOD_SCHEM) && vmodCenter != null;

                Vec3 rotated;
                double yardX, yardY, yardZ;
                if (vmod) {
                    rotated = rotateAroundOrigin(entry.relX(), entry.relY(), entry.relZ(), rot);
                    yardX = vmodCenter.x + rotated.x;
                    yardY = vmodCenter.y + rotated.y;
                    yardZ = vmodCenter.z + rotated.z;
                    vmodOnEntityPaste(nbt, vmodCenter, rot);
                } else {
                    rotated = rotateRel(entry.relX(), entry.relY(), entry.relZ(), sx, sz, rot);
                    yardX = yardOrigin.getX() + rotated.x;
                    yardY = yardOrigin.getY() + rotated.y;
                    yardZ = yardOrigin.getZ() + rotated.z;
                    restoreAnchorAbsolute(nbt, yardOrigin.getX(), yardOrigin.getY(), yardOrigin.getZ(), sx, sz, rot);
                    restoreControllerRelative(nbt, rot);
                }

                nbt.put("Pos", doubleList(yardX, yardY, yardZ));
                nbt.remove("UUID");

                ServerLevel spawnLevel = yardLevel;
                if (spawnGlue(spawnLevel, nbt, yardOrigin, sx, sz, rot)) {
                    glueN++;
                    continue;
                }

                Optional<Entity> created = EntityType.create(nbt, spawnLevel);
                if (created.isEmpty()) {
                    empty++;
                    fail++;
                    continue;
                }
                Entity ent = created.get();
                ent.moveTo(yardX, yardY, yardZ, ent.getYRot(), ent.getXRot());
                if (isContraptionNbt(nbt)) contra++;
                if (!spawnLevel.addFreshEntity(ent)) {
                    fail++;
                    continue;
                }
                if (ent instanceof PitchOrientedContraptionEntity poce
                        && !bindCbcPoceToShipMount(poce, spawnLevel, newShip)) {
                    // 未绑挂座的 POCE 会 disassemble 到错误坐标或变成各地玩家附近的 Flywheel 虚影
                    try { poce.discard(); } catch (Exception ignored) {}
                    fail++;
                    continue;
                }
                ok++;
            } catch (Exception e) {
                fail++;
                System.err.println("[ShipEntities] spawn failed: " + e.getMessage());
            }
        }
        AgentDebugLog.emit("Y2", "BlueprintShipEntities.deploy", "spawn",
                "{\"ok\":" + ok + ",\"fail\":" + fail + ",\"empty\":" + empty
                        + ",\"glue\":" + glueN + ",\"contra\":" + contra
                        + ",\"vmod\":" + (vmodCenter != null) + "}", true);
    }

    /**
     * 把放出的 CBC 俯仰结构绑回本船炮座，并写回 {@code controllerPos}。
     * 绑不上就返回 false，调用方应 {@code discard}（不要 {@code disassemble}，以免在世界坐标吐方块）。
     */
    private static boolean bindCbcPoceToShipMount(PitchOrientedContraptionEntity poce,
                                                  ServerLevel yard, Object ship) {
        if (poce == null || yard == null || ship == null) return false;
        BlockEntity mount = resolveCbcMountForPoce(poce, yard, ship);
        if (mount == null) return false;
        try {
            if (mount instanceof CannonMountBlockEntity cm) {
                cm.attach(poce);
                invokeResetContraptionOffset(cm);
                setPoceControllerPos(poce, cm.getBlockPos());
                return cm.isAttachedTo(poce) && poce.getController() != null;
            }
            if (mount instanceof FixedCannonMountBlockEntity fm) {
                fm.attach(poce);
                invokeResetContraptionOffset(fm);
                setPoceControllerPos(poce, fm.getBlockPos());
                return fm.isAttachedTo(poce) && poce.getController() != null;
            }
        } catch (Exception e) {
            System.err.println("[ShipEntities] bind CBC poce failed: " + e.getMessage());
        }
        return false;
    }

    private static BlockEntity resolveCbcMountForPoce(PitchOrientedContraptionEntity poce,
                                                      ServerLevel yard, Object ship) {
        ControlPitchContraption ctrl = poce.getController();
        if (ctrl instanceof BlockEntity be
                && BlueprintControlCraft.looksLikeCbcCannonMount(be)
                && voxelBelongsToShip(yard, be.getBlockPos(), ship)) {
            return be;
        }
        BlockPos hint = null;
        try {
            Contraption c = poce.getContraption();
            if (c != null && c.anchor != null) hint = c.anchor;
        } catch (Throwable ignored) {}
        if (hint == null) hint = poce.blockPosition();
        BlockEntity near = findClosestCbcMount(yard, ship, hint, 12);
        if (near != null) return near;
        return null;
    }

    private static BlockEntity findClosestCbcMount(ServerLevel yard, Object ship, BlockPos hint, int maxManhattan) {
        AABB yardBox = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yardBox == null || hint == null) return null;
        int minX = (int) Math.floor(yardBox.minX);
        int minY = (int) Math.floor(yardBox.minY);
        int minZ = (int) Math.floor(yardBox.minZ);
        int maxX = (int) Math.ceil(yardBox.maxX);
        int maxY = (int) Math.ceil(yardBox.maxY);
        int maxZ = (int) Math.ceil(yardBox.maxZ);
        BlockEntity best = null;
        int bestD = Integer.MAX_VALUE;
        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!yard.isLoaded(pos)) continue;
                    if (!voxelBelongsToShip(yard, pos, ship)) continue;
                    BlockEntity be = yard.getBlockEntity(pos);
                    if (!BlueprintControlCraft.looksLikeCbcCannonMount(be)) continue;
                    int d = pos.distManhattan(hint);
                    if (d < bestD) {
                        bestD = d;
                        best = be;
                    }
                }
            }
        }
        if (best == null || bestD > maxManhattan) return null;
        return best;
    }

    private static void invokeResetContraptionOffset(BlockEntity mount) {
        try {
            java.lang.reflect.Method m = mount.getClass().getDeclaredMethod("resetContraptionToOffset");
            m.setAccessible(true);
            m.invoke(mount);
        } catch (Exception ignored) {}
    }

    private static void setPoceControllerPos(PitchOrientedContraptionEntity poce, BlockPos mountPos) {
        if (poce == null || mountPos == null) return;
        try {
            java.lang.reflect.Field f = PitchOrientedContraptionEntity.class.getDeclaredField("controllerPos");
            f.setAccessible(true);
            f.set(poce, mountPos);
        } catch (Exception ignored) {}
    }

    /** 出库后丢掉仍未绑挂座的 CBC 虚影，再尝试从船体 assemble。 */
    public static void scheduleDiscardUnattachedCbcGhosts(MinecraftServer server, ServerLevel worldLevel,
                                                          ServerLevel yardLevel, Object ship) {
        if (server == null || ship == null) return;
        int t0 = server.getTickCount();
        for (int d : new int[]{2, 10, 40}) {
            final int delay = d;
            server.tell(new TickTask(t0 + delay, () -> {
                int n = discardUnattachedCbcGhosts(worldLevel, yardLevel, ship);
                // 长炮管 VS claim 可能晚几 tick 才扩上，不能只在扫到虚影时才 assemble。
                if (yardLevel != null) {
                    BlueprintContraptionPrep.tryReassembleCbcMounts(yardLevel, ship);
                }
                AgentDebugLog.emit("Y2", "BlueprintShipEntities.discardUnattachedCbc", "scrub",
                        "{\"n\":" + n + ",\"delay\":" + delay + "}", true);
            }));
        }
    }

    private static int discardUnattachedCbcGhosts(ServerLevel worldLevel, ServerLevel yardLevel, Object ship) {
        if (ship == null) return 0;
        Set<UUID> seen = new HashSet<>();
        int n = 0;
        n += discardUnattachedIn(worldLevel, VS2ReflectionHelper.getShipAABB(ship), ship, false, seen);
        if (yardLevel != null) {
            n += discardUnattachedIn(yardLevel, VS2ReflectionHelper.getShipyardAABB(ship), ship, true, seen);
        }
        return n;
    }

    private static int discardUnattachedIn(ServerLevel level, AABB box, Object ship, boolean shipyardSpace,
                                           Set<UUID> seen) {
        if (level == null || box == null) return 0;
        int n = 0;
        try {
            List<PitchOrientedContraptionEntity> list = level.getEntitiesOfClass(
                    PitchOrientedContraptionEntity.class, box.inflate(256.0));
            for (PitchOrientedContraptionEntity poce : list) {
                if (poce == null || seen.contains(poce.getUUID()) || !poce.isAlive()) continue;
                if (!cannonContraptionOnShip(poce, ship, level, shipyardSpace)) continue;
                seen.add(poce.getUUID());
                ControlPitchContraption ctrl = poce.getController();
                if (ctrl != null && ctrl.isAttachedTo(poce)) continue;
                try { poce.discard(); } catch (Exception ignored) {}
                n++;
            }
        } catch (Exception ignored) {}
        return n;
    }

    public static boolean isContraptionNbt(CompoundTag nbt) {
        if (nbt == null) return false;
        if (nbt.contains("Contraption", Tag.TAG_COMPOUND)) return true;
        if (nbt.contains("id", Tag.TAG_STRING)) {
            String id = nbt.getString("id");
            return id.contains("contraption") || id.contains("cannon_comp");
        }
        return false;
    }

    /** 出库后 Contraption 才把 getBlocks 填满；延迟从船坞清掉叠着的炮管体素。 */
    public static void scheduleStripLive(MinecraftServer server, ServerLevel worldLevel,
                                         ServerLevel yardLevel, Object ship) {
        if (server == null || ship == null || yardLevel == null) return;
        int t0 = server.getTickCount();
        for (int d : new int[]{2, 10, 40}) {
            final int delay = d;
            server.tell(new TickTask(t0 + delay, () -> {
                int n = stripLiveAssembled(worldLevel, yardLevel, ship);
                AgentDebugLog.emit("Y2", "BlueprintShipEntities.stripLiveAssembled", "strip",
                        "{\"n\":" + n + ",\"delay\":" + delay + "}", true);
            }));
        }
    }

    private static int stripLiveAssembled(ServerLevel worldLevel, ServerLevel yardLevel, Object ship) {
        if (ship == null || yardLevel == null) return 0;
        Set<UUID> seen = new HashSet<>();
        int n = 0;
        n += stripLiveIn(worldLevel, VS2ReflectionHelper.getShipAABB(ship), ship, false, seen, yardLevel);
        n += stripLiveIn(yardLevel, VS2ReflectionHelper.getShipyardAABB(ship), ship, true, seen, yardLevel);
        return n;
    }

    private static int stripLiveIn(ServerLevel queryLevel, AABB box, Object ship, boolean shipyardSpace,
                                   Set<UUID> seen, ServerLevel yardLevel) {
        if (queryLevel == null || box == null || yardLevel == null) return 0;
        int n = 0;
        try {
            List<AbstractContraptionEntity> list = queryLevel.getEntitiesOfClass(
                    AbstractContraptionEntity.class, box.inflate(128.0));
            for (AbstractContraptionEntity ace : list) {
                if (ace == null || seen.contains(ace.getUUID())) continue;
                if (!belongsToShip(ace, ship, queryLevel, shipyardSpace)) continue;
                seen.add(ace.getUUID());
                Contraption c = ace.getContraption();
                if (c == null) continue;
                try {
                    c.removeBlocksFromWorld(yardLevel, BlockPos.ZERO);
                } catch (Throwable ignored) {}
                n += stripContraptionWorldBlocks(ace, yardLevel);
            }
        } catch (Exception ignored) {}
        return n;
    }

    /** 放出已组装实体前，把 Contraption 占用的船坞方块清掉，避免实体+方块叠两份。 */
    private static int stripContraptionWorldBlocks(Entity ent, ServerLevel level) {
        if (ent == null || level == null) return 0;
        try {
            if (ent instanceof AbstractContraptionEntity ace) {
                Contraption c = ace.getContraption();
                if (c != null && c.getBlocks() != null && c.anchor != null) {
                    int n = 0;
                    for (StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
                        if (info == null || info.pos() == null) continue;
                        n += stripOccupiedIfPresent(level, c.anchor.offset(info.pos()));
                    }
                    if (n > 0) {
                        System.out.println("[ShipEntities] stripped " + n + " assembled blocks for "
                                + ent.getClass().getSimpleName());
                    }
                    return n;
                }
            }
            return 0;
        } catch (Exception e) {
            System.err.println("[ShipEntities] strip assembled blocks failed: " + e.getMessage());
            return 0;
        }
    }

    /** VMod copy：船坞 AABB 中心，与 {@code CreateContraptionsCompat} / {@code CaptureCtx.ofShip} 相同。 */
    @javax.annotation.Nullable
    public static Vec3 vmodShipyardCenter(Object ship) {
        AABB b = VS2ReflectionHelper.getShipyardAABB(ship);
        if (b == null) return null;
        return new Vec3(
                (b.maxX - b.minX) * 0.5 + b.minX,
                (b.maxY - b.minY) * 0.5 + b.minY,
                (b.maxZ - b.minZ) * 0.5 + b.minZ);
    }

    /** VMod {@code CreateContraptionsCompat.onEntityCopy}：Anchor -= shipCenter */
    private static void vmodOnEntityCopy(CompoundTag tag, Vec3 shipCenter) {
        if (tag == null || shipCenter == null || !tag.contains("Contraption", Tag.TAG_COMPOUND)) return;
        CompoundTag c = tag.getCompound("Contraption");
        BlockPos abs = readNbtPos(c, "Anchor");
        if (abs == null) return;
        int x = (int) (abs.getX() - shipCenter.x);
        int y = (int) (abs.getY() - shipCenter.y);
        int z = (int) (abs.getZ() - shipCenter.z);
        c.put("Anchor", NbtUtils.writeBlockPos(new BlockPos(x, y, z)));
    }

    /** VMod {@code CreateContraptionsCompat.onEntityPaste}：Anchor += shipCenter */
    private static void vmodOnEntityPaste(CompoundTag tag, Vec3 shipCenter, Rotation rot) {
        if (tag == null || shipCenter == null || !tag.contains("Contraption", Tag.TAG_COMPOUND)) return;
        CompoundTag c = tag.getCompound("Contraption");
        BlockPos rel = readNbtPos(c, "Anchor");
        if (rel == null) return;
        Vec3 r = rotateAroundOrigin(rel.getX(), rel.getY(), rel.getZ(), rot);
        int x = (int) (r.x + shipCenter.x);
        int y = (int) (r.y + shipCenter.y);
        int z = (int) (r.z + shipCenter.z);
        c.put("Anchor", NbtUtils.writeBlockPos(new BlockPos(x, y, z)));
    }

    private static Vec3 rotateAroundOrigin(double x, double y, double z, Rotation rot) {
        if (rot == null || rot == Rotation.NONE) return new Vec3(x, y, z);
        return switch (rot) {
            case CLOCKWISE_90 -> new Vec3(-z, y, x);
            case CLOCKWISE_180 -> new Vec3(-x, y, -z);
            case COUNTERCLOCKWISE_90 -> new Vec3(z, y, -x);
            default -> new Vec3(x, y, z);
        };
    }

    private static ListTag doubleList(double x, double y, double z) {
        ListTag t = new ListTag();
        t.add(DoubleTag.valueOf(x));
        t.add(DoubleTag.valueOf(y));
        t.add(DoubleTag.valueOf(z));
        return t;
    }

    private static int stripOccupiedIfPresent(ServerLevel level, BlockPos at) {
        if (at == null || !level.isLoaded(at)) return 0;
        BlockEntity be = level.getBlockEntity(at);
        if (be != null && looksLikeMountBe(be)) return 0;
        if (level.getBlockState(at).isAir()) return 0;
        level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        return 1;
    }

    private static void makeAnchorRelative(CompoundTag entityNbt, int minX, int minY, int minZ) {
        if (!entityNbt.contains("Contraption", Tag.TAG_COMPOUND)) return;
        CompoundTag c = entityNbt.getCompound("Contraption");
        BlockPos abs = readNbtPos(c, "Anchor");
        if (abs == null) return;
        c.put("Anchor", NbtUtils.writeBlockPos(abs.offset(-minX, -minY, -minZ)));
    }

    private static void restoreAnchorAbsolute(CompoundTag entityNbt,
                                              int newMinX, int newMinY, int newMinZ,
                                              int sx, int sz, Rotation rot) {
        if (!entityNbt.contains("Contraption", Tag.TAG_COMPOUND)) return;
        CompoundTag c = entityNbt.getCompound("Contraption");
        BlockPos rel = readNbtPos(c, "Anchor");
        if (rel == null) return;
        BlockPos local = BlueprintIO.rotateLocal(rel.getX(), rel.getY(), rel.getZ(), sx, sz, rot);
        c.put("Anchor", NbtUtils.writeBlockPos(
                new BlockPos(newMinX + local.getX(), newMinY + local.getY(), newMinZ + local.getZ())));
    }

    private static void restoreControllerRelative(CompoundTag entityNbt, Rotation rot) {
        if (entityNbt == null || rot == null || rot == Rotation.NONE) return;
        if (!entityNbt.contains("ControllerRelative", Tag.TAG_COMPOUND)) return;
        BlockPos rel = NbtUtils.readBlockPos(entityNbt.getCompound("ControllerRelative"));
        BlockPos rotated = switch (rot) {
            case CLOCKWISE_90 -> new BlockPos(-rel.getZ(), rel.getY(), rel.getX());
            case CLOCKWISE_180 -> new BlockPos(-rel.getX(), rel.getY(), -rel.getZ());
            case COUNTERCLOCKWISE_90 -> new BlockPos(rel.getZ(), rel.getY(), -rel.getX());
            default -> rel;
        };
        entityNbt.put("ControllerRelative", NbtUtils.writeBlockPos(rotated));
    }

    private static Vec3 rotateRel(double x, double y, double z, int sizeX, int sizeZ, Rotation rot) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        double fx = x - ix;
        double fy = y - iy;
        double fz = z - iz;
        BlockPos p = BlueprintIO.rotateLocal(ix, iy, iz, sizeX, sizeZ, rot);
        return new Vec3(p.getX() + fx, p.getY() + fy, p.getZ() + fz);
    }

    public static ListTag saveList(List<EntityEntry> entries) {
        ListTag list = new ListTag();
        if (entries == null) return list;
        for (EntityEntry e : entries) {
            if (e != null) list.add(e.save());
        }
        return list;
    }

    public static List<EntityEntry> loadList(ListTag list) {
        List<EntityEntry> out = new ArrayList<>();
        if (list == null) return out;
        for (int i = 0; i < list.size(); i++) {
            EntityEntry e = EntityEntry.load(list.getCompound(i));
            if (e != null) out.add(e);
        }
        return out;
    }
}
