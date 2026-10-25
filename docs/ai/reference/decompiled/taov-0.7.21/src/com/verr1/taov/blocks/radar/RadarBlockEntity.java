package com.verr1.taov.blocks.radar;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.radar.RadarResetPacket;
import com.verr1.taov.network.packets.radar.RadarSyncPacket;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.VariableTicker;
import com.verr1.taov.workers.ServerRadarTracker;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.valkyrienskies.core.api.ships.ServerShip;

public class RadarBlockEntity extends TaovBlockEntityBase {
   private final ServerRadar radar = new ServerRadar(this);
   private final VariableTicker radarSyncWorker = new VariableTicker(this::scheduleSynchronize);
   private final VariableTicker radarBeatWorker = new VariableTicker(this::scheduleBeat);
   private String token = "";
   private boolean linked = false;

   public RadarBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public <T> void registerPartial(Supplier<T> supplier, Consumer<T> consumer, NetworkKey key, Serializer<T> ser) {
      this.buildRegistry(key).withBasic(SerializePort.of(supplier, consumer, ser)).dispatchToSync().runtimeOnly().register();
   }

   protected List<ServerPlayer> getTrackers() {
      return ServerRadarTracker.getTrackers(this.getWorldBlockPos())
         .stream()
         .<ServerPlayer>map(ControlCraftServer.INSTANCE.m_6846_()::m_11259_)
         .filter(Objects::nonNull)
         .toList();
   }

   public void tickAntenna() {
      AtomicBoolean found = new AtomicBoolean(false);
      this.playerNetwork().ifPresent(n -> n.forEachObject(IAntenna.class, ant -> {
            if (ant.token().equals(this.token) && !found.get()) {
               found.set(true);
               if (!ant.viewProviderType().equals(this.radar.mainPedalDirection().type())) {
                  this.setMainPedalDirection(ant.createViewProvider());
                  this.sendRadarReset();
               }

               this.setAntennaPosition(ant.antennaPosition());
               this.setMaxDistance(ant.maxDistance());
               this.setMainPedalWidth(ant.mainPedalWidth());
               if (this.radar.changed()) {
                  this.sendParamReset();
                  this.radar.unsetChanged();
               }

               this.radar.mainPedalDirection().updateInternal(ant);
               if (this.radar.mainPedalDirection().changed()) {
                  this.sendAntennaChanged();
                  this.radar.mainPedalDirection.unsetChange();
               }
            }
         }));
      this.updateLinkedStatus(found.get());
   }

   public void updateLinkedStatus(boolean linked) {
      if (!this.linked && linked) {
         this.sendParamReset();
      } else if (this.linked && !linked) {
         this.sendDetrack();
      }

      this.linked = linked;
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.radar.acquire();
   }

   protected void sendParamReset() {
      RadarResetPacket packet = new RadarResetPacket(
         this.getShipOrGroundID(), this.positionModel(), this.antennaPosition(), this.mainPedalWidth(), this.maxDistance()
      );
      this.getTrackers().forEach(p -> TaovNetworks.sendToPlayer(packet, p));
   }

   protected void sendRadarBeat() {
      RadarSyncPacket packet = new RadarSyncPacket(RadarSyncPacket.Type.HEART_BEAT, new CompoundTag());
      this.getTrackers().forEach(p -> TaovNetworks.sendToPlayer(packet, p));
   }

   protected void sendAntennaChanged() {
      RadarSyncPacket packet = new RadarSyncPacket(RadarSyncPacket.Type.CHANGED, this.viewState());
      this.getTrackers().forEach(p -> TaovNetworks.sendToPlayer(packet, p));
   }

   protected void sendRadarSync() {
      RadarSyncPacket packet = new RadarSyncPacket(RadarSyncPacket.Type.SYNC_ALL, this.allState());
      this.getTrackers().forEach(p -> TaovNetworks.sendToPlayer(packet, p));
   }

   protected void sendRadarReset() {
      RadarSyncPacket packet = new RadarSyncPacket(RadarSyncPacket.Type.RESET, this.newView());
      this.getTrackers().forEach(p -> TaovNetworks.sendToPlayer(packet, p));
   }

   protected void sendDetrack() {
      this.getTrackers().forEach(p -> TaovNetworks.sendToPlayer(RadarResetPacket.DETRACK, p));
   }

   protected void newTracker(ServerPlayer player) {
      RadarSyncPacket packet = new RadarSyncPacket(RadarSyncPacket.Type.RESET, this.newView());
      RadarResetPacket packet2 = new RadarResetPacket(
         this.getShipOrGroundID(), this.positionModel(), this.antennaPosition(), this.mainPedalWidth(), this.maxDistance()
      );
      TaovNetworks.sendToPlayer(packet2, player);
      TaovNetworks.sendToPlayer(packet, player);
   }

   public void tickViewProvider() {
      this.radarSyncWorker.tick();
      this.radarBeatWorker.tick();
   }

   public void scheduleBeat(VariableTicker.TickCallback callback) {
      this.sendRadarBeat();
      callback.setCooldownSeconds(1);
   }

   public void scheduleSynchronize(VariableTicker.TickCallback callback) {
      this.sendRadarSync();
      this.sendRadarReset();
      callback.setCooldownSeconds(5);
   }

   public CompoundTag viewState() {
      CompoundTag tag = this.radar.mainPedalDirection().writeChangesToNetwork();
      this.radar.mainPedalDirection.unsetChange();
      return tag;
   }

   public void removeServer() {
      super.removeServer();
      this.sendDetrack();
      this.getTrackers().forEach(t -> ServerRadarTracker.detrack(t.m_20148_()));
   }

   public CompoundTag allState() {
      return this.radar.mainPedalDirection().writeAllToNetwork();
   }

   public CompoundTag newView() {
      return this.radar.mainPedalDirection().serialize();
   }

   public double mainPedalWidth() {
      return this.radar.mainPedalWidth();
   }

   public void setMainPedalWidth(double width) {
      this.radar.setMainPedalWidth(width);
   }

   public IAntennaViewProvider mainPedalDirection() {
      return this.radar.mainPedalDirection();
   }

   public void setMainPedalDirection(IAntennaViewProvider dir) {
      this.radar.setMainPedalDirection(dir);
   }

   public double maxDistance() {
      return this.radar.maxDistance();
   }

   public void setMaxDistance(double dist) {
      this.radar.setMaxDistance(dist);
   }

   public BlockPos antennaPosition() {
      return this.radar.antennaPosition();
   }

   public void setAntennaPosition(BlockPos pos) {
      this.radar.setAntennaPosition(pos);
   }

   public List<RadarBlockEntity.Acquired> visible() {
      return this.radar.visible();
   }

   public void tickServer() {
      super.tickServer();
      this.tickViewProvider();
      this.tickAntenna();
      this.radar.mainPedalDirection.tick();
   }

   public void initializeClient() {
      super.initializeClient();
      this.handler().request(new NetworkKey[]{TaovNetKeys.SCAN_TARGETS});
   }

   @Override
   public String deviceName() {
      return this.token;
   }

   @Override
   public void setDeviceName(String name) {
      this.token = name;
   }

   public void queueUpdate(NetworkKey... keys) {
      super.queueUpdate(keys);
   }

   public static record Acquired(long id, boolean isAI) {
      public static RadarBlockEntity.Acquired of(ClientShipTracker cs) {
         return new RadarBlockEntity.Acquired(cs.getId(), cs.isAI().fetch());
      }

      public static RadarBlockEntity.Acquired of(ServerShip ss) {
         return new RadarBlockEntity.Acquired(ss.getId(), AIServer.MANAGER.isAI(ss.getId()));
      }
   }
}
