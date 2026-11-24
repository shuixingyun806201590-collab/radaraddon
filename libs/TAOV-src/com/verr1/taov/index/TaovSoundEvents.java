package com.verr1.taov.index;

import com.google.gson.JsonObject;
import com.simibubi.create.AllSoundEvents.SoundEntry;
import com.simibubi.create.AllSoundEvents.SoundEntryBuilder;
import com.verr1.taov.TaovMod;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.PlayerDirectSoundPacket;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public class TaovSoundEvents {
   public static final Map<ResourceLocation, SoundEntry> ALL = new HashMap<>();
   public static final SoundEntry DEAD_WISPER = create("dead_wisper").subtitle("Dead Wisper").category(SoundSource.AMBIENT).build();
   public static final SoundEntry COMMON_EVENT = create("common_event").subtitle("Common Event").category(SoundSource.AMBIENT).build();
   public static final SoundEntry SUPERSHIP_ALARM = create("supership_alarm").subtitle("Supership Alarm").category(SoundSource.AMBIENT).build();
   public static final SoundEntry COMBAT_WARNING = create("combat_warning").subtitle("Combat Warning").category(SoundSource.BLOCKS).build();
   public static final SoundEntry DEPLOY_VEHICLE = create("deploy_vehicle").subtitle("Deploy Vehicle").category(SoundSource.AMBIENT).build();
   public static final SoundEntry RADIO_BEEP = create("radio_beep").subtitle("Radio Beep").category(SoundSource.AMBIENT).build();
   public static final SoundEntry RADIO_BEEP_HIGH = create("radio_beep_high").subtitle("Radio Beep High").category(SoundSource.AMBIENT).build();
   public static final SoundEntry RADIO_REJECT = create("radio_reject").subtitle("Radio Reject").category(SoundSource.AMBIENT).build();
   public static final SoundEntry RADIO_REJECT_2 = create("radio_reject_2").subtitle("Radio Reject 2").category(SoundSource.AMBIENT).build();

   public static void play(SoundEvent sound, SoundSource source, ServerLevel world, Vec3 position, float radius, float f0, float f1, boolean direct) {
      ResourceLocation soundId = BuiltInRegistries.f_256894_.m_7981_(sound);

      for (ServerPlayer sp : world.m_7654_().m_6846_().m_11314_()) {
         if (!(sp.m_20182_().m_82554_(position) > (double)radius)) {
            if (direct) {
               TaovNetworks.sendToPlayer(new PlayerDirectSoundPacket(soundId, source, f0, f1), sp);
            } else {
               Holder<SoundEvent> holder = BuiltInRegistries.f_256894_.m_263177_(sound);
               sp.f_8906_
                  .m_9829_(
                     new ClientboundSoundPacket(holder, source, sp.m_20185_(), sp.m_20186_(), sp.m_20189_(), f0, f1, RandomSource.m_216327_().m_188505_())
                  );
            }
         }
      }
   }

   public static void play(SoundEvent sound, SoundSource source, ServerLevel world, Vec3 position, float radius, float f0, float f1) {
      play(sound, source, world, position, radius, f0, f1, false);
   }

   private static SoundEntryBuilder create(String id) {
      return new TaovSoundEvents.TaovSoundEntryBuilder(TaovMod.asResource(id));
   }

   public static void prepare() {
      for (SoundEntry entry : ALL.values()) {
         entry.prepare();
      }
   }

   public static void register(Consumer<SoundEntry> consumer) {
      for (SoundEntry entry : ALL.values()) {
         consumer.accept(entry);
      }
   }

   public static void registerLangEntries() {
      for (SoundEntry entry : ALL.values()) {
         if (entry.hasSubtitle()) {
            TaovMod.REGISTRATE.addRawLang(entry.getSubtitleKey(), entry.getSubtitle());
         }
      }
   }

   public static TaovSoundEvents.SoundEntryProvider provider(PackOutput output) {
      return new TaovSoundEvents.SoundEntryProvider(output);
   }

   public static class SoundEntryProvider implements DataProvider {
      private PackOutput output;

      public SoundEntryProvider(PackOutput output) {
         this.output = output;
      }

      public CompletableFuture<?> m_213708_(CachedOutput cache) {
         Path path = this.output.m_245114_().resolve("assets/taov_core");
         JsonObject json = new JsonObject();
         TaovSoundEvents.ALL.entrySet().stream().sorted(Entry.comparingByKey()).forEach(entry -> entry.getValue().write(json));
         return DataProvider.m_253162_(cache, json, path.resolve("sounds.json"));
      }

      public String m_6055_() {
         return "TAOV Core Sounds";
      }
   }

   public static class TaovSoundEntryBuilder extends SoundEntryBuilder {
      public TaovSoundEntryBuilder(ResourceLocation id) {
         super(id);
      }

      public SoundEntryBuilder addVariant(String name) {
         return this.addVariant(TaovMod.asResource(name));
      }

      public SoundEntry build() {
         SoundEntry entry = super.build();
         TaovSoundEvents.ALL.put(entry.getId(), entry);
         return entry;
      }
   }
}
