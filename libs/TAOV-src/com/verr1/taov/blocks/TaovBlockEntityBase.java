package com.verr1.taov.blocks;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableForceInducer;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.loader.ReloadDest;
import com.verr1.taov.blocks.loader.ReloadSrc;
import com.verr1.taov.events.game_events.GameEvent;
import com.verr1.taov.events.game_events.GameEventListenerToken;
import com.verr1.taov.foundation.vs.attachments.BlockNetwork;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.api.IAIListener;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class TaovBlockEntityBase extends OnShipBlockEntity implements IAIListener {
   protected String name = "";
   protected double cachedMass = 1.0;

   public TaovBlockEntityBase(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public boolean isAI() {
      return AIServer.MANAGER.isAI(this.getShipOrGroundID());
   }

   public double originalMass() {
      return this.cachedMass;
   }

   @Override
   public void onSpawn() {
      this.cachedMass = this.mass();
   }

   public void setDeviceName(String name) {
      this.name = name;
   }

   public String deviceName() {
      return this.name;
   }

   public Vector3dc velocity() {
      return this.readSelf().velocity();
   }

   public Vector3dc omega() {
      return this.readSelf().omega();
   }

   public double height() {
      Vector3dc p = this.position();
      if (this.f_58857_ == null) {
         return 0.0;
      } else {
         double h0 = (double)this.f_58857_.m_6924_(Types.WORLD_SURFACE, (int)p.x(), (int)p.z());
         return p.y() - h0;
      }
   }

   public boolean isStatic() {
      LoadedServerShip ship = this.getLoadedServerShip();
      return ship == null || ship.isStatic();
   }

   public ServerLevel level() {
      return Objects.requireNonNull(this.f_58857_);
   }

   public ChunkPos chunkPosition() {
      return new ChunkPos(this.f_58858_);
   }

   public Vector3d getPosVec(BlockPos pos) {
      return this.readSelf().s2wTransform().transformPosition(ValkyrienSkies.toJOML(pos.m_252807_()));
   }

   public AABB getAABBContainPos(Vector3d pos) {
      return AABB.m_165882_(new Vec3(pos.x, pos.y, pos.z), 1.0, 1.0, 1.0);
   }

   public AABB getAABBofPos(BlockPos pos) {
      return this.getAABBContainPos(this.getPosVec(pos));
   }

   protected <T> void register(Supplier<T> getter, Consumer<T> setter, Serializer<T> ser, Class<T> clazz, NetworkKey key) {
      this.buildRegistry(key).withBasic(SerializePort.of(getter, setter, ser)).withClient(new ClientBuffer(ser, clazz)).register();
   }

   protected void registerDouble(Supplier<Double> getter, Consumer<Double> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.DOUBLE, Double.class, key);
   }

   protected void registerBoolean(Supplier<Boolean> getter, Consumer<Boolean> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.BOOLEAN, Boolean.class, key);
   }

   protected void registerFloat(Supplier<Float> getter, Consumer<Float> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.FLOAT, Float.class, key);
   }

   protected void registerInt(Supplier<Integer> getter, Consumer<Integer> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.INT, Integer.class, key);
   }

   protected void registerLong(Supplier<Long> getter, Consumer<Long> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.LONG, Long.class, key);
   }

   protected void registerString(Supplier<String> getter, Consumer<String> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.STRING, String.class, key);
   }

   protected <T> void registerSaveLoad(Supplier<T> getter, Consumer<T> setter, Serializer<T> ser, NetworkKey key) {
      this.buildRegistry(key).withBasic(SerializePort.of(getter, setter, ser)).register();
   }

   protected <T> void registerSynchronizable(Supplier<T> getter, Consumer<T> setter, Serializer<T> ser, NetworkKey key) {
      this.buildRegistry(key).withBasic(SerializePort.of(getter, setter, ser)).dispatchToSync().register();
   }

   protected <T> void registerSynchronizableWithBuffer(Supplier<T> getter, Consumer<T> setter, Serializer<T> ser, Class<T> clazz, NetworkKey key) {
      this.buildRegistry(key).withBasic(SerializePort.of(getter, setter, ser)).withClient(new ClientBuffer(ser, clazz)).dispatchToSync().register();
   }

   protected <T> void registerSynchronizeOnly(Supplier<T> getter, Consumer<T> setter, Serializer<T> ser, NetworkKey key) {
      this.buildRegistry(key).withBasic(SerializePort.of(getter, setter, ser)).dispatchToSync().runtimeOnly().register();
   }

   protected <T extends Enum<?>> void registerEnum(Supplier<T> getter, Consumer<T> setter, Class<T> enumClass, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.ofEnum(enumClass), enumClass, key);
   }

   protected void registerVector3d(Supplier<Vector3d> getter, Consumer<Vector3d> setter, NetworkKey key) {
      this.register(getter, setter, SerializeUtils.VECTOR3D, Vector3d.class, key);
   }

   protected <T extends ExpirableForceInducer<C>, C> void syncInducer(Function<ServerShip, T> inducerFactory, Supplier<C> contextSupplier) {
      Optional.ofNullable(this.getLoadedServerShip()).map(inducerFactory).ifPresent(inducer -> inducer.replace(this.getWorldBlockPos(), contextSupplier));
   }

   public Optional<BlockNetwork> playerNetwork() {
      return Optional.ofNullable(this.getLoadedServerShip()).map(BlockNetwork::getOrCreate);
   }

   public void activeJoinPlayer() {
      this.playerNetwork().ifPresent(n -> n.activateObject(this.getWorldBlockPos(), this));
   }

   public void lazyTickServer() {
      super.lazyTickServer();
      if (this instanceof ReloadSrc || this instanceof ReloadDest) {
         this.activeListenGame();
      }
   }

   public void activeListenGame() {
      GameEventListenerToken token = GameEventListenerToken.of(this.f_58857_, this.f_58858_);
      if (token != null) {
         TaovServer.GAME_EVENT_BUS.activateListener(token, this);
      }
   }

   public void fireEvent(GameEvent event) {
      TaovServer.GAME_EVENT_BUS.fireEvent(event);
   }

   public void activeListenAI() {
      this.aiNetwork().ifPresent(s -> s.activateListener(this.getWorldBlockPos(), this));
   }

   public void activeJoinAI() {
      this.aiNetwork().ifPresent(n -> n.activateObject(this.getWorldBlockPos(), this));
   }

   public Optional<AIBlockNetwork> aiNetwork() {
      return Optional.ofNullable(this.getLoadedServerShip()).map(s -> (AIBlockNetwork)s.getAttachment(AIBlockNetwork.class));
   }
}
