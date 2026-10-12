package com.yourname.radaraddon.shipyard;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintBlockNbt;
import com.yourname.radaraddon.blueprint.BlueprintContraptionPrep;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.blueprint.BlueprintShipAttachments;
import com.yourname.radaraddon.blueprint.BlueprintShipEntities;
import com.yourname.radaraddon.blueprint.BlueprintTaovShipRegistry;
import com.yourname.radaraddon.blueprint.BlueprintVModGraph;
import com.yourname.radaraddon.client.AgentDebugLog;
import com.yourname.radaraddon.compat.create.CreateKineticRedeploy;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 完整存船（保留容器物品、Copycats 伪装、线控网络、控制学 NBT）。
 */
public final class FullShipIO {

    private FullShipIO() {}

    public static AircraftBlueprint captureKeepItems(ServerLevel level, Object ship, String name) {
        ShipYardCaptureGuard.begin();
        try {
            return captureKeepItemsUnguarded(level, ship, name, true);
        } finally {
            ShipYardCaptureGuard.end();
        }
    }

    /** 导出用：不吃掉胶/装饰，结束后只把刚才拆掉的襟翼/炮重新组装（方块化的不要强制实体化）。 */
    public static AircraftBlueprint snapshotKeepItems(ServerLevel level, Object ship, String name) {
        ShipYardCaptureGuard.begin();
        try {
            return captureKeepItemsUnguarded(level, ship, name, false);
        } finally {
            ShipYardCaptureGuard.end();
        }
    }

    private static AircraftBlueprint captureKeepItemsUnguarded(ServerLevel level, Object ship, String name) {
        return captureKeepItemsUnguarded(level, ship, name, true);
    }

    private static AircraftBlueprint captureKeepItemsUnguarded(ServerLevel level, Object ship, String name,
                                                              boolean consumeWorld) {
        if (ship == null) return null;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null) return null;
        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yardLevel == null) yardLevel = level;

        long parentId = VS2ReflectionHelper.getShipId(ship);
        // TAOV 注册表必须在拆舵/拆组装之前抓：0.7.2 拆船舵会把 TeamShips 条目清掉
        CompoundTag taovShipSnap = BlueprintTaovShipRegistry.capture(level, parentId);

        // 先加载区块再拆：未加载区块里的 Contraption 拆不到，扫描会丢结构。
        preloadYardChunks(yardLevel, yard);

        // CBCMS 联装/弹架/鱼雷管组装后 AABB 会缩到船体；拆前把占用格并进扫描盒并预加载。
        AABB cannonOcc = BlueprintContraptionPrep.occupiedMountedCannonYard(level, yardLevel, ship);
        AABB scanYard = BlueprintContraptionPrep.expandYardForMountedCannons(yard, cannonOcc);
        AABB cannonExtent = cannonOcc == null ? null : cannonOcc.inflate(1.0);
        preloadYardChunks(yardLevel, scanYard);

        // 襟翼 / Create 轴承活塞绳轮 / Clockwork 螺旋桨先拆回船体再扫体素。
        // CBC / CBCMS / CBCAT 同样拆回：已组装实体快照会放出无碰撞虚影。
        Set<BlockPos> hullRestored = new HashSet<>();
        Set<BlockPos> cbcRestored = new HashSet<>();
        BlueprintContraptionPrep.disassembleControlCraftFlaps(level, ship, yardLevel, scanYard, hullRestored);
        BlueprintContraptionPrep.disassembleCbcMountedCannons(level, ship, yardLevel, scanYard, cbcRestored);

        // VMod：Contraption 只存实体，船坞体素原样拷；剥占用格会把炮管从船体和实体两边删掉。
        List<BlueprintShipEntities.EntityEntry> assembled =
                BlueprintShipEntities.captureAssembledAbsolute(level, ship, yardLevel, scanYard, consumeWorld);
        boolean keepAssembled = assembled != null && !assembled.isEmpty();
        Set<Long> companionIds = BlueprintControlCraft.discoverCompanionShipIds(yardLevel, scanYard, parentId, ship);

        AABB after = VS2ReflectionHelper.getShipyardAABB(ship);
        if (after != null) {
            scanYard = scanYard.minmax(after);
        }
        yard = scanYard;

        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);

        // 强制加载船坞区块，避免未加载块被静默跳过
        preloadYardChunks(yardLevel, yard);

        AircraftBlueprint bp = new AircraftBlueprint(UUID.randomUUID(), name);
        bp.sizeX = Math.max(1, maxX - minX);
        bp.sizeY = Math.max(1, maxY - minY);
        bp.sizeZ = Math.max(1, maxZ - minZ);

        BlueprintBlockNbt.CaptureCtx parentCtx = BlueprintBlockNbt.CaptureCtx.ofShip(ship);

        // Capture companion ships first (servo structures); no hard size budget
        if (!companionIds.isEmpty()) {
            List<BlueprintControlCraft.CompanionPart> comps = BlueprintControlCraft.captureCompanions(
                    level, ship, companionIds, Integer.MAX_VALUE / 4, parentCtx, !consumeWorld);
            if (comps == null) {
                BlueprintTaovShipRegistry.restore(level, parentId, taovShipSnap);
                System.err.println("[FullShipIO] companion capture failed for ship #" + parentId);
                return null;
            }
            bp.companions.addAll(comps);

            Map<Long, org.joml.Vector3d> centers = new java.util.HashMap<>();
            List<Object> allShips = new ArrayList<>();
            allShips.add(ship);
            centers.put(parentId, new org.joml.Vector3d(
                    parentCtx.centerX(), parentCtx.centerY(), parentCtx.centerZ()));
            for (BlueprintControlCraft.CompanionPart c : comps) {
                Object cs = VS2ReflectionHelper.getShipById(level, c.oldShipId);
                if (cs != null) {
                    allShips.add(cs);
                    centers.put(c.oldShipId, new org.joml.Vector3d(c.srcCx, c.srcCy, c.srcCz));
                }
            }
            parentCtx = parentCtx.withShips(allShips, centers);
        }

        bp.sourceShipId = parentCtx.shipId();
        bp.sourceCenterX = parentCtx.centerX();
        bp.sourceCenterY = parentCtx.centerY();
        bp.sourceCenterZ = parentCtx.centerZ();
        bp.taovShipData = taovShipSnap;

        BlockPos firstSolid = null;
        for (int x = minX; x < maxX; x++) {
            for (int y = minY; y < maxY; y++) {
                for (int z = minZ; z < maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = yardLevel.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (!BlueprintShipEntities.voxelBelongsToShipOrCannonExtent(
                            yardLevel, pos, ship, cannonExtent)) continue;
                    if (firstSolid == null) firstSolid = pos;
                    BlockEntity be = yardLevel.getBlockEntity(pos);
                    CompoundTag beTag = BlueprintBlockNbt.captureBeTag(yardLevel, pos, state, be, ship, parentCtx);
                    bp.blocks.add(new AircraftBlueprint.BlockEntry(
                            x - minX, y - minY, z - minZ, state, beTag));
                }
            }
        }

        if (bp.blocks.isEmpty()) {
            BlueprintTaovShipRegistry.restore(level, parentId, taovShipSnap);
            System.err.println("[FullShipIO] empty ship #" + parentId
                    + " aabb=" + bp.sizeX + "x" + bp.sizeY + "x" + bp.sizeZ);
            return null;
        }

        bp.blockCount = bp.blocks.size();
        for (BlockPos p : hullRestored) {
            if (p == null) continue;
            bp.hullAssembleRel.add(new BlockPos(p.getX() - minX, p.getY() - minY, p.getZ() - minZ));
        }
        for (BlueprintControlCraft.CompanionPart c : bp.companions) {
            bp.blockCount += c.blocks.size();
        }
        bp.nose = VS2ReflectionHelper.getShipForwardHorizontal(ship);
        bp.yawRad = VS2ReflectionHelper.getShipYawRadians(ship);
        Vec3 wpos = VS2ReflectionHelper.getShipPos(ship);
        if (wpos != null) {
            bp.captureWorldX = wpos.x;
            bp.captureWorldY = wpos.y;
            bp.captureWorldZ = wpos.z;
        }
        bp.rebuildPreview();

        if (firstSolid != null) {
            CompoundTag wire = BlueprintBlockNbt.captureShipWireNetwork(ship, yardLevel, firstSolid);
            if (wire != null && !wire.isEmpty()) {
                bp.wireNetwork = wire;
                bp.wireOriginX = firstSolid.getX() - minX;
                bp.wireOriginY = firstSolid.getY() - minY;
                bp.wireOriginZ = firstSolid.getZ() - minZ;
                bp.hasWireNetwork = true;
            }
        }

        var glue = BlueprintShipEntities.captureGlueOnly(level, ship, yardLevel, yard, minX, minY, minZ, consumeWorld);
        if (glue == null) {
            BlueprintTaovShipRegistry.restore(level, parentId, taovShipSnap);
            System.err.println("[FullShipIO] glue capture aborted ship #" + parentId
                    + " blocks=" + bp.blockCount);
            return null;
        }
        var decor = BlueprintShipEntities.captureDecorOnly(level, ship, yardLevel, yard, minX, minY, minZ, consumeWorld);
        bp.entities.addAll(assembled);
        bp.entities.addAll(glue);
        bp.entities.addAll(decor);

        java.util.LinkedHashSet<Long> graphIds = new java.util.LinkedHashSet<>();
        if (parentId > 0) graphIds.add(parentId);
        graphIds.addAll(companionIds);
        for (BlueprintControlCraft.CompanionPart c : bp.companions) {
            if (c != null && c.oldShipId > 0) graphIds.add(c.oldShipId);
        }
        bp.vmodVEntities = BlueprintVModGraph.captureVEntities(level, graphIds);

        System.out.println("[FullShipIO] captured ship #" + parentId
                + " blocks=" + bp.blockCount
                + " companions=" + bp.companions.size()
                + " assembled=" + assembled.size()
                + " glue=" + glue.size()
                + " decor=" + decor.size()
                + " taov=" + (taovShipSnap != null && taovShipSnap.contains("team"))
                + " size=" + bp.sizeX + "x" + bp.sizeY + "x" + bp.sizeZ);
        AgentDebugLog.emit("Y0", "FullShipIO.captureKeepItemsUnguarded", "capture",
                "{\"keep\":" + keepAssembled
                        + ",\"assembled\":" + assembled.size()
                        + ",\"contra\":" + BlueprintShipEntities.countContraptionEntries(assembled)
                        + ",\"vmod\":true"
                        + ",\"cbcDis\":" + cbcRestored.size()
                        + ",\"hullDis\":" + hullRestored.size()
                        + ",\"glue\":" + glue.size()
                        + ",\"decor\":" + (decor == null ? 0 : decor.size())
                        + ",\"blocks\":" + bp.blockCount + "}", true);
        MyshipPhysDebugLog.log("A,B,D", "FullShipIO.captureKeepItemsUnguarded", "captured",
                "{\"blocks\":" + bp.blockCount
                        + ",\"size\":[" + bp.sizeX + "," + bp.sizeY + "," + bp.sizeZ + "]"
                        + ",\"snap\":" + MyshipPhysDebugLog.shipSnap(ship) + "}");
        // #endregion
        if (!consumeWorld) {
            if (!hullRestored.isEmpty()) {
                BlueprintContraptionPrep.tryReassembleControlCraftFlaps(yardLevel, ship, hullRestored);
            }
            if (!cbcRestored.isEmpty()) {
                BlueprintContraptionPrep.tryReassembleCbcMounts(yardLevel, ship, cbcRestored);
            }
            BlueprintTaovShipRegistry.restore(level, parentId, taovShipSnap);
        }
        return bp;
    }

    public static Object deployKeepItems(ServerLevel level, AircraftBlueprint bp, BlockPos origin, Rotation rot) {
        CreateKineticRedeploy.beginSchematicPaste();
        try {
            return deployKeepItemsUnguarded(level, bp, origin, rot);
        } finally {
            CreateKineticRedeploy.endSchematicPaste();
        }
    }

    private static Object deployKeepItemsUnguarded(ServerLevel level, AircraftBlueprint bp, BlockPos origin, Rotation rot) {
        if (bp == null || bp.blocks.isEmpty() || origin == null) return null;
        if (rot == null) rot = Rotation.NONE;

        int sx = Math.max(1, bp.sizeX);
        int sz = Math.max(1, bp.sizeZ);
        List<BlockPos> placed = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        List<AircraftBlueprint.BlockEntry> entries = new ArrayList<>();

        int minCx = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE;
        int minCz = Integer.MAX_VALUE, maxCz = Integer.MIN_VALUE;
        for (AircraftBlueprint.BlockEntry e : bp.blocks) {
            BlockPos local = BlueprintIO.rotateLocal(e.x(), e.y(), e.z(), sx, sz, rot);
            BlockPos p = origin.offset(local);
            placed.add(p);
            states.add(e.state().rotate(rot));
            entries.add(e);
            minCx = Math.min(minCx, p.getX() >> 4);
            maxCx = Math.max(maxCx, p.getX() >> 4);
            minCz = Math.min(minCz, p.getZ() >> 4);
            maxCz = Math.max(maxCz, p.getZ() >> 4);
        }
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                level.getChunk(cx, cz);
            }
        }

        for (int i = 0; i < placed.size(); i++) {
            BlueprintBlockNbt.placeWithBe(level, placed.get(i), states.get(i), entries.get(i).beTag(), true);
        }

        BlockPos center = placed.get(placed.size() / 2);
        Object ship = VS2ShipOps.createShipWithBlocks(level, center, placed);
        // #region agent log
        if (ship != null) {
            double sumX = 0, sumY = 0, sumZ = 0;
            for (BlockPos p : placed) { sumX += p.getX(); sumY += p.getY(); sumZ += p.getZ(); }
            int n = placed.size();
            MyshipPhysDebugLog.log("A,E", "FullShipIO.deployKeepItems", "assembled",
                    "{\"blocks\":" + n
                            + ",\"centerIdx\":[" + center.getX() + "," + center.getY() + "," + center.getZ() + "]"
                            + ",\"centroid\":[" + (sumX / n) + "," + (sumY / n) + "," + (sumZ / n) + "]"
                            + ",\"origin\":[" + origin.getX() + "," + origin.getY() + "," + origin.getZ() + "]"
                            + ",\"snap\":" + MyshipPhysDebugLog.shipSnap(ship) + "}");
            int lowY = Integer.MAX_VALUE;
            for (BlockPos p : placed) lowY = Math.min(lowY, p.getY());
            int seaNow = com.yourname.radaraddon.RadarSeaMask.seaLevelAt(level, origin.getX(), origin.getZ());
            MyshipPhysDebugLog.logHover("B,C", "FullShipIO.deployKeepItems", "assembled hover",
                    ship, seaNow, origin.getY(), lowY, 0);
        }
        // #endregion
        if (ship == null) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
                    "[FullShipIO] assemble failed blocks={} origin={} center={} (see [VS2ShipOps] above)",
                    placed.size(), origin, center);
            for (BlockPos q : placed) {
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
            }
            return null;
        }

        ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yardLevel == null) yardLevel = level;
        final ServerLevel yard = yardLevel;

        double[] oldCenter = new double[]{bp.sourceCenterX, bp.sourceCenterY, bp.sourceCenterZ};
        long newId = VS2ReflectionHelper.getShipId(ship);
        Map<Long, Long> oldToNew = new HashMap<>();
        if (bp.sourceShipId > 0 && newId > 0) oldToNew.put(bp.sourceShipId, newId);
        Map<Long, Object> centers = BlueprintBlockNbt.buildCenterPositionsPublic(
                bp.sourceShipId, ship, oldCenter, yard);

        // ControlCraft 伺服附属船：先放出再灌主船 BE（onPaste 需要完整 old→new 映射）
        if (!bp.companions.isEmpty()) {
            BlueprintControlCraft.deployCompanions(level, ship, bp.companions, rot,
                    oldToNew, centers);
        }

        for (int i = 0; i < placed.size(); i++) {
            AircraftBlueprint.BlockEntry e = entries.get(i);
            if (e.beTag() == null || e.beTag().isEmpty()) continue;
            BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, center, placed.get(i));
            BlueprintBlockNbt.loadBeAfterShip(yard, yardPos, states.get(i), e.beTag(),
                    ship, bp.sourceShipId, oldCenter, rot, oldToNew, centers);
        }

        // 电机：PostMotorReadVModCompact → 延迟 bruteDirectionalConnectWith
        BlueprintControlCraft.postMotorReconnect(yard, ship, entries, placed, center, oldToNew, centers);
        BlueprintVModGraph.deployVEntities(level, bp.vmodVEntities, oldToNew, centers);

        CompoundTag wireTag = bp.hasWireNetwork ? bp.wireNetwork : null;
        BlockPos wireOriginWorld = null;
        if (wireTag == null || wireTag.isEmpty()) {
            for (int i = 0; i < entries.size(); i++) {
                CompoundTag t = entries.get(i).beTag();
                if (t != null && t.contains("WireNetwork", 10)) {
                    wireTag = t.getCompound("WireNetwork");
                    wireOriginWorld = placed.get(i);
                    break;
                }
            }
        } else {
            BlockPos local = BlueprintIO.rotateLocal(bp.wireOriginX, bp.wireOriginY, bp.wireOriginZ, sx, sz, rot);
            wireOriginWorld = origin.offset(local);
        }
        if (wireTag != null && !wireTag.isEmpty() && wireOriginWorld != null) {
            BlockPos wireYard = BlueprintBlockNbt.toShipyardPos(ship, center, wireOriginWorld);
            BlueprintBlockNbt.forceLoadDriveByWire(ship, yard, wireTag, wireYard, rot);
        }

        boolean restoredAssembled = BlueprintShipEntities.hasAssembledContraption(bp.entities);
        // #region agent log
        AgentDebugLog.emit("Y1", "FullShipIO.deployKeepItemsUnguarded", "restore",
                "{\"assembled\":" + restoredAssembled
                        + ",\"ents\":" + (bp.entities == null ? 0 : bp.entities.size())
                        + ",\"blocks\":" + bp.blockCount + "}", true);
        // #endregion
        // 先生成组装实体（VMod：不剥船坞方块）。再邻接更新。
        // 先更新邻接会让挂座 assembleNextTick 从船体再吸一块，把炮方块化并挤开周围。
        if (!bp.entities.isEmpty()) {
            if (restoredAssembled) {
                BlueprintShipEntities.deploy(level, ship, yard, bp.entities, center, origin,
                        sx, sz, rot, 0, 0, 0);
                BlueprintContraptionPrep.pinAssembledMounts(yard, ship);
            } else {
                BlueprintShipEntities.deployGlueOnly(level, ship, yard, bp.entities, center, origin,
                        sx, sz, rot);
            }
        }
        // CBC：即使蓝图里还有 leftover 实体，未绑上的挂座也要从船体 assemble（running 旗标不可信）。
        BlueprintContraptionPrep.tryReassembleCbcMounts(yard, ship);
        BlueprintShipEntities.scheduleDiscardUnattachedCbcGhosts(level.getServer(), level, yard, ship);

        for (BlockPos worldP : placed) {
            BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, center, worldP);
            BlockState st = yard.getBlockState(yardPos);
            if (!st.isAir()) {
                yard.blockUpdated(yardPos, st.getBlock());
                yard.updateNeighbourForOutputSignal(yardPos, st.getBlock());
            }
        }

        BlueprintTaovShipRegistry.restore(level, newId, bp.taovShipData);
        BlueprintTaovShipRegistry.migrateIfPresent(level, bp.sourceShipId, newId);
        if (level.getServer() != null) {
            final CompoundTag taovBlob = bp.taovShipData == null ? null : bp.taovShipData.copy();
            final long restoredId = newId;
            final long oldId = bp.sourceShipId;
            int now = level.getServer().getTickCount();
            level.getServer().tell(new net.minecraft.server.TickTask(now + 20, () -> {
                BlueprintTaovShipRegistry.restore(level, restoredId, taovBlob);
                BlueprintTaovShipRegistry.migrateIfPresent(level, oldId, restoredId);
            }));
        }

        // TAOV 冒险浮子：铺块不触发 onPlace，需重计 FloaterAttachment
        BlueprintShipAttachments.restoreAfterDeploy(ship, yard);
        // 已还原组装实体时不要立刻 assemble()（会再造一份）；旧蓝图仍走组装。
        // 延迟路径仍会 assemble：isAlreadyAssembled 会跳过已挂上实体的挂座，补上快照漏掉的炮。
        if (!restoredAssembled) {
            BlueprintContraptionPrep.tryReassembleAfterDeploy(yard, ship);
        }
        // 只重组入库时拆开过的轴承/活塞。整船 assemble 会把没在转的机械动力结构吸进 Contraption。
        List<BlockPos> hullAsm = BlueprintContraptionPrep.yardControllers(
                ship, center, origin, rot, sx, sz, bp.hullAssembleRel);
        BlueprintContraptionPrep.tryReassembleControlCraftFlaps(yard, ship, hullAsm);
        BlueprintContraptionPrep.tryReassemblePhysSummons(yard, ship);
        CreateKineticRedeploy.scheduleReattach(level.getServer(), yard, ship);
        BlueprintContraptionPrep.refreshCopycatAndContraptionVisuals(level, ship, yard);

        // 延迟再灌一次带 saveloads 的 BE（火控 LINKS / 船舵 / 伺服 compact），避免组船竞态丢 ControlCraft 数据
        // 注意：此处不再反复 teleport/yaw，否则会把船挪飞
        final List<BlockPos> placedFinal = List.copyOf(placed);
        final List<BlockState> statesFinal = List.copyOf(states);
        final List<AircraftBlueprint.BlockEntry> entriesFinal = List.copyOf(entries);
        final BlockPos centerFinal = center;
        final Rotation rotFinal = rot;
        final long oldShipId = bp.sourceShipId;
        final double[] oldCenterFinal = oldCenter;
        final Map<Long, Long> oldToNewFinal = Map.copyOf(oldToNew);
        final Map<Long, Object> centersFinal = centers == null ? Map.of() : Map.copyOf(centers);
        final net.minecraft.nbt.ListTag vmodFinal = bp.vmodVEntities == null
                ? null : bp.vmodVEntities.copy();

        final boolean skipDelayedAssemble = restoredAssembled;
        final List<BlockPos> hullAsmFinal = List.copyOf(hullAsm);
        BlueprintShipAttachments.schedulePostDeploy(level.getServer(), ship, yard, () -> {
            for (int i = 0; i < entriesFinal.size(); i++) {
                AircraftBlueprint.BlockEntry e = entriesFinal.get(i);
                if (e.beTag() == null || e.beTag().isEmpty()) continue;
                if (!e.beTag().contains("saveloads", net.minecraft.nbt.Tag.TAG_COMPOUND)
                        && !e.beTag().contains("compact", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                    continue;
                }
                BlockPos yardPos = BlueprintBlockNbt.toShipyardPos(ship, centerFinal, placedFinal.get(i));
                BlueprintBlockNbt.loadBeAfterShip(yard, yardPos, statesFinal.get(i), e.beTag(),
                        ship, oldShipId, oldCenterFinal, rotFinal, oldToNewFinal, centersFinal);
            }
            BlueprintControlCraft.postMotorReconnect(yard, ship, entriesFinal, placedFinal, centerFinal,
                    oldToNewFinal, centersFinal);
            BlueprintVModGraph.deployVEntities(level, vmodFinal, oldToNewFinal, centersFinal);
            if (!skipDelayedAssemble) {
                BlueprintContraptionPrep.tryReassembleAfterDeploy(yard, ship);
            }
            BlueprintContraptionPrep.tryReassembleCbcMounts(yard, ship);
            BlueprintContraptionPrep.tryReassembleControlCraftFlaps(yard, ship, hullAsmFinal);
            BlueprintContraptionPrep.tryReassemblePhysSummons(yard, ship);
            CreateKineticRedeploy.scheduleReattach(level.getServer(), yard, ship);
            BlueprintContraptionPrep.refreshCopycatAndContraptionVisuals(level, ship, yard);
            // #region agent log
            AgentDebugLog.emit("Y1", "FullShipIO.schedulePostDeploy", "delayed",
                    "{\"skipAssemble\":" + skipDelayedAssemble + "}", true);
            // #endregion
        });

        if (level.getServer() != null && restoredAssembled) {
            final int expectContra = BlueprintShipEntities.countContraptionEntries(bp.entities);
            final long liveId = newId;
            int t0 = level.getServer().getTickCount();
            level.getServer().tell(new net.minecraft.server.TickTask(t0 + 40, () -> {
                Object s = VS2ReflectionHelper.getShipById(level, liveId);
                ServerLevel y = s == null ? null : VS2ReflectionHelper.resolveShipyardLevel(s, level);
                int live = BlueprintShipEntities.countLiveContraptions(level, y, s);
                // #region agent log
                AgentDebugLog.emit("Y3", "FullShipIO.liveCheck", "live",
                        "{\"expect\":" + expectContra + ",\"live\":" + live
                                + ",\"fallback\":false}", true);
                // #endregion
                if (s != null) {
                    ServerLevel yy = y != null ? y : level;
                    BlueprintContraptionPrep.tryReassembleCbcMounts(yy, s);
                    BlueprintContraptionPrep.pinAssembledMounts(yy, s);
                }
            }));
        }

        // 只改偏航，不挪位置（且只做一次）
        if (!Double.isNaN(bp.yawRad)) {
            VS2ShipOps.applyYawOnly(ship, bp.yawRad);
        }
        // #region agent log
        MyshipPhysDebugLog.log("C,D", "FullShipIO.deployKeepItems", "after yaw",
                "{\"yawRad\":" + MyshipPhysDebugLog.fmt(bp.yawRad)
                        + ",\"snap\":" + MyshipPhysDebugLog.shipSnap(ship) + "}");
        int lowYSettle = Integer.MAX_VALUE;
        for (BlockPos p : placed) lowYSettle = Math.min(lowYSettle, p.getY());
        final int originY = origin.getY();
        final int lowestSolidY = lowYSettle;
        final int seaSettle = com.yourname.radaraddon.RadarSeaMask.seaLevelAt(level, origin.getX(), origin.getZ());
        if (level.getServer() != null) {
            int now = level.getServer().getTickCount();
            for (int delay : new int[]{20, 80}) {
                final int d = delay;
                level.getServer().tell(new net.minecraft.server.TickTask(now + d, () -> {
                    MyshipPhysDebugLog.logHover("A,B,C", "FullShipIO.deployKeepItems", "settle hover",
                            ship, seaSettle, originY, lowestSolidY, d);
                    if (d == 80) maybeSnapWaterline(level, ship);
                }));
            }
        }
        // #endregion

        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        System.out.println("[FullShipIO] deployed ship #" + newId
                + " blocks=" + placed.size()
                + " origin=" + origin
                + " pos=" + (pos == null ? "?" : String.format("%.1f,%.1f,%.1f", pos.x, pos.y, pos.z)));
        return ship;
    }

    /** 落稳后若龙骨卡在海平面上一格，下压到水面（回收站/船坞放出常见）。 */
    private static void maybeSnapWaterline(ServerLevel level, Object ship) {
        if (level == null || ship == null) return;
        Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
        AABB world = VS2ReflectionHelper.getShipAABB(ship);
        if (pos == null || world == null || !VS2ShipOps.isReasonableWorldPos(pos)) return;
        int sea = com.yourname.radaraddon.RadarSeaMask.seaLevelAt(level, pos.x, pos.z);
        double hover = world.minY - sea;
        if (hover < 0.35 || hover > 1.85) return;
        Vec3 vel = VS2ReflectionHelper.getShipVelocity(ship);
        if (vel != null && Math.abs(vel.y) > 0.45) return;
        Vec3 dest = new Vec3(pos.x, pos.y - hover, pos.z);
        if (!VS2ShipOps.isReasonableWorldPos(dest)) return;
        VS2ShipOps.teleportShip(level, ship, dest);
        // #region agent log
        MyshipPhysDebugLog.log("B", "FullShipIO.maybeSnapWaterline", "snapped",
                "{\"sea\":" + sea
                        + ",\"hoverBefore\":" + MyshipPhysDebugLog.fmt(hover)
                        + ",\"from\":" + MyshipPhysDebugLog.vecJson(pos)
                        + ",\"to\":" + MyshipPhysDebugLog.vecJson(dest)
                        + ",\"snap\":" + MyshipPhysDebugLog.shipSnap(ship) + "}");
        // #endregion
    }

    private static void preloadYardChunks(ServerLevel yardLevel, AABB yard) {
        if (yardLevel == null || yard == null) return;
        int minCx = (int) Math.floor(yard.minX) >> 4;
        int maxCx = ((int) Math.ceil(yard.maxX) - 1) >> 4;
        int minCz = (int) Math.floor(yard.minZ) >> 4;
        int maxCz = ((int) Math.ceil(yard.maxZ) - 1) >> 4;
        if (maxCx < minCx || maxCz < minCz) return;
        long chunks = (maxCx - minCx + 1L) * (maxCz - minCz + 1L);
        if (chunks > 4096) {
            int cx0 = ((int) Math.floor((yard.minX + yard.maxX) * 0.5)) >> 4;
            int cz0 = ((int) Math.floor((yard.minZ + yard.maxZ) * 0.5)) >> 4;
            minCx = Math.max(minCx, cx0 - 32);
            maxCx = Math.min(maxCx, cx0 + 32);
            minCz = Math.max(minCz, cz0 - 32);
            maxCz = Math.min(maxCz, cz0 + 32);
        }
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                yardLevel.getChunk(cx, cz);
            }
        }
    }

    public static BlockPos originAbovePlayer(Vec3 playerPos, AircraftBlueprint bp) {
        return originAbovePlayer(playerPos, bp, null);
    }

    public static BlockPos originAbovePlayer(Vec3 playerPos, AircraftBlueprint bp, ServerLevel level) {
        int sx = Math.max(1, bp == null ? 8 : bp.sizeX);
        int sy = Math.max(1, bp == null ? 8 : bp.sizeY);
        int sz = Math.max(1, bp == null ? 8 : bp.sizeZ);
        int minY = level != null ? level.getMinBuildHeight() : -64;
        int maxY = level != null ? level.getMaxBuildHeight() - 1 : 319;
        int y = (int) Math.floor(playerPos.y) + ShipYardConfig.DEPLOY_HEIGHT;
        // 整船高度落在可建造范围内
        y = Math.min(y, maxY - sy);
        y = Math.max(y, minY);
        return BlockPos.containing(playerPos.x - sx / 2.0, y, playerPos.z - sz / 2.0);
    }

    public static Direction noseOf(AircraftBlueprint bp) {
        return bp != null && bp.nose != null ? bp.nose : Direction.SOUTH;
    }
}
