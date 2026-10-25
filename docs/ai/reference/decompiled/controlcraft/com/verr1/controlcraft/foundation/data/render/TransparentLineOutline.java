/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.blaze3d.vertex.PoseStack
 *  com.mojang.blaze3d.vertex.VertexConsumer
 *  com.simibubi.create.AllSpecialTextures
 *  com.simibubi.create.foundation.outliner.LineOutline
 *  com.simibubi.create.foundation.render.RenderTypes
 *  com.simibubi.create.foundation.render.SuperRenderTypeBuffer
 *  net.minecraft.resources.ResourceLocation
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Vector4f
 */
package com.verr1.controlcraft.foundation.data.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllSpecialTextures;
import com.simibubi.create.foundation.outliner.LineOutline;
import com.simibubi.create.foundation.render.RenderTypes;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

public class TransparentLineOutline
extends LineOutline {
    public void render(PoseStack ms, SuperRenderTypeBuffer buffer, Vec3 camera, float pt) {
        float width = this.params.getLineWidth();
        if (width == 0.0f) {
            return;
        }
        VertexConsumer consumer = buffer.m_6299_(RenderTypes.getOutlineTranslucent((ResourceLocation)AllSpecialTextures.BLANK.getLocation(), (boolean)true));
        this.params.loadColor(this.colorTemp);
        Vector4f color = this.colorTemp;
        int lightmap = 0xF000F0;
        boolean disableLineNormals = false;
        this.renderInner(ms, consumer, camera, pt, width, color, lightmap, disableLineNormals);
    }
}

