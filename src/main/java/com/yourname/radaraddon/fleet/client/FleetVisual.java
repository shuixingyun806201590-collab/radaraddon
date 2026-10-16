package com.yourname.radaraddon.fleet.client;
import com.yourname.radaraddon.fleet.client.model.*;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.Entity;
import net.minecraft.resources.ResourceLocation;
import java.util.function.*;
public enum FleetVisual {
 MINE_CART(ModelMineCartLoaded.LAYER_LOCATION,ModelMineCartLoaded::createBodyLayer,ModelMineCartLoaded::new),
 MINE_RAIL_RELEASE(ModelMineRailRelease.LAYER_LOCATION,ModelMineRailRelease::createBodyLayer,ModelMineRailRelease::new),
 MINE_RAIL_EXTENSION(ModelMineRailExtension.LAYER_LOCATION,ModelMineRailExtension::createBodyLayer,ModelMineRailExtension::new),
 MINE_RAIL_REAR(ModelMineRailRear.LAYER_LOCATION,ModelMineRailRear::createBodyLayer,ModelMineRailRear::new),
 R37M(ModelR37m.LAYER_LOCATION,ModelR37m::createBodyLayer,ModelR37m::new),
 AIM260(ModelAim260a.LAYER_LOCATION,ModelAim260a::createBodyLayer,ModelAim260a::new),
 AIM54(ModelAim54c.LAYER_LOCATION,ModelAim54c::createBodyLayer,ModelAim54c::new),
 KH31P(ModelKh31p.LAYER_LOCATION,ModelKh31p::createBodyLayer,ModelKh31p::new),
 KH58(ModelKh58.LAYER_LOCATION,ModelKh58::createBodyLayer,ModelKh58::new),
 LD10(ModelLd10.LAYER_LOCATION,ModelLd10::createBodyLayer,ModelLd10::new),
 KH38MT(ModelKh38mt.LAYER_LOCATION,ModelKh38mt::createBodyLayer,ModelKh38mt::new),
 ESSM(ModelRim162Essm.LAYER_LOCATION,ModelRim162Essm::createBodyLayer,ModelRim162Essm::new),
 SM6(ModelSm6Launch.LAYER_LOCATION,ModelSm6Launch::createBodyLayer,ModelSm6Launch::new),
 SM6_FLIGHT(ModelSm6Flight.LAYER_LOCATION,ModelSm6Flight::createBodyLayer,ModelSm6Flight::new),
 SM6_BOOSTER(ModelSm6Booster.LAYER_LOCATION,ModelSm6Booster::createBodyLayer,ModelSm6Booster::new),
 SM6_STOWED(ModelSm6Stowed.LAYER_LOCATION,ModelSm6Stowed::createBodyLayer,ModelSm6Stowed::new),
 SM6_TUBE(ModelSm6Canister.LAYER_LOCATION,ModelSm6Canister::createBodyLayer,ModelSm6Canister::new),
 MK41_SINGLE(ModelMk41Single.LAYER_LOCATION,ModelMk41Single::createBodyLayer,ModelMk41Single::new),
 MK41_EIGHT(ModelMk41Eight.LAYER_LOCATION,ModelMk41Eight::createBodyLayer,ModelMk41Eight::new),
 MK41_DECK(ModelMk41Deck.LAYER_LOCATION,ModelMk41Deck::createBodyLayer,ModelMk41Deck::new),
 CONTACT_MINE(ModelWw2ContactMine.LAYER_LOCATION,ModelWw2ContactMine::createBodyLayer,ModelWw2ContactMine::new),
 MINE_ANCHOR(ModelWw2MineAnchor.LAYER_LOCATION,ModelWw2MineAnchor::createBodyLayer,ModelWw2MineAnchor::new),
 MK62(ModelMk62Quickstrike.LAYER_LOCATION,ModelMk62Quickstrike::createBodyLayer,ModelMk62Quickstrike::new),
 HARPOON(ModelRgm84Harpoon.LAYER_LOCATION,ModelRgm84Harpoon::createBodyLayer,ModelRgm84Harpoon::new),
 SPIKE(ModelSpikeNlosFlight.LAYER_LOCATION,ModelSpikeNlosFlight::createBodyLayer,ModelSpikeNlosFlight::new),
 SPIKE_STOWED(ModelSpikeNlosStowed.LAYER_LOCATION,ModelSpikeNlosStowed::createBodyLayer,ModelSpikeNlosStowed::new),
 SPIKE_BOX(ModelSpikeNlosCanister.LAYER_LOCATION,ModelSpikeNlosCanister::createBodyLayer,ModelSpikeNlosCanister::new),
 SPIKE_TWIN(ModelSpikeNlosTwinRack.LAYER_LOCATION,ModelSpikeNlosTwinRack::createBodyLayer,ModelSpikeNlosTwinRack::new),
 ONIKS(ModelP800Oniks.LAYER_LOCATION,ModelP800Oniks::createBodyLayer,ModelP800Oniks::new),
 ONIKS_STOWED(ModelP800Stowed.LAYER_LOCATION,ModelP800Stowed::createBodyLayer,ModelP800Stowed::new),
 ONIKS_TUBE(ModelP800Canister.LAYER_LOCATION,ModelP800Canister::createBodyLayer,ModelP800Canister::new),
 ONIKS_CRADLE(ModelP800Cradle.LAYER_LOCATION,ModelP800Cradle::createBodyLayer,ModelP800Cradle::new),
 ONIKS_TWIN(ModelP800TwinLauncher.LAYER_LOCATION,ModelP800TwinLauncher::createBodyLayer,ModelP800TwinLauncher::new),
 VLS(Model3S14Closed.LAYER_LOCATION,Model3S14Closed::createBodyLayer,Model3S14Closed::new),
 TERMIT(ModelP15MissileLaunch.LAYER_LOCATION,ModelP15MissileLaunch::createBodyLayer,ModelP15MissileLaunch::new),
 TERMIT_CRUISE(ModelP15MissileCruise.LAYER_LOCATION,ModelP15MissileCruise::createBodyLayer,ModelP15MissileCruise::new),
 TERMIT_RACK(ModelP15Rack.LAYER_LOCATION,ModelP15Rack::createBodyLayer,ModelP15Rack::new),
 TERMIT_LOADED(ModelP15RackLoaded.LAYER_LOCATION,ModelP15RackLoaded::createBodyLayer,ModelP15RackLoaded::new),
 TERMIT_BOX(ModelP15LauncherClosed.LAYER_LOCATION,ModelP15LauncherClosed::createBodyLayer,ModelP15LauncherClosed::new);
 public final ModelLayerLocation layer;
 public final Supplier<LayerDefinition> definition;
 public final Function<ModelPart,EntityModel<Entity>> factory;
 public final ResourceLocation texture;
 FleetVisual(ModelLayerLocation l,Supplier<LayerDefinition> d,Function<ModelPart,EntityModel<Entity>> f){layer=l;definition=d;factory=f;texture=new ResourceLocation("radaraddon","textures/fleet/"+name().toLowerCase(java.util.Locale.ROOT)+".png");}
}
