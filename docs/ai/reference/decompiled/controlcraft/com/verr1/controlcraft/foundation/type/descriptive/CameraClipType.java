/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.type.descriptive;

import com.verr1.controlcraft.content.gui.layouts.api.Descriptive;
import com.verr1.controlcraft.utils.ComponentUtils;
import com.verr1.controlcraft.utils.LangUtils;
import java.util.List;
import net.minecraft.network.chat.Component;

public enum CameraClipType implements Descriptive<CameraClipType>
{
    RAY_ALWAYS((Component)Component.m_237113_((String)"ALWAYS"), ComponentUtils.literals("Always Cast Ray")),
    RAY_ON_USE((Component)Component.m_237113_((String)"ON USE"), ComponentUtils.literals("Cast Ray Only When Being Used")),
    NO_RAY((Component)Component.m_237113_((String)"NEVER"), ComponentUtils.literals("Doesn't Cast Ray")),
    SHIP_CLIP_ON((Component)Component.m_237113_((String)"ON"), ComponentUtils.literals("Outlines Ship")),
    SHIP_CLIP_OFF((Component)Component.m_237113_((String)"OFF"), ComponentUtils.literals("Doesn't Outline Ship")),
    ENTITY_TARGETED_ONLY((Component)Component.m_237113_((String)"TARGET ONLY"), ComponentUtils.literals("Only Outline Target Entities")),
    ENTITY_IN_VIEW((Component)Component.m_237113_((String)"IN VIEW"), ComponentUtils.literals("Outline All Entity In View")),
    ENTITY_NEAREST((Component)Component.m_237113_((String)"NEAREST"), ComponentUtils.literals("Outline Nearest Entity In View")),
    ENTITY_OFF((Component)Component.m_237113_((String)"OFF"), ComponentUtils.literals("Doesn't Outline Entities"));

    public static final CameraClipType[] RAY;
    public static final CameraClipType[] SHIP;
    public static final CameraClipType[] ENTITY;

    private CameraClipType(Component name, List<Component> description) {
        LangUtils.registerDefaultName(CameraClipType.class, this, name);
        LangUtils.registerDefaultDescription(CameraClipType.class, this, description);
    }

    private CameraClipType(List<Component> description) {
        LangUtils.registerDefaultName(CameraClipType.class, this, (Component)Component.m_237113_((String)this.name()));
        LangUtils.registerDefaultDescription(CameraClipType.class, this, description);
    }

    @Override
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

    static {
        RAY = new CameraClipType[]{RAY_ALWAYS, RAY_ON_USE, NO_RAY};
        SHIP = new CameraClipType[]{SHIP_CLIP_ON, SHIP_CLIP_OFF};
        ENTITY = new CameraClipType[]{ENTITY_TARGETED_ONLY, ENTITY_IN_VIEW, ENTITY_OFF, ENTITY_NEAREST};
    }
}

