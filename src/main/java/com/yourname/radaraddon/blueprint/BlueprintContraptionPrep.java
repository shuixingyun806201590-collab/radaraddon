package com.yourname.radaraddon.blueprint;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 入库前把已组装的 Create / CBC / CBCMS / TAOV / ControlCraft 襟翼等结构拆回船坞方块，
 * 否则炮管、集成襟翼等只活在 Contraption 实体里，方块扫描永远拿不到。
 * <p>注意：伺服电机附属 VS 船不在此拆（由 {@link BlueprintControlCraft} 单独捕获）。
 */
public final class BlueprintContraptionPrep {

    private static final ConcurrentHashMap<Long, Long> LAST_VISUAL_REFRESH_GT = new ConcurrentHashMap<>();
    private static final int VISUAL_REFRESH_DEBOUNCE_TICKS = 40;

    private BlueprintContraptionPrep() {}

    /**
     * 船坞 AABB 里已有的 BE（不新建）。max 用 ceil-1 对齐原先 {@code x < ceil} 的半开区间。
     */
    private static void forEachExistingShipBe(ServerLevel yardLevel, AABB box, Object ship,
            Consumer<BlockEntity> fn) {
        if (yardLevel == null || box == null || fn == null) return;
        int minX = (int) Math.floor(box.minX);
        int minY = (int) Math.floor(box.minY);
        int minZ = (int) Math.floor(box.minZ);
        int maxX = (int) Math.ceil(box.maxX) - 1;
        int maxY = (int) Math.ceil(box.maxY) - 1;
        int maxZ = (int) Math.ceil(box.maxZ) - 1;
        if (maxX < minX || maxY < minY || maxZ < minZ) return;
        ExistingBlockEntities.forEachBox(yardLevel, minX, minY, minZ, maxX, maxY, maxZ, be -> {
            if (be == null) return;
            BlockPos pos = be.getBlockPos();
            if (!BlueprintShipEntities.voxelBelongsToShip(yardLevel, pos, ship)) return;
            fn.accept(be);
        });
    }

    /**
     * 在扫方块之前调用：先关 TAOV 火控 / 雷达天线 / 火炮轴承，再拆实体 + 挂座 {@code disassemble()}。
     * <p>仍在 RUNNING / 已组装时炮管、天线只活在 Contraption 实体里，直接扫会叠块或丢件。
     */
    public static void disassembleBeforeCapture(ServerLevel worldLevel, Object ship,
                                                ServerLevel yardLevel, AABB yardAabb) {
        if (ship == null) return;
        if (yardLevel == null) yardLevel = worldLevel;

        // 0) 关 TAOV：视线/自动火控 + 雷达天线 + 火炮 companion/轴承
        if (yardAabb != null) {
            int[] n = stopAllTaovBeforeCapture(yardLevel, yardAabb, ship);
            if (n[0] + n[1] > 0) {
                System.out.println("[ContraptionPrep] stopped TAOV fire-control=" + n[0]
                        + " antenna/companion=" + n[1]);
            }
        }

        Set<UUID> done = new HashSet<>();

        // 0.5) PL-023：激活的炮塔先由座圈自己收起（第 1 步直接拆部件实体不会剔掉被打掉的格、不放回胶；非整 90° 还会被拒）
        if (yardAabb != null) {
            forEachExistingShipBe(yardLevel, yardAabb, ship, be -> {
                if (be instanceof com.yourname.radaraddon.turret.TurretRingBlockEntity ring && ring.isAssembled()) ring.disassemble();
                if (be instanceof com.yourname.radaraddon.turret.TurretTrunnionBlockEntity trunnion && trunnion.isAssembled()) trunnion.disassemble();
            });
        }

        // 1) 大范围抓 Contraption 实体并拆（炮管可伸出船体数十格）
        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        if (worldBox != null) {
            disassembleEntitiesIn(worldLevel, worldBox.inflate(72), done, ship, false);
        }
        if (yardAabb != null) {
            disassembleEntitiesIn(yardLevel, yardAabb.inflate(16), done, ship, true);
        }

        // 1.5) 襟翼 / Create 轴承活塞绳轮：活动件必须拆回船体再扫方块
        disassembleControlCraftFlaps(worldLevel, ship, yardLevel, yardAabb);

        // 2) 挂座 / 轴承 / TAOV 天线·companion BE 再调一次 disassemble
        if (yardAabb != null) {
            forEachExistingShipBe(yardLevel, yardAabb, ship, be -> {
                if (looksLikeMountOrBearing(be)) {
                    stopTaovAntennaMotion(be);
                    invokeDisassemble(be);
                }
            });
        }
    }

    /**
     * @return int[2] = { 火控关停数, 天线/companion 拆开数 }
     */
    private static int[] stopAllTaovBeforeCapture(ServerLevel yardLevel, AABB yardAabb, Object ship) {
        AtomicInteger controllers = new AtomicInteger();
        AtomicInteger assemblies = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yardAabb, ship, be -> {
            if (looksLikeTaovCannonController(be)) {
                if (stopOneCannonController(be)) controllers.incrementAndGet();
            }
            if (looksLikeTaovAssemblable(be)) {
                stopTaovAntennaMotion(be);
                if (invokeDisassemble(be)) assemblies.incrementAndGet();
            }
        });
        return new int[]{controllers.get(), assemblies.get()};
    }

    private static boolean looksLikeTaovCannonController(BlockEntity be) {
        String cn = be.getClass().getName();
        if (cn.contains("PlayerCannonController") || cn.contains("AutoPlayerCannonController")) return true;
        if (cn.contains("CannonControllerBlockEntity")) return true;
        Class<?> c = be.getClass();
        while (c != null && c != Object.class) {
            if (c.getName().contains("cannon_control.CannonControllerBlockEntity")) return true;
            c = c.getSuperclass();
        }
        return false;
    }

    /** TAOV 雷达天线 / 火炮 companion（以及同包其它可拆组装件） */
    private static boolean looksLikeTaovAssemblable(BlockEntity be) {
        String cn = be.getClass().getName();
        if (cn.contains("AntennaBlockEntity") || cn.contains("radar_antenna")) return true;
        if (cn.contains("CannonCompanion")) return true;
        if (cn.startsWith("com.verr1.taov.") && hasMethod(be.getClass(), "disassemble")
                && hasMethod(be.getClass(), "assemble")) {
            return true;
        }
        return false;
    }

    private static void stopTaovAntennaMotion(BlockEntity be) {
        // 只动 TAOV 自己的天线。RadarAntennaBlockEntity 类名里也有 AntennaBlockEntity，
        // 若把 Create 的 running 先置 false，movedContraption==null 时 disassemble() 会直接 return，
        // 旧机械动力实体留在世界里，出库再 assemble 就变成两份。
        if (!be.getClass().getName().startsWith("com.verr1.taov.")) return;
        try {
            Method setSpd = findMethod(be.getClass(), "setRotationSpeed", double.class);
            if (setSpd != null) {
                setSpd.setAccessible(true);
                setSpd.invoke(be, 0.0);
            }
        } catch (Exception ignored) {}
        try {
            Method setAng = findMethod(be.getClass(), "setAngle", double.class);
            if (setAng != null) {
                setAng.setAccessible(true);
                setAng.invoke(be, 0.0);
            }
        } catch (Exception ignored) {}
        try {
            Field running = findField(be.getClass(), "running");
            if (running != null && running.getType() == boolean.class) {
                running.setAccessible(true);
                running.setBoolean(be, false);
            }
        } catch (Exception ignored) {}
    }

    private static boolean stopOneCannonController(BlockEntity be) {
        boolean did = false;
        try {
            Method set = findMethod(be.getClass(), "setRunning", boolean.class);
            if (set != null) {
                set.setAccessible(true);
                set.invoke(be, false);
                did = true;
            }
        } catch (Exception ignored) {}

        try {
            Method setYaw = findMethod(be.getClass(), "setTargetYaw", double.class);
            Method setPitch = findMethod(be.getClass(), "setTargetPitch", double.class);
            if (setYaw != null) {
                setYaw.setAccessible(true);
                setYaw.invoke(be, 0.0);
            }
            if (setPitch != null) {
                setPitch.setAccessible(true);
                setPitch.invoke(be, 0.0);
            }
        } catch (Exception ignored) {}

        try {
            be.setChanged();
        } catch (Exception ignored) {}
        return did;
    }

    /**
     * 入库前把会把方块收进 Contraption 的结构拆回船坞：控制学襟翼、Clockwork 螺旋桨/襟翼、
     * Create 机械轴承/活塞/绳轮/龙门/电梯。CBC/TAOV 炮塔仍走实体快照，不在这里拆。
     */
    public static int disassembleControlCraftFlaps(ServerLevel worldLevel, Object ship,
                                                   ServerLevel yardLevel, AABB yardAabb) {
        return disassembleControlCraftFlaps(worldLevel, ship, yardLevel, yardAabb, null);
    }

    /**
     * @param assembledControllers 非 null 时记下真正拆过的船坞控制器格，导出还原只重组这些。
     */
    public static int disassembleControlCraftFlaps(ServerLevel worldLevel, Object ship,
                                                   ServerLevel yardLevel, AABB yardAabb,
                                                   Collection<BlockPos> assembledControllers) {
        if (ship == null) return 0;
        int n = 0;
        Set<UUID> done = new HashSet<>();
        if (yardAabb != null && yardLevel != null) {
            n += disassembleFlapBlockEntities(yardLevel, yardAabb, ship, assembledControllers);
        }
        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        if (worldBox != null && worldLevel != null) {
            n += disassembleFlapEntitiesIn(worldLevel, worldBox.inflate(128), done, ship, false,
                    assembledControllers);
        }
        if (yardAabb != null && yardLevel != null) {
            n += disassembleFlapEntitiesIn(yardLevel, yardAabb.inflate(128), done, ship, true,
                    assembledControllers);
        }
        if (n > 0) {
            System.out.println("[ContraptionPrep] disassembled hull contraptions=" + n);
        }
        return n;
    }

    /** 出库后重组船体 Contraption（襟翼/轴承/活塞等），不碰已还原的 CBC 炮塔实体。 */
    public static int tryReassembleControlCraftFlaps(ServerLevel yardLevel, Object ship) {
        return tryReassembleControlCraftFlaps(yardLevel, ship, null);
    }

    /** 蓝图相对格转到当前船坞，供出库只重组入库时拆过的控制器。 */
    public static List<BlockPos> yardControllers(Object ship, BlockPos center, BlockPos origin, Rotation rot,
                                                 int sizeX, int sizeZ, List<BlockPos> relative) {
        List<BlockPos> out = new ArrayList<>();
        if (ship == null || origin == null || relative == null || relative.isEmpty()) {
            return out;
        }
        if (rot == null) rot = Rotation.NONE;
        int sx = Math.max(1, sizeX);
        int sz = Math.max(1, sizeZ);
        for (BlockPos rel : relative) {
            if (rel == null) continue;
            BlockPos local = BlueprintIO.rotateLocal(rel.getX(), rel.getY(), rel.getZ(), sx, sz, rot);
            BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, center, origin.offset(local));
            if (yardPos != null) out.add(yardPos.immutable());
        }
        return out;
    }

    /**
     * @param onlyControllers 非 null：只重组这些格（导出：原船保持方块化的襟翼/轴承不要被强制组装）。
     *                        null：扫整船（出库）。
     */
    public static int tryReassembleControlCraftFlaps(ServerLevel yardLevel, Object ship,
                                                     Collection<BlockPos> onlyControllers) {
        if (ship == null || yardLevel == null) return 0;
        if (onlyControllers != null) {
            int attempted = 0;
            for (BlockPos pos : onlyControllers) {
                if (pos == null || !yardLevel.isLoaded(pos)) continue;
                BlockEntity be = ExistingBlockEntities.get(yardLevel, pos);
                if (!BlueprintControlCraft.looksLikeHullContraption(be)) continue;
                if (isAlreadyAssembledSelf(be)) continue;
                if (invokeAssemble(be)) attempted++;
            }
            pinIdleHullNextTick(yardLevel, ship, onlyControllers);
            if (attempted > 0) {
                System.out.println("[ContraptionPrep] reassembled hull contraptions=" + attempted
                        + " (restore only)");
            }
            return attempted;
        }
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return 0;
        AtomicInteger attempted = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yard, ship, be -> {
            if (!BlueprintControlCraft.looksLikeHullContraption(be)) return;
            if (isAlreadyAssembledSelf(be)) return;
            if (invokeAssemble(be)) attempted.incrementAndGet();
        });
        if (attempted.get() > 0) {
            System.out.println("[ContraptionPrep] reassembled hull contraptions=" + attempted.get());
        }
        return attempted.get();
    }

    /**
     * 已组装 CBC / CBCMS / CBCAT / 本模组挂架炮管在船坞里的占用盒（不含船体）。没有则 null。
     */
    public static AABB occupiedMountedCannonYard(ServerLevel worldLevel, ServerLevel yardLevel, Object ship) {
        if (ship == null) return null;
        AABB extra = null;
        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        if (worldBox != null && worldLevel != null) {
            extra = unionCannonOccupiedYard(worldLevel, ship, false, extra);
        }
        if (yardLevel != null) {
            extra = unionCannonOccupiedYard(yardLevel, ship, true, extra);
        }
        return extra;
    }

    /**
     * CBC / CBCMS / CBCAT 已组装时炮管不在船体素里，船坞 AABB 会缩到只剩船体。
     * 拆装前先把 Contraption 占用格并进扫描盒，否则联装/弹架/鱼雷管伸出的那段扫不到。
     */
    public static AABB expandYardForMountedCannons(ServerLevel worldLevel, ServerLevel yardLevel,
                                                   Object ship, AABB yard) {
        return expandYardForMountedCannons(yard, occupiedMountedCannonYard(worldLevel, yardLevel, ship));
    }

    public static AABB expandYardForMountedCannons(AABB yard, AABB occupied) {
        if (yard == null) return null;
        if (occupied == null) return yard;
        AABB out = yard.minmax(occupied).inflate(1.0);
        System.out.println("[ContraptionPrep] expanded yard for mounted cannons "
                + fmtAabb(yard) + " -> " + fmtAabb(out));
        return out;
    }

    private static String fmtAabb(AABB b) {
        if (b == null) return "null";
        return String.format("%.0f,%.0f,%.0f-%.0f,%.0f,%.0f",
                b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
    }

    private static AABB unionCannonOccupiedYard(ServerLevel level, Object ship, boolean shipyardSpace, AABB acc) {
        if (level == null) return acc;
        AABB query = shipyardSpace
                ? VS2ReflectionHelper.getShipyardAABB(ship)
                : VS2ReflectionHelper.getShipAABB(ship);
        if (query == null) return acc;
        List<Entity> list;
        try {
            list = level.getEntitiesOfClass(Entity.class, query.inflate(256),
                    BlueprintContraptionPrep::isCannonContraptionEntity);
        } catch (Exception e) {
            return acc;
        }
        for (Entity e : list) {
            if (e == null || !e.isAlive()) continue;
            if (!BlueprintShipEntities.cannonContraptionOnShip(e, ship, level, shipyardSpace)) continue;
            AABB occ = cannonOccupiedYardAabb(e, ship, shipyardSpace);
            if (occ == null) continue;
            acc = acc == null ? occ : acc.minmax(occ);
        }
        return acc;
    }

    private static AABB cannonOccupiedYardAabb(Entity e, Object ship, boolean shipyardSpace) {
        try {
            if (!(e instanceof AbstractContraptionEntity ace)) return null;
            Contraption c = ace.getContraption();
            if (c == null || c.getBlocks() == null || c.getBlocks().isEmpty()) return null;
            BlockPos anchor = c.anchor;
            if (anchor == null) return null;
            boolean anchorInClaim = VS2ReflectionHelper.chunkClaimContains(
                    ship, anchor.getX() >> 4, anchor.getZ() >> 4);
            Vec3 anchorYard = null;
            if (!anchorInClaim && !shipyardSpace) {
                Vec3 converted = VS2ReflectionHelper.worldPosToShipyard(ship,
                        anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5);
                if (converted == null) return null;
                anchorYard = converted;
            }
            double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
            for (StructureTemplate.StructureBlockInfo info : c.getBlocks().values()) {
                if (info == null || info.pos() == null) continue;
                int x, y, z;
                if (anchorYard != null) {
                    x = (int) Math.floor(anchorYard.x) + info.pos().getX();
                    y = (int) Math.floor(anchorYard.y) + info.pos().getY();
                    z = (int) Math.floor(anchorYard.z) + info.pos().getZ();
                } else {
                    BlockPos p = anchor.offset(info.pos());
                    x = p.getX();
                    y = p.getY();
                    z = p.getZ();
                }
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x + 1);
                maxY = Math.max(maxY, y + 1);
                maxZ = Math.max(maxZ, z + 1);
            }
            if (!Double.isFinite(minX)) return null;
            AABB occ = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            if (yard != null && !aabbNear(occ, yard, 256.0)) return null;
            return occ;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean aabbNear(AABB a, AABB b, double pad) {
        return a.maxX >= b.minX - pad && a.minX <= b.maxX + pad
                && a.maxY >= b.minY - pad && a.minY <= b.maxY + pad
                && a.maxZ >= b.minZ - pad && a.minZ <= b.maxZ + pad;
    }

    /**
     * 入库前把 CBC / CBCMS / CBCAT 火炮从挂座拆回船坞方块再扫体素。
     * 已组装的炮管只活在 {@code PitchOrientedContraptionEntity} 里；走 Entity.save 放出
     * 会得到无碰撞、未绑挂座的 Flywheel 虚影，甚至渲染到各地玩家附近。
     */
    public static int disassembleCbcMountedCannons(ServerLevel worldLevel, Object ship,
                                                   ServerLevel yardLevel, AABB yardAabb) {
        return disassembleCbcMountedCannons(worldLevel, ship, yardLevel, yardAabb, null);
    }

    /**
     * @param assembledControllers 非 null 时记下真正拆过的炮座格，导出还原只重组这些。
     */
    public static int disassembleCbcMountedCannons(ServerLevel worldLevel, Object ship,
                                                   ServerLevel yardLevel, AABB yardAabb,
                                                   Collection<BlockPos> assembledControllers) {
        if (ship == null) return 0;
        int n = 0;
        if (yardAabb != null && yardLevel != null) {
            n += disassembleCbcMountBlockEntities(yardLevel, yardAabb, ship, assembledControllers);
        }
        Set<UUID> done = new HashSet<>();
        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        if (worldBox != null && worldLevel != null) {
            // 世界维 POCE 不能 disassemble：会把炮管吐到海面。只靠船坞挂座拆。
            markWorldCannonEntitiesDone(worldLevel, worldBox.inflate(256), done, ship);
        }
        if (yardAabb != null && yardLevel != null) {
            n += disassembleCannonEntitiesIn(yardLevel, yardAabb.inflate(256), done, ship, true,
                    assembledControllers);
        }
        if (n > 0) {
            System.out.println("[ContraptionPrep] disassembled CBC cannons=" + n);
        }
        return n;
    }

    /**
     * 出库后把未挂上实体的 CBC 炮座重新 assemble。
     * 不能信 BE 的 {@code running}：灌 NBT 后 running=true 但 {@code mountedContraption} 仍是 null。
     */
    public static int tryReassembleCbcMounts(ServerLevel yardLevel, Object ship) {
        return tryReassembleCbcMounts(yardLevel, ship, null);
    }

    /**
     * @param onlyControllers 非 null：只重组这些炮座（导出还原）。null：扫整船（出库）。
     */
    public static int tryReassembleCbcMounts(ServerLevel yardLevel, Object ship,
                                             Collection<BlockPos> onlyControllers) {
        if (ship == null || yardLevel == null) return 0;
        if (onlyControllers != null) {
            int attempted = 0;
            for (BlockPos pos : onlyControllers) {
                if (pos == null || !yardLevel.isLoaded(pos)) continue;
                BlockEntity be = ExistingBlockEntities.get(yardLevel, pos);
                if (!BlueprintControlCraft.looksLikeCbcCannonMount(be)) continue;
                if (hasLiveMountedPoce(be)) {
                    clearAssembleNextTick(be);
                    continue;
                }
                clearCbcRunningIfDetached(be);
                if (invokeAssemble(be)) attempted++;
            }
            pinIdleCbcNextTick(yardLevel, ship, onlyControllers);
            if (attempted > 0) {
                System.out.println("[ContraptionPrep] reassembled CBC mounts=" + attempted
                        + " (restore only)");
            }
            return attempted;
        }
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return 0;
        AtomicInteger attempted = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yard, ship, be -> {
            if (!BlueprintControlCraft.looksLikeCbcCannonMount(be)) return;
            if (hasLiveMountedPoce(be)) {
                clearAssembleNextTick(be);
                return;
            }
            clearCbcRunningIfDetached(be);
            if (invokeAssemble(be)) attempted.incrementAndGet();
        });
        if (attempted.get() > 0) {
            System.out.println("[ContraptionPrep] reassembled CBC mounts=" + attempted.get());
        }
        return attempted.get();
    }

    /** Trackwork / Gearwork：方块已在船上，强制下一 tick 再 summon 物理轮/履带。 */
    public static int tryReassemblePhysSummons(ServerLevel yardLevel, Object ship) {
        if (ship == null || yardLevel == null) return 0;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return 0;
        AtomicInteger attempted = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yard, ship, be -> {
            if (!BlueprintControlCraft.looksLikePhysSummon(be)) return;
            forcePhysResummon(be);
            attempted.incrementAndGet();
        });
        if (attempted.get() > 0) {
            System.out.println("[ContraptionPrep] resummoned trackwork/gearwork=" + attempted.get());
        }
        return attempted.get();
    }

    private static int disassembleFlapBlockEntities(ServerLevel yardLevel, AABB yardAabb, Object ship,
                                                    Collection<BlockPos> assembledControllers) {
        AtomicInteger n = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yardAabb, ship, be -> {
            if (!BlueprintControlCraft.looksLikeHullContraption(be)) return;
            // 本来就是方块的襟翼/轴承不要 disassemble：方法存在就算成功，导出后会被整船 reassemble。
            if (!isAlreadyAssembledSelf(be)) return;
            if (invokeDisassemble(be)) {
                n.incrementAndGet();
                rememberController(assembledControllers, be.getBlockPos());
            }
        });
        return n.get();
    }

    private static int disassembleCbcMountBlockEntities(ServerLevel yardLevel, AABB yardAabb, Object ship,
                                                       Collection<BlockPos> assembledControllers) {
        AtomicInteger n = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yardAabb, ship, be -> {
            if (!BlueprintControlCraft.looksLikeCbcCannonMount(be)) return;
            if (!isAlreadyAssembledSelf(be) && !hasLiveMountedPoce(be)) return;
            if (invokeDisassemble(be)) {
                n.incrementAndGet();
                rememberController(assembledControllers, be.getBlockPos());
            }
        });
        return n.get();
    }

    private static int disassembleCannonEntitiesIn(ServerLevel level, AABB box, Set<UUID> done, Object ship,
                                                   boolean shipyardSpace) {
        return disassembleCannonEntitiesIn(level, box, done, ship, shipyardSpace, null);
    }

    private static int disassembleCannonEntitiesIn(ServerLevel level, AABB box, Set<UUID> done, Object ship,
                                                   boolean shipyardSpace,
                                                   Collection<BlockPos> assembledControllers) {
        if (level == null || box == null) return 0;
        List<Entity> list;
        try {
            list = level.getEntitiesOfClass(Entity.class, box, BlueprintContraptionPrep::isCannonContraptionEntity);
        } catch (Exception e) {
            return 0;
        }
        int n = 0;
        for (Entity e : list) {
            if (e == null || done.contains(e.getUUID())) continue;
            if (!BlueprintShipEntities.cannonContraptionOnShip(e, ship, level, shipyardSpace)) continue;
            rememberEntityController(assembledControllers, ship, e, shipyardSpace);
            if (invokeDisassemble(e)) n++;
            done.add(e.getUUID());
        }
        return n;
    }

    /** 世界维 leftover 只记 UUID，避免后面误 disassemble 把炮管吐到海面。挂座拆失败时留给实体快照。 */
    private static void markWorldCannonEntitiesDone(ServerLevel worldLevel, AABB box, Set<UUID> done, Object ship) {
        if (worldLevel == null || box == null) return;
        List<Entity> list;
        try {
            list = worldLevel.getEntitiesOfClass(Entity.class, box, BlueprintContraptionPrep::isCannonContraptionEntity);
        } catch (Exception e) {
            return;
        }
        for (Entity e : list) {
            if (e == null || done.contains(e.getUUID())) continue;
            if (!BlueprintShipEntities.cannonContraptionOnShip(e, ship, worldLevel, false)) continue;
            done.add(e.getUUID());
        }
    }

    private static boolean hasLiveMountedPoce(BlockEntity be) {
        try {
            Method m = findMethod(be.getClass(), "getContraption");
            if (m != null) {
                m.setAccessible(true);
                Object r = m.invoke(be);
                if (r instanceof Entity e && e.isAlive()) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static void clearCbcRunningIfDetached(BlockEntity be) {
        if (hasLiveMountedPoce(be)) return;
        try {
            Field f = findField(be.getClass(), "running");
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                f.setBoolean(be, false);
            }
        } catch (Exception ignored) {}
        try {
            Field f = findField(be.getClass(), "mountedContraption");
            if (f != null) {
                f.setAccessible(true);
                f.set(be, null);
            }
        } catch (Exception ignored) {}
    }

    private static int disassembleFlapEntitiesIn(ServerLevel level, AABB box, Set<UUID> done, Object ship,
                                                 boolean shipyardSpace,
                                                 Collection<BlockPos> assembledControllers) {
        if (level == null || box == null) return 0;
        List<Entity> list;
        try {
            list = level.getEntitiesOfClass(Entity.class, box, BlueprintContraptionPrep::isHullContraptionEntity);
        } catch (Exception e) {
            return 0;
        }
        int n = 0;
        for (Entity e : list) {
            if (e == null || done.contains(e.getUUID())) continue;
            if (!BlueprintShipEntities.belongsToShip(e, ship, level, shipyardSpace)) continue;
            rememberEntityController(assembledControllers, ship, e, shipyardSpace);
            if (invokeDisassemble(e)) n++;
            done.add(e.getUUID());
        }
        return n;
    }

    private static void rememberController(Collection<BlockPos> out, BlockPos pos) {
        if (out == null || pos == null) return;
        out.add(pos.immutable());
    }

    private static void rememberEntityController(Collection<BlockPos> out, Object ship, Entity e,
                                                 boolean shipyardSpace) {
        if (out == null || e == null) return;
        BlockPos ctrl = controllerPosOf(e);
        if (ctrl == null) return;
        if (!shipyardSpace) {
            BlockPos yard = VS2ReflectionHelper.worldToShipyard(ship, ctrl);
            if (yard != null) ctrl = yard;
        }
        out.add(ctrl.immutable());
    }

    /** 导出还原后：闲置襟翼/轴承不要留下 assembleNextTick，下 tick 会被邻接更新吸进前面的实体。 */
    private static void pinIdleHullNextTick(ServerLevel yardLevel, Object ship,
                                            Collection<BlockPos> restored) {
        pinIdleNextTick(yardLevel, ship, restored, true);
    }

    private static void pinIdleCbcNextTick(ServerLevel yardLevel, Object ship,
                                           Collection<BlockPos> restored) {
        pinIdleNextTick(yardLevel, ship, restored, false);
    }

    private static void pinIdleNextTick(ServerLevel yardLevel, Object ship,
                                        Collection<BlockPos> restored, boolean hull) {
        if (yardLevel == null || ship == null) return;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return;
        forEachExistingShipBe(yardLevel, yard, ship, be -> {
            BlockPos pos = be.getBlockPos();
            if (restored != null && restored.contains(pos)) return;
            if (hull) {
                if (!BlueprintControlCraft.looksLikeHullContraption(be)) return;
            } else {
                if (!BlueprintControlCraft.looksLikeCbcCannonMount(be)) return;
            }
            clearAssembleNextTick(be);
        });
    }

    private static boolean isHullContraptionEntity(Entity e) {
        if (e == null || e.isRemoved()) return false;
        if (isCannonContraptionEntity(e)) return false;
        String cn = e.getClass().getName();
        if (cn.contains("FlapContraption") || cn.contains("PropellerContraption")) return true;
        try {
            if (e instanceof AbstractContraptionEntity ace) {
                Contraption c = ace.getContraption();
                if (c != null) {
                    String ccn = c.getClass().getName();
                    if (ccn.contains("WingContraption")
                            || ccn.contains("BearingContraption")
                            || ccn.contains("ClockworkContraption")
                            || ccn.contains("PistonContraption")
                            || ccn.contains("PulleyContraption")
                            || ccn.contains("GantryContraption")
                            || ccn.contains("ElevatorContraption")
                            || ccn.contains("StabilizedContraption")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        BlockPos ctrl = controllerPosOf(e);
        if (ctrl != null && e.level() != null && e.level().isLoaded(ctrl)) {
            return BlueprintControlCraft.looksLikeHullContraption(ExistingBlockEntities.get(e.level(), ctrl));
        }
        return false;
    }

    private static boolean isCannonContraptionEntity(Entity e) {
        if (e == null) return false;
        String cn = e.getClass().getName();
        if (cn.contains("PitchOriented") || cn.contains("CannonCompanion")
                || cn.contains("MountedCannon") || cn.contains("Forbes")
                || cn.contains("cbcmoreshells") || cn.contains("cbcat")
                || cn.contains("cbcmodernwarfare")) {
            return true;
        }
        try {
            if (e instanceof AbstractContraptionEntity ace) {
                Contraption c = ace.getContraption();
                if (c != null) {
                    String ccn = c.getClass().getName();
                    if (ccn.contains("MountedCannon") || ccn.contains("MountedAutocannon")
                            || ccn.contains("MountedBigCannon") || ccn.contains("MountedDual")
                            || ccn.contains("MountedFlak") || ccn.contains("MountedProjectile")
                            || ccn.contains("MountedTorpedo") || ccn.contains("MountedRack")
                            || ccn.contains("MountedTwin") || ccn.contains("MountedHeavy")
                            || ccn.contains("MountedFlame") || ccn.contains("MountedAntiair")
                            || ccn.contains("AbstractMountedCannon")
                            || ccn.contains("cbcmoreshells") || ccn.contains("cbcat")
                            || ccn.contains("cbcmodernwarfare")) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        BlockPos ctrl = controllerPosOf(e);
        if (ctrl != null && e.level() != null && e.level().isLoaded(ctrl)) {
            return BlueprintControlCraft.looksLikeCannonMount(ExistingBlockEntities.get(e.level(), ctrl));
        }
        return false;
    }

    /**
     * 出库组船并灌完 BE 后：尝试把 CBC/轴承重新组装（炮管已是方块）。
     * @return 成功调用 assemble 的挂座数量（不代表一定组装成功）
     */
    public static int tryReassembleAfterDeploy(ServerLevel yardLevel, Object ship) {
        if (ship == null || yardLevel == null) return 0;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return 0;
        AtomicInteger attempted = new AtomicInteger();
        forEachExistingShipBe(yardLevel, yard, ship, be -> {
            if (!looksLikeMountOrBearing(be)) return;
            if (BlueprintControlCraft.looksLikeHullContraption(be)) {
                clearAssembleNextTick(be);
                return;
            }
            if (isAlreadyAssembled(be)) {
                clearAssembleNextTick(be);
                return;
            }
            if (invokeAssemble(be)) attempted.incrementAndGet();
        });
        return attempted.get();
    }

    /**
     * 已放出 Contraption 实体时：禁止挂座下 tick 再 assemble（会把船体吸进炮里挤开）。
     */
    public static void pinAssembledMounts(ServerLevel yardLevel, Object ship) {
        if (ship == null || yardLevel == null) return;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return;
        forEachExistingShipBe(yardLevel, yard, ship, be -> {
            if (looksLikeMountOrBearing(be)) clearAssembleNextTick(be);
        });
    }

    /**
     * 出库后刷新 Copycats 伪装与 Create 机械结构客户端渲染。
     * TAOV reload_loader / 轴承炮塔上的伪装常出现「材质丢了、重进又好」——与 VMod 工具枪同类客户端缓存问题。
     */
    public static void refreshCopycatAndContraptionVisuals(ServerLevel worldLevel, Object ship,
                                                           ServerLevel yardLevel) {
        if (ship == null) return;
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        ServerLevel copycatLevel = yardLevel != null ? yardLevel : worldLevel;
        long sid = VS2ReflectionHelper.getShipId(ship);
        if (sid < 0) {
            sid = 0x4000000000000000L ^ ((long) System.identityHashCode(ship) & 0xffffffffL);
        }
        if (copycatLevel != null) {
            long gt = copycatLevel.getGameTime();
            Long last = LAST_VISUAL_REFRESH_GT.get(sid);
            if (last != null && gt - last < VISUAL_REFRESH_DEBOUNCE_TICKS) return;
            LAST_VISUAL_REFRESH_GT.put(sid, gt);
        }
        int copycats = 0;
        int contraptions = 0;

        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard != null && copycatLevel != null) {
            AtomicInteger n = new AtomicInteger();
            forEachExistingShipBe(copycatLevel, yard, ship, be -> {
                if (!looksLikeCopycat(be)) return;
                pingCopycat(be, copycatLevel, be.getBlockPos());
                n.incrementAndGet();
            });
            copycats = n.get();
        }

        AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
        if (worldBox != null && worldLevel != null) {
            List<Entity> list;
            try {
                list = worldLevel.getEntitiesOfClass(Entity.class, worldBox.inflate(48),
                        e -> BlueprintShipEntities.isShipStructureEntity(e)
                                && BlueprintShipEntities.belongsToShip(e, ship, worldLevel));
            } catch (Exception e) {
                list = List.of();
            }
            for (Entity e : list) {
                if (e == null) continue;
                if (e.getClass().getName().contains("SuperGlue")) continue;
                if (invokeRefreshPsis(e)) contraptions++;
            }
        }

        if (copycats > 0 || contraptions > 0) {
            System.out.println("[ContraptionPrep] visual refresh copycats=" + copycats
                    + " contraptions=" + contraptions);
        }
    }

    private static boolean looksLikeCopycat(BlockEntity be) {
        if (be == null) return false;
        String cn = be.getClass().getName();
        if (cn.contains("Copycat") || cn.contains("copycat")) return true;
        for (Class<?> i : be.getClass().getInterfaces()) {
            String n = i.getName();
            if (n.contains("ICopycat") || n.contains("Copycat")) return true;
        }
        return false;
    }

    private static void pingCopycat(BlockEntity be, ServerLevel level, BlockPos pos) {
        try {
            Method m = findMethod(be.getClass(), "notifyUpdate");
            if (m != null) {
                m.setAccessible(true);
                m.invoke(be);
            }
        } catch (Exception ignored) {}
        try {
            be.setChanged();
            var state = level.getBlockState(pos);
            level.sendBlockUpdated(pos, state, state, 3);
            level.getChunkSource().blockChanged(pos);
            var pkt = be.getUpdatePacket();
            if (pkt != null && level.getServer() != null) {
                for (var p : level.getServer().getPlayerList().getPlayers()) {
                    if (p.level() != level) continue;
                    if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 128 * 128) {
                        continue;
                    }
                    p.connection.send(pkt);
                }
            }
        } catch (Exception ignored) {}
    }

    private static boolean invokeRefreshPsis(Entity e) {
        try {
            Method m = findMethod(e.getClass(), "refreshPSIs");
            if (m == null) return false;
            m.setAccessible(true);
            m.invoke(e);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private static void disassembleEntitiesIn(ServerLevel level, AABB box, Set<UUID> done, Object ship,
                                              boolean shipyardSpace) {
        if (level == null || box == null) return;
        List<Entity> list;
        try {
            list = level.getEntitiesOfClass(Entity.class, box, BlueprintShipEntities::isShipStructureEntity);
        } catch (Exception e) {
            return;
        }
        for (Entity e : list) {
            if (e == null || done.contains(e.getUUID())) continue;
            if (e.getClass().getName().contains("SuperGlue")) continue;
            if (!BlueprintShipEntities.belongsToShip(e, ship, level, shipyardSpace)) continue;
            boolean ok = invokeDisassemble(e);
            if (!ok) {
                // 禁止丢弃：discard 且标 disassembled 不会把方块吐回船坞，表现为丢炮管/丢结构。
                // 留给捕获侧把残留 Contraption 当 leftover 存进蓝图。
                System.err.println("[ContraptionPrep] disassemble returned false for "
                        + e.getClass().getSimpleName() + " " + e.blockPosition()
                        + " — keeping entity for leftover capture");
            }
            done.add(e.getUUID());
        }
    }

    private static void markContraptionDisassembled(Entity e) {
        try {
            Field cf = findField(e.getClass(), "contraption");
            if (cf == null) return;
            cf.setAccessible(true);
            Object c = cf.get(e);
            if (c == null) return;
            Field df = findField(c.getClass(), "disassembled");
            if (df == null) return;
            df.setAccessible(true);
            df.setBoolean(c, true);
        } catch (Exception ignored) {}
    }

    private static boolean isAlreadyAssembled(BlockEntity be) {
        if (isAlreadyAssembledSelf(be)) return true;
        return hasLiveContraptionNear(be);
    }

    /** 只看本格 BE，避免旁边炮塔实体挡住轴承/襟翼重组。 */
    private static boolean isAlreadyAssembledSelf(BlockEntity be) {
        try {
            Method m = findMethod(be.getClass(), "isRunning");
            if (m != null) {
                m.setAccessible(true);
                Object r = m.invoke(be);
                if (r instanceof Boolean b && b) return true;
            }
        } catch (Exception ignored) {}
        try {
            Method m = findMethod(be.getClass(), "isAssembled");
            if (m != null) {
                m.setAccessible(true);
                Object r = m.invoke(be);
                if (r instanceof Boolean b && b) return true;
            }
        } catch (Exception ignored) {}
        try {
            Method m = findMethod(be.getClass(), "getContraption");
            if (m == null) m = findMethod(be.getClass(), "getMovedContraption");
            if (m != null) {
                m.setAccessible(true);
                if (m.invoke(be) != null) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static void forcePhysResummon(BlockEntity be) {
        try {
            Field f = findField(be.getClass(), "assembled");
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                f.setBoolean(be, false);
            }
        } catch (Exception ignored) {}
        try {
            Field f = findField(be.getClass(), "assembleNextTick");
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                f.setBoolean(be, true);
            }
        } catch (Exception ignored) {}
        try {
            Method m = findMethod(be.getClass(), "summonBelt");
            if (m != null) {
                m.setAccessible(true);
                m.invoke(be);
            }
        } catch (Exception ignored) {}
        invokeAssemble(be);
        be.setChanged();
    }

    /** 已放出 leftover 实体时 BE.running 仍可能是 false，不能再 assemble() 叠一份。 */
    private static boolean hasLiveContraptionNear(BlockEntity be) {
        if (be == null || be.getLevel() == null) return false;
        BlockPos pos = be.getBlockPos();
        List<Entity> list;
        try {
            list = be.getLevel().getEntitiesOfClass(Entity.class, new AABB(pos).inflate(12.0),
                    e -> BlueprintShipEntities.isShipStructureEntity(e)
                            && e.getClass().getName().indexOf("SuperGlue") < 0);
        } catch (Exception e) {
            return false;
        }
        for (Entity e : list) {
            if (e == null || !e.isAlive()) continue;
            BlockPos controller = controllerPosOf(e);
            if (controller != null && controller.equals(pos)) return true;
            Object contraption = fieldValue(e, "contraption");
            Object anchor = contraption == null ? null : fieldValue(contraption, "anchor");
            if (anchor instanceof BlockPos ap && ap.distManhattan(pos) <= 1) return true;
            if (e.blockPosition().distManhattan(pos) <= 2) return true;
        }
        return false;
    }

    private static BlockPos controllerPosOf(Entity e) {
        if (e == null) return null;
        for (String name : new String[]{"getControllerPos", "getControllerBlockPos"}) {
            try {
                Method m = findMethod(e.getClass(), name);
                if (m != null) {
                    m.setAccessible(true);
                    Object r = m.invoke(e);
                    if (r instanceof BlockPos bp) return bp;
                }
            } catch (Exception ignored) {}
        }
        Object v = fieldValue(e, "controllerPos");
        if (v instanceof BlockPos bp) return bp;
        try {
            CompoundTag tmp = new CompoundTag();
            if (e.save(tmp) && tmp.contains("Controller", Tag.TAG_COMPOUND)) {
                return NbtUtils.readBlockPos(tmp.getCompound("Controller"));
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Object fieldValue(Object target, String name) {
        if (target == null) return null;
        Field f = findField(target.getClass(), name);
        if (f == null) return null;
        try {
            f.setAccessible(true);
            return f.get(target);
        } catch (Exception e) {
            return null;
        }
    }

    private static void clearAssembleNextTick(BlockEntity be) {
        try {
            Field f = findField(be.getClass(), "assembleNextTick");
            if (f != null) {
                f.setAccessible(true);
                f.setBoolean(be, false);
            }
        } catch (Exception ignored) {}
        try {
            Field f = findField(be.getClass(), "assembleNextTickSign");
            if (f != null) {
                f.setAccessible(true);
                f.setInt(be, 0);
            }
        } catch (Exception ignored) {}
    }

    private static boolean looksLikeMountOrBearing(BlockEntity be) {
        // ControlCraft compact_flap / flap bearing / Create·CBC 挂座
        return BlueprintControlCraft.looksLikeCreateStyleAssemblable(be);
    }

    private static boolean invokeDisassemble(Object target) {
        boolean ok = false;
        try {
            Method m = findMethod(target.getClass(), "disassemble");
            if (m != null) {
                m.setAccessible(true);
                m.invoke(target);
                ok = true;
            }
        } catch (Exception e) {
            System.err.println("[ContraptionPrep] disassemble failed on "
                    + target.getClass().getSimpleName() + ": " + e.getMessage());
        }
        if (!ok) {
            try {
                Method m = findMethod(target.getClass(), "shutDown");
                if (m != null) {
                    m.setAccessible(true);
                    m.invoke(target);
                    ok = true;
                }
            } catch (Exception ignored) {}
        }
        return ok;
    }

    private static boolean invokeAssemble(Object target) {
        boolean ok = false;
        try {
            // Create 轴承 / ControlCraft CompactFlap：下 tick 组装
            Field f = findField(target.getClass(), "assembleNextTick");
            if (f != null) {
                f.setAccessible(true);
                f.setBoolean(target, true);
                ok = true;
            }
        } catch (Exception ignored) {}
        try {
            // CompactFlap 用 assembleNextTickSign：正数 assemble，负数 disassemble
            Field f = findField(target.getClass(), "assembleNextTickSign");
            if (f != null) {
                f.setAccessible(true);
                f.setInt(target, 1);
                ok = true;
            }
        } catch (Exception ignored) {}

        // 直接 assemble，不要走 onRedstoneUpdate(true)：
        // 否则会把 ASSEMBLY_POWERED 写成 true，随后邻接更新发现无红石又会 disassemble。
        try {
            Method m = findMethod(target.getClass(), "assemble");
            if (m != null) {
                m.setAccessible(true);
                m.invoke(target);
                ok = true;
            }
        } catch (Exception ignored) {
            // AssemblyException：附近没有可组装结构
        }
        return ok;
    }

    private static Field findField(Class<?> clz, String name) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    private static boolean hasMethod(Class<?> clz, String name) {
        return findMethod(clz, name) != null;
    }

    private static Method findMethod(Class<?> clz, String name) {
        return findMethod(clz, name, (Class<?>[]) null);
    }

    private static Method findMethod(Class<?> clz, String name, Class<?>... params) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            try {
                if (params == null) {
                    return c.getDeclaredMethod(name);
                }
                return c.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {}
            try {
                if (params == null) {
                    return c.getMethod(name);
                }
                return c.getMethod(name, params);
            } catch (NoSuchMethodException ignored) {}
        }
        // 无参兜底：按名字扫一遍（兼容重载）
        if (params == null) {
            for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
                for (Method m : c.getDeclaredMethods()) {
                    if (name.equals(m.getName()) && m.getParameterCount() == 0) return m;
                }
            }
        }
        return null;
    }
}
