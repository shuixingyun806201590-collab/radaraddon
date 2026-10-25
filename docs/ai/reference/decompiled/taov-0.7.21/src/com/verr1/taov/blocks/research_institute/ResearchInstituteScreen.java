package com.verr1.taov.blocks.research_institute;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.research_institute.ResearchInstituteResearchC2S;
import com.verr1.taov.network.packets.research_institute.ResearchInstituteSummonC2S;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovTechTreeUtils;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public class ResearchInstituteScreen extends AbstractSimiScreen {
   private String team;
   private String treeName;
   int stackSize = 0;
   private final Map<Long, AbstractTechUnit> techTree;
   private TaovTeamTechTreeData techTreeData;
   private LongSet playerTech;
   int playerLevel = 0;
   private BlockPos pos;
   private String techName;
   ResourceLocation treeBackground;
   private ResourceLocation mouseGraph = new ResourceLocation("minecraft", "air");
   private boolean hasGraph = false;
   private Label title;
   private Label pageLabel;
   private IconButton prevBtn;
   private IconButton nextBtn;
   public static final String TECHTREE_LANG = "screen.taov_core.research_institute";
   private static final int ROWS = 10;
   private int page = 0;
   private final List<IconButton> refreshableButtons = new ArrayList<>();

   public ResearchInstituteScreen(
      BlockPos pos, Map<Long, AbstractTechUnit> techTree, String team, TaovTeamTechTreeData techTreeData, String treeName, int playerLevel
   ) {
      super(Component.m_237115_("screen.taov_core.research_institute"));
      this.team = team;
      this.techTree = techTree;
      this.techTreeData = techTreeData;
      this.playerTech = techTreeData.techTrees.get(treeName);
      this.treeName = treeName;
      this.playerLevel = playerLevel;
      this.pos = pos;
      this.techName = TaovGUIUtil.afterColon(treeName);
      this.treeBackground = new ResourceLocation("taov_core", "textures/gui/" + this.techName + "_background.png");
      if (this.playerTech == null) {
         this.playerTech = new LongOpenHashSet();
      }
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      this.title = new Label(x + 10, y + 10, Component.m_237113_("Research Institute")).withShadow();
      this.title.text = Component.m_237115_("screen.taov_core.research_institute." + this.techName + ".title");
      this.m_142416_(this.title);
      Button claim = Button.m_253074_(
            Component.m_237115_("screen.taov_core.research_institute.summon_button"),
            btn -> TaovNetworks.CHANNEL.sendToServer(new ResearchInstituteSummonC2S(this.pos))
         )
         .m_252987_(x + 335, y + 278, 60, 15)
         .m_253136_();
      this.m_142416_(claim);
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      if (TaovGUIUtil.hasTexture(this.treeBackground)) {
         TaovGUIUtil.drawGraph(this.treeBackground, g, x, y, x + w, y + this.windowHeight);
      } else {
         TaovGUIUtil.drawGraph(TaovGUIUtil.RESEARCH_BACKGROUND, g, x, y, x + w, y + this.windowHeight);
      }

      this.refreshableButtons.forEach(x$0 -> this.m_169411_(x$0));
      this.refreshableButtons.clear();
      this.hasGraph = false;
      g.m_280614_(
         this.f_96547_,
         Component.m_237110_("screen.taov_core.research_institute.research_points", new Object[]{this.techTreeData.research_points}),
         x + 250,
         y + 10,
         723723,
         false
      );
      TaovGUIUtil.renderHoverTooltipWrapped(
         g, this.f_96547_, Component.m_237115_("screen.taov_core.research_institute.research_points.info"), 100, mouseX, mouseY, x + 250, y + 10, 60, 15
      );

      for (AbstractTechUnit tech : this.techTree.values()) {
         Vec3i techPos = TaovTechTreeUtils.toGUICoord(tech.coordinate);
         Component researchStatus = Component.m_237115_("screen.taov_core.research_institute.researchable").m_130940_(ChatFormatting.GOLD);
         boolean researchable = true;
         if (this.playerTech.contains(tech.coordinate.toLong())) {
            TaovGUIUtil.drawGraph(
               TaovGUIUtil.ICON_RESEARCHED,
               g,
               x + techPos.m_123341_() - 2,
               y + techPos.m_123342_() - 2,
               x + techPos.m_123341_() + 18,
               y + techPos.m_123342_() + 18
            );
            researchable = false;
            researchStatus = Component.m_237115_("screen.taov_core.research_institute.researched").m_130940_(ChatFormatting.GREEN);
         }

         for (TechCoordinate prerequisite : tech.prerequisites) {
            Vec3i prePos = TaovTechTreeUtils.toGUICoord(prerequisite);
            if (researchable && !this.playerTech.contains(prerequisite.toLong())) {
               TaovGUIUtil.drawGraph(
                  TaovGUIUtil.ICON_LOCKED,
                  g,
                  x + techPos.m_123341_() - 2,
                  y + techPos.m_123342_() - 2,
                  x + techPos.m_123341_() + 18,
                  y + techPos.m_123342_() + 18
               );
               researchable = false;
               researchStatus = Component.m_237115_("screen.taov_core.research_institute.not_researchable").m_130940_(ChatFormatting.RED);
               TaovGUIUtil.drawLineWithIndent(
                  x + prePos.m_123341_() + 10, y + prePos.m_123342_() + 10, x + techPos.m_123341_() + 10, y + techPos.m_123342_() + 10, 1, Color.GRAY, g, 8
               );
            } else {
               TaovGUIUtil.drawLineWithIndent(
                  x + prePos.m_123341_() + 10, y + prePos.m_123342_() + 10, x + techPos.m_123341_() + 10, y + techPos.m_123342_() + 10, 1, Color.WHITE, g, 8
               );
            }
         }

         if (researchable) {
            IconButton researchButton = new IconButton(x + techPos.m_123341_() - 1, y + techPos.m_123342_() - 1, AllIcons.I_NONE);
            this.m_142416_(researchButton);
            researchButton.withCallback(() -> {
               if (this.techTreeData.research_points >= tech.cost && this.playerLevel >= tech.requiredLevel) {
                  this.playerTech.add(tech.coordinate.toLong());
                  this.techTreeData.research_points = this.techTreeData.research_points - tech.cost;
                  TaovNetworks.CHANNEL.sendToServer(new ResearchInstituteResearchC2S(this.pos, tech, this.treeName));
               }
            });
            this.refreshableButtons.add(researchButton);
         }

         this.drawStack(g, tech.displayIcon, x + techPos.m_123341_(), y + techPos.m_123342_());
         if (isMouseIn(mouseX, mouseY, x + techPos.m_123341_(), y + techPos.m_123342_(), 20, 20)) {
            List<Component> toDisplay = new ArrayList<>();
            toDisplay.add(researchStatus);
            toDisplay.addAll(tech.getDisplayInfo());
            TaovGUIUtil.renderTooltipWrapped(g, this.f_96547_, toDisplay, 180, mouseX, mouseY);
            ResourceLocation graph = new ResourceLocation("taov_core", "textures/tech_tree/" + this.techName + "/" + tech.name.replace(".", "/") + ".png");
            if (TaovGUIUtil.hasTexture(graph)) {
               this.mouseGraph = graph;
               this.hasGraph = true;
            }
         }
      }

      if (this.hasGraph) {
         TaovGUIUtil.drawGraph(this.mouseGraph, g, x - 100, y + 20, x - 10, y + 110);
      }
   }

   private static boolean isMouseIn(int mx, int my, int left, int top, int w, int h) {
      return mx >= left && mx < left + w && my >= top && my < top + h;
   }

   private void drawStack(GuiGraphics g, ItemStack stack, int ix, int iy) {
      g.m_280480_(stack, ix, iy);
      g.m_280370_(this.f_96547_, stack, ix, iy);
   }

   public boolean m_7043_() {
      return false;
   }
}
