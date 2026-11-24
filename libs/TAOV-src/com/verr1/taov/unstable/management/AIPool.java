package com.verr1.taov.unstable.management;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ShipAssembler;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.blocks.AiBoundFakePlayer;
import com.verr1.taov.unstable.data.AIPersistentData;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.util.LazyTicker;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.impl.game.ShipTeleportDataImpl;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class AIPool extends SavedData {
   public static final TicketType<Long> CHUNK_LOAD_TICKET = TicketType.m_9462_("cai:chunk_load", Long::compareTo);
   private static final Serializer<Map<Long, AIPersistentData>> PERSISTENT = SerializeUtils.ofMap(SerializeUtils.LONG, AIPersistentData.SER);
   public static final String DATA_NAME = "vscontrolcraft_ai_pool";
   public static Vector3d SIMPLE_YARD_POSITION = new Vector3d(0.0, -64.0, 0.0);
   public static Vector3d SIMPLE_CREATE_POSITION = new Vector3d(0.0, 96.0, 0.0);
   private final Map<Long, AIPersistentData> persistent = new HashMap<>();
   public static int SIMPLE_ARRANGE_SPACING = 3;
   private final Set<Long> availableAI = new HashSet<>();
   private final LazyTicker lazyValidator = new LazyTicker(100, this::validate);
   private final LazyTicker lazyYardGuard = new LazyTicker(60, this::ensureStatic);
   private final LazyTicker lazyAttTicker = new LazyTicker(10, this::tickAttachment);
   private final LazyTicker lazyFreeCacher = new LazyTicker(100, this::tickFreeAiCountCache);
   private boolean initialized = false;
   private int cachedFreeAi = 0;

   private Vector3dc yard() {
      return SIMPLE_YARD_POSITION;
   }

   private Vector3dc yardv() {
      return SIMPLE_YARD_POSITION;
   }

   private ChunkPos yardc() {
      Vector3dc yardv = this.yardv();
      return new ChunkPos(BlockPos.m_274446_(ValkyrienSkies.toMinecraft(yardv)));
   }

   private static ChunkPos toChunkPos(Vector3dc v) {
      return new ChunkPos(BlockPos.m_274446_(ValkyrienSkies.toMinecraft(v)));
   }

   public int getFreeAICount() {
      return this.cachedFreeAi;
   }

   public void reset() {
      this.availableAI.clear();
      this.listAllAI().forEach(this::discard);
      this.m_77762_();
   }

   public void resetAlive() {
      this.getFreeAI().forEach(this::discard);
   }

   public void resetEnemy() {
      for (long s : this.getFreeAI()) {
         if (this.isAI(s)) {
            Optional<AIBlockNetwork> networkOpt = this.networkOf(s);
            if (networkOpt.isEmpty()) {
               this.discard(s);
            } else {
               AIBlockNetwork network = networkOpt.get();
               AIVehicleBlackboard blackboard = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
               if (blackboard == null) {
                  this.discard(s);
               } else if (!blackboard.hired) {
                  this.discard(s);
               }
            }
         }
      }

      this.m_77762_();
   }

   public void tick() {
      if (!this.initialized) {
         this.initialized = true;
         this.initialize();
      }

      this.lazyValidator.tick();
      this.lazyYardGuard.tick();
      this.lazyAttTicker.tick();
      this.lazyFreeCacher.tick();
   }

   public void onServerStarted() {
      ControlCraftServer.SERVER_EXECUTOR.executeLater(this::reset, 20);
   }

   private MinecraftServer server() {
      return Objects.requireNonNull(ControlCraftServer.INSTANCE);
   }

   public static String randomSequence(int length) {
      StringBuilder sb = new StringBuilder(length);
      Random random = new Random();

      for (int i = 0; i < length; i++) {
         sb.append((char)(97 + random.nextInt(26)));
      }

      return sb.toString();
   }

   @NotNull
   public String dimensionOf(long id) {
      return this.getShipOf(id).<String>map(Ship::getChunkClaimDimension).orElse("null");
   }

   public Optional<ServerLevel> getLevelOf(long id) {
      return Optional.ofNullable(VSGameUtilsKt.getLevelFromDimensionId(this.server(), this.dimensionOf(id)));
   }

   private ServerShipWorldCore vsWorld() {
      return Objects.requireNonNull(VSGameUtilsKt.getShipObjectWorld(this.server()));
   }

   @NotNull
   public List<ServerShip> getAllShips() {
      return this.vsWorld().getAllShips().stream().toList();
   }

   public Optional<ServerShip> getShipOf(long id) {
      return Optional.ofNullable((ServerShip)this.vsWorld().getAllShips().getById(id));
   }

   public AIBlockNetwork getNetworkOf(long id) {
      return this.networkOf(id).orElse(null);
   }

   public Optional<AIPersistentData> getDataOf(long id) {
      return Optional.ofNullable(this.persistent.get(id));
   }

   public Optional<ServerShip> getShipAt(WorldBlockPos pos) {
      return Optional.ofNullable(VSGameUtilsKt.getShipManagingPos(pos.level(this.server()), pos.pos()));
   }

   public Optional<ServerShip> getShipIntersecting(AABB box) {
      for (ServerShip ship : this.vsWorld().getAllShips()) {
         AABBdc shipAABB = ship.getWorldAABB();
         if (new AABB(shipAABB.minX(), shipAABB.minY(), shipAABB.minZ(), shipAABB.maxX(), shipAABB.maxY(), shipAABB.maxZ()).m_82381_(box)) {
            return Optional.of(ship);
         }
      }

      return Optional.empty();
   }

   public List<Long> listAvailableAI() {
      return this.availableAI.stream().toList();
   }

   public List<Long> listFreeAI() {
      return this.getFreeAI().stream().toList();
   }

   public List<Long> listAllAI() {
      return this.persistent.keySet().stream().toList();
   }

   private void remove(long i) {
      this.persistent.remove(i);
      this.availableAI.remove(i);
      this.m_77762_();
   }

   private void moveYard(Vector3dc yardvo, Vector3dc yardvn) {
      ChunkPos o = toChunkPos(yardvo);
      ChunkPos n = toChunkPos(yardvn);
      ControlCraftServer.OVERWORLD.m_7726_().removeRegionTicket(CHUNK_LOAD_TICKET, o, 3, o.m_45588_(), false);
      ControlCraftServer.OVERWORLD.m_7726_().addRegionTicket(CHUNK_LOAD_TICKET, n, 3, n.m_45588_(), false);
   }

   public void validate() {
      this.persistent.keySet().stream().filter(i -> this.getShipOf(i).isEmpty()).toList().forEach(this::remove);
   }

   private static void logAbsentId(long id) {
      ControlCraft.LOGGER.error("Tried to access AI of ship with id {}, but no ship with that id exists in the world. ", id);
   }

   private static void logAbsentSchematic(SchematicKey key) {
      ControlCraft.LOGGER.error("Tried to access AI with schematic key {}, but no such schematic exists.", key);
   }

   public void markAsAI(long id) {
      this.getShipOf(id).ifPresentOrElse(s -> {
         AIBlockNetwork.getOrCreate(s);
         s.setSlug("ai_" + id);
      }, () -> logAbsentId(id));
   }

   public void unMarkAI(long id) {
      this.getShipOf(id).ifPresentOrElse(s -> {
         s.saveAttachment(AIBlockNetwork.class, null);
         s.setSlug("unmarked_ai_" + randomSequence(5));
      }, () -> logAbsentId(id));
   }

   public boolean isAI(long id) {
      Optional<ServerShip> opt = this.getShipOf(id);
      return opt.filter(ship -> ship.getAttachment(AIBlockNetwork.class) != null).isPresent();
   }

   public boolean isRecorded(long id) {
      return this.persistent.containsKey(id);
   }

   public boolean isAIQuickTest(long id) {
      return this.persistent.containsKey(id);
   }

   public boolean isInPool(long id) {
      return this.availableAI.contains(id);
   }

   public RepairResult repairAI(long id, @NotNull SchematicKey overrideKey) {
      AIPersistentData data = this.persistent.get(id);
      if (data == null) {
         logAbsentId(id);
         MinecraftUtils.broadcastMessage(Component.m_237113_("Ship with id: " + id + " is not recorded as AI!"));
         return RepairResult.SHIP_AI_NOT_RECORDED;
      } else {
         AISchematic schematic = AIServer.SCHEMATICS_MANAGER.getLoaded(overrideKey);
         if (schematic == null) {
            logAbsentSchematic(overrideKey);
            MinecraftUtils.broadcastMessage(Component.m_237113_("AI with type: " + overrideKey + " has no schematic loaded!"));
            return RepairResult.SCHEMATIC_NOT_LOADED;
         } else {
            BlockPos center = data.center;
            ServerLevel level = this.getLevelOf(id).orElse(null);
            if (level == null) {
               ControlCraft.LOGGER.error("Tried to repair AI with id {}, but no level found for the ship.", id);
               return RepairResult.CANNOT_ACCESS_LEVEL;
            } else {
               schematic.repairAt(center, level);
               return RepairResult.SUCCESS;
            }
         }
      }
   }

   public void restoreAI(long id) {
      if (this.persistent.containsKey(id)) {
         this.repairAI(id, this.persistent.get(id).storageSchematic);
      }
   }

   private AIBlockNetwork networkOf(ServerShip s) {
      return AIBlockNetwork.getOrCreate(s);
   }

   private Optional<AIBlockNetwork> networkOf(long s) {
      return this.getShipOf(s).map(AIBlockNetwork::getOrCreate);
   }

   public void discard(long id) {
      if (this.isAI(id) && this.isRecorded(id)) {
         ServerShip ship = this.getShipOf(id).orElse(null);
         if (ship != null) {
            ServerLevel level = this.getLevelOf(id).orElse(null);
            if (level != null) {
               ship.setStatic(true);
               this.networkOf(ship).onDiscard();
               this.availableAI.add(ship.getId());
               Runnable task = () -> {
                  this.networkOf(ship).onPreRestore();
                  this.restoreAI(id);
                  this.restoreAI(id);
                  this.networkOf(ship).onPostRestore();
               };
               task.run();
               this.vsWorld().teleportShip(ship, withPosition(this.computeYardPosition(id)));
               remass(level, ship);
            }
         }
      }
   }

   private int computeYardIndex(long id) {
      return Math.toIntExact(this.persistent.keySet().stream().filter(k -> id > k).count());
   }

   private Vector3dc computeYardPosition(long id) {
      int index = this.computeYardIndex(id);
      int x = index % 8;
      int y = index / 8;
      return new Vector3d(SIMPLE_YARD_POSITION).add((double)(x * SIMPLE_ARRANGE_SPACING), 0.0, (double)(y * SIMPLE_ARRANGE_SPACING));
   }

   @NotNull
   public AISpawnResult spawn(long id, SchematicKey overrideKey, Vector3dc position, Quaterniondc rotation, Vector3dc velocity, Vector3dc omega) {
      ServerShip ship = this.getShipOf(id).orElse(null);
      if (ship == null) {
         return AISpawnResult.DELETED;
      } else if (!this.isAI(id)) {
         return AISpawnResult.NOT_AN_AI;
      } else if (!this.availableAI.contains(id)) {
         return AISpawnResult.NOT_AVAILABLE;
      } else {
         this.availableAI.remove(id);
         ship.setStatic(false);
         this.networkOf(ship).onPreRepair();
         RepairResult result = this.repairAI(id, overrideKey);
         if (result != RepairResult.SUCCESS) {
            ControlCraft.LOGGER.error("Failed to repair AI ship with id {} during spawning. Abort spawn.", id);
            return new AISpawnResult(-1L, AISpawnResult.Status.CAN_NOT_REPAIR, result);
         } else {
            this.networkOf(ship).onPostRepair();
            Runnable task = () -> {
               this.vsWorld().teleportShip(ship, withPose(position, rotation, velocity, omega, ship.getChunkClaimDimension()));
               this.networkOf(ship).onSpawn();
            };
            task.run();
            return new AISpawnResult(id);
         }
      }
   }

   @NotNull
   public AISpawnResult spawn(SchematicKey type, Vector3dc position, Quaterniondc rotation, Vector3dc velocity, Vector3dc omega) {
      AtomicReference<AISpawnResult> ref = new AtomicReference<>(AISpawnResult.USE_UP);
      this.availableAI.stream().findAny().ifPresent(id -> ref.set(this.spawn(id, type, position, rotation, velocity, omega)));
      return ref.get();
   }

   @NotNull
   public AISpawnResult spawn(SchematicKey type, Vector3dc position, Quaterniondc rotation) {
      return this.spawn(type, position, rotation, new Vector3d(), new Vector3d());
   }

   public void joinPool(SchematicKey defaultSchematic, ServerLevel level) {
      AISchematic schematic = AIServer.SCHEMATICS_MANAGER.getLoaded(defaultSchematic);
      if (schematic == null) {
         logAbsentSchematic(defaultSchematic);
      } else {
         ServerShip newAIShip = create1Block(level);
         Vector3dc createdShipCenter = newAIShip.getInertiaData().getCenterOfMassInShip();
         BlockPos center = BlockPos.m_274446_(ValkyrienSkies.toMinecraft(createdShipCenter));
         long id = newAIShip.getId();
         this.persistent.put(id, new AIPersistentData(center, defaultSchematic));
         this.availableAI.add(id);
         this.markAsAI(id);
         this.discard(newAIShip.getId());
         this.m_77762_();
      }
   }

   public static ServerShip create1Block(ServerLevel level) {
      BlockPos createdWorldCenter = BlockPos.m_274446_(ValkyrienSkies.toMinecraft(SIMPLE_CREATE_POSITION));
      level.m_7731_(createdWorldCenter, Blocks.f_50069_.m_49966_(), 3);
      return ShipAssembler.INSTANCE.assembleToShip(level, createdWorldCenter, true, 1.0, true);
   }

   public static ShipTeleportDataImpl withPosition(Vector3dc newPosition) {
      return new ShipTeleportDataImpl(newPosition, new Quaterniond(), new Vector3d(), new Vector3d(), null, 1.0);
   }

   public Set<Long> getFreeAI() {
      return this.persistent.keySet().stream().filter(i -> !this.availableAI.contains(i)).collect(Collectors.toSet());
   }

   public void ensureStatic() {
      this.listAvailableAI().forEach(i -> this.getShipOf(i).ifPresent(s -> {
            s.setStatic(true);
            Vector3dc p = this.computeYardPosition(i);
            this.vsWorld().teleportShip(s, withPosition(p));
         }));
   }

   private void tickFreeAiCountCache() {
      this.cachedFreeAi = this.listFreeAI().size();
   }

   public void tickAttachment() {
      this.persistent.keySet().stream().map(i -> this.getShipOf(i).orElse(null)).filter(Objects::nonNull).forEach(ship -> {
         AIBlockNetwork network = AIBlockNetwork.getOrCreate(ship);
         network.getOrCreateFakePlayer(() -> new AiBoundFakePlayer(ship));
         network.tick();
      });
   }

   private void initialize() {
      this.moveYard(SIMPLE_YARD_POSITION, SIMPLE_YARD_POSITION);
   }

   public static ShipTeleportDataImpl withPose(Vector3dc newPosition, Quaterniondc newRotation, String newDim) {
      return withPose(newPosition, newRotation, new Vector3d(), new Vector3d(), newDim);
   }

   public static ShipTeleportDataImpl withPose(Vector3dc newPosition, Quaterniondc newRotation, Vector3dc vel, Vector3dc omg, String newDim) {
      return new ShipTeleportDataImpl(newPosition, newRotation, vel, omg, newDim, 1.0);
   }

   public void setYardPosition(double x, double y, double z) {
      this.moveYard(SIMPLE_YARD_POSITION, new Vector3d(x, y, z));
      SIMPLE_YARD_POSITION.set(x, y, z);
      SIMPLE_CREATE_POSITION.set(x, (double)Math.min(96, ControlCraftServer.OVERWORLD.m_141937_()), z);
      this.m_77762_();
   }

   @NotNull
   public CompoundTag m_7176_(@NotNull CompoundTag tag) {
      tag.m_128365_("ai_pool", this.serialize());
      return tag;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("database", PERSISTENT.serialize(this.persistent))
         .withCompound("yard", SerializeUtils.VECTOR3D.serialize(SIMPLE_YARD_POSITION))
         .withCompound("yardc", SerializeUtils.VECTOR3D.serialize(SIMPLE_CREATE_POSITION))
         .build();
   }

   public void deserialize(CompoundTag tag) {
      this.availableAI.clear();
      this.persistent.clear();
      this.persistent.putAll((Map<? extends Long, ? extends AIPersistentData>)PERSISTENT.deserialize(tag.m_128469_("database")));
      SIMPLE_YARD_POSITION = (Vector3d)SerializeUtils.VECTOR3D.deserializeOrElse(tag.m_128469_("yard"), SIMPLE_YARD_POSITION);
      SIMPLE_CREATE_POSITION = (Vector3d)SerializeUtils.VECTOR3D.deserializeOrElse(tag.m_128469_("yardc"), SIMPLE_CREATE_POSITION);
   }

   private static AIPool load(@NotNull CompoundTag tag) {
      AIPool saved = new AIPool();
      saved.deserialize(tag.m_128469_("ai_pool"));
      return saved;
   }

   public static AIPool load(MinecraftServer server) {
      return (AIPool)server.m_129783_().m_8895_().m_164861_(AIPool::load, AIPool::new, "vscontrolcraft_ai_pool");
   }

   public static boolean remass(ServerLevel level, ServerShip ship) {
      AABBic aabb = ship.getShipAABB();
      if (aabb == null) {
         return false;
      } else {
         boolean wasStatic = ship.isStatic();
         ship.setStatic(true);
         Pair<Double, BlockType> airBlockMass_airBlockType = BlockStateInfo.INSTANCE.get(Blocks.f_50016_.m_49966_());
         Pair<Double, BlockType> solidBlockMass_solidBlockType = BlockStateInfo.INSTANCE.get(Blocks.f_50069_.m_49966_());
         if (airBlockMass_airBlockType != null && solidBlockMass_solidBlockType != null) {
            ServerShipWorldCore shipWorld = VSGameUtilsKt.getShipObjectWorld(level);
            BlockType airBlockType = (BlockType)airBlockMass_airBlockType.getSecond();
            BlockPos.m_121976_(aabb.minX(), aabb.minY(), aabb.minZ(), aabb.maxX(), aabb.maxY(), aabb.maxZ()).forEach(it -> {
               BlockState state = level.m_8055_(it);
               Pair<Double, BlockType> blockMass_blockType = BlockStateInfo.INSTANCE.get(state);
               if (blockMass_blockType != null) {
                  BlockType blockType = (BlockType)blockMass_blockType.getSecond();
                  if (!blockType.equals(airBlockType)) {
                     shipWorld.onSetBlock(it.m_123341_(), it.m_123342_(), it.m_123343_(), ship.getChunkClaimDimension(), blockType, airBlockType, 0.0, 0.0);
                  }
               }
            });
            shipWorld.onSetBlock(
               aabb.minX(), aabb.minY(), aabb.minZ(), ship.getChunkClaimDimension(), airBlockType, airBlockType, ship.getInertiaData().getMass(), 0.0
            );
            BlockPos.m_121976_(aabb.minX(), aabb.minY(), aabb.minZ(), aabb.maxX(), aabb.maxY(), aabb.maxZ())
               .forEach(
                  it -> {
                     BlockState state = level.m_8055_(it);
                     Pair<Double, BlockType> blockMass_blockType = BlockStateInfo.INSTANCE.get(state);
                     if (blockMass_blockType != null) {
                        BlockType blockType = (BlockType)blockMass_blockType.getSecond();
                        Double blockMass = (Double)blockMass_blockType.getFirst();
                        if (!blockType.equals(airBlockType)) {
                           shipWorld.onSetBlock(
                              it.m_123341_(), it.m_123342_(), it.m_123343_(), ship.getChunkClaimDimension(), airBlockType, blockType, 0.0, blockMass
                           );
                        }
                     }
                  }
               );
            ship.setStatic(wasStatic);
            return true;
         } else {
            return false;
         }
      }
   }
}
