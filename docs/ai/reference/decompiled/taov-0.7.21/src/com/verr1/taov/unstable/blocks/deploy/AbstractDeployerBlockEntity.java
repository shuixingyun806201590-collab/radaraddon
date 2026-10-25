package com.verr1.taov.unstable.blocks.deploy;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.foundation.data.control.ImmutablePhysPose;
import com.verr1.controlcraft.foundation.data.control.ImmutableVel;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AIPool;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.ServerShip;

public abstract class AbstractDeployerBlockEntity extends OnShipBlockEntity {
   protected Set<Long> aliveShips = new HashSet<>();

   public static Optional<ServerShip> get(Long id) {
      return pool().getShipOf(id);
   }

   public AbstractDeployerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }

   protected static AIPool pool() {
      return Objects.requireNonNull(AIServer.MANAGER);
   }

   protected abstract SchematicKey nextType();

   protected abstract ImmutablePhysPose nextPose();

   protected abstract ImmutableVel nextVel();

   protected abstract boolean shouldDeploy();

   protected abstract void onDeploy(@NotNull ServerShip var1, @Nullable AIBlockNetwork var2, @NotNull SchematicKey var3);

   protected void onDeployFailure(@NotNull SchematicKey type) {
   }

   protected abstract void onDiscard(@NotNull ServerShip var1, @Nullable AIBlockNetwork var2);

   protected Stream<ServerShip> streamAlive() {
      return this.aliveShips.stream().map(pool()::getShipOf).map(opt -> opt.orElse(null)).filter(Objects::nonNull);
   }

   protected void tickDeploy() {
      if (this.shouldDeploy()) {
         SchematicKey type = this.nextType();
         ImmutablePhysPose pose = this.nextPose();
         ImmutableVel vel = this.nextVel();
         AISpawnResult ship = pool().spawn(type, pose.pos(), pose.rot(), vel.velocity(), vel.angularVelocity());
         ServerShip serverShip = get(ship.id).orElse(null);
         if (ship.id != -1L && serverShip != null) {
            AIBlockNetwork network = pool().getNetworkOf(ship.id);
            this.aliveShips.add(ship.id);
            this.onDeploy(serverShip, network, type);
         } else {
            this.onDeployFailure(type);
         }
      }

      this.onTickEnd();
   }

   protected void onTickEnd() {
   }

   protected void removeNull() {
      this.aliveShips.removeIf(id -> pool().getShipOf(id).isEmpty());
   }

   protected void validateHandles() {
      this.streamAlive().filter(ship -> pool().isInPool(ship.getId())).toList().forEach(ship -> {
         this.onDiscard(ship, pool().getNetworkOf(ship.getId()));
         this.aliveShips.remove(ship.getId());
      });
      this.removeNull();
   }

   public void lazyTickServer() {
      super.lazyTickServer();
      this.validateHandles();
   }

   public void tickServer() {
      super.tickServer();
      this.tickDeploy();
   }

   protected List<ServerShip> getAlive(Predicate<ServerShip> predicate) {
      return this.streamAlive().filter(predicate).toList();
   }
}
