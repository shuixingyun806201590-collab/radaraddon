/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.server.level.ServerLevel
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.content.compact.vmod.version;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class VSchematicCompactCimulinkV1 {
    public static BlockPos centerPosOf(int x, int z) {
        return new BlockPos(((x / 16 / 256 - 1) * 256 + 128) * 16, 0, (z / 16 / 256 * 256 + 128) * 16);
    }

    private static Map<Long, Pair<Vector3d, Vector3d>> cast(Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> m) {
        HashMap<Long, Pair<Vector3d, Vector3d>> result = new HashMap<Long, Pair<Vector3d, Vector3d>>();
        m.forEach((k, v) -> result.put((Long)k, (Pair<Vector3d, Vector3d>)new Pair((Object)((Vector3d)v.getFirst()), (Object)((Vector3d)v.getSecond()))));
        return result;
    }

    private static Map<BlockPos, Long> convert(List<CenterAndId> cni) {
        HashMap<BlockPos, Long> result = new HashMap<BlockPos, Long>();
        cni.forEach(e -> result.put(e.center, e.id));
        return result;
    }

    @Nullable
    public static CompoundTag PreWriteCimulinkVModCompact(CimulinkBlockEntity<?> cbe) {
        CompoundTag linkOriginal = new CompoundTag();
        CompoundTag compact = new CompoundTag();
        cbe.writeCompact(linkOriginal);
        Ship self = cbe.getShipOn();
        if (self == null) {
            return null;
        }
        List<CenterAndId> cni = cbe.collectVModCompact();
        compact.m_128365_("cni", (Tag)CenterAndId.SERS.serialize(cni));
        linkOriginal.m_128365_("compact", (Tag)compact);
        return linkOriginal;
    }

    public static CompoundTag PreCimulinkReadVModCompact(@NotNull ServerLevel serverLevel, @NotNull Map<Long, Long> map, @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> offsetMap, @Nullable CompoundTag tagToModify) {
        if (tagToModify == null || !tagToModify.m_128441_("compact")) {
            return null;
        }
        OffsetMaps oMaps = new OffsetMaps(map, VSchematicCompactCimulinkV1.cast(offsetMap));
        tagToModify.m_128469_("compact").m_128365_("mapping", (Tag)oMaps.serialize());
        return tagToModify;
    }

    public static void PostCimulinkReadVModCompact(CimulinkBlockEntity<?> cbe, CompoundTag modifiedTag) {
        if (!modifiedTag.m_128441_("compact")) {
            return;
        }
        CompoundTag compact = modifiedTag.m_128469_("compact");
        OffsetMaps oMaps = OffsetMaps.deserialize(compact.m_128469_("mapping"));
        Map<BlockPos, Long> cMaps = VSchematicCompactCimulinkV1.convert(CenterAndId.SERS.deserialize(compact.m_128469_("cni")));
        Function<BlockPos, BlockPos> offsetCompute = oldBlockPos -> {
            BlockPos oldCenter = VSchematicCompactCimulinkV1.centerPosOf(oldBlockPos.m_123341_(), oldBlockPos.m_123343_());
            Long oldId = (Long)cMaps.get(oldCenter);
            if (oldId == null) {
                return BlockPos.f_121853_;
            }
            Long newId = oMaps.idMap.get(oldId);
            if (newId == null) {
                return BlockPos.f_121853_;
            }
            Pair<Vector3d, Vector3d> offset = oMaps.centerMaps.get(oldId);
            if (offset == null) {
                return BlockPos.f_121853_;
            }
            Vector3dc old_center = (Vector3dc)offset.getFirst();
            Vector3dc new_center = (Vector3dc)offset.getSecond();
            if (old_center == null || new_center == null) {
                return BlockPos.f_121853_;
            }
            return BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft((Vector3dc)new_center.sub(old_center, new Vector3d())));
        };
        ((BlockLinkPort)cbe.linkPort()).modifyWithOffset(offsetCompute);
        cbe.m_6596_();
    }

    public record CenterAndId(long id, BlockPos center) {
        public static Serializer<List<CenterAndId>> SERS = SerializeUtils.ofList(SerializeUtils.of(CenterAndId::serialize, CenterAndId::deserialize));

        public static CenterAndId of(BlockPort blockPort) {
            WorldBlockPos pos = blockPort.pos();
            BlockPos blockPos = pos.pos();
            ServerLevel level = pos.level(ControlCraftServer.INSTANCE);
            ServerShip s = VSGameUtilsKt.getShipManagingPos((ServerLevel)level, (BlockPos)blockPos);
            long id = s == null ? -1L : s.getId();
            BlockPos center = VSchematicCompactCimulinkV1.centerPosOf(blockPos.m_123341_(), blockPos.m_123343_());
            return new CenterAndId(id, center);
        }

        public CompoundTag serialize() {
            return CompoundTagBuilder.create().withCompound("id", SerializeUtils.LONG.serialize(this.id)).withCompound("center", SerializeUtils.BLOCK_POS.serialize(this.center)).build();
        }

        public static CenterAndId deserialize(CompoundTag tag) {
            return new CenterAndId(SerializeUtils.LONG.deserialize(tag.m_128469_("id")), SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("center")));
        }
    }

    public record OffsetMaps(Map<Long, Long> idMap, Map<Long, Pair<Vector3d, Vector3d>> centerMaps) {
        static final Serializer<Map<Long, Long>> SER_ID = SerializeUtils.ofMap(SerializeUtils.LONG, SerializeUtils.LONG);
        static final Serializer<Map<Long, Pair<Vector3d, Vector3d>>> SER_CENTER = SerializeUtils.ofMap(SerializeUtils.LONG, SerializeUtils.ofPair(SerializeUtils.VECTOR3D));

        public CompoundTag serialize() {
            return CompoundTagBuilder.create().withCompound("id", SER_ID.serialize(this.idMap)).withCompound("center", SER_CENTER.serialize(this.centerMaps)).build();
        }

        public static OffsetMaps deserialize(CompoundTag tag) {
            return new OffsetMaps(SER_ID.deserialize(tag.m_128469_("id")), SER_CENTER.deserialize(tag.m_128469_("center")));
        }
    }
}

