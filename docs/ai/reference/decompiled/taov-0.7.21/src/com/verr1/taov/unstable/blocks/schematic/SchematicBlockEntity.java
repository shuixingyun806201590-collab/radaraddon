package com.verr1.taov.unstable.blocks.schematic;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AIPool;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.valkyrienskies.core.api.ships.ServerShip;

public class SchematicBlockEntity extends TaovBlockEntityBase {
   public static final NetworkKey EXPORT_SCHEMATIC = NetworkKey.create("export_schematic");
   public static final NetworkKey DEPLOY = NetworkKey.create("deploy");
   public static final NetworkKey NAMESPACE = NetworkKey.create("namespace");
   public static final NetworkKey NAME = NetworkKey.create("name");
   private String namespace = "default";
   private String name = AIPool.randomSequence(5);

   public SchematicBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.buildRegistry(NAMESPACE)
         .withBasic(SerializePort.of(this::namespace, this::setNamespace, SerializeUtils.STRING))
         .withClient((ClientBuffer)ClientBuffer.STRING.get())
         .register();
      this.buildRegistry(NAME)
         .withBasic(SerializePort.of(this::name, this::setName, SerializeUtils.STRING))
         .withClient((ClientBuffer)ClientBuffer.STRING.get())
         .register();
      this.panel().registerUnit(EXPORT_SCHEMATIC, this::createSchematic);
      this.panel().registerUnit(DEPLOY, this::repair);
   }

   public String name() {
      return this.name;
   }

   public void setName(String name) {
      this.name = name;
   }

   public String namespace() {
      return this.namespace;
   }

   public void setNamespace(String namespace) {
      this.namespace = namespace;
   }

   public SchematicKey key() {
      return new SchematicKey(this.namespace(), this.name());
   }

   private void createSchematic() {
      if (this.isOnShip()) {
         ServerShip ship = this.getLoadedServerShip();
         if (ship != null) {
            AIServer.SCHEMATICS_MANAGER.createSchematicsAsync(this.getWorldBlockPos(), ship, this.namespace(), this.name());
         }
      }
   }

   public void repair() {
      if (this.isOnShip()) {
         ServerShip ship = this.getLoadedServerShip();
         if (ship != null) {
            if (this.f_58857_ instanceof ServerLevel serverLevel) {
               AISchematic schematic = AIServer.SCHEMATICS_MANAGER.getLoaded(this.key());
               if (schematic != null) {
                  schematic.repairAt(this.m_58899_(), serverLevel);
               }
            }
         }
      }
   }
}
