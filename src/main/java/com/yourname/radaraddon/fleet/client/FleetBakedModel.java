package com.yourname.radaraddon.fleet.client;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import java.util.List;
public record FleetBakedModel(EntityModel<Entity> model,ModelPart root,List<ModelPart> parts) {}
