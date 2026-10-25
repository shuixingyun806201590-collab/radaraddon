package com.verr1.controlcraft.content.compact.vmod.version;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.Ship;

public class VSchematicCompactCimulinkV0 {
   @Nullable
   public static CompoundTag PreWriteCimulinkVModCompact(CimulinkBlockEntity<?> cbe) {
      CompoundTag linkOriginal = new CompoundTag();
      CompoundTag compact = new CompoundTag();
      cbe.writeCompact(linkOriginal);
      Ship self = cbe.getShipOn();
      if (self == null) {
         return null;
      } else {
         compact.m_128356_("o_self_ID", self.getId());
         linkOriginal.m_128365_("compact", compact);
         return linkOriginal;
      }
   }

   public static CompoundTag PreCimulinkReadVModCompact(
      @NotNull ServerLevel serverLevel,
      @NotNull Map<Long, Long> map,
      @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> offsetMap,
      @Nullable CompoundTag tagToModify
   ) {
      ControlCraft.LOGGER.debug("PreCimulinkReadVModCompact");
      ControlCraft.LOGGER.debug("lMap: {}", map);
      if (tagToModify == null) {
         return null;
      } else {
         CompoundTag compact = tagToModify.m_128469_("compact");
         long o_self_id = compact.m_128454_("o_self_ID");
         if (!map.containsKey(o_self_id)) {
            return tagToModify;
         } else {
            long n_self_id = map.get(o_self_id);
            ControlCraft.LOGGER.debug("link has new ship {}", n_self_id);
            Vector3d oldCenter = (Vector3d)offsetMap.get(o_self_id).getFirst();
            Vector3d newCenter = (Vector3d)offsetMap.get(o_self_id).getSecond();
            compact.m_128356_("offset", BlockPos.m_274446_(ValkyrienSkies.toMinecraft(newCenter.sub(oldCenter, new Vector3d()))).m_121878_());
            ControlCraft.LOGGER.debug("PreCimulinkReadVModCompact Modified:");
            return tagToModify;
         }
      }
   }

   public static void PostCimulinkReadVModCompact(CimulinkBlockEntity<?> cbe, CompoundTag modifiedTag) {
      CompoundTag compact = modifiedTag.m_128469_("compact");
      ControlCraft.LOGGER.debug(".PostCimulinkReadVModCompact");
      if (compact.m_128441_("offset")) {
         BlockPos offset = BlockPos.m_122022_(compact.m_128454_("offset"));
         cbe.linkPort().modifyWithOffset(offset);
         cbe.m_6596_();
      }
   }
}
