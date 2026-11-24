package com.verr1.taov.foundation.client.hud;

import com.verr1.taov.TaovClient;
import com.verr1.taov.blocks.radar.RadarBlockEntity;
import com.verr1.taov.foundation.client.TaovClientHud;
import com.verr1.taov.foundation.client.hud.objects.ShipDistanceGuiObject;
import com.verr1.taov.util.VariableTicker;
import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ClientRadarView {
   private final ClientRadar radar = new ClientRadar();
   private final Map<Long, ShipDistanceGuiObject> objects = new HashMap<>();
   private final VariableTicker lazyTicker = new VariableTicker(this::lazyTick);
   private final VariableTicker lazyLogger = new VariableTicker(this::lazyLog);
   public static final Style ALIAS = Style.f_131099_.m_131140_(ChatFormatting.AQUA);
   public static final Style HOSTILE = Style.f_131099_.m_131140_(ChatFormatting.RED);

   public ClientRadar radar() {
      return this.radar;
   }

   public ShipDistanceGuiObject getOrCreateAlias(long id) {
      return this.objects.computeIfAbsent(id, k -> new ShipDistanceGuiObject(id).withStyle(ALIAS));
   }

   public ShipDistanceGuiObject getOrCreateHostile(long id) {
      return this.objects.computeIfAbsent(id, k -> new ShipDistanceGuiObject(id).withStyle(HOSTILE));
   }

   public void activateAliasDistObject(long id, int tick) {
      TaovClient.WORLD_OBJECT_HUD.activateObject(TaovClientHud.createShipDistKey(id), this.getOrCreateAlias(id), tick);
   }

   public void activateHostileDistObject(long id, int tick) {
      TaovClient.WORLD_OBJECT_HUD.activateObject(TaovClientHud.createShipDistKey(id), this.getOrCreateHostile(id), tick);
   }

   public void activateUpdate(long id) {
      Optional.ofNullable(this.objects.get(id)).ifPresent(ShipDistanceGuiObject::activate);
   }

   public void lazyTick(VariableTicker.TickCallback callback) {
      this.radar.acquire();
      callback.setCooldownTicks(4);
   }

   public void lazyLog(VariableTicker.TickCallback callback) {
      List<RadarBlockEntity.Acquired> acquired = this.radar.visible();
      callback.setCooldownSeconds(10);
   }

   public void tick() {
      this.lazyLogger.tick();
      this.lazyTicker.tick();
      if (this.radar.trackedId() != -1L && !this.radar.expired()) {
         this.radar.mainPedalDirection().tick();
         List<RadarBlockEntity.Acquired> acquired = this.radar.visible();
         acquired.forEach(ac -> {
            this.activateUpdate(ac.id());
            if (!ac.isAI()) {
               this.activateAliasDistObject(ac.id(), 40);
            } else {
               this.activateHostileDistObject(ac.id(), 40);
            }
         });
         this.radar.mainPedalDirection().viewVector();
         this.tickDebugView(this.radar);
         this.objects.values().removeIf(ShipDistanceGuiObject::isRemoved);
      }
   }

   public void tickDebugView(ClientRadar r) {
      Vector3dc vw = r.viewVector();
      Vector3dc p = r.antennaWorldPosition();
      TaovClient.RENDERER.renderLine(p, p.fma(5.0, vw, new Vector3d()), 1.0, this.hashCode(), Color.GREEN);
   }
}
