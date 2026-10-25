/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Position
 *  net.minecraft.core.Vec3i
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.server.level.ServerLevel
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 */
package com.verr1.controlcraft.content.compact.vmod;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.motor.AbstractMotor;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

public class VSchematicCompactCenter {
    @Nullable
    public static CompoundTag PreWriteMotorVModCompact(AbstractMotor motor) {
        CompoundTag motorOriginal = new CompoundTag();
        CompoundTag compact = new CompoundTag();
        motor.writeCompact(motorOriginal);
        LoadedServerShip comp = motor.getCompanionServerShip();
        if (comp == null || motor.blockConnectContext().equals((Object)BlockPos.f_121853_)) {
            return null;
        }
        compact.m_128356_("o_comp_ID", comp.getId());
        compact.m_128365_("direction", (Tag)SerializeUtils.ofEnum(Direction.class).serialize(motor.getCompanionShipAlign()));
        motorOriginal.m_128365_("compact", (Tag)compact);
        return motorOriginal;
    }

    public static CompoundTag PreMotorReadVModCompact(@NotNull ServerLevel serverLevel, @NotNull Map<Long, Long> map, @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> offsetMap, @Nullable CompoundTag tagToModify) {
        ControlCraft.LOGGER.debug("PreMotorReadVModCompact: ");
        ControlCraft.LOGGER.debug("Map: " + String.valueOf(map));
        if (tagToModify == null) {
            return null;
        }
        CompoundTag compact = tagToModify.m_128469_("compact");
        long o_comp_id = compact.m_128454_("o_comp_ID");
        if (!map.containsKey(o_comp_id)) {
            return tagToModify;
        }
        long n_comp_id = map.get(o_comp_id);
        ControlCraft.LOGGER.debug("has n ship {}", (Object)n_comp_id);
        Vector3d oldCenter = (Vector3d)offsetMap.get(o_comp_id).getFirst();
        Vector3d newCenter = (Vector3d)offsetMap.get(o_comp_id).getSecond();
        tagToModify.m_128469_("compact").m_128356_("offset", BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft((Vector3dc)newCenter.sub((Vector3dc)oldCenter, new Vector3d()))).m_121878_());
        ControlCraft.LOGGER.debug("PreMotorReadVModCompact Modified: ");
        return tagToModify;
    }

    public static void PostMotorReadVModCompact(AbstractMotor motor, CompoundTag tag) {
        CompoundTag compact = tag.m_128469_("compact");
        ControlCraft.LOGGER.debug("PostMotorReadVModCompact: ");
        if (!compact.m_128441_("offset")) {
            return;
        }
        Direction direction = !compact.m_128441_("direction") ? motor.getCompanionShipAlign() : SerializeUtils.ofEnum(Direction.class).deserialize(compact.m_128469_("direction"));
        BlockPos connectContext = motor.blockConnectContext();
        motor.setCompanionShipID(-1L);
        BlockPos offset = BlockPos.m_122022_((long)compact.m_128454_("offset"));
        BlockPos newContact = connectContext.m_121955_((Vec3i)offset);
        ControlCraft.LOGGER.debug("PostMotorReadVModCompact: {} {}", (Object)motor.blockConnectContext(), (Object)newContact);
        ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> motor.bruteDirectionalConnectWith(newContact, Direction.UP, direction), 12);
    }

    public static Vector3d centerVecOf(int x, int z) {
        int cx = ((x / 16 / 256 - 1) * 256 + 128) * 16;
        int cz = (z / 16 / 256 * 256 + 128) * 16;
        return new Vector3d((double)cx, 0.0, (double)cz);
    }
}

