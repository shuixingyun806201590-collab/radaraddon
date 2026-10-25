package com.verr1.taov.blocks.info_displayer;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovClient;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.player_helm.PlayerHelmBlock;
import com.verr1.taov.events.game_events.EventListener;
import com.verr1.taov.events.game_events.HellFireLockEvent;
import com.verr1.taov.events.game_events.HellFireScanEvent;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.util.LatchBoolean;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.effects.particles.plumes.DropMortarPlumeParticleData;

public class InfoDisplayBlockEntity extends TaovBlockEntityBase {
   public static final Serializer<List<BlockPos>> POS_SER = SerializeUtils.ofList(SerializeUtils.BLOCK_POS);
   private List<BlockPos> boundOffsetPositions = new ArrayList<>();
   private InfoDisplayBlockEntity.Client client;
   private final LatchBoolean alarmScanWorker = new LatchBoolean(false, 10);
   private final LatchBoolean alarmLockWorker = new LatchBoolean(false, 10);
   private final LatchBoolean alarmCooldown = new LatchBoolean(false, 20);
   private boolean didu = false;

   public InfoDisplayBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::boundOffsetPositions, this::setBoundOffsetPositions, POS_SER, TaovNetKeys.LINKS);
      DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> this.client = new InfoDisplayBlockEntity.Client());
   }

   public void link(BlockPos offsetPosition) {
      if (!this.boundOffsetPositions.contains(offsetPosition)) {
         this.boundOffsetPositions.add(offsetPosition);
      } else {
         this.boundOffsetPositions.remove(offsetPosition);
      }

      this.queueUpdate(new NetworkKey[]{TaovNetKeys.LINKS});
   }

   public List<BlockPos> boundOffsetPositions() {
      return this.boundOffsetPositions;
   }

   public void setBoundOffsetPositions(List<BlockPos> boundOffsetPositions) {
      this.boundOffsetPositions = boundOffsetPositions;
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.LINKS});
   }

   @Override
   public void lazyTickServer() {
      this.activeJoinPlayer();
      this.activeListenGame();
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.LINKS});
   }

   public void tickServer() {
      super.tickServer();
      this.tickSound();
   }

   public void tickSound() {
      boolean locked = this.alarmLockWorker.tick();
      boolean scanned = this.alarmScanWorker.tick();
      int nextCooldown = locked ? 3 : 15;
      float strength = locked ? 0.4F : 0.2F;
      float pitch = locked ? 1.4F : 1.0F;
      if (!this.alarmCooldown.tick() && (locked || scanned)) {
         this.alarmCooldown.setLatchMax(nextCooldown);
         this.alarmCooldown.latch();
         this.didu = locked && !this.didu;
         ParticleOptions particle = new DropMortarPlumeParticleData(1.0F);
         Vector3dc p = this.position();
         this.level().m_8767_(particle, p.x(), p.y(), p.z(), 1, 0.0, 0.0, 0.0, 0.0);
         TaovSoundEvents.play(
            TaovSoundEvents.COMBAT_WARNING.getMainEvent(),
            SoundSource.BLOCKS,
            this.level(),
            ValkyrienSkies.toMinecraft(this.position()),
            40.0F,
            strength,
            this.didu ? pitch : pitch / 1.5F,
            true
         );
      }
   }

   public void tickClient() {
      super.tickClient();
      if (this.client != null) {
         this.client.tick();
      }
   }

   public void scanAndAddAll() {
      if (!this.level().f_46443_) {
         ServerShip ship = (ServerShip)this.getShipOn();
         if (ship != null) {
            AABBic aabb = ship.getShipAABB();
            if (aabb != null) {
               BlockPos selfPos = this.m_58899_();
               this.boundOffsetPositions.clear();
               int minCX = aabb.minX() >> 4;
               int maxCX = aabb.maxX() >> 4;
               int minCZ = aabb.minZ() >> 4;
               int maxCZ = aabb.maxZ() >> 4;
               int minSY = aabb.minY() >> 4;
               int maxSY = aabb.maxY() >> 4;

               for (int cx = minCX; cx <= maxCX; cx++) {
                  for (int cz = minCZ; cz <= maxCZ; cz++) {
                     LevelChunk chunk = this.level().m_6325_(cx, cz);
                     int blockMinX = Math.max(cx << 4, aabb.minX());
                     int blockMaxX = Math.min((cx << 4) + 15, aabb.maxX());
                     int blockMinZ = Math.max(cz << 4, aabb.minZ());
                     int blockMaxZ = Math.min((cz << 4) + 15, aabb.maxZ());

                     for (int sy = minSY; sy <= maxSY; sy++) {
                        LevelChunkSection section = chunk.m_183278_(chunk.m_151564_(sy << 4));
                        int blockMinY = Math.max(sy << 4, aabb.minY());
                        int blockMaxY = Math.min((sy << 4) + 15, aabb.maxY());

                        for (int x = blockMinX; x <= blockMaxX; x++) {
                           for (int z = blockMinZ; z <= blockMaxZ; z++) {
                              for (int y = blockMinY; y <= blockMaxY; y++) {
                                 BlockState state = section.m_62982_(x & 15, y & 15, z & 15);
                                 BlockPos pos = new BlockPos(x, y, z);
                                 if (!state.m_60795_()) {
                                    if (state.m_60734_() instanceof CannonMountBlock) {
                                       BlockEntity be = this.level().m_7702_(pos);
                                       if (be instanceof CannonMountBlockEntity) {
                                          CannonMountBlockEntity cmbe = (CannonMountBlockEntity)be;
                                          if (cmbe.isRunning()) {
                                             this.boundOffsetPositions.add(pos.m_121996_(selfPos));
                                          }
                                       }
                                    }

                                    if (state.m_60734_() instanceof PlayerHelmBlock) {
                                       this.boundOffsetPositions.add(pos.m_121996_(selfPos));
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public void toldLocked() {
      this.alarmLockWorker.latch();
   }

   public void toldScanned() {
      this.alarmScanWorker.latch();
   }

   @EventListener
   public void toldIfLocked(HellFireLockEvent event) {
      if (event.destination == this.getShipOrGroundID()) {
         this.toldLocked();
      }
   }

   @EventListener
   public void toldIfLocked(HellFireScanEvent event) {
      if (event.scannedShipId == this.getShipOrGroundID()) {
         this.toldScanned();
      }
   }

   public class Client {
      public void tick() {
         TaovClient.BLOCK_INFO_DISPLAY.told(InfoDisplayBlockEntity.this);
      }
   }
}
