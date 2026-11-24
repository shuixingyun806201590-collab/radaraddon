package com.verr1.taov.compact.vmod.impl;

import com.verr1.taov.TaovMod;
import com.verr1.taov.compact.vmod.VModCompacter;
import com.verr1.taov.compact.vmod.VModSchematicLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.spaceeye.valkyrien_ship_schematics.ShipSchematic;
import net.spaceeye.valkyrien_ship_schematics.interfaces.v1.IShipSchematicDataV1;
import net.spaceeye.vmod.schematic.VModShipSchematicV2Kt;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class VModCompactImpl implements VModCompacter {
   @Override
   public boolean place(String vschem, ServerPlayer deployer, ServerLevel world, Vector3dc position) {
      byte[] bytes = VModSchematicLoader.INSTANCE.getSchematic(vschem);
      if (bytes == null) {
         return false;
      } else if (ShipSchematic.getSchematicFromBytes(bytes) instanceof IShipSchematicDataV1 v1Data) {
         VModShipSchematicV2Kt.placeAt(v1Data, world, deployer, deployer.m_20148_(), new Vector3d(position), new Quaterniond(), ships -> null);
         TaovMod.LOGGER.info("Loaded VMod schematic: {}", vschem);
         return true;
      } else {
         TaovMod.LOGGER.error("Failed to load VMod schematic {}: Incompatible type or null", vschem);
         return false;
      }
   }
}
