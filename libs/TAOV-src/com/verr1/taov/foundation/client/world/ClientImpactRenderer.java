package com.verr1.taov.foundation.client.world;

import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.hud.ClientMasterGoggle;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.items.ballistic_helmet.BallisticHelmet;
import com.verr1.taov.util.TaovClientUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class ClientImpactRenderer {
   private final GroundImpactWorldObject impactObject = new GroundImpactWorldObject();

   public GroundImpactWorldObject renderObject() {
      return this.impactObject;
   }

   public void tick() {
      if (this.goggleOn()) {
         this.updateBallistic();
         this.updateTargetY();
         TaovClient.WORLD_RENDERER.activateObject("ground_impact", this.impactObject, 5);
      }
   }

   public boolean goggleOn() {
      Player player = Minecraft.m_91087_().f_91074_;
      return player == null ? false : player.m_6844_(EquipmentSlot.HEAD).m_150930_((Item)TaovItems.BALLISTIC_HELMET_V2.get());
   }

   public void updateTargetY() {
      this.renderObject().setTargetY(ClientMasterGoggle.clientHeight());
   }

   public void updateBallistic() {
      Player p = TaovClientUtils.player();
      if (p != null) {
         ItemStack stack = p.m_6844_(EquipmentSlot.HEAD);
         if (stack.m_41720_() instanceof BallisticHelmet networkItem) {
            double c = networkItem.get(stack, BallisticHelmet.K_C);
            double g = networkItem.get(stack, BallisticHelmet.K_G);
            double vss = networkItem.get(stack, BallisticHelmet.K_VSS);
            double vt = networkItem.get(stack, BallisticHelmet.K_TV);
            double tht = networkItem.get(stack, BallisticHelmet.K_THT);
            boolean rocket = networkItem.get(stack, BallisticHelmet.K_ROCKET);
            this.impactObject.setBallistics(c, g, vt, vss, tht, rocket);
         }
      }
   }
}
