package com.verr1.taov.blocks.info_displayer;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovClient;
import com.verr1.taov.blocks.TaovBlockEntityBase;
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
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.joml.Vector3dc;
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
