package com.yourname.radaraddon.item;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.function.Consumer;

/**
 * 车钟/舵机等：物品栏用手持 3D Geo 模型（与方块同一套 geo/贴图）。
 */
public class BridgeGeoBlockItem extends BlockItem implements GeoItem {

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ResourceLocation modelLoc;
    private final ResourceLocation textureLoc;
    private final ResourceLocation animLoc;

    public BridgeGeoBlockItem(Block block, Item.Properties properties, String assetName) {
        super(block, properties);
        this.modelLoc = new ResourceLocation("radaraddon", "geo/" + assetName + ".geo.json");
        this.textureLoc = new ResourceLocation("radaraddon", "textures/block/" + assetName + ".png");
        this.animLoc = new ResourceLocation("radaraddon", "animations/" + assetName + ".animation.json");
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private GeoItemRenderer<BridgeGeoBlockItem> renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new GeoItemRenderer<>(new GeoModel<>() {
                        @Override
                        public ResourceLocation getModelResource(BridgeGeoBlockItem animatable) {
                            return modelLoc;
                        }

                        @Override
                        public ResourceLocation getTextureResource(BridgeGeoBlockItem animatable) {
                            return textureLoc;
                        }

                        @Override
                        public ResourceLocation getAnimationResource(BridgeGeoBlockItem animatable) {
                            return animLoc;
                        }
                    });
                }
                return renderer;
            }
        });
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }
}
