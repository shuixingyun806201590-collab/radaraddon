package com.verr1.taov.foundation.ui.screens;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedRocketProjectileProperties;
import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.api.SizedScreenElement;
import com.verr1.controlcraft.content.gui.layouts.api.TitleLabelProvider;
import com.verr1.controlcraft.content.gui.layouts.element.general.BooleanUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.DoubleUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.OptionUIField;
import com.verr1.controlcraft.content.gui.layouts.element.general.Vector3dUIField;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponEnum;
import com.verr1.taov.foundation.ui.TaovUIContents;
import com.verr1.taov.foundation.ui.element.DirectionEnum;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.MasterGoggleSettingsPacket;
import com.verr1.taov.util.RecordReflectionUtils;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public class MasterGoggleScreen extends AbstractSimiScreen {
   private final OptionUIField<AIWeaponEnum> weaponTypes = new OptionUIField(
      BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, AIWeaponEnum.class, TaovUIContents.WEAPON.title()
   );
   private final DoubleUIField drag = new DoubleUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.DRAG_RATIO);
   private final DoubleUIField grav = new DoubleUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.GRAVITY_RATIO);
   private final DoubleUIField vToss = new DoubleUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.V_TOSS);
   private final DoubleUIField vss = new DoubleUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.VSS);
   private final DoubleUIField tht = new DoubleUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.THT);
   private final BooleanUIField rocket = new BooleanUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.ROCKET);
   private final OptionUIField<DirectionEnum> direction = new OptionUIField(
      BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, DirectionEnum.class, TaovUIContents.TOSS_DIRECTION_GUN.title()
   );
   private final Vector3dUIField offset = new Vector3dUIField(BlockPos.f_121853_, SharedKeys.PLACE_HOLDER, TaovUIContents.TOSS_OFFSET_GUN, 35);
   private final GridLayout fullLayout = new GridLayout();
   public final SizedScreenElement background = ControlCraftGuiTextures.SIMPLE_BACKGROUND_QUARTER;

   public MasterGoggleScreen(double c, double g, double vt, double vss, double tht, boolean rocket, Direction direction, Vector3dc offset) {
      this.drag.writeGUI(c);
      this.grav.writeGUI(g);
      this.vToss.writeGUI(vt);
      this.rocket.writeGUI(rocket);
      this.vss.writeGUI(vss);
      this.tht.writeGUI(tht);
      this.direction.writeGUI(DirectionEnum.of(direction));
      this.offset.writeGUI(new Vector3d(MathUtils.clampDigit(offset.x(), 3), MathUtils.clampDigit(offset.y(), 3), MathUtils.clampDigit(offset.z(), 3)));
      this.weaponTypes.onOptionSwitch((self, type) -> fetchArgs(this, type));
   }

   protected void m_7856_() {
      this.setWindowSize(this.background.width(), this.background.height());
      super.m_7856_();
      this.weaponTypes.onScreenInit();
      this.drag.onScreenInit();
      this.grav.onScreenInit();
      this.tht.onScreenInit();
      this.vss.onScreenInit();
      this.direction.onScreenInit();
      this.vToss.onScreenInit();
      this.offset.onScreenInit();
      this.rocket.onScreenInit();
      int index = 0;
      this.fullLayout.m_264379_(this.weaponTypes.layout(), index++, 0);
      this.fullLayout.m_264379_(this.direction.layout(), index++, 0);
      this.fullLayout.m_264379_(this.vToss.layout(), index++, 0);
      this.fullLayout.m_264379_(this.drag.layout(), index++, 0);
      this.fullLayout.m_264379_(this.grav.layout(), index++, 0);
      this.fullLayout.m_264379_(this.offset.layout(), index++, 0);
      this.fullLayout.m_264379_(this.rocket.layout(), index++, 0);
      this.fullLayout.m_264379_(this.vss.layout(), index++, 0);
      this.fullLayout.m_264379_(this.tht.layout(), index++, 0);
      this.fullLayout.m_264152_(this.guiLeft + 12, this.guiTop + 8);
      Converter.alignLabel(new TitleLabelProvider[]{this.drag, this.grav, this.vToss});
      Converter.alignLabel(new TitleLabelProvider[]{this.vss, this.tht});
      this.fullLayout.m_267750_(4);
      this.fullLayout.m_264036_();
      this.fullLayout.m_264134_(w -> {
         if (w != null) {
            this.m_142416_(w);
         }
      });
   }

   public void m_7379_() {
      super.m_7379_();
      TaovNetworks.CHANNEL
         .sendToServer(
            new MasterGoggleSettingsPacket(
               (Double)this.drag.readGUI(),
               (Double)this.grav.readGUI(),
               (Double)this.vToss.readGUI(),
               (Double)this.vss.readGUI(),
               (Double)this.tht.readGUI(),
               ((DirectionEnum)this.direction.readGUI()).wrapped,
               this.offset.readGUI(),
               this.rocket.readGUI()
            )
         );
   }

   protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
      this.background.render(graphics, this.guiLeft, this.guiTop);
   }

   public static MasterGoggleScreen.BallisticData of(AIWeaponEnum type) {
      return new MasterGoggleScreen.BallisticData(0.0, 0.0, 0.0);
   }

   public static void fetchArgs(MasterGoggleScreen self, AIWeaponEnum type) {
      Object property = type.factory().property();
      Optional<BallisticPropertiesComponent> ballisticOpt = RecordReflectionUtils.findBallistics(property);
      double c = 0.0;
      double g = 0.0;
      if (ballisticOpt.isPresent()) {
         BallisticPropertiesComponent ballistic = ballisticOpt.get();
         c = ballistic.drag();
         g = ballistic.gravity();
      }

      double tht = 0.0;
      double vss = 0.0;
      boolean isRocket = false;
      if (property instanceof RackedRocketProjectileProperties rocket) {
         tht = (double)rocket.thrustTime();
         vss = (double)rocket.steadyStateVel();
         isRocket = true;
      }

      self.rocket.writeGUI(isRocket);
      self.tht.writeGUI(tht);
      self.vss.writeGUI(vss);
      self.grav.writeGUI(g);
      self.drag.writeGUI(c);
   }

   static record BallisticArgs(double c, double g, double tht, double vss, boolean isRocket) {
   }

   public static record BallisticData(double c, double g, double vt) {
   }
}
