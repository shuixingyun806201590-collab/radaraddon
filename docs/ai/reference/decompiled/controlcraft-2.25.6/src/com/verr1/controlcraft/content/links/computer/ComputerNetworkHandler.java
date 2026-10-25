package com.verr1.controlcraft.content.links.computer;

import com.verr1.controlcraft.content.links.computer.lua.LuaNbtSerializer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

public class ComputerNetworkHandler {
   public static final int MAX_EVENT_BACKLOG_PER_NAME = 32;
   private static final String TAG_FULL_SYNC = "full";
   private static final String TAG_STATES = "states";
   private static final String TAG_EVENTS = "events";
   private static final String TAG_REVISION = "revision";
   private static final String TAG_DELETED = "deleted";
   private static final String TAG_VALUE = "value";
   private static final String TAG_HAS_PAYLOAD = "hasPayload";
   private static final String TAG_NAME = "name";
   private static final String TAG_SEQ = "seq";
   private static final String TAG_TICK = "tick";
   private static final String TAG_SENDER = "sender";
   private static final String TAG_SIDE = "side";
   private static final String TAG_OWNER_UUID = "ownerUuid";
   private final Map<String, ComputerNetworkHandler.StateEntry> stateSlots = new HashMap<>();
   private final Map<String, Deque<ComputerNetworkHandler.EventEntry>> eventQueues = new HashMap<>();
   private final Map<String, ComputerNetworkHandler.StateSyncEntry> pendingStateSync = new LinkedHashMap<>();
   private final List<ComputerNetworkHandler.EventEntry> pendingOutboundEvents = new ArrayList<>();
   private final Map<String, Long> nextEventSeq = new HashMap<>();

   public boolean setState(String slot, Object value) {
      return this.setState(slot, value, false);
   }

   public boolean setState(String slot, Object value, boolean force) {
      Tag serializedValue = serializeNetworkValue(value);
      if (serializedValue == null) {
         return this.clearState(slot);
      } else {
         ComputerNetworkHandler.StateEntry entry = this.stateSlots.computeIfAbsent(slot, ignored -> new ComputerNetworkHandler.StateEntry());
         boolean changed = force || !entry.present || !Objects.equals(entry.serializedValue, serializedValue);
         if (!changed) {
            return false;
         } else {
            entry.value = value;
            entry.serializedValue = serializedValue;
            entry.present = true;
            entry.changed = true;
            entry.revision++;
            this.pendingStateSync.put(slot, ComputerNetworkHandler.StateSyncEntry.present(entry.revision, serializedValue));
            return true;
         }
      }
   }

   public boolean clearState(String slot) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.get(slot);
      if (entry != null && entry.present) {
         entry.value = null;
         entry.serializedValue = null;
         entry.present = false;
         entry.changed = true;
         entry.revision++;
         this.pendingStateSync.put(slot, ComputerNetworkHandler.StateSyncEntry.deleted(entry.revision));
         return true;
      } else {
         return false;
      }
   }

   public boolean touchState(String slot) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.get(slot);
      if (entry != null && entry.present && entry.serializedValue != null) {
         entry.changed = true;
         entry.revision++;
         this.pendingStateSync.put(slot, ComputerNetworkHandler.StateSyncEntry.present(entry.revision, entry.serializedValue));
         return true;
      } else {
         return false;
      }
   }

   public boolean isStateChanged(String slot) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.get(slot);
      return entry != null && entry.changed;
   }

   public Object getState(String slot) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.get(slot);
      return entry != null && entry.present ? entry.value : null;
   }

   public Object consumeState(String slot) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.get(slot);
      if (entry == null) {
         return null;
      } else {
         entry.changed = false;
         return entry.present ? entry.value : null;
      }
   }

   public long getStateRevision(String slot) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.get(slot);
      return entry == null ? 0L : entry.revision;
   }

   public Map<String, Object> getStates(Collection<String> keys) {
      Map<String, Object> values = new LinkedHashMap<>();

      for (String key : keys) {
         values.put(key, this.getState(key));
      }

      return values;
   }

   public ComputerNetworkHandler.EventEntry emitOutboundEvent(String name, @Nullable Object payload, long tick, ComputerNetworkHandler.EventSender sender) {
      long seq = this.nextEventSeq.merge(name, 1L, Long::sum);
      ComputerNetworkHandler.EventEntry entry = new ComputerNetworkHandler.EventEntry(name, seq, payload, tick, sender);
      this.pendingOutboundEvents.add(entry);
      return entry;
   }

   public void receiveInboundEvent(String name, long seq, @Nullable Object payload, long tick, ComputerNetworkHandler.EventSender sender) {
      Deque<ComputerNetworkHandler.EventEntry> queue = this.eventQueues.computeIfAbsent(name, ignored -> new ArrayDeque<>());

      while (queue.size() >= 32) {
         queue.pollFirst();
      }

      queue.offerLast(new ComputerNetworkHandler.EventEntry(name, seq, payload, tick, sender));
   }

   @Nullable
   public ComputerNetworkHandler.EventEntry peekEvent(String name) {
      Deque<ComputerNetworkHandler.EventEntry> queue = this.eventQueues.get(name);
      return queue == null ? null : queue.peekFirst();
   }

   @Nullable
   public ComputerNetworkHandler.EventEntry pollEvent(String name) {
      Deque<ComputerNetworkHandler.EventEntry> queue = this.eventQueues.get(name);
      return queue == null ? null : queue.pollFirst();
   }

   public int eventBacklog(String name) {
      Deque<ComputerNetworkHandler.EventEntry> queue = this.eventQueues.get(name);
      return queue == null ? 0 : queue.size();
   }

   public void clearEventQueue(String name) {
      Deque<ComputerNetworkHandler.EventEntry> queue = this.eventQueues.get(name);
      if (queue != null) {
         queue.clear();
      }
   }

   public long nextOutboundEventSeq(String name) {
      return this.nextEventSeq.getOrDefault(name, 0L) + 1L;
   }

   public boolean hasPendingSync() {
      return !this.pendingStateSync.isEmpty() || !this.pendingOutboundEvents.isEmpty();
   }

   public CompoundTag collectFullSyncTag() {
      CompoundTag root = new CompoundTag();
      root.m_128379_("full", true);
      root.m_128365_("states", this.serializeAllPresentStates());
      return root;
   }

   public CompoundTag collectDeltaSyncTag() {
      CompoundTag root = new CompoundTag();
      root.m_128379_("full", false);
      CompoundTag statesTag = new CompoundTag();
      this.pendingStateSync.forEach((key, value) -> statesTag.m_128365_(key, this.serializeStateSyncEntry(value)));
      root.m_128365_("states", statesTag);
      ListTag eventsTag = new ListTag();
      this.pendingOutboundEvents.forEach(event -> eventsTag.add(this.serializeEventEntry(event)));
      root.m_128365_("events", eventsTag);
      this.pendingStateSync.clear();
      this.pendingOutboundEvents.clear();
      return root;
   }

   public void applySyncTag(CompoundTag tag) {
      if (tag.m_128471_("full")) {
         this.stateSlots.clear();
         this.eventQueues.clear();
         this.pendingStateSync.clear();
         this.pendingOutboundEvents.clear();
      }

      CompoundTag statesTag = tag.m_128469_("states");

      for (String key : statesTag.m_128431_()) {
         this.applyStateSync(key, statesTag.m_128469_(key));
      }

      Tag eventsRaw = tag.m_128423_("events");
      if (eventsRaw instanceof ListTag) {
         for (Tag element : (ListTag)eventsRaw) {
            if (element instanceof CompoundTag eventTag) {
               ComputerNetworkHandler.EventEntry event = this.deserializeEventEntry(eventTag);
               this.receiveInboundEvent(event.name(), event.seq(), event.payload(), event.tick(), event.sender());
            }
         }
      }
   }

   private CompoundTag serializeAllPresentStates() {
      CompoundTag statesTag = new CompoundTag();
      this.stateSlots.forEach((key, entry) -> {
         if (entry.present && entry.serializedValue != null) {
            statesTag.m_128365_(key, this.serializeStateSyncEntry(ComputerNetworkHandler.StateSyncEntry.present(entry.revision, entry.serializedValue)));
         }
      });
      return statesTag;
   }

   private void applyStateSync(String slot, CompoundTag syncTag) {
      ComputerNetworkHandler.StateEntry entry = this.stateSlots.computeIfAbsent(slot, ignored -> new ComputerNetworkHandler.StateEntry());
      entry.revision = syncTag.m_128454_("revision");
      entry.changed = true;
      if (syncTag.m_128471_("deleted")) {
         entry.present = false;
         entry.value = null;
         entry.serializedValue = null;
      } else {
         Tag valueTag = syncTag.m_128423_("value");
         if (valueTag == null) {
            entry.present = false;
            entry.value = null;
            entry.serializedValue = null;
         } else {
            entry.present = true;
            entry.serializedValue = valueTag.m_6426_();
            entry.value = LuaNbtSerializer.deserialize(valueTag);
         }
      }
   }

   private CompoundTag serializeStateSyncEntry(ComputerNetworkHandler.StateSyncEntry entry) {
      CompoundTag tag = new CompoundTag();
      tag.m_128356_("revision", entry.revision);
      tag.m_128379_("deleted", entry.deleted);
      if (!entry.deleted && entry.serializedValue != null) {
         tag.m_128365_("value", entry.serializedValue.m_6426_());
      }

      return tag;
   }

   private CompoundTag serializeEventEntry(ComputerNetworkHandler.EventEntry event) {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("name", event.name());
      tag.m_128356_("seq", event.seq());
      tag.m_128356_("tick", event.tick());
      tag.m_128365_("sender", this.serializeEventSender(event.sender()));
      Tag payloadTag = serializeEventPayload(event.payload());
      if (payloadTag != null) {
         tag.m_128379_("hasPayload", true);
         tag.m_128365_("value", payloadTag);
      } else {
         tag.m_128379_("hasPayload", false);
      }

      return tag;
   }

   private ComputerNetworkHandler.EventEntry deserializeEventEntry(CompoundTag tag) {
      Object payload = null;
      if (tag.m_128471_("hasPayload")) {
         Tag payloadTag = tag.m_128423_("value");
         payload = payloadTag == null ? null : LuaNbtSerializer.deserialize(payloadTag);
      }

      ComputerNetworkHandler.EventSender sender = this.deserializeEventSender(tag.m_128469_("sender"));
      return new ComputerNetworkHandler.EventEntry(tag.m_128461_("name"), tag.m_128454_("seq"), payload, tag.m_128454_("tick"), sender);
   }

   private CompoundTag serializeEventSender(ComputerNetworkHandler.EventSender sender) {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("side", sender.side());
      if (sender.ownerUuid() != null) {
         tag.m_128362_("ownerUuid", sender.ownerUuid());
      }

      return tag;
   }

   private ComputerNetworkHandler.EventSender deserializeEventSender(CompoundTag tag) {
      UUID ownerUuid = tag.m_128403_("ownerUuid") ? tag.m_128342_("ownerUuid") : null;
      return new ComputerNetworkHandler.EventSender(tag.m_128461_("side"), ownerUuid);
   }

   private static Tag serializeNetworkValue(Object value) {
      Tag tag = LuaNbtSerializer.serialize(value);
      return tag != null && tag.m_7060_() != 0 ? tag.m_6426_() : null;
   }

   private static Tag serializeEventPayload(@Nullable Object payload) {
      if (payload == null) {
         return null;
      } else {
         Tag tag = LuaNbtSerializer.serialize(payload);
         return tag != null && tag.m_7060_() != 0 ? tag.m_6426_() : null;
      }
   }

   public static record EventEntry(String name, long seq, @Nullable Object payload, long tick, ComputerNetworkHandler.EventSender sender) {
   }

   public static record EventSender(String side, @Nullable UUID ownerUuid) {
      public static ComputerNetworkHandler.EventSender server() {
         return new ComputerNetworkHandler.EventSender("server", null);
      }

      public static ComputerNetworkHandler.EventSender client(@Nullable UUID ownerUuid) {
         return new ComputerNetworkHandler.EventSender("client", ownerUuid);
      }
   }

   private static final class StateEntry {
      @Nullable
      private Object value;
      @Nullable
      private Tag serializedValue;
      private long revision;
      private boolean changed;
      private boolean present;
   }

   private static record StateSyncEntry(long revision, boolean deleted, @Nullable Tag serializedValue) {
      private static ComputerNetworkHandler.StateSyncEntry present(long revision, @Nullable Tag serializedValue) {
         return new ComputerNetworkHandler.StateSyncEntry(revision, false, serializedValue == null ? null : serializedValue.m_6426_());
      }

      private static ComputerNetworkHandler.StateSyncEntry deleted(long revision) {
         return new ComputerNetworkHandler.StateSyncEntry(revision, true, null);
      }
   }
}
