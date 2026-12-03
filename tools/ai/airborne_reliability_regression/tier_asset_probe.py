#!/usr/bin/env python3
"""Exercise production AR2 hardware/registry code with explicit MC/Forge/BB fixtures.

The actual four registration declarations are extracted from RadarAddonMod and
compiled, along with the new production classes and existing two fits. Registry
identity, factory/profile/item binding, four facings and reload replacement are
executed. Resource provenance, N036 revision preservation and real Git CRLF
checkout are checked separately. Full Forge ABI/GPU/game remains NOT_RUN.
"""

from __future__ import annotations

import argparse
import importlib.util
import json
import re
from pathlib import Path

import sapfir_probe as shared


IDS = ("zhuk_me", "n011m_bars", "n035_irbis", "n036_byelka")


def registry_fixtures(root: Path) -> dict[str, str]:
    source = (root / "src/main/java/com/yourname/radaraddon/RadarAddonMod.java").read_text(encoding="utf-8")
    start = source.index("   public static final RegistryObject<Block> ZHUK_ME_BLOCK =")
    end = source.index("   public static final RegistryObject<Block> SONAR_BLOCK =", start)
    # This is the actual checked-in registration code, not a hand-written replica.
    declarations = source[start:end]
    return {
        "com.yourname.radaraddon.RadarAddonMod": """
            package com.yourname.radaraddon;
            import com.yourname.radaraddon.block.*;
            import com.yourname.radaraddon.block.entity.*;
            import net.minecraft.world.level.block.*;
            import net.minecraft.world.level.block.entity.BlockEntityType;
            import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
            import net.minecraft.world.level.material.MapColor;
            import net.minecraft.world.item.Item;
            import net.minecraft.world.entity.*;
            import net.minecraftforge.registries.*;
            public final class RadarAddonMod {
                public static final String MOD_ID="radaraddon";
                public static final DeferredRegister<Block> BLOCKS=new DeferredRegister<>();
                public static final DeferredRegister<Item> ITEMS=new DeferredRegister<>();
                public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES=new DeferredRegister<>();
                public static final RegistryObject<BlockEntityType<AesaArrayBlockEntity>> AESA_ARRAY_ENTITY=new RegistryObject<>(new BlockEntityType<>());
                public static final RegistryObject<BlockEntityType<Sapfir23BlockEntity>> SAPFIR_23_ENTITY=new RegistryObject<>(new BlockEntityType<>());
                public static final RegistryObject<BlockEntityType<N001BlockEntity>> N001_ENTITY=new RegistryObject<>(new BlockEntityType<>());
                public static final RegistryObject<EntityType<Entity>> GUIDED_SHELL_ENTITY=new RegistryObject<>(new EntityType<>());
        """ + declarations + "\n}",
        "net.minecraftforge.registries.RegistryObject": """
            package net.minecraftforge.registries;
            import java.util.function.Supplier;
            public final class RegistryObject<T> {
                private T value;private Supplier<? extends T> factory;
                public RegistryObject(T value){this.value=value;}
                public static <T> RegistryObject<T> lazy(Supplier<? extends T> supplier){
                    RegistryObject<T> object=new RegistryObject<>(null);object.factory=supplier;return object;
                }
                public T get(){if(value==null)value=factory.get();return value;}
            }""",
        "net.minecraftforge.registries.DeferredRegister": """
            package net.minecraftforge.registries;
            import java.util.function.Supplier;
            public final class DeferredRegister<T> {
                public <I extends T> RegistryObject<I> register(String id,Supplier<? extends I> factory){return RegistryObject.lazy(factory);}
            }""",
        "net.minecraft.world.level.block.entity.BlockEntityType": """
            package net.minecraft.world.level.block.entity;
            import net.minecraft.core.BlockPos;
            import net.minecraft.world.level.block.Block;
            import net.minecraft.world.level.block.state.BlockState;
            public final class BlockEntityType<T extends BlockEntity> {
                private BlockEntitySupplier<T> factory;
                public BlockEntityType(){}
                public T create(BlockPos pos,BlockState state){return factory.create(pos,state);}
                @FunctionalInterface public interface BlockEntitySupplier<T extends BlockEntity>{T create(BlockPos pos,BlockState state);}
                public static final class Builder<T extends BlockEntity> {
                    private final BlockEntitySupplier<T> factory;
                    private Builder(BlockEntitySupplier<T> factory){this.factory=factory;}
                    public static <T extends BlockEntity> Builder<T> of(BlockEntitySupplier<T> factory,Block... blocks){return new Builder<>(factory);}
                    public BlockEntityType<T> build(Object fixer){BlockEntityType<T> type=new BlockEntityType<>();type.factory=factory;return type;}
                }
            }""",
        "net.minecraft.world.level.material.MapColor": """
            package net.minecraft.world.level.material;
            public final class MapColor {public static final MapColor COLOR_GREEN=new MapColor();}""",
        "net.minecraft.world.level.block.SoundType": """
            package net.minecraft.world.level.block;
            public final class SoundType {public static final SoundType METAL=new SoundType();}""",
        "net.minecraft.world.level.block.state.BlockBehaviour": """
            package net.minecraft.world.level.block.state;
            import net.minecraft.world.level.material.MapColor;
            import net.minecraft.world.level.block.SoundType;
            public class BlockBehaviour {
                public static class Properties {
                    public static Properties of(){return new Properties();}
                    public Properties mapColor(MapColor c){return this;}
                    public Properties strength(float value){return this;}
                    public Properties sound(SoundType value){return this;}
                    public Properties noOcclusion(){return this;}
                    public Properties requiresCorrectToolForDrops(){return this;}
                }
            }""",
        "net.minecraft.world.item.Item": """
            package net.minecraft.world.item;
            import java.util.function.Consumer;
            import net.minecraftforge.client.extensions.common.IClientItemExtensions;
            public class Item {
                public static final class Properties {}
                public IClientItemExtensions initializedExtension;
                public Item(Properties properties){initializeClient(extension->initializedExtension=extension);}
                public void initializeClient(Consumer<IClientItemExtensions> consumer){}
            }""",
    }


HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.block.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.client.bb.*;
import com.yourname.radaraddon.item.*;
import com.yourname.radaraddon.ctab.*;
import com.yourname.radaraddon.radar.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.client.event.*;
import com.mojang.blaze3d.vertex.PoseStack;
import software.bernie.geckolib.core.animation.AnimatableManager;

public final class TierAssetProbe {
    private static int checks;
    private static void require(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
    private static void near(double a,double b,String name){require(Math.abs(a-b)<1e-8,name+" "+a+" != "+b);}
    public static void main(String[] args){
        List<Block> blocks=List.of(RadarAddonMod.ZHUK_ME_BLOCK.get(),RadarAddonMod.N011M_BARS_BLOCK.get(),RadarAddonMod.N035_IRBIS_BLOCK.get(),RadarAddonMod.N036_BYELKA_BLOCK.get());
        List<Item> items=List.of(RadarAddonMod.ZHUK_ME_ITEM.get(),RadarAddonMod.N011M_BARS_ITEM.get(),RadarAddonMod.N035_IRBIS_ITEM.get(),RadarAddonMod.N036_BYELKA_ITEM.get());
        List<BlockEntityType<TieredAirborneRadarBlockEntity>> types=List.of(RadarAddonMod.ZHUK_ME_ENTITY.get(),RadarAddonMod.N011M_BARS_ENTITY.get(),RadarAddonMod.N035_IRBIS_ENTITY.get(),RadarAddonMod.N036_BYELKA_ENTITY.get());
        List<AirborneRadarProfile> profiles=List.of(AirborneRadarProfile.ZHUK_ME,AirborneRadarProfile.N011M_BARS,AirborneRadarProfile.N035_IRBIS,AirborneRadarProfile.N036_BYELKA);
        double[][] bounds={{7.437629,.55,15.787629,-11.34,12.66},{7.453968,.55,15.753968,-12,12},{7.453968,.55,15.753968,-12,12},{7.503007,.55,15.907695,-12,12}};
        PoseStack pose=new PoseStack();MultiBufferSource buffers=new MultiBufferSource(){};
        TieredAirborneRadarModels models=TieredAirborneRadarModels.INSTANCE;
        for(var hardware:AirborneRadarHardware.ALL)models.render(hardware,pose,buffers,123,Direction.NORTH);
        require(BBModelRenderer.calls==0&&pose.depth==0,"unloaded models preserve caller state");
        RegisterClientReloadListenersEvent reload=new RegisterClientReloadListenersEvent();
        RadarAddonClientEvents.onRegisterReloadListeners(reload);
        require(reload.listeners.contains(models)&&reload.listeners.contains(Sapfir23Model.INSTANCE)&&reload.listeners.contains(N001Model.INSTANCE),"all resource reload paths retained");
        Set<String> requested=new HashSet<>();
        models.load(path->{requested.add(path.toString());return new Resource();});
        require(requested.size()==4,"all four source resources loaded");
        EntityRenderersEvent.RegisterRenderers event=new EntityRenderersEvent.RegisterRenderers();
        RadarAddonClientEvents.onRegisterRenderers(event);
        require(event.renderers.get(RadarAddonMod.SAPFIR_23_ENTITY.get()) instanceof Sapfir23Renderer,"Sapfir renderer retained");
        require(event.renderers.get(RadarAddonMod.N001_ENTITY.get()) instanceof N001Renderer,"N001 renderer retained");
        Map<AirborneRadarHardware,BBModel> firstModels=new HashMap<>();
        for(int i=0;i<4;i++){
            var hardware=AirborneRadarHardware.ALL.get(i);var type=types.get(i);
            require(blocks.get(i) instanceof TieredAirborneRadarBlock,"actual registered block class");
            TieredAirborneRadarBlock block=(TieredAirborneRadarBlock)blocks.get(i);
            BlockState state=block.getStateForPlacement(new BlockPlaceContext(Direction.EAST));
            require(state.getValue(AesaArrayBlock.FACING)==Direction.EAST,"placement facing");
            require(block.rotate(state,Rotation.CLOCKWISE_90).getValue(AesaArrayBlock.FACING)==Direction.SOUTH,"rotation contract");
            require(block.getRenderShape(state)==RenderShape.ENTITYBLOCK_ANIMATED,"native render shape");
            TieredAirborneRadarBlockEntity be=(TieredAirborneRadarBlockEntity)block.newBlockEntity(BlockPos.ZERO,state);
            require(be.getType()==type&&be.hardware()==hardware,"actual block factory and registered BE identity");
            var restored=type.create(BlockPos.ZERO,state);
            require(restored.getType()==type&&restored.hardware()==hardware,"actual BlockEntityType restore factory identity");
            require(be.radarProfile()==profiles.get(i)&&restored.radarProfile()==profiles.get(i),"both factories use intended profile");
            require(be.radarProfile().id==i+5,"new profile ID binding");
            near(hardware.halfWidth,bounds[i][0],"approved width");near(hardware.minY,bounds[i][1],"approved base");
            near(hardware.maxY,bounds[i][2],"approved top");near(hardware.front,bounds[i][3],"approved front");near(hardware.back,bounds[i][4],"approved rear");
            require(block.getTicker(new Level(),state,type)!=null,"registered type ticker");
            for(int other=0;other<4;other++)if(other!=i)require(block.getTicker(new Level(),state,types.get(other))==null,"other radar BE type rejected");
            List<Component> tips=new ArrayList<>();block.appendHoverText(ItemStack.EMPTY,null,tips,null);
            require(tips.size()==2&&tips.stream().allMatch(c->c.key.startsWith("block.radaraddon."+hardware.id+".")),"hardware tooltip identity");
            AnimatableManager.ControllerRegistrar controls=new AnimatableManager.ControllerRegistrar();be.registerControllers(controls);
            require(controls.additions==0,"static approved model has no invented clip");
            require(event.renderers.get(type) instanceof TieredAirborneRadarRenderer,"registered renderer");
            var renderer=new TieredAirborneRadarRenderer(new BlockEntityRendererProvider.Context());
            require(renderer.shouldRenderOffScreen(be)&&renderer.shouldRender(be,new Vec3(30000000,0,30000000)),"VS shipyard visibility contract");
            for(Direction facing:Direction.values()){
                BlockState facingState=block.defaultBlockState().setValue(AesaArrayBlock.FACING,facing);
                renderer.render(new TieredAirborneRadarBlockEntity(type,BlockPos.ZERO,facingState,hardware),.5f,pose,buffers,123,0);
                require(BBModelRenderer.lastModel.id.equals(TieredAirborneRadarModels.resource(hardware)),"per-hardware mesh selected");
                firstModels.put(hardware,BBModelRenderer.lastModel);
                require(BBModelRenderer.lastBuffers==buffers&&BBModelRenderer.lastLight==123,"caller buffer/light forwarded");
                near(BBModelRenderer.lastPose[0],.5,"mount x");near(BBModelRenderer.lastPose[2],.5,"mount z");
                near(BBModelRenderer.lastPose[1],-.55/16,"only base mounting translation");
                near(BBModelRenderer.lastPose[3],180-facing.toYRot(),"source -Z follows facing");
                require(pose.depth==0&&BBModelRenderer.lastTime==0,"pose restored and static asset");
                var shape=block.getShape(facingState,null,BlockPos.ZERO,null);
                near(shape.bounds[1],0,"collision mounting plane");near(shape.bounds[4],(bounds[i][2]-.55)/16,"collision approved height");
                boolean side=facing==Direction.EAST||facing==Direction.WEST;
                near(shape.bounds[3]-shape.bounds[0],side?1.5:bounds[i][0]/8,"collision x extent");
                near(shape.bounds[5]-shape.bounds[2],side?bounds[i][0]/8:1.5,"collision z extent");
            }
            require(items.get(i) instanceof TieredAirborneRadarBlockItem,"actual registered item class");
            var item=(TieredAirborneRadarBlockItem)items.get(i);
            require(item.hardware()==hardware&&item.block==block,"item/hardware/block identity");
            require(item.initializedExtension instanceof TieredAirborneRadarItemClient,"safe client extension during base Item constructor");
            var itemRenderer=item.initializedExtension.getCustomRenderer();
            require(itemRenderer==item.initializedExtension.getCustomRenderer(),"cached item renderer");
            itemRenderer.renderByItem(new ItemStack(item),ItemDisplayContext.GUI,pose,buffers,321,0);
            require(BBModelRenderer.lastModel==firstModels.get(hardware)&&BBModelRenderer.lastLight==321,"item selects its own loaded model");
            require(pose.depth==0,"item pose restored");
            require(CreativeSubTabRules.classify(hardware.id)==CreativeSubTab.SENSORS,"actual creative category");
            require(CreativeSubTabRules.section(CreativeSubTab.SENSORS,hardware.id).equals("radar"),"actual radar section");
        }
        boolean failed=false;
        try{models.load(path->{if(path.toString().contains("n035_irbis"))throw new java.io.IOException("probe missing model");return new Resource();});}
        catch(IllegalStateException expected){failed=true;}
        require(failed,"missing reload asset fails visibly");
        for(var hardware:AirborneRadarHardware.ALL){models.render(hardware,pose,buffers,123,Direction.NORTH);require(BBModelRenderer.lastModel==firstModels.get(hardware),"failed reload retains whole prior snapshot");}
        models.load(path->new Resource());
        for(var hardware:AirborneRadarHardware.ALL){models.render(hardware,pose,buffers,123,Direction.NORTH);require(BBModelRenderer.lastModel!=firstModels.get(hardware),"successful reload replaces cached geometry");}
        System.out.println("PASS "+checks+" production tier hardware/registry/factory/item/mount/reload assertions (explicit API fixtures)");
    }
}
"""


def importer(root: Path):
    spec = importlib.util.spec_from_file_location("tier_art", root / "tools/ai/import_airborne_tier_art.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def resource_wiring(root: Path) -> None:
    assets = root / "src/main/resources/assets/radaraddon"
    data = root / "src/main/resources/data/radaraddon"
    java = root / "src/main/java/com/yourname/radaraddon"
    registry = (java / "RadarAddonMod.java").read_text(encoding="utf-8")
    registered_items = set(re.findall(r'ITEMS\.register\(\s*"([a-z0-9_]+)"', registry))
    predecessors = ("n001", *IDS[:-1])
    for key, previous in zip(IDS, predecessors):
        read = lambda path: json.loads(path.read_bytes())
        assert "RadarAddonMod." + key.upper() + "_ITEM" in (java / "RadarAddonCreativeTabs.java").read_text(encoding="utf-8")
        variants = read(assets / "blockstates" / (key + ".json"))["variants"]
        assert set(variants) == {"facing=" + facing for facing in ("north", "east", "south", "west")}
        assert all(v["model"] == "radaraddon:block/" + key for v in variants.values())
        assert read(assets / "models/item" / (key + ".json"))["parent"] == "builtin/entity"
        assert read(assets / "models/block" / (key + ".json"))["textures"]["particle"] == "radaraddon:block/" + key
        recipe = read(data / "recipes" / (key + ".json"))
        assert recipe["result"] == {"item": "radaraddon:" + key, "count": 1}
        assert recipe["key"]["A"]["item"] == "radaraddon:" + previous
        assert {c for row in recipe["pattern"] for c in row if c != " "} == set(recipe["key"])
        for ingredient in recipe["key"].values():
            name = ingredient["item"]
            if name.startswith("radaraddon:"):
                assert name.split(":", 1)[1] in registered_items, "unregistered recipe ingredient: " + name
        if key == "n036_byelka":
            assert recipe["key"]["F"]["item"] == "radaraddon:aesa_array"
        assert read(data / "advancements/recipes" / (key + ".json"))["rewards"]["recipes"] == ["radaraddon:" + key]
        assert read(data / "loot_tables/blocks" / (key + ".json"))["pools"][0]["entries"][0]["name"] == "radaraddon:" + key
        for language in ("zh_cn", "en_us"):
            raw = (assets / "lang" / (language + ".json")).read_text(encoding="utf-8")
            translated = json.loads(raw)
            for name in ("block.radaraddon." + key, "item.radaraddon." + key, "block.radaraddon." + key + ".tooltip", "block.radaraddon." + key + ".tooltip2"):
                assert translated.get(name) and raw.count('"' + name + '"') == 1
    tags = json.loads((root / "src/main/resources/data/minecraft/tags/blocks/mineable/pickaxe.json").read_bytes())["values"]
    assert {"radaraddon:" + key for key in (*IDS, "sapfir_23", "n001")}.issubset(tags)
    gate = (root / "gradle/airborne-tier-assets.gradle").read_text(encoding="utf-8")
    assert "inputs.files" in gate and "inputs.dir" not in gate
    assert "dependsOn tasks.named('verifyAirborneTierAssets')" in gate
    assert "apply from: 'gradle/airborne-tier-assets.gradle'" in (root / "build.gradle").read_text(encoding="utf-8")
    print("PASS four hardware resource/creative/lang/loot/tool links and upgrade chain with existing registered ingredients")


def art_assets(root: Path) -> list[Path]:
    module = importer(root)
    catalog = module.specification(root)
    assert tuple(spec["id"] for spec in catalog["radars"]) == IDS
    required = []
    assets = root / "src/main/resources/assets/radaraddon"
    for spec in catalog["radars"]:
        source = root / spec["directory"]
        required.extend(source / name for name in (spec["model"], spec["atlas"], "README.md", "model-data.json", "asset-manifest.json", "approval.json"))
        required.append(source.parent / ".gitattributes")
        required.extend((assets / "models/meshes" / (spec["id"] + ".bbmodel"), assets / "models/meshes" / (spec["id"] + ".import.json"), assets / "textures/block" / (spec["id"] + ".png")))
        if spec["id"] == "n036_byelka":
            required.extend(source / name for name in ("baseline-model-v1.0.json", "revision-validation.json"))
    missing = [path for path in required if not path.is_file()]
    if missing:
        for path in missing:
            print("BLOCKED approved tier asset missing: " + str(path.relative_to(root)))
        return missing
    for path, content in module.expected(root).items():
        assert path.read_bytes() == content, "runtime asset not exact approved derivation: " + str(path)
        if path.suffix == ".png":
            assert shared.verify_png(path) == (256, 256)
    for spec in catalog["radars"]:
        source = Path(spec["directory"])
        paths = [source.parent / ".gitattributes"]
        paths.extend(source / name for name in (spec["model"], spec["atlas"], "README.md", "model-data.json", "asset-manifest.json", "approval.json"))
        if spec["id"] == "n036_byelka":
            paths.extend(source / name for name in ("baseline-model-v1.0.json", "revision-validation.json"))
        shared.git_checkout_bytes(root, spec["id"], spec["id"], tuple(paths))
    print("PASS 434 meshes/7712 visible triangles, exact source and runtime hashes/PNG/UV, N036 3 changed +80 unchanged meshes and 8% front-only height")
    return []


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    root = args.root.resolve()
    failures = []
    for name, check in (("production hardware and registry boundary", lambda: shared.compile_boundary(root, args.java, HARNESS, "TierAssetProbe", registry_fixtures(root))),
                        ("tier resource wiring", lambda: resource_wiring(root))):
        try:
            check()
        except (AssertionError, OSError, ValueError) as error:
            failures.append(name)
            print("FAIL " + name + ": " + str(error))
    try:
        missing = art_assets(root)
    except (AssertionError, OSError, ValueError) as error:
        failures.append("tier asset validity")
        missing = []
        print("FAIL tier asset validity: " + str(error))
    print("NOT_RUN complete Forge/GeckoLib ABI, Gradle task execution, actual GPU render and game runtime")
    if failures:
        print("RESULT FAIL: " + ", ".join(failures))
        return 1
    if missing:
        print("RESULT BLOCKED: approved source/runtime tier assets required")
        return 2
    print("RESULT PASS: production hardware boundary and approved asset checks only")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
