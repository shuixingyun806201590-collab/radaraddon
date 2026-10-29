package com.yourname.radaraddon.blueprint;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
/**
 * 方块 NBT 捕获/放出：
 * <ul>
 *   <li>完整存船：组船前写入 BE，让 VS {@code relocateBlock} 带走 Items / Copycats 伪装</li>
 *   <li>组船后按组装公式定位船坞坐标，再做 ControlCraft remapping + DriveByWire 强制灌网</li>
 * </ul>
 */
public final class BlueprintBlockNbt {
    private BlueprintBlockNbt() {}
    public record CaptureCtx(long shipId, double centerX, double centerY, double centerZ,
                             List<Object> allShips, Map<Long, org.joml.Vector3d> allCenters) {
        public CaptureCtx(long shipId, double centerX, double centerY, double centerZ) {
            this(shipId, centerX, centerY, centerZ, null, null);
        }

        public static CaptureCtx ofShip(Object ship) {
            long id = VS2ReflectionHelper.getShipId(ship);
            AABB aabb = VS2ReflectionHelper.getShipyardAABB(ship);
            if (aabb == null) {
                return new CaptureCtx(id, 0, 0, 0);
            }
            return new CaptureCtx(id,
                    (aabb.maxX - aabb.minX) / 2.0 + aabb.minX,
                    (aabb.maxY - aabb.minY) / 2.0 + aabb.minY,
                    (aabb.maxZ - aabb.minZ) / 2.0 + aabb.minZ);
        }

        /** 主船 + 附属船一并交给 ControlCraft ICopyableBlock.onCopy */
        public CaptureCtx withShips(List<Object> ships, Map<Long, org.joml.Vector3d> centers) {
            return new CaptureCtx(shipId, centerX, centerY, centerZ, ships, centers);
        }
    }
    /**
     * 捕获 BE NBT：
     * <ol>
     *   <li>完整 metadata（含容器 / Copycats）</li>
     *   <li>ControlCraft {@code writeCompact} 覆盖 {@code saveloads}（火控链接、船舵参数等）</li>
     *   <li>ICopyableBlock.onCopy 合并重映射字段（如 HellFire compact），不覆盖已有 saveloads</li>
     * </ol>
     */
    public static CompoundTag captureBeTag(ServerLevel level, BlockPos pos, BlockState state,
                                           BlockEntity be, Object ship, CaptureCtx ctx) {
        if (be == null && !(state.getBlock() instanceof EntityBlock)) return null;

        CompoundTag tag = null;
        if (be != null) {
            try {
                tag = be.saveWithFullMetadata();
            } catch (Exception e) {
                System.err.println("[BlueprintNbt] saveWithFullMetadata failed @ "
                        + pos.toShortString() + ": " + e.getMessage());
            }
            CompoundTag compact = tryWriteCompact(be);
            if (compact != null && !compact.isEmpty()) {
                tag = mergeBeTags(tag, compact, true);
            }
        }

        CompoundTag copied = tryOnCopy(level, pos, state, be, ship, ctx);
        if (copied != null && !copied.isEmpty()) {
            // onCopy 可能缺 saveloads（HellFire 找不到 director 时甚至返回 null，已在上面处理）
            tag = mergeBeTags(tag, copied, false);
        }

        if (tag == null || tag.isEmpty()) return null;
        // 清掉会指向即将删除之附属船的 live companion，保留 compact 供 paste 重映射
        BlueprintControlCraft.sanitizeStaleCompanionIds(tag, null);
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.sanitizeNbt(tag);
        CopycatMaterialNbt.stamp(tag, be);
        if (be != null && ctx != null) {
            List<Object> ships = ctx.allShips();
            if (ships == null || ships.isEmpty()) {
                ships = ship == null ? List.of() : List.of(ship);
            }
            Map<Long, Vector3d> centers = ctx.allCenters();
            if (centers == null && ctx.shipId() > 0) {
                centers = Map.of(ctx.shipId(), new Vector3d(ctx.centerX(), ctx.centerY(), ctx.centerZ()));
            }
            BlueprintVModGraph.onBlockCopy(level, pos, state, be, tag, ships, centers);
        }
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.sanitizeNbt(tag);
        tag.remove("x");
        tag.remove("y");
        tag.remove("z");
        return tag;
    }

    /**
     * @param preferSrcSaveLoads true：用 src 的 saveloads 覆盖 dest（writeCompact 场景）
     */
    private static CompoundTag mergeBeTags(CompoundTag dest, CompoundTag src, boolean preferSrcSaveLoads) {
        if (src == null || src.isEmpty()) return dest;
        if (dest == null || dest.isEmpty()) return src.copy();
        CompoundTag out = dest.copy();
        if (src.contains("saveloads", Tag.TAG_COMPOUND)) {
            if (preferSrcSaveLoads || !out.contains("saveloads", Tag.TAG_COMPOUND)) {
                out.put("saveloads", src.getCompound("saveloads").copy());
            }
        }
        if (src.contains("compact", Tag.TAG_COMPOUND)) {
            out.put("compact", src.getCompound("compact").copy());
        }
        for (String key : src.getAllKeys()) {
            if ("x".equals(key) || "y".equals(key) || "z".equals(key) || "id".equals(key)) continue;
            if ("saveloads".equals(key) || "compact".equals(key)) continue;
            if (!out.contains(key)) {
                Tag t = src.get(key);
                if (t != null) out.put(key, t.copy());
            }
        }
        return out;
    }

    /** ControlCraft NetworkBlockEntity.writeCompact → 保证 saveloads（火控 LINKS / 船舵参数） */
    private static CompoundTag tryWriteCompact(BlockEntity be) {
        if (be == null) return null;
        try {
            Method m = findDeclaredMethod(be.getClass(), "writeCompact", CompoundTag.class);
            if (m == null) return null;
            CompoundTag tag = new CompoundTag();
            m.setAccessible(true);
            m.invoke(be, tag);
            return tag.isEmpty() ? null : tag;
        } catch (Exception e) {
            return null;
        }
    }

    private static Method findDeclaredMethod(Class<?> clz, String name, Class<?>... params) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    /**
     * 捕获整船 DriveByWire 线网（相对 refShipyardPos）。
     */
    public static CompoundTag captureShipWireNetwork(Object ship, ServerLevel level, BlockPos refShipyardPos) {
        if (ship == null || level == null || refShipyardPos == null) return null;
        try {
            Class<?> mgrClz = Class.forName("edn.stratodonut.drivebywire.wire.ShipWireNetworkManager");
            Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
            if (!serverShip.isInstance(ship)) return null;
            Method get = mgrClz.getMethod("get", serverShip);
            @SuppressWarnings("unchecked")
            Optional<Object> opt = (Optional<Object>) get.invoke(null, ship);
            if (opt == null || opt.isEmpty()) return null;
            Object mgr = opt.get();
            Method size = mgr.getClass().getMethod("size");
            int n = ((Number) size.invoke(mgr)).intValue();
            if (n <= 0) return null;
            Method ser = mgr.getClass().getMethod("serialiseToNbt", Level.class, BlockPos.class);
            Object r = ser.invoke(mgr, level, refShipyardPos);
            return r instanceof CompoundTag ct && !ct.isEmpty() ? ct.copy() : null;
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (Exception e) {
            System.err.println("[BlueprintNbt] WireNetwork capture failed: " + e.getMessage());
            return null;
        }
    }
    /** 铺方块时：只写 BlockState，清掉自动生成的空 BE */
    public static void placeStateOnly(ServerLevel level, BlockPos pos, BlockState state) {
        state = TaovIdRemap.remap(state);
        LevelChunk chunk = level.getChunkAt(pos);
        chunk.setBlockState(pos, state, false);
        if (state.hasBlockEntity()) {
            chunk.removeBlockEntity(pos);
        }
        level.getChunkSource().blockChanged(pos);
    }
    /**
     * 组船前写入完整 BE（VS relocateBlock 会 saveWithoutMetadata→load 带走容器/伪装）。
     * 默认从 tag 去掉 WireNetwork，避免组船过程中提前创建空船线网附件导致 loadIfNotExists 跳过。
     */
    public static void placeWithBe(ServerLevel level, BlockPos pos, BlockState state, CompoundTag rawTag,
                                   boolean stripWireNetwork) {
        state = TaovIdRemap.remap(state);
        LevelChunk chunk = level.getChunkAt(pos);
        chunk.setBlockState(pos, state, false);
        if (!state.hasBlockEntity() || !(state.getBlock() instanceof EntityBlock eb)) {
            level.getChunkSource().blockChanged(pos);
            return;
        }
        chunk.removeBlockEntity(pos);
        if (rawTag == null || rawTag.isEmpty()) {
            level.getChunkSource().blockChanged(pos);
            return;
        }
        CompoundTag tag = rawTag.copy();
        if (stripWireNetwork) tag.remove("WireNetwork");
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.sanitizeNbt(tag);
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        BlockEntity be = eb.newBlockEntity(pos, state);
        if (be == null) {
            level.getChunkSource().blockChanged(pos);
            return;
        }
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.beforeLoad(be);
        chunk.addAndRegisterBlockEntity(be);
        try {
            loadControlCraftBe(be, tag);
            com.yourname.radaraddon.compat.create.CreateKineticRedeploy.afterLoad(be);
            be.setChanged();
        } catch (Exception e) {
            System.err.println("[BlueprintNbt] placeWithBe load failed @ " + pos.toShortString() + ": " + e.getMessage());
        }
        level.getChunkSource().blockChanged(pos);
    }

    /** ControlCraft / Create：优先走 read(tag,false)，确保 saveloads 进 NetworkHandler */
    private static void loadControlCraftBe(BlockEntity be, CompoundTag tag) throws Exception {
        Method read = findDeclaredMethod(be.getClass(), "read", CompoundTag.class, boolean.class);
        if (read != null) {
            read.setAccessible(true);
            read.invoke(be, tag, false);
            return;
        }
        be.load(tag);
    }
    /**
     * 组船完成后灌入/重映射 BE（船坞坐标）。
     */
    public static void loadBeAfterShip(ServerLevel level, BlockPos shipyardPos, BlockState state, CompoundTag rawTag,
                                       Object newShip, long oldShipId, double[] oldCenter, Rotation rot) {
        Map<Long, Long> oldToNew = new HashMap<>();
        long newId = VS2ReflectionHelper.getShipId(newShip);
        if (oldShipId > 0 && newId > 0) oldToNew.put(oldShipId, newId);
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(newShip, level);
        if (yardLevel == null) yardLevel = level;
        Map<Long, Object> centers = buildCenterPositions(oldShipId, newShip, oldCenter, yardLevel);
        loadBeAfterShip(level, shipyardPos, state, rawTag, newShip, oldShipId, oldCenter, rot, oldToNew, centers);
    }

    public static void loadBeAfterShip(ServerLevel level, BlockPos shipyardPos, BlockState state, CompoundTag rawTag,
                                       Object newShip, long oldShipId, double[] oldCenter, Rotation rot,
                                       Map<Long, Long> oldToNew, Map<Long, Object> centerPositions) {
        if (rawTag == null || rawTag.isEmpty() || !state.hasBlockEntity()) return;
        if (!(state.getBlock() instanceof EntityBlock eb)) return;
        if (shipyardPos == null) return;
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(newShip, level);
        if (yardLevel == null) yardLevel = level;
        yardLevel.getChunk(shipyardPos);
        CompoundTag tag = rawTag.copy();
        tag.remove("WireNetwork");
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.sanitizeNbt(tag);
        tag.putInt("x", shipyardPos.getX());
        tag.putInt("y", shipyardPos.getY());
        tag.putInt("z", shipyardPos.getZ());
        remapAntennaLinks(tag, newShip, oldShipId, oldCenter, rot);
        Map<Long, Long> idMap = oldToNew != null ? oldToNew : Collections.emptyMap();
        Map<Long, Object> centers = centerPositions != null ? centerPositions : Collections.emptyMap();
        tag = tryOnPaste(yardLevel, shipyardPos, state, idMap, centers, tag);
        BlueprintControlCraft.sanitizeStaleCompanionIds(tag, idMap);
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.sanitizeNbt(tag);
        LevelChunk chunk = yardLevel.getChunkAt(shipyardPos);
        chunk.removeBlockEntity(shipyardPos);
        BlockEntity be = eb.newBlockEntity(shipyardPos, state);
        if (be == null) return;
        com.yourname.radaraddon.compat.create.CreateKineticRedeploy.beforeLoad(be);
        chunk.addAndRegisterBlockEntity(be);
        try {
            loadControlCraftBe(be, tag);
            com.yourname.radaraddon.compat.create.CreateKineticRedeploy.afterLoad(be);
            be.setChanged();
            applyHellFireDirectorRemap(be, tag);
            BlueprintVModGraph.onBlockPaste(yardLevel, shipyardPos, state, be, tag, idMap, centers);
        } catch (Exception e) {
            System.err.println("[BlueprintNbt] BE load failed @ " + shipyardPos.toShortString() + ": " + e.getMessage());
        }
        yardLevel.getChunkSource().blockChanged(shipyardPos);
        yardLevel.sendBlockUpdated(shipyardPos, state, state, 3);
    }

    /** 旧船坞里、离旧船心这么近的坐标才算本船方块。 */
    private static final double ANT_LINK_SHIP_SPAN = 1024.0;

    /**
     * 分体天线绑定是绝对船坞坐标：控制台 ant_x/y/z、ECS ecs_antenna、碟 ExclX/Y/Z 与 SoftUsers。
     * 只平移（rot=NONE）时按新旧船坞 AABB 中心差整格平移，这和方块本身的落点一致。
     * 旋转放出时中心取整不保证逐格精确：本船内的绑定清掉（控制台回到同舰就近自动，碟等重绑）。
     * 指向本船外（地面/他舰）的：碟侧去掉，控制台侧保留（碟上没登记，AntennaIndex 判成未绑 / LOST）。
     */
    private static void remapAntennaLinks(CompoundTag tag, Object newShip, long oldShipId,
                                          double[] oldCenter, Rotation rot) {
        if (tag == null || !tag.getString("id").startsWith(com.yourname.radaraddon.RadarAddonMod.MOD_ID + ":")) return;
        boolean console = tag.getBoolean("ant_bound") || tag.contains("ecs_antenna", Tag.TAG_LONG);
        // AESA 上登记的机载控制台都在别的船/地面（本机不登记也能用）：复制出来的阵面不继承。
        tag.remove("AbUsers");
        boolean dish = tag.contains("SoftUsers", Tag.TAG_LIST) || tag.getBoolean("HasExcl");
        if (!console && !dish) return;
        long[] shift = null;
        if (oldShipId > 0 && newShip != null && oldCenter != null && oldCenter.length >= 3) {
            AABB na = VS2ReflectionHelper.getShipyardAABB(newShip);
            if (na != null) {
                Vec3 nc = na.getCenter();
                shift = new long[]{Math.round(nc.x - oldCenter[0]), Math.round(nc.y - oldCenter[1]),
                        Math.round(nc.z - oldCenter[2])};
            }
        }
        boolean exact = shift != null && (rot == null || rot == Rotation.NONE);
        if (tag.getBoolean("ant_bound")) {
            BlockPos p = new BlockPos(tag.getInt("ant_x"), tag.getInt("ant_y"), tag.getInt("ant_z"));
            if (onOldShip(p, oldCenter, shift)) {
                BlockPos q = exact ? shiftPos(p, shift) : null;
                if (q != null) {
                    tag.putInt("ant_x", q.getX());
                    tag.putInt("ant_y", q.getY());
                    tag.putInt("ant_z", q.getZ());
                } else {
                    tag.putBoolean("ant_bound", false);
                    tag.putBoolean("ant_excl", false);
                }
            }
        }
        if (tag.contains("ecs_antenna", Tag.TAG_LONG)) {
            BlockPos p = BlockPos.of(tag.getLong("ecs_antenna"));
            if (onOldShip(p, oldCenter, shift)) {
                BlockPos q = exact ? shiftPos(p, shift) : null;
                if (q != null) tag.putLong("ecs_antenna", q.asLong());
                else {
                    tag.remove("ecs_antenna");
                    tag.putBoolean("ecs_antenna_exclusive", false);
                }
            }
        }
        if (tag.getBoolean("HasExcl")) {
            BlockPos p = new BlockPos(tag.getInt("ExclX"), tag.getInt("ExclY"), tag.getInt("ExclZ"));
            BlockPos q = exact && onOldShip(p, oldCenter, shift) ? shiftPos(p, shift) : null;
            if (q != null) {
                tag.putInt("ExclX", q.getX());
                tag.putInt("ExclY", q.getY());
                tag.putInt("ExclZ", q.getZ());
            } else {
                tag.putBoolean("HasExcl", false);
            }
        }
        if (tag.contains("SoftUsers", Tag.TAG_LIST)) {
            net.minecraft.nbt.ListTag users = tag.getList("SoftUsers", Tag.TAG_COMPOUND);
            net.minecraft.nbt.ListTag out = new net.minecraft.nbt.ListTag();
            for (int i = 0; i < users.size(); i++) {
                CompoundTag u = users.getCompound(i);
                BlockPos p = new BlockPos(u.getInt("x"), u.getInt("y"), u.getInt("z"));
                BlockPos q = exact && onOldShip(p, oldCenter, shift) ? shiftPos(p, shift) : null;
                if (q == null) continue;
                CompoundTag t = new CompoundTag();
                t.putInt("x", q.getX());
                t.putInt("y", q.getY());
                t.putInt("z", q.getZ());
                out.add(t);
            }
            tag.put("SoftUsers", out);
        }
    }

    /** 没有旧船心时无法判断，当作本船（旋转/无偏移路径会清掉，交给自愈）。 */
    private static boolean onOldShip(BlockPos p, double[] oldCenter, long[] shift) {
        if (shift == null || oldCenter == null || oldCenter.length < 3) return true;
        return Math.abs(p.getX() + 0.5 - oldCenter[0]) <= ANT_LINK_SHIP_SPAN
                && Math.abs(p.getY() + 0.5 - oldCenter[1]) <= ANT_LINK_SHIP_SPAN
                && Math.abs(p.getZ() + 0.5 - oldCenter[2]) <= ANT_LINK_SHIP_SPAN;
    }

    private static BlockPos shiftPos(BlockPos p, long[] shift) {
        return new BlockPos((int) (p.getX() + shift[0]), (int) (p.getY() + shift[1]), (int) (p.getZ() + shift[2]));
    }

    /** HellFire onPaste 写入的 new_linked_director_pos → 真正挂回 rack */
    private static void applyHellFireDirectorRemap(BlockEntity be, CompoundTag tag) {
        if (be == null || tag == null || !tag.contains("compact", Tag.TAG_COMPOUND)) return;
        CompoundTag compact = tag.getCompound("compact");
        if (!compact.contains("new_linked_director_pos")) return;
        try {
            long packed = compact.getLong("new_linked_director_pos");
            BlockPos director = BlockPos.of(packed);
            Method set = findDeclaredMethod(be.getClass(), "setLinkedDirector", BlockPos.class);
            if (set == null) set = findDeclaredMethod(be.getClass(), "linkDirector", BlockPos.class);
            if (set == null) {
                // 常见字段名
                try {
                    var f = be.getClass().getDeclaredField("linkedDirector");
                    f.setAccessible(true);
                    f.set(be, director);
                    be.setChanged();
                    return;
                } catch (NoSuchFieldException ignored) {}
                Method linked = findDeclaredMethod(be.getClass(), "setDirector", BlockPos.class);
                if (linked != null) {
                    linked.setAccessible(true);
                    linked.invoke(be, director);
                    be.setChanged();
                }
                return;
            }
            set.setAccessible(true);
            set.invoke(be, director);
            be.setChanged();
        } catch (Exception ignored) {}
    }

    public static Map<Long, Object> buildCenterPositionsPublic(long oldShipId, Object newShip,
                                                               double[] oldCenter, ServerLevel level) {
        return buildCenterPositions(oldShipId, newShip, oldCenter, level);
    }
    /** 世界组装坐标 → 组船后船坞坐标（优先组装公式） */
    public static BlockPos toShipyardPos(Object ship, BlockPos worldAssemblyPos) {
        return toShipyardPos(ship, null, worldAssemblyPos);
    }
    public static BlockPos toShipyardPos(Object ship, BlockPos assemblyCenter, BlockPos worldAssemblyPos) {
        if (ship == null || worldAssemblyPos == null) return worldAssemblyPos;
        if (assemblyCenter != null) {
            return VS2ReflectionHelper.assemblyWorldToShipyard(ship, assemblyCenter, worldAssemblyPos);
        }
        try {
            Vec3 v = VS2ReflectionHelper.worldPosToShipyard(
                    ship, worldAssemblyPos.getX() + 0.5, worldAssemblyPos.getY() + 0.5, worldAssemblyPos.getZ() + 0.5);
            if (v != null) {
                return BlockPos.containing(v.x, v.y, v.z);
            }
        } catch (Exception ignored) {}
        return VS2ReflectionHelper.worldToShipyard(ship, worldAssemblyPos);
    }
    /**
     * 强制恢复 DriveByWire：先 clear 已有附件再 deserialise。
     * （官方 loadIfNotExists 在附件已存在时会跳过反序列化）
     */
    public static void forceLoadDriveByWire(Object ship, ServerLevel level, CompoundTag wireTag,
                                            BlockPos originShipyard, Rotation rot) {
        if (ship == null || level == null || wireTag == null || wireTag.isEmpty() || originShipyard == null) return;
        Rotation r = rot == null ? Rotation.NONE : rot;
        try {
            Class<?> mgrClz = Class.forName("edn.stratodonut.drivebywire.wire.ShipWireNetworkManager");
            Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
            if (!serverShip.isInstance(ship)) return;
            Method getOrCreate = mgrClz.getMethod("getOrCreate", serverShip);
            Object mgr = getOrCreate.invoke(null, ship);
            if (mgr == null) return;
            try {
                Method clear = mgr.getClass().getMethod("clear");
                clear.invoke(mgr);
            } catch (NoSuchMethodException ignored) {}
            Method des = mgr.getClass().getMethod("deserialiseFromNbt",
                    Level.class, CompoundTag.class, BlockPos.class, Rotation.class);
            des.invoke(mgr, level, wireTag.copy(), originShipyard, r);
        } catch (ClassNotFoundException ignored) {
            // DriveByWire 未装
        } catch (Exception e) {
            System.err.println("[BlueprintNbt] DriveByWire force restore failed: " + e.getMessage());
            // 回退到官方 API（仅附件为空时有效）
            tryLoadDriveByWire(ship, level, wireTag, originShipyard, r);
        }
    }
    private static Map<Long, Object> buildCenterPositions(long oldShipId, Object newShip,
                                                          double[] oldCenter, ServerLevel level) {
        if (oldShipId <= 0 || newShip == null) return Collections.emptyMap();
        try {
            AABB na = VS2ReflectionHelper.getShipyardAABB(newShip);
            Vector3d oldC = oldCenter != null && oldCenter.length >= 3
                    ? new Vector3d(oldCenter[0], oldCenter[1], oldCenter[2])
                    : new Vector3d(0, 0, 0);
            Vector3d newC;
            if (na != null) {
                newC = new Vector3d(
                        (na.maxX - na.minX) / 2.0 + na.minX,
                        (na.maxY - na.minY) / 2.0 + na.minY,
                        (na.maxZ - na.minZ) / 2.0 + na.minZ);
            } else {
                newC = new Vector3d(oldC);
            }
            Object pair = makeKotlinPair(oldC, newC);
            if (pair == null) {
                Map<Long, Object> m = new HashMap<>();
                m.put(oldShipId, new Object[]{oldC, newC});
                return m;
            }
            Map<Long, Object> m = new HashMap<>();
            m.put(oldShipId, pair);
            return m;
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }
    private static Object makeKotlinPair(Object a, Object b) {
        try {
            Class<?> pairClz = Class.forName("kotlin.Pair");
            return pairClz.getConstructor(Object.class, Object.class).newInstance(a, b);
        } catch (Exception e) {
            return null;
        }
    }
    private static CompoundTag tryOnCopy(ServerLevel level, BlockPos pos, BlockState state,
                                         BlockEntity be, Object ship, CaptureCtx ctx) {
        Object block = state.getBlock();
        List<?> ships;
        Map<Long, Vector3d> centers = new HashMap<>();
        if (ctx != null && ctx.allShips() != null && !ctx.allShips().isEmpty()) {
            ships = ctx.allShips();
            if (ctx.allCenters() != null) centers.putAll(ctx.allCenters());
        } else {
            ships = ship == null ? List.of() : List.of(ship);
            if (ctx != null && ctx.shipId() > 0) {
                centers.put(ctx.shipId(), new Vector3d(ctx.centerX(), ctx.centerY(), ctx.centerZ()));
            }
        }
        CompoundTag t = invokeOnCopy(block, "org.valkyrienskies.mod.common.assembly.ICopyableBlock",
                level, pos, state, be, ships, centers);
        if (t != null) return t;
        return invokeOnCopy(block, "net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock",
                level, pos, state, be, ships, centers);
    }
    private static CompoundTag invokeOnCopy(Object block, String ifaceName,
                                            ServerLevel level, BlockPos pos, BlockState state,
                                            BlockEntity be, List<?> ships, Map<Long, Vector3d> centers) {
        try {
            Class<?> iface = Class.forName(ifaceName);
            if (!iface.isInstance(block)) return null;
            Method m = iface.getMethod("onCopy",
                    ServerLevel.class, BlockPos.class, BlockState.class, BlockEntity.class,
                    List.class, Map.class);
            Object r = m.invoke(block, level, pos, state, be, ships, centers);
            return r instanceof CompoundTag ct ? ct : null;
        } catch (ClassNotFoundException e) {
            return null;
        } catch (Exception e) {
            return null;
        }
    }
    private static CompoundTag tryOnPaste(ServerLevel level, BlockPos pos, BlockState state,
                                          Map<Long, Long> oldToNew, Map<Long, Object> centerPositions,
                                          CompoundTag tag) {
        Object block = state.getBlock();
        CompoundTag t = invokeOnPaste(block, "org.valkyrienskies.mod.common.assembly.ICopyableBlock",
                level, pos, state, oldToNew, centerPositions, tag);
        if (t != null) return t;
        t = invokeOnPaste(block, "net.spaceeye.valkyrien_ship_schematics.interfaces.ICopyableBlock",
                level, pos, state, oldToNew, centerPositions, tag);
        return t != null ? t : tag;
    }
    private static CompoundTag invokeOnPaste(Object block, String ifaceName,
                                             ServerLevel level, BlockPos pos, BlockState state,
                                             Map<Long, Long> oldToNew, Map<Long, Object> centerPositions,
                                             CompoundTag tag) {
        try {
            Class<?> iface = Class.forName(ifaceName);
            if (!iface.isInstance(block)) return null;
            Method m = iface.getMethod("onPaste",
                    ServerLevel.class, BlockPos.class, BlockState.class,
                    Map.class, Map.class, CompoundTag.class);
            Object r = m.invoke(block, level, pos, state, oldToNew, centerPositions, tag);
            return r instanceof CompoundTag ct ? ct : tag;
        } catch (ClassNotFoundException e) {
            return null;
        } catch (Exception e) {
            return null;
        }
    }
    private static void tryLoadDriveByWire(Object ship, ServerLevel level, CompoundTag tag,
                                           BlockPos pos, Rotation rot) {
        CompoundTag wire = tag != null && tag.contains("WireNetwork", 10)
                ? tag.getCompound("WireNetwork") : tag;
        if (wire == null || wire.isEmpty()) return;
        try {
            Class<?> mgr = Class.forName("edn.stratodonut.drivebywire.wire.ShipWireNetworkManager");
            Class<?> serverShip = Class.forName("org.valkyrienskies.core.api.ships.ServerShip");
            if (!serverShip.isInstance(ship)) return;
            Method load = mgr.getMethod("loadIfNotExists",
                    serverShip, Level.class, CompoundTag.class, BlockPos.class, Rotation.class);
            load.invoke(null, ship, level, wire, pos, rot == null ? Rotation.NONE : rot);
        } catch (ClassNotFoundException ignored) {
        } catch (Exception e) {
            System.err.println("[BlueprintNbt] DriveByWire restore failed: " + e.getMessage());
        }
    }
}
