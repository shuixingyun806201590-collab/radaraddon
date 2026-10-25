package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.content.links.computer.lua.IComputerServerContext;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.foundation.cimulink.core.api.IPhysAccess;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerAuthorityReleasePacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerAuthorityRequestPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerAuthoritySyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerSyncPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.LuaError;

public class ComputerBlockEntity extends OnShipBlockEntity implements IComputerServerContext, IComputerClientContext {
   public static final NetworkKey DATA_INITIAL_SYNC = NetworkKey.create("data_sync");
   public static final NetworkKey CODE = NetworkKey.create("code");
   private static final int CLIENT_AUTHORITY_REQUEST_INTERVAL_TICKS = 10;
   private static final int SERVER_AUTHORITY_LEASE_TICKS = 30;
   private static final int SERVER_AUTHORITY_SYNC_INTERVAL_TICKS = 20;
   private final ComputerNetworkHandler networkHandler = new ComputerNetworkHandler();
   private final ComputerServerEventHandler serverEventHandler = new ComputerServerEventHandler(this);
   private final ComputerClientEventHandler clientEventHandler = new ComputerClientEventHandler(this);
   private final ComputerBusHandler computerBus = new ComputerBusHandler(this);
   private final ConcurrentHashMap<String, Double> luaValueMap = new ConcurrentHashMap<>();
   ComputerServerLua serverLua;
   ComputerClientLua clientLua;
   ComputerScreen screen;
   private String deviceName = "";
   private String code = "";
   @Nullable
   private UUID forcedNetworkAuthorityOwner;
   @Nullable
   private UUID leasedNetworkAuthorityOwner;
   private long leasedNetworkAuthorityExpireTick = 0L;
   private long serverNetworkAuthorityToken = 0L;
   private long lastAuthoritySyncTick = Long.MIN_VALUE;
   private volatile ComputerAuthoritySnapshot clientNetworkAuthoritySnapshot = ComputerAuthoritySnapshot.none();
   private long nextClientAuthorityRequestTick = Long.MIN_VALUE;

   public ComputerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.buildRegistry(DATA_INITIAL_SYNC)
         .withBasic(CompoundTagPort.of(() -> this.collectSyncTag(true), this::receivePatchedData))
         .dispatchToSync()
         .runtimeOnly()
         .register();
      this.buildRegistry(CODE).withBasic(SerializePort.of(this::code, this::loadCode, SerializeUtils.STRING)).dispatchToSync().register();
      DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> this.screen = new ComputerScreen(this));
   }

   private void loadLua(String code) {
      if (this.f_58857_ != null) {
         String partOfCode = code.substring(0, Math.min(code.length(), 100));
         if (this.f_58857_.f_46443_) {
            this.serverLua = null;
            this.clientLua = ComputerClientLua.fromCode(this, code);
         } else {
            this.serverLua = ComputerServerLua.fromCode(this, code);
            this.clientLua = null;
         }
      }
   }

   @Nullable
   @Override
   public ComputerScreen getScreen() {
      return this.screen;
   }

   public String code() {
      return this.code;
   }

   @Override
   public void setDeviceName(String name) {
      this.deviceName = name == null ? "" : name;
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.m_6596_();
         this.syncForNear(false, new NetworkKey[]{SharedKeys.COMPONENT_NAME});
      }
   }

   @Override
   public String deviceName() {
      return this.deviceName;
   }

   public void loadCode(String code) {
      this.code = code;
      this.loadLua(code);
      this.syncForNear(true, new NetworkKey[]{CODE});
   }

   @Override
   public void initializeClient() {
      super.initializeClient();
      this.clientNetworkAuthoritySnapshot = ComputerAuthoritySnapshot.none();
      this.nextClientAuthorityRequestTick = Long.MIN_VALUE;
      this.handler().request(true, CODE, DATA_INITIAL_SYNC);
   }

   @Override
   public void initializeServer() {
      super.initializeServer();
      this.clearServerAuthorityState();
      this.linkStorage().ifPresent(storage -> storage.putComputer(this.getWorldBlockPos(), this));
   }

   @Override
   public void removeServer() {
      super.removeServer();
      this.luaValueMap.clear();
      this.clearServerAuthorityState();
      this.linkStorage().ifPresent(storage -> storage.removeComputer(this.getWorldBlockPos()));
   }

   @Override
   public void removeClient() {
      super.removeClient();
      this.releaseClientNetworkAuthority();
      this.clientNetworkAuthoritySnapshot = ComputerAuthoritySnapshot.none();
      this.nextClientAuthorityRequestTick = Long.MIN_VALUE;
   }

   public void sendPatchedUpdate(boolean fullUpdate) {
      if (this.f_58857_ != null) {
         CompoundTag tag = this.collectSyncTag(fullUpdate);
         ControlCraftPackets.sendToNear(this.f_58857_, this.m_58899_(), 64, new ComputerSyncPacket(this.m_58899_(), tag));
      }
   }

   public CompoundTag collectSyncTag(boolean fullUpdate) {
      return fullUpdate ? this.networkHandler.collectFullSyncTag() : this.networkHandler.collectDeltaSyncTag();
   }

   public void tickPatchData() {
      if (this.networkHandler.hasPendingSync()) {
         this.sendPatchedUpdate(false);
      }
   }

   public void receivePatchedData(CompoundTag nbt) {
      this.networkHandler.applySyncTag(nbt == null ? new CompoundTag() : nbt);
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.tickAuthorityState();
      this.tickPatchData();
      this.serverEventHandler.onServerTick();
   }

   @Override
   public void tickClient() {
      super.tickClient();
      this.clientEventHandler.onClientTick();
   }

   @Override
   public void onError(LuaError error) {
      ControlCraft.LOGGER.error("Computer Lua error at {}: {}", this.m_58899_().m_123344_(), LuaUtils.sanitizeLuaError(error, 400));
   }

   public ComputerServerEventHandler getServerEventHandler() {
      return this.serverEventHandler;
   }

   @Override
   public ComputerBusHandler getCimulinkBus() {
      return this.computerBus;
   }

   @Override
   public ComputerNetworkHandler getNetworkHandler() {
      return this.networkHandler;
   }

   @Override
   public long getComputerGameTick() {
      return this.f_58857_ == null ? 0L : this.f_58857_.m_46467_();
   }

   @Override
   public boolean canClientSendNetwork() {
      UUID playerId = this.getClientPlayerId();
      return playerId == null ? false : this.getEffectiveClientAuthoritySnapshot().isOwnedBy(playerId, this.getClientGameTick());
   }

   @Override
   public boolean requestClientNetworkAuthority() {
      if (this.f_58857_ != null && this.f_58857_.f_46443_) {
         ComputerAuthoritySnapshot snapshot = this.getEffectiveClientAuthoritySnapshot();
         UUID playerId = this.getClientPlayerId();
         if (playerId == null) {
            return false;
         } else if (snapshot.mode() == ComputerAuthorityMode.FORCED) {
            return snapshot.isOwnedBy(playerId, this.getClientGameTick());
         } else {
            long gameTick = this.getClientGameTick();
            if (gameTick < this.nextClientAuthorityRequestTick) {
               return snapshot.isOwnedBy(playerId, gameTick);
            } else {
               ControlCraftPackets.getChannel().sendToServer(new ComputerAuthorityRequestPacket(this.m_58899_()));
               this.nextClientAuthorityRequestTick = gameTick + 10L;
               return true;
            }
         }
      } else {
         return false;
      }
   }

   @Override
   public boolean releaseClientNetworkAuthority() {
      if (this.f_58857_ != null && this.f_58857_.f_46443_) {
         ComputerAuthoritySnapshot snapshot = this.getEffectiveClientAuthoritySnapshot();
         UUID playerId = this.getClientPlayerId();
         if (playerId != null && snapshot.mode() == ComputerAuthorityMode.LEASED && snapshot.isOwnedBy(playerId, this.getClientGameTick())) {
            ControlCraftPackets.getChannel().sendToServer(new ComputerAuthorityReleasePacket(this.m_58899_()));
            this.clientNetworkAuthoritySnapshot = ComputerAuthoritySnapshot.none();
            this.nextClientAuthorityRequestTick = Long.MIN_VALUE;
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   @Override
   public long currentClientNetworkAuthorityToken() {
      return this.getEffectiveClientAuthoritySnapshot().token();
   }

   @Override
   public ComputerAuthoritySnapshot getClientNetworkAuthoritySnapshot() {
      return this.getEffectiveClientAuthoritySnapshot();
   }

   @Override
   public long getClientNetworkAuthorityRequestCooldownTicks() {
      long nextRequestTick = this.nextClientAuthorityRequestTick;
      if (nextRequestTick == Long.MIN_VALUE) {
         return 0L;
      } else {
         long gameTick = this.getClientGameTick();
         return nextRequestTick <= gameTick ? 0L : nextRequestTick - gameTick;
      }
   }

   @Override
   public boolean setForcedNetworkAuthority(UUID playerId) {
      if (playerId != null && this.f_58857_ != null && !this.f_58857_.f_46443_) {
         long gameTick = this.f_58857_.m_46467_();
         ComputerAuthoritySnapshot before = this.snapshotFromServerState(gameTick);
         boolean leaseCleared = this.leasedNetworkAuthorityOwner != null || this.leasedNetworkAuthorityExpireTick != 0L;
         this.forcedNetworkAuthorityOwner = playerId;
         this.leasedNetworkAuthorityOwner = null;
         this.leasedNetworkAuthorityExpireTick = 0L;
         if (before.mode() != ComputerAuthorityMode.FORCED || !playerId.equals(before.ownerId())) {
            this.advanceServerAuthorityToken();
         }

         ComputerAuthoritySnapshot after = this.snapshotFromServerState(gameTick);
         if (leaseCleared || !before.equals(after)) {
            this.syncAuthorityToNearby(after, gameTick);
         }

         return true;
      } else {
         return false;
      }
   }

   @Override
   public boolean clearForcedNetworkAuthority() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_ && this.forcedNetworkAuthorityOwner != null) {
         long gameTick = this.f_58857_.m_46467_();
         ComputerAuthoritySnapshot before = this.snapshotFromServerState(gameTick);
         this.forcedNetworkAuthorityOwner = null;
         this.leasedNetworkAuthorityOwner = null;
         this.leasedNetworkAuthorityExpireTick = 0L;
         if (before.isActive()) {
            this.advanceServerAuthorityToken();
         }

         this.syncAuthorityToNearby(this.snapshotFromServerState(gameTick), gameTick);
         return true;
      } else {
         return false;
      }
   }

   @Override
   public ComputerAuthoritySnapshot getServerNetworkAuthoritySnapshot() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         long gameTick = this.f_58857_.m_46467_();
         if (this.cleanupLeasedAuthority(gameTick)) {
            this.syncAuthorityToNearby(this.snapshotFromServerState(gameTick), gameTick);
         }

         return this.snapshotFromServerState(gameTick);
      } else {
         return ComputerAuthoritySnapshot.none();
      }
   }

   @Override
   public IPhysAccess getPhysAccess() {
      return this.f_58857_ != null && !this.f_58857_.f_46443_ ? IPhysAccess.of(this) : IPhysAccess.ofMainThread(this);
   }

   @Override
   public IWorldAccess getWorldAccess() {
      return IWorldAccess.ofImmediate(this);
   }

   public void setLuaValue(String key, double value) {
      this.luaValueMap.put(key, value);
   }

   public boolean hasLuaValue(String key) {
      return this.luaValueMap.containsKey(key);
   }

   public void clearLuaValue(String key) {
      this.luaValueMap.remove(key);
   }

   @Nullable
   public Double getLuaValue(String key) {
      return this.luaValueMap.get(key);
   }

   public boolean requestNetworkAuthority(ServerPlayer sender) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         long gameTick = this.f_58857_.m_46467_();
         if (this.cleanupLeasedAuthority(gameTick)) {
            this.syncAuthorityToNearby(this.snapshotFromServerState(gameTick), gameTick);
         }

         UUID senderId = sender.m_20148_();
         ComputerAuthoritySnapshot before = this.snapshotFromServerState(gameTick);
         if (this.forcedNetworkAuthorityOwner != null) {
            return this.forcedNetworkAuthorityOwner.equals(senderId);
         } else {
            if (this.leasedNetworkAuthorityOwner == null) {
               this.leasedNetworkAuthorityOwner = senderId;
               this.leasedNetworkAuthorityExpireTick = gameTick + 30L;
               this.advanceServerAuthorityToken();
            } else {
               if (!this.leasedNetworkAuthorityOwner.equals(senderId)) {
                  return false;
               }

               this.leasedNetworkAuthorityExpireTick = gameTick + 30L;
            }

            ComputerAuthoritySnapshot after = this.snapshotFromServerState(gameTick);
            if (!before.equals(after)) {
               this.syncAuthorityToNearby(after, gameTick);
            }

            return true;
         }
      } else {
         return false;
      }
   }

   public boolean releaseNetworkAuthority(ServerPlayer sender) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_ && this.leasedNetworkAuthorityOwner != null) {
         UUID senderId = sender.m_20148_();
         if (!senderId.equals(this.leasedNetworkAuthorityOwner)) {
            return false;
         } else {
            long gameTick = this.f_58857_.m_46467_();
            ComputerAuthoritySnapshot before = this.snapshotFromServerState(gameTick);
            this.leasedNetworkAuthorityOwner = null;
            this.leasedNetworkAuthorityExpireTick = 0L;
            if (before.mode() == ComputerAuthorityMode.LEASED) {
               this.advanceServerAuthorityToken();
            }

            this.syncAuthorityToNearby(this.snapshotFromServerState(gameTick), gameTick);
            return true;
         }
      } else {
         return false;
      }
   }

   public boolean acceptClientNetworkInput(ServerPlayer sender, long authorityToken) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         long gameTick = this.f_58857_.m_46467_();
         if (this.cleanupLeasedAuthority(gameTick)) {
            this.syncAuthorityToNearby(this.snapshotFromServerState(gameTick), gameTick);
         }

         ComputerAuthoritySnapshot snapshot = this.snapshotFromServerState(gameTick);
         return snapshot.token() != 0L && snapshot.token() == authorityToken && snapshot.isOwnedBy(sender.m_20148_(), gameTick);
      } else {
         return false;
      }
   }

   public void receiveAuthoritySync(ComputerAuthoritySnapshot snapshot) {
      this.clientNetworkAuthoritySnapshot = snapshot == null ? ComputerAuthoritySnapshot.none() : snapshot;
   }

   private void tickAuthorityState() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         long gameTick = this.f_58857_.m_46467_();
         if (this.cleanupLeasedAuthority(gameTick)) {
            this.syncAuthorityToNearby(this.snapshotFromServerState(gameTick), gameTick);
         } else {
            ComputerAuthoritySnapshot snapshot = this.snapshotFromServerState(gameTick);
            if (snapshot.isActive() && gameTick - this.lastAuthoritySyncTick >= 20L) {
               this.syncAuthorityToNearby(snapshot, gameTick);
            }
         }
      }
   }

   private void syncAuthorityToNearby(ComputerAuthoritySnapshot snapshot, long gameTick) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.lastAuthoritySyncTick = gameTick;
         ControlCraftPackets.sendToNear(this.f_58857_, this.m_58899_(), 64, new ComputerAuthoritySyncPacket(this.m_58899_(), snapshot));
      }
   }

   private boolean cleanupLeasedAuthority(long gameTick) {
      if (this.leasedNetworkAuthorityOwner == null) {
         return false;
      } else if (this.forcedNetworkAuthorityOwner != null) {
         this.leasedNetworkAuthorityOwner = null;
         this.leasedNetworkAuthorityExpireTick = 0L;
         return false;
      } else if (gameTick <= this.leasedNetworkAuthorityExpireTick && this.isServerPlayerOnline(this.leasedNetworkAuthorityOwner)) {
         return false;
      } else {
         this.leasedNetworkAuthorityOwner = null;
         this.leasedNetworkAuthorityExpireTick = 0L;
         return true;
      }
   }

   private ComputerAuthoritySnapshot snapshotFromServerState(long gameTick) {
      if (this.forcedNetworkAuthorityOwner != null) {
         return new ComputerAuthoritySnapshot(ComputerAuthorityMode.FORCED, this.forcedNetworkAuthorityOwner, 0L, this.serverNetworkAuthorityToken);
      } else {
         return this.leasedNetworkAuthorityOwner != null && gameTick <= this.leasedNetworkAuthorityExpireTick
            ? new ComputerAuthoritySnapshot(
               ComputerAuthorityMode.LEASED, this.leasedNetworkAuthorityOwner, this.leasedNetworkAuthorityExpireTick, this.serverNetworkAuthorityToken
            )
            : ComputerAuthoritySnapshot.none();
      }
   }

   private ComputerAuthoritySnapshot getEffectiveClientAuthoritySnapshot() {
      ComputerAuthoritySnapshot snapshot = this.clientNetworkAuthoritySnapshot == null ? ComputerAuthoritySnapshot.none() : this.clientNetworkAuthoritySnapshot;
      return snapshot.mode() == ComputerAuthorityMode.LEASED && this.getClientGameTick() > snapshot.leaseExpireTick()
         ? ComputerAuthoritySnapshot.none()
         : snapshot;
   }

   private long advanceServerAuthorityToken() {
      this.serverNetworkAuthorityToken++;
      if (this.serverNetworkAuthorityToken == 0L) {
         this.serverNetworkAuthorityToken = 1L;
      }

      return this.serverNetworkAuthorityToken;
   }

   private void clearServerAuthorityState() {
      this.forcedNetworkAuthorityOwner = null;
      this.leasedNetworkAuthorityOwner = null;
      this.leasedNetworkAuthorityExpireTick = 0L;
      this.serverNetworkAuthorityToken = 0L;
      this.lastAuthoritySyncTick = Long.MIN_VALUE;
   }

   private boolean isServerPlayerOnline(UUID playerId) {
      return this.f_58857_ != null
         && !this.f_58857_.f_46443_
         && this.f_58857_.m_7654_() != null
         && this.f_58857_.m_7654_().m_6846_().m_11259_(playerId) != null;
   }

   @Nullable
   private UUID getClientPlayerId() {
      return Minecraft.m_91087_().f_91074_ == null ? null : Minecraft.m_91087_().f_91074_.m_20148_();
   }

   private long getClientGameTick() {
      return this.f_58857_ == null ? 0L : this.f_58857_.m_46467_();
   }
}
