package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum CameraClipType implements Descriptive<CameraClipType> {
   RAY_ALWAYS(Component.m_237113_("ALWAYS"), ComponentUtils.literals("Always Cast Ray")),
   RAY_ON_USE(Component.m_237113_("ON USE"), ComponentUtils.literals("Cast Ray Only When Being Used")),
   NO_RAY(Component.m_237113_("NEVER"), ComponentUtils.literals("Doesn't Cast Ray")),
   SHIP_CLIP_ON(Component.m_237113_("ON"), ComponentUtils.literals("Outlines Ship")),
   SHIP_CLIP_OFF(Component.m_237113_("OFF"), ComponentUtils.literals("Doesn't Outline Ship")),
   ENTITY_TARGETED_ONLY(Component.m_237113_("TARGET ONLY"), ComponentUtils.literals("Only Outline Target Entities")),
   ENTITY_IN_VIEW(Component.m_237113_("IN VIEW"), ComponentUtils.literals("Outline All Entity In View")),
   ENTITY_NEAREST(Component.m_237113_("NEAREST"), ComponentUtils.literals("Outline Nearest Entity In View")),
   ENTITY_OFF(Component.m_237113_("OFF"), ComponentUtils.literals("Doesn't Outline Entities"));

   public static final CameraClipType[] RAY = new CameraClipType[]{RAY_ALWAYS, RAY_ON_USE, NO_RAY};
   public static final CameraClipType[] SHIP = new CameraClipType[]{SHIP_CLIP_ON, SHIP_CLIP_OFF};
   public static final CameraClipType[] ENTITY = new CameraClipType[]{ENTITY_TARGETED_ONLY, ENTITY_IN_VIEW, ENTITY_OFF, ENTITY_NEAREST};

   private CameraClipType(Component name, List<Component> description) {
      LangUtils.registerDefaultName(CameraClipType.class, this, name);
      LangUtils.registerDefaultDescription(CameraClipType.class, this, description);
   }

   private CameraClipType(List<Component> description) {
      LangUtils.registerDefaultName(CameraClipType.class, this, Component.m_237113_(this.name()));
      LangUtils.registerDefaultDescription(CameraClipType.class, this, description);
   }

   public CameraClipType self() {
      return this;
   }

   @Override
   public Class<CameraClipType> clazz() {
      return CameraClipType.class;
   }

   public static void register() {
      LangUtils.registerDefaultDescription(CameraClipType.class, ComponentUtils.literals("Camera Clip Settings"));
   }
}
