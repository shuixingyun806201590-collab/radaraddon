package com.verr1.taov.foundation.client.hud;

import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.hud.objects.AimLeadGuiObject;
import com.verr1.taov.foundation.client.hud.objects.BombCCIPGuiObject;
import com.verr1.taov.foundation.client.hud.objects.GunCrosshairGuiObject;
import com.verr1.taov.foundation.client.hud.objects.RocketCCIPGuiObject;
import com.verr1.taov.foundation.ui.element.DirectionEnum;
import com.verr1.taov.index.blocks.TaovWeaponBlocks;
import com.verr1.taov.items.master_goggle.MasterGoggleItem;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.network.synchronizer.INetworkItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.joml.Vector3dc;

public class ClientMasterGoggle {
   private final AimLeadGuiObject lead = new AimLeadGuiObject();
   private final RocketCCIPGuiObject rkt = new RocketCCIPGuiObject();
   private final BombCCIPGuiObject bmb = new BombCCIPGuiObject();
   private final GunCrosshairGuiObject gun = new GunCrosshairGuiObject();
   private long currentCcipTarget = 0L;
   private long currentDragged = 0L;
   private long currentAbs = 0L;
   private boolean abs_rkt = false;
   private boolean abs_bmb = false;
   private boolean abs_gun = false;
   private boolean activeTrack = false;

   public void tick() {
      if (this.goggleOn()) {
         TaovClient.WORLD_OBJECT_HUD.activateObject("master_goggle_ccip_rkt", this.rkt, 60);
         TaovClient.WORLD_OBJECT_HUD.activateObject("master_goggle_ccip_bmb", this.bmb, 60);
         TaovClient.WORLD_OBJECT_HUD.activateObject("master_goggle_ccip_gun", this.gun, 60);
         this.updateTossSource();
         this.updateGoggleSettings();
         this.updateDefaultToCcip();
      }
   }

   public void updateTossSource() {
      Player p = Minecraft.m_91087_().f_91074_;
      if (p != null) {
         this.currentDragged = ProjectileTracker.info(p);
      }
   }

   public void setCcipTarget(long currentCcipTarget) {
      this.currentCcipTarget = currentCcipTarget;
   }

   public void setActiveTrack(boolean activeTrack) {
      this.activeTrack = activeTrack;
   }

   public void updateGoggleSettings() {
      Player player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         ItemStack stack = player.m_6844_(EquipmentSlot.HEAD);
         if (stack.m_150930_(TaovWeaponBlocks.MASTER_GOGGLE.m_5456_()) && stack.m_41720_() instanceof INetworkItem nItem) {
            long var39 = nItem.get(stack, MasterGoggleItem.K_SHIP);
            double c_rkt = nItem.get(stack, MasterGoggleItem.K_C_RKT);
            double g_rkt = nItem.get(stack, MasterGoggleItem.K_G_RKT);
            double vt_rkt = nItem.get(stack, MasterGoggleItem.K_TV_RKT);
            double vss_rkt = nItem.get(stack, MasterGoggleItem.K_VSS_RKT);
            double tht_rkt = nItem.get(stack, MasterGoggleItem.K_THT_RKT);
            boolean en_rkt = nItem.get(stack, MasterGoggleItem.K_EN_RKT);
            double c_bmb = nItem.get(stack, MasterGoggleItem.K_C_BMB);
            double g_bmb = nItem.get(stack, MasterGoggleItem.K_G_BMB);
            double vt_bmb = nItem.get(stack, MasterGoggleItem.K_TV_BMB);
            boolean en_bmb = nItem.get(stack, MasterGoggleItem.K_EN_BMB);
            double c_gun = nItem.get(stack, MasterGoggleItem.K_C_GUN);
            double g_gun = nItem.get(stack, MasterGoggleItem.K_G_GUN);
            double vt_gun = nItem.get(stack, MasterGoggleItem.K_TV_GUN);
            boolean en_gun = nItem.get(stack, MasterGoggleItem.K_EN_GUN);
            double rad = nItem.get(stack, MasterGoggleItem.K_RADIUS);
            DirectionEnum dir_gun = nItem.get(stack, MasterGoggleItem.K_DIR_GUN);
            Vector3dc off_gun = (Vector3dc)nItem.get(stack, MasterGoggleItem.K_OFF_GUN);
            DirectionEnum dir_bmb = nItem.get(stack, MasterGoggleItem.K_DIR_BMB);
            Vector3dc off_bmb = (Vector3dc)nItem.get(stack, MasterGoggleItem.K_OFF_BMB);
            DirectionEnum dir_rkt = nItem.get(stack, MasterGoggleItem.K_DIR_RKT);
            Vector3dc off_rkt = (Vector3dc)nItem.get(stack, MasterGoggleItem.K_OFF_RKT);
            this.currentAbs = var39;
            this.abs_rkt = nItem.get(stack, MasterGoggleItem.K_ABS_RKT);
            this.abs_gun = nItem.get(stack, MasterGoggleItem.K_ABS_GUN);
            this.abs_bmb = nItem.get(stack, MasterGoggleItem.K_ABS_BMB);
            this.rkt.setBallistics(c_rkt, g_rkt, vt_rkt, vss_rkt, tht_rkt, dir_rkt.wrapped, off_rkt);
            this.bmb.setBallistics(c_bmb, g_bmb, vt_bmb, dir_bmb.wrapped, off_bmb);
            this.bmb.setRenderRadius(rad);
            this.gun.setBallistics(c_gun, g_gun, vt_gun, dir_gun.wrapped, off_gun);
            this.rkt.setActive(en_rkt);
            this.bmb.setActive(en_bmb);
            this.gun.setActive(en_gun);
         }
      }
   }

   public boolean goggleOn() {
      Player player = Minecraft.m_91087_().f_91074_;
      return player == null ? false : player.m_6844_(EquipmentSlot.HEAD).m_150930_(TaovWeaponBlocks.MASTER_GOGGLE.m_5456_());
   }

   public ClientShipTracker ccipTarget() {
      return ClientShipTracker.computeIfAbsent(this.currentCcipTarget);
   }

   public ClientShipTracker tossSource() {
      return ClientShipTracker.computeIfAbsent(this.currentDragged);
   }

   public void updateDefaultToCcip() {
      boolean sameCluster = this.currentAbs == this.currentDragged || TaovClient.CLUSTER_PROXY.sameCluster(this.currentAbs, this.currentDragged);
      this.rkt.track(this.abs_rkt && sameCluster ? this.currentAbs : this.currentDragged);
      this.rkt.setTargetY(clientHeight());
      this.bmb.track(this.abs_bmb && sameCluster ? this.currentAbs : this.currentDragged);
      this.bmb.setTargetY(clientHeight());
      this.gun.fireFrom(this.abs_gun && sameCluster ? this.currentAbs : this.currentDragged);
   }

   public void updateLeadToCcip() {
      this.rkt.track(this.currentDragged);
      this.rkt.setTargetY(this.ccipTarget().getTransform().getPositionInWorld().y());
   }

   public void updateCcipToLead() {
      this.lead.track(this.currentCcipTarget);
      this.lead.setLead(0.0);
   }

   public static double clientHeight() {
      Player player = Minecraft.m_91087_().f_91074_;
      Level world = Minecraft.m_91087_().f_91073_;
      return player != null && world != null
         ? (double)world.m_6924_(Types.WORLD_SURFACE, (int)player.m_20182_().m_7096_(), (int)player.m_20182_().m_7094_())
         : 0.0;
   }
}
