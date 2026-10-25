package com.verr1.taov.blocks.loader;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.events.game_events.ReloadRequestEvent;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.ui.menu.reloader.ReloadLoaderMenu;
import com.verr1.taov.index.TaovMenus;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ReloadLoaderBlockEntity extends TaovBlockEntityBase implements MenuProvider, IInventoryHolder {
   public static final Serializer<List<BlockPos>> POS_SER = SerializeUtils.ofList(SerializeUtils.BLOCK_POS);
   private static final int FIXED_MODE_INTERVAL = 4;
   private static final int NEAREST_MODE_INTERVAL = 20;
   private static final int TRANSFER_COUNT_PER_TICK = 1;
   private static final int NEAREST_NOTIFY_INTERVAL = 10;
   private static final double NEAREST_ENTER_DISTANCE = 16.0;
   private static final double NEAREST_LEAVE_DISTANCE = 24.0;
   private static final int ENERGY_CAPACITY = 10000;
   private static final int ENERGY_COST_PER_ITEM = 100;
   private static final int ENERGY_ITEM_SLOT = 0;
   private static final int ENERGY_ITEM_TRANSFER_PER_TICK = 100;
   private static final BlockPos NO_POS = BlockPos.f_121853_;
   private final ReloadMachine machine = new ReloadMachine();
   private final ReloadLoaderInventory inventory = new ReloadLoaderInventory(this);
   private final ReloadLoaderBlockEntity.ReloadLoaderEnergyStorage energyStorage = new ReloadLoaderBlockEntity.ReloadLoaderEnergyStorage(10000);
   private final ReloadMachineContext machineContext = new ReloadMachineContext() {
      @Override
      public ReloadDest resolveDestination(BlockPos absolutePos) {
         if (absolutePos != null && !absolutePos.equals(ReloadLoaderBlockEntity.NO_POS)) {
            BlockEntity destinationBe = ReloadLoaderBlockEntity.this.level().m_7702_(absolutePos);
            return ReloadCapabilityAdapters.wrapDestination(destinationBe);
         } else {
            return null;
         }
      }

      @Override
      public ReloadSrc resolveSource(BlockPos absolutePos) {
         if (absolutePos != null && !absolutePos.equals(ReloadLoaderBlockEntity.NO_POS)) {
            BlockEntity sourceBe = ReloadLoaderBlockEntity.this.level().m_7702_(absolutePos);
            return ReloadCapabilityAdapters.wrapSource(sourceBe);
         } else {
            return null;
         }
      }

      @Override
      public ReloadTransferContext createTransferContext(ItemStack transferredStack) {
         return new ReloadTransferContext(transferredStack, ReloadLoaderBlockEntity.this);
      }

      @Override
      public int onTransfer(
         @Nullable ReloadSrc source, BlockPos sourcePos, @Nullable ReloadDest destination, BlockPos destinationPos, ItemStack transferredStack
      ) {
         return ReloadLoaderBlockEntity.this.onTransfer(source, sourcePos, destination, destinationPos, transferredStack);
      }
   };
   private LazyOptional<IEnergyStorage> energyCapability = LazyOptional.empty();
   private List<BlockPos> sourceOffsets = new ArrayList<>();
   private List<BlockPos> destinationOffsets = new ArrayList<>();
   private List<BlockPos> nearestSourceCandidates = new ArrayList<>();
   private List<BlockPos> nearestDestinationCandidates = new ArrayList<>();
   private List<BlockPos> nearestSourceBlacklist = new ArrayList<>();
   private List<BlockPos> nearestDestinationBlacklist = new ArrayList<>();
   private ReloaderMode sourceMode = ReloaderMode.FIXED;
   private ReloaderMode destinationMode = ReloaderMode.FIXED;
   private int nearestNotifyCooldown = 0;
   private boolean running = false;
   private ReloadTransferState transferState = ReloadTransferState.IDLE;
   private BlockPos currentSourcePos = NO_POS;
   private BlockPos currentDestinationPos = NO_POS;

   public ReloadLoaderBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSaveLoad(this::inventoryTag, this::loadInventory, SerializeUtils.UNIT, TaovNetKeys.INVENTORY);
      this.registerSynchronizable(this::storedEnergy, this::setStoredEnergy, SerializeUtils.INT, TaovNetKeys.RELOAD_ENERGY);
      this.registerSynchronizable(this::sourceOffsets, this::setClientSourceOffsets, POS_SER, TaovNetKeys.RELOAD_SRCS);
      this.registerSynchronizable(this::destinationOffsets, this::setClientDestinationOffsets, POS_SER, TaovNetKeys.RELOAD_DESTS);
      this.registerSaveLoad(this::nearestSourceBlacklist, this::loadNearestSourceBlacklist, POS_SER, TaovNetKeys.RELOAD_NEAREST_SOURCE_BLACKLIST);
      this.registerSaveLoad(this::nearestDestinationBlacklist, this::loadNearestDestinationBlacklist, POS_SER, TaovNetKeys.RELOAD_NEAREST_DESTINATION_BLACKLIST);
      this.registerEnum(this::sourceMode, this::setSourceMode, ReloaderMode.class, TaovNetKeys.RELOAD_SOURCE_MODE);
      this.registerEnum(this::destinationMode, this::setDestinationMode, ReloaderMode.class, TaovNetKeys.RELOAD_DESTINATION_MODE);
      this.registerSynchronizeOnly(this::nearestSourceCandidates, this::setClientNearestSourceCandidates, POS_SER, TaovNetKeys.RELOAD_NEAREST_SRCS);
      this.registerSynchronizeOnly(this::nearestDestinationCandidates, this::setClientNearestDestinationCandidates, POS_SER, TaovNetKeys.RELOAD_NEAREST_DESTS);
      this.registerSynchronizeOnly(this::running, this::setClientRunning, SerializeUtils.BOOLEAN, TaovNetKeys.RUNNING);
      this.registerSynchronizeOnly(
         this::transferState, this::setClientTransferState, SerializeUtils.ofEnum(ReloadTransferState.class), TaovNetKeys.RELOAD_STATE
      );
      this.registerSynchronizeOnly(this::currentSourcePos, this::setClientCurrentSourcePos, SerializeUtils.BLOCK_POS, TaovNetKeys.RELOAD_CURRENT_SOURCE);
      this.registerSynchronizeOnly(
         this::currentDestinationPos, this::setClientCurrentDestinationPos, SerializeUtils.BLOCK_POS, TaovNetKeys.RELOAD_CURRENT_DESTINATION
      );
   }

   @NotNull
   public Component m_5446_() {
      return Component.m_237113_("Reload Loader");
   }

   public void tickServer() {
      super.tickServer();
      this.chargeFromEnergyItem();
      this.tickNearestCandidates();
      this.machine.tick(this.machineInput(), this.machineContext);
      this.applyServerSnapshot(this.machine.snapshot());
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
   }

   public void initializeClient() {
      super.initializeClient();
      this.handler()
         .request(
            true,
            new NetworkKey[]{
               TaovNetKeys.RELOAD_SOURCE_MODE,
               TaovNetKeys.RELOAD_DESTINATION_MODE,
               TaovNetKeys.RELOAD_ENERGY,
               TaovNetKeys.RELOAD_SRCS,
               TaovNetKeys.RELOAD_DESTS,
               TaovNetKeys.RELOAD_NEAREST_SRCS,
               TaovNetKeys.RELOAD_NEAREST_DESTS,
               TaovNetKeys.RUNNING,
               TaovNetKeys.RELOAD_STATE,
               TaovNetKeys.RELOAD_CURRENT_SOURCE,
               TaovNetKeys.RELOAD_CURRENT_DESTINATION
            }
         );
   }

   @Nullable
   public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inv, @NotNull Player player) {
      return new ReloadLoaderMenu((MenuType<?>)TaovMenus.RELOAD_LOADER.get(), id, inv, this.inventory);
   }

   @Override
   public IItemHandler inventory() {
      return this.inventory;
   }

   @NotNull
   public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction direction) {
      if (cap == ForgeCapabilities.ENERGY) {
         if (!this.energyCapability.isPresent()) {
            this.energyCapability = LazyOptional.of(() -> this.energyStorage);
         }

         return this.energyCapability.cast();
      } else {
         return super.getCapability(cap, direction);
      }
   }

   public void invalidateCaps() {
      super.invalidateCaps();
      this.energyCapability.invalidate();
   }

   public void openScreen(ServerPlayer player) {
      NetworkHooks.openScreen(player, this, buf -> buf.m_130064_(this.m_58899_()));
   }

   public int storedEnergy() {
      return this.energyStorage.getEnergyStored();
   }

   public int capacity() {
      return this.energyStorage.getMaxEnergyStored();
   }

   public boolean canAffordEnergy(int amount) {
      return this.storedEnergy() >= Math.max(0, amount);
   }

   public int consumeEnergy(int amount) {
      return this.energyStorage.consume(amount);
   }

   public int onTransfer(@Nullable ReloadSrc source, BlockPos sourcePos, @Nullable ReloadDest destination, BlockPos destinationPos, ItemStack transferredStack) {
      return transferredStack != null && !transferredStack.m_41619_() ? 100 * Math.max(1, transferredStack.m_41613_()) : 0;
   }

   public List<BlockPos> sourceOffsets() {
      return this.sourceOffsets;
   }

   public void setSourceOffsets(List<BlockPos> sourceOffsets) {
      this.sourceOffsets = normalizeOffsets(sourceOffsets);
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.RELOAD_SRCS});
   }

   public List<BlockPos> destinationOffsets() {
      return this.destinationOffsets;
   }

   public void setDestinationOffsets(List<BlockPos> destinationOffsets) {
      this.destinationOffsets = normalizeOffsets(destinationOffsets);
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.RELOAD_DESTS});
   }

   public List<BlockPos> nearestSourceCandidates() {
      return this.nearestSourceCandidates;
   }

   public List<BlockPos> nearestDestinationCandidates() {
      return this.nearestDestinationCandidates;
   }

   public List<BlockPos> nearestSourceBlacklist() {
      return List.copyOf(this.nearestSourceBlacklist);
   }

   public List<BlockPos> nearestDestinationBlacklist() {
      return List.copyOf(this.nearestDestinationBlacklist);
   }

   public boolean addNearestSourceBlacklist(BlockPos pos) {
      return this.addNearestBlacklist(pos, true);
   }

   public boolean addNearestDestinationBlacklist(BlockPos pos) {
      return this.addNearestBlacklist(pos, false);
   }

   public boolean removeNearestSourceBlacklist(BlockPos pos) {
      return this.removeNearestBlacklist(pos, true);
   }

   public boolean removeNearestDestinationBlacklist(BlockPos pos) {
      return this.removeNearestBlacklist(pos, false);
   }

   public boolean clearNearestSourceBlacklist() {
      return this.clearNearestBlacklist(true);
   }

   public boolean clearNearestDestinationBlacklist() {
      return this.clearNearestBlacklist(false);
   }

   public ReloadLinkState cycleConfiguredPosition(BlockPos absolutePos, boolean sourceCapable, boolean destinationCapable) {
      if (absolutePos == null) {
         return ReloadLinkState.NONE;
      } else {
         BlockPos offset = absolutePos.m_121996_(this.m_58899_()).m_7949_();
         ReloadLinkState current = ReloadLinkState.of(this.sourceOffsets.contains(offset), this.destinationOffsets.contains(offset));
         ReloadLinkState next = current.next(sourceCapable, destinationCapable);
         this.applyConfiguredLinkState(offset, next);
         return next;
      }
   }

   public ReloaderMode sourceMode() {
      return this.sourceMode;
   }

   public ReloaderMode destinationMode() {
      return this.destinationMode;
   }

   public void setSourceMode(ReloaderMode mode) {
      this.updateSelectionModes(mode, this.destinationMode);
   }

   public void setDestinationMode(ReloaderMode mode) {
      this.updateSelectionModes(this.sourceMode, mode);
   }

   public void cycleModes() {
      int currentProfile = this.sourceMode.ordinal() * 2 + this.destinationMode.ordinal();
      int nextProfile = (currentProfile + 1) % 4;
      ReloaderMode[] values = ReloaderMode.values();
      this.updateSelectionModes(values[nextProfile / 2], values[nextProfile % 2]);
   }

   public String selectionModeSummary() {
      return "Reload source mode: " + this.sourceMode.name() + ", destination mode: " + this.destinationMode.name();
   }

   public boolean running() {
      return this.running;
   }

   public ReloadTransferState transferState() {
      return this.transferState;
   }

   public BlockPos currentSourcePos() {
      return this.currentSourcePos;
   }

   public BlockPos currentDestinationPos() {
      return this.currentDestinationPos;
   }

   private ReloadMachineInput machineInput() {
      return new ReloadMachineInput(
         this.m_58899_(), this.sourceMode, this.destinationMode, this.candidateSourcePositions(), this.candidateDestinationPositions(), 4, 20, 1
      );
   }

   private void tickNearestCandidates() {
      if (!this.usesNearestSelection()) {
         this.clearNearestCandidates();
      } else {
         if (this.usesNearestSourceSelection()) {
            this.setServerNearestSourceCandidates(this.pruneNearestCandidates(this.nearestSourceCandidates, true));
         } else {
            this.clearNearestSourceCandidates();
         }

         if (this.usesNearestDestinationSelection()) {
            this.setServerNearestDestinationCandidates(this.pruneNearestCandidates(this.nearestDestinationCandidates, false));
         } else {
            this.clearNearestDestinationCandidates();
         }

         if (this.nearestNotifyCooldown > 0) {
            this.nearestNotifyCooldown--;
         } else {
            this.nearestNotifyCooldown = 10;
            ReloadRequestEvent event = new ReloadRequestEvent(this);
            this.fireEvent(event);
            if (this.usesNearestSourceSelection()) {
               this.setServerNearestSourceCandidates(this.filterRequestedCandidates(event.requestedSources(), this.nearestSourceCandidates, true));
            }

            if (this.usesNearestDestinationSelection()) {
               this.setServerNearestDestinationCandidates(
                  this.filterRequestedCandidates(event.requestedDestinations(), this.nearestDestinationCandidates, false)
               );
            }
         }
      }
   }

   private List<BlockPos> filterRequestedCandidates(List<BlockPos> requestedPositions, List<BlockPos> currentCandidates, boolean source) {
      if (requestedPositions != null && !requestedPositions.isEmpty()) {
         LinkedHashSet<BlockPos> accepted = new LinkedHashSet<>();

         for (BlockPos requestedPos : normalizeOffsets(requestedPositions)) {
            if (!this.isBlacklisted(requestedPos, source)) {
               boolean currentlyTracked = currentCandidates.contains(requestedPos);
               double limit = currentlyTracked ? 24.0 : 16.0;
               if (this.isCandidateWithinDistance(requestedPos, limit)
                  && (source ? this.machineContext.resolveSource(requestedPos) != null : this.machineContext.resolveDestination(requestedPos) != null)) {
                  accepted.add(requestedPos);
               }
            }
         }

         return new ArrayList<>(accepted);
      } else {
         return List.of();
      }
   }

   private List<BlockPos> pruneNearestCandidates(List<BlockPos> candidates, boolean source) {
      if (candidates != null && !candidates.isEmpty()) {
         LinkedHashSet<BlockPos> kept = new LinkedHashSet<>();

         for (BlockPos candidate : normalizeOffsets(candidates)) {
            if (!this.isBlacklisted(candidate, source)
               && this.isCandidateWithinDistance(candidate, 24.0)
               && (source ? this.machineContext.resolveSource(candidate) != null : this.machineContext.resolveDestination(candidate) != null)) {
               kept.add(candidate);
            }
         }

         return new ArrayList<>(kept);
      } else {
         return List.of();
      }
   }

   private boolean isCandidateWithinDistance(BlockPos candidatePos, double distanceLimit) {
      Vector3dc loaderPosition = this.worldCenterOf(this.m_58899_());
      Vector3dc candidatePosition = this.worldCenterOf(candidatePos);
      double limitSqr = distanceLimit * distanceLimit;
      return loaderPosition.distanceSquared(candidatePosition) <= limitSqr;
   }

   private Vector3dc worldCenterOf(BlockPos pos) {
      Vector3d center = new Vector3d((double)pos.m_123341_() + 0.5, (double)pos.m_123342_() + 0.5, (double)pos.m_123343_() + 0.5);
      Ship ship = VSGameUtilsKt.getShipManagingPos(this.level(), pos);
      return ship == null ? center : ship.getTransform().getShipToWorld().transformPosition(center, new Vector3d());
   }

   private List<BlockPos> candidateSourcePositions() {
      if (this.usesNearestSourceSelection()) {
         return List.copyOf(this.nearestSourceCandidates);
      } else {
         BlockPos origin = this.m_58899_();
         return this.sourceOffsets.stream().map(origin::m_121955_).<BlockPos>map(BlockPos::m_7949_).toList();
      }
   }

   private List<BlockPos> candidateDestinationPositions() {
      if (this.usesNearestDestinationSelection()) {
         return List.copyOf(this.nearestDestinationCandidates);
      } else {
         BlockPos origin = this.m_58899_();
         return this.destinationOffsets.stream().map(origin::m_121955_).<BlockPos>map(BlockPos::m_7949_).toList();
      }
   }

   private void clearNearestCandidates() {
      this.nearestNotifyCooldown = 0;
      this.clearNearestSourceCandidates();
      this.clearNearestDestinationCandidates();
   }

   private void clearNearestSourceCandidates() {
      this.setServerNearestSourceCandidates(List.of());
   }

   private void clearNearestDestinationCandidates() {
      this.setServerNearestDestinationCandidates(List.of());
   }

   private void chargeFromEnergyItem() {
      if (this.storedEnergy() < this.capacity()) {
         ItemStack energyItem = this.inventory.getStackInSlot(0);
         if (!energyItem.m_41619_()) {
            energyItem.getCapability(ForgeCapabilities.ENERGY).ifPresent(storage -> {
               if (storage.canExtract()) {
                  int space = this.capacity() - this.storedEnergy();
                  int requested = Math.min(100, space);
                  if (requested > 0) {
                     int available = storage.extractEnergy(requested, true);
                     int toTransfer = Math.min(requested, available);
                     if (toTransfer > 0) {
                        int extracted = storage.extractEnergy(toTransfer, false);
                        if (extracted > 0) {
                           int received = this.energyStorage.receiveEnergy(extracted, false);
                           if (received > 0) {
                              this.inventory.m_6596_();
                           }
                        }
                     }
                  }
               }
            });
         }
      }
   }

   private CompoundTag inventoryTag() {
      return this.inventory.serializeNBT();
   }

   private void loadInventory(CompoundTag tag) {
      this.inventory.deserializeNBT(tag == null ? new CompoundTag() : tag);
   }

   private void loadNearestSourceBlacklist(List<BlockPos> positions) {
      this.nearestSourceBlacklist = normalizePositions(positions);
   }

   private void loadNearestDestinationBlacklist(List<BlockPos> positions) {
      this.nearestDestinationBlacklist = normalizePositions(positions);
   }

   private void setStoredEnergy(Integer storedEnergy) {
      this.energyStorage.setStoredSilently(storedEnergy == null ? 0 : storedEnergy);
   }

   private void markEnergyChanged() {
      this.m_6596_();
      if (!this.isClientSide()) {
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RELOAD_ENERGY});
      }
   }

   private void applyServerSnapshot(ReloadMachineSnapshot snapshot) {
      this.setServerRunning(snapshot.running());
      this.setServerTransferState(snapshot.transferState());
      this.setServerCurrentSourcePos(snapshot.currentSourcePos());
      this.setServerCurrentDestinationPos(snapshot.currentDestinationPos());
   }

   private void setServerRunning(boolean running) {
      if (this.running != running) {
         this.running = running;
         if (!this.isClientSide()) {
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RUNNING});
         }
      }
   }

   private void setServerTransferState(ReloadTransferState transferState) {
      ReloadTransferState next = transferState == null ? ReloadTransferState.IDLE : transferState;
      if (this.transferState != next) {
         this.transferState = next;
         if (!this.isClientSide()) {
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RELOAD_STATE});
         }
      }
   }

   private void setServerCurrentSourcePos(BlockPos currentSourcePos) {
      BlockPos next = currentSourcePos == null ? NO_POS : currentSourcePos.m_7949_();
      if (!this.currentSourcePos.equals(next)) {
         this.currentSourcePos = next;
         if (!this.isClientSide()) {
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RELOAD_CURRENT_SOURCE});
         }
      }
   }

   private void setServerCurrentDestinationPos(BlockPos currentDestinationPos) {
      BlockPos next = currentDestinationPos == null ? NO_POS : currentDestinationPos.m_7949_();
      if (!this.currentDestinationPos.equals(next)) {
         this.currentDestinationPos = next;
         if (!this.isClientSide()) {
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RELOAD_CURRENT_DESTINATION});
         }
      }
   }

   private void setClientRunning(Boolean running) {
      this.running = running != null && running;
   }

   private void setClientSourceOffsets(List<BlockPos> sourceOffsets) {
      this.sourceOffsets = normalizeOffsets(sourceOffsets);
   }

   private void setClientDestinationOffsets(List<BlockPos> destinationOffsets) {
      this.destinationOffsets = normalizeOffsets(destinationOffsets);
   }

   private void setServerNearestSourceCandidates(List<BlockPos> nearestSourceCandidates) {
      List<BlockPos> next = normalizeOffsets(nearestSourceCandidates);
      if (!this.nearestSourceCandidates.equals(next)) {
         this.nearestSourceCandidates = next;
         if (!this.isClientSide()) {
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RELOAD_NEAREST_SRCS});
         }
      }
   }

   private void setServerNearestDestinationCandidates(List<BlockPos> nearestDestinationCandidates) {
      List<BlockPos> next = normalizeOffsets(nearestDestinationCandidates);
      if (!this.nearestDestinationCandidates.equals(next)) {
         this.nearestDestinationCandidates = next;
         if (!this.isClientSide()) {
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RELOAD_NEAREST_DESTS});
         }
      }
   }

   private void setClientNearestSourceCandidates(List<BlockPos> nearestSourceCandidates) {
      this.nearestSourceCandidates = normalizeOffsets(nearestSourceCandidates);
   }

   private void setClientNearestDestinationCandidates(List<BlockPos> nearestDestinationCandidates) {
      this.nearestDestinationCandidates = normalizeOffsets(nearestDestinationCandidates);
   }

   private void setClientTransferState(ReloadTransferState transferState) {
      this.transferState = transferState == null ? ReloadTransferState.IDLE : transferState;
   }

   private void setClientCurrentSourcePos(BlockPos pos) {
      this.currentSourcePos = pos == null ? NO_POS : pos;
   }

   private void setClientCurrentDestinationPos(BlockPos pos) {
      this.currentDestinationPos = pos == null ? NO_POS : pos;
   }

   protected void readExtra(CompoundTag compound) {
      CompoundTag compact = compound.m_128469_("compact");
      if (!compact.m_128456_()) {
         this.applyCompactConfiguredPositions(compact, "reload_loader_new_source_positions", true);
         this.applyCompactConfiguredPositions(compact, "reload_loader_new_destination_positions", false);
         this.applyCompactBlacklist(compact, "reload_loader_new_source_blacklist", true);
         this.applyCompactBlacklist(compact, "reload_loader_new_destination_blacklist", false);
      }
   }

   private static List<BlockPos> normalizeOffsets(List<BlockPos> offsets) {
      if (offsets != null && !offsets.isEmpty()) {
         LinkedHashSet<BlockPos> dedup = new LinkedHashSet<>();
         offsets.stream().filter(o -> o != null && !o.equals(BlockPos.f_121853_)).forEach(o -> dedup.add(o.m_7949_()));
         return new ArrayList<>(dedup);
      } else {
         return new ArrayList<>();
      }
   }

   private static List<BlockPos> normalizePositions(List<BlockPos> positions) {
      if (positions != null && !positions.isEmpty()) {
         LinkedHashSet<BlockPos> dedup = new LinkedHashSet<>();
         positions.stream().filter(p -> p != null).forEach(p -> dedup.add(p.m_7949_()));
         return new ArrayList<>(dedup);
      } else {
         return new ArrayList<>();
      }
   }

   private boolean usesNearestSelection() {
      return this.usesNearestSourceSelection() || this.usesNearestDestinationSelection();
   }

   private boolean usesNearestSourceSelection() {
      return this.sourceMode == ReloaderMode.NEAREST;
   }

   private boolean usesNearestDestinationSelection() {
      return this.destinationMode == ReloaderMode.NEAREST;
   }

   private void updateSelectionModes(ReloaderMode sourceMode, ReloaderMode destinationMode) {
      ReloaderMode nextSourceMode = sourceMode == null ? ReloaderMode.FIXED : sourceMode;
      ReloaderMode nextDestinationMode = destinationMode == null ? ReloaderMode.FIXED : destinationMode;
      boolean sourceChanged = this.sourceMode != nextSourceMode;
      boolean destinationChanged = this.destinationMode != nextDestinationMode;
      if (sourceChanged || destinationChanged) {
         boolean previousNearestSource = this.usesNearestSourceSelection();
         boolean previousNearestDestination = this.usesNearestDestinationSelection();
         this.sourceMode = nextSourceMode;
         this.destinationMode = nextDestinationMode;
         if (!this.isClientSide()) {
            this.machine.interrupt();
            if (!this.usesNearestSourceSelection()) {
               this.clearNearestSourceCandidates();
            } else if (!previousNearestSource) {
               this.nearestNotifyCooldown = 0;
            }

            if (!this.usesNearestDestinationSelection()) {
               this.clearNearestDestinationCandidates();
            } else if (!previousNearestDestination) {
               this.nearestNotifyCooldown = 0;
            }
         }

         if (sourceChanged) {
            this.queueUpdate(new NetworkKey[]{TaovNetKeys.RELOAD_SOURCE_MODE});
         }

         if (destinationChanged) {
            this.queueUpdate(new NetworkKey[]{TaovNetKeys.RELOAD_DESTINATION_MODE});
         }
      }
   }

   private boolean addNearestBlacklist(BlockPos pos, boolean source) {
      if (pos == null) {
         return false;
      } else {
         List<BlockPos> blacklist = source ? this.nearestSourceBlacklist : this.nearestDestinationBlacklist;
         BlockPos immutable = pos.m_7949_();
         if (blacklist.contains(immutable)) {
            return false;
         } else {
            List<BlockPos> var5 = new ArrayList<>(blacklist);
            var5.add(immutable);
            if (source) {
               this.nearestSourceBlacklist = normalizePositions(var5);
            } else {
               this.nearestDestinationBlacklist = normalizePositions(var5);
            }

            this.m_6596_();
            if (!this.isClientSide()) {
               if (source) {
                  this.setServerNearestSourceCandidates(removePosition(this.nearestSourceCandidates, immutable));
                  if (this.currentSourcePos.equals(immutable)) {
                     this.machine.interrupt();
                  }
               } else {
                  this.setServerNearestDestinationCandidates(removePosition(this.nearestDestinationCandidates, immutable));
                  if (this.currentDestinationPos.equals(immutable)) {
                     this.machine.interrupt();
                  }
               }
            }

            return true;
         }
      }
   }

   private boolean removeNearestBlacklist(BlockPos pos, boolean source) {
      if (pos == null) {
         return false;
      } else {
         List<BlockPos> blacklist = new ArrayList<>(source ? this.nearestSourceBlacklist : this.nearestDestinationBlacklist);
         BlockPos immutable = pos.m_7949_();
         if (!blacklist.remove(immutable)) {
            return false;
         } else {
            if (source) {
               this.nearestSourceBlacklist = normalizePositions(blacklist);
            } else {
               this.nearestDestinationBlacklist = normalizePositions(blacklist);
            }

            this.m_6596_();
            if (!this.isClientSide() && (source ? this.usesNearestSourceSelection() : this.usesNearestDestinationSelection())) {
               this.nearestNotifyCooldown = 0;
            }

            return true;
         }
      }
   }

   private boolean clearNearestBlacklist(boolean source) {
      List<BlockPos> blacklist = source ? this.nearestSourceBlacklist : this.nearestDestinationBlacklist;
      if (blacklist.isEmpty()) {
         return false;
      } else {
         if (source) {
            this.nearestSourceBlacklist = new ArrayList<>();
         } else {
            this.nearestDestinationBlacklist = new ArrayList<>();
         }

         this.m_6596_();
         if (!this.isClientSide() && (source ? this.usesNearestSourceSelection() : this.usesNearestDestinationSelection())) {
            this.nearestNotifyCooldown = 0;
         }

         return true;
      }
   }

   private void applyConfiguredLinkState(BlockPos offset, ReloadLinkState state) {
      List<BlockPos> updatedSources = new ArrayList<>(this.sourceOffsets);
      List<BlockPos> updatedDestinations = new ArrayList<>(this.destinationOffsets);
      updatedSources.remove(offset);
      updatedDestinations.remove(offset);
      if (state.hasSource()) {
         updatedSources.add(offset);
      }

      if (state.hasDestination()) {
         updatedDestinations.add(offset);
      }

      this.setSourceOffsets(updatedSources);
      this.setDestinationOffsets(updatedDestinations);
   }

   private boolean isBlacklisted(BlockPos pos, boolean source) {
      return pos == null ? false : (source ? this.nearestSourceBlacklist : this.nearestDestinationBlacklist).contains(pos);
   }

   private static List<BlockPos> removePosition(List<BlockPos> positions, BlockPos toRemove) {
      return positions.stream().filter(pos -> !pos.equals(toRemove)).<BlockPos>map(BlockPos::m_7949_).toList();
   }

   private void applyCompactConfiguredPositions(CompoundTag compact, String key, boolean source) {
      List<BlockPos> absolutePositions = readCompactPositions(compact, key);
      if (!absolutePositions.isEmpty()) {
         List<BlockPos> offsets = absolutePositions.stream().map(pos -> pos.m_121996_(this.m_58899_())).<BlockPos>map(BlockPos::m_7949_).toList();
         if (source) {
            this.setSourceOffsets(offsets);
         } else {
            this.setDestinationOffsets(offsets);
         }
      }
   }

   private void applyCompactBlacklist(CompoundTag compact, String key, boolean source) {
      List<BlockPos> positions = readCompactPositions(compact, key);
      if (!positions.isEmpty()) {
         if (source) {
            this.nearestSourceBlacklist = normalizePositions(positions);
         } else {
            this.nearestDestinationBlacklist = normalizePositions(positions);
         }
      }
   }

   private static List<BlockPos> readCompactPositions(CompoundTag compact, String key) {
      if (!compact.m_128441_(key)) {
         return List.of();
      } else {
         ListTag list = compact.m_128437_(key, 10);
         return list.stream()
            .filter(CompoundTag.class::isInstance)
            .map(CompoundTag.class::cast)
            .map(SerializeUtils.BLOCK_POS::deserialize)
            .<BlockPos>map(BlockPos::m_7949_)
            .toList();
      }
   }

   private class ReloadLoaderEnergyStorage extends EnergyStorage {
      private ReloadLoaderEnergyStorage(int capacity) {
         super(capacity, capacity, 0);
      }

      public int receiveEnergy(int maxReceive, boolean simulate) {
         int received = super.receiveEnergy(maxReceive, simulate);
         if (received > 0 && !simulate) {
            ReloadLoaderBlockEntity.this.markEnergyChanged();
         }

         return received;
      }

      public boolean canExtract() {
         return false;
      }

      private int consume(int amount) {
         int toConsume = Math.min(this.energy, Math.max(0, amount));
         if (toConsume <= 0) {
            return 0;
         } else {
            this.energy -= toConsume;
            ReloadLoaderBlockEntity.this.markEnergyChanged();
            return toConsume;
         }
      }

      private void setStoredSilently(int stored) {
         this.energy = Math.max(0, Math.min(stored, this.getMaxEnergyStored()));
      }
   }
}
