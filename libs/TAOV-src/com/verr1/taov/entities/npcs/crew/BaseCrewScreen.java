package com.verr1.taov.entities.npcs.crew;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.verr1.taov.util.TaovGUIUtil;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class BaseCrewScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.crew";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private final int entityId;
   private CrewProperties props;
   private float health;
   private float maxHealth;

   public BaseCrewScreen(int entityId, CrewProperties props, float health, float maxHealth) {
      super(Component.m_237115_("screen.taov_core.crew.title"));
      this.entityId = entityId;
      this.props = props;
      this.health = health;
      this.maxHealth = maxHealth;
   }

   public void refresh(CrewProperties props, float health, float maxHealth) {
      this.props = props;
      this.health = health;
      this.maxHealth = maxHealth;
      this.m_232761_();
   }

   public int getEntityId() {
      return this.entityId;
   }

   protected void m_7856_() {
      this.setWindowSize(260, 220);
      super.m_7856_();
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + this.windowWidth, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.crew.title"), x + 10, y + 10, 723723, false);
      g.m_280509_(x + 6, y + 22, x + this.windowWidth - 6, y + 23, -2009910477);
      int lx = x + 12;
      int ly = y + 28;
      int step = 14;
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.crew.health", new Object[]{String.format("%.1f", this.health), String.format("%.1f", this.maxHealth)}),
         lx,
         ly,
         11141120,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_(
            "screen.taov_core.crew.profession", new Object[]{Component.m_237115_("profession.taov_core." + this.props.profession.name().toLowerCase())}
         ),
         lx,
         ly + step,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.crew.cleverness", new Object[]{String.format("%.1f", this.props.crewAttributes.cleverness())}),
         lx,
         ly + step * 2,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.crew.strength", new Object[]{String.format("%.1f", this.props.crewAttributes.strength())}),
         lx,
         ly + step * 3,
         723723,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.crew.swiftness", new Object[]{String.format("%.1f", this.props.crewAttributes.swiftness())}),
         lx,
         ly + step * 4,
         723723,
         false
      );
      int maxLevel = this.props.profession.getMaxProfessionLevel(this.props.crewAttributes);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.crew.max_level", new Object[]{maxLevel}), lx, ly + step * 5, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.crew.level", new Object[]{this.props.professionLevel}), lx, ly + step * 6, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.crew.experience", new Object[]{this.props.experience}), lx, ly + step * 7, 723723, false);
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.crew.saturation", new Object[]{String.format("%.1f", this.props.saturation)}),
         lx,
         ly + step * 8,
         8930304,
         false
      );
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.crew.sanitary", new Object[]{String.format("%.1f", this.props.sanitary)}),
         lx,
         ly + step * 9,
         26248,
         false
      );
   }

   public boolean m_7043_() {
      return false;
   }
}
