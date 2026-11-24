package com.verr1.taov.foundation.debug.render;

import com.simibubi.create.CreateClient;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3dc;

public class ClientDbRenderer implements IDbRenderer {
   @OnlyIn(Dist.CLIENT)
   @Override
   public void renderBox(Vector3dc position, double scale, double t, int color, Object token) {
      CreateClient.OUTLINER.showAABB(token, ValkyrienSkies.toMinecraft(MathUtils.centerWithRadius(position, scale)), (int)t).lineWidth(0.0625F).colored(color);
   }

   @Override
   public void renderLine(Vector3dc start, Vector3dc end, double scale, int color, Object token) {
      CreateClient.OUTLINER
         .showLine(token, ValkyrienSkies.toMinecraft(start), ValkyrienSkies.toMinecraft(end))
         .colored(color)
         .lineWidth((float)(0.0625 * scale));
   }
}
