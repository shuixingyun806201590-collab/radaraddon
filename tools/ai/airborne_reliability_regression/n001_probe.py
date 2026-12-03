#!/usr/bin/env python3
"""Compile actual N001 hardware classes and verify approved V1.0 integration.

The explicit MC/Forge/BB API fixtures and compiler runner are shared with the
Sapfir probe. Production N001 and Sapfir classes are both compiled. This executes
N001-specific registration, mounting, profile, item and rendering assertions;
it is not a real Forge/GeckoLib ABI, GPU rendering or game test.

Exit 0: offline checks pass; 1: regression; 2: required approved art is BLOCKED.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import re
from pathlib import Path

import sapfir_probe as shared


HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.block.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.client.bb.BBModelRenderer;
import com.yourname.radaraddon.ctab.*;
import com.yourname.radaraddon.item.N001BlockItem;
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
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import com.mojang.blaze3d.vertex.PoseStack;
import software.bernie.geckolib.core.animation.AnimatableManager;

public final class N001IntegrationProbe {
    private static int checks;
    private static void require(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    private static void near(double a,double b,String label){require(Math.abs(a-b)<1e-8,label+" "+a+" != "+b);}
    public static void main(String[] args){
        N001Block block=new N001Block(BlockBehaviour.Properties.of());
        BlockState state=block.getStateForPlacement(new BlockPlaceContext(Direction.EAST));
        require(state.getValue(AesaArrayBlock.FACING)==Direction.EAST,"N001 placement facing");
        require(block.rotate(state,Rotation.CLOCKWISE_90).getValue(AesaArrayBlock.FACING)==Direction.SOUTH,"N001 rotation");
        require(block.getRenderShape(state)==RenderShape.ENTITYBLOCK_ANIMATED,"native BE render shape");
        BlockEntity entity=block.newBlockEntity(BlockPos.ZERO,state);
        require(entity instanceof N001BlockEntity,"N001 block factory");
        N001BlockEntity be=(N001BlockEntity)entity;
        require(be.getType()==RadarAddonMod.N001_ENTITY.get(),"dedicated N001 BE type");
        require(be.radarProfile()==AirborneRadarProfile.N001&&be.radarProfile().id==4,"N001 gameplay profile");
        require(be.radarProfile()!=AirborneRadarProfile.SAPFIR_23&&be.radarProfile()!=AirborneRadarProfile.AESA,"no inherited hardware profile");
        require(be.radarProfile().dwellTicks==15&&!be.radarProfile().multiPrf,"mechanical scan cadence and PRF");
        BlockEntityTicker<N001BlockEntity> ticker=block.getTicker(new Level(),state,RadarAddonMod.N001_ENTITY.get());
        require(ticker!=null,"N001 ticker factory");
        require(block.getTicker(new Level(),state,RadarAddonMod.SAPFIR_23_ENTITY.get())==null,"Sapfir BE ticker rejected");
        require(block.getTicker(new Level(),state,RadarAddonMod.AESA_ARRAY_ENTITY.get())==null,"AESA BE ticker rejected");
        ticker.tick(new Level(),BlockPos.ZERO,state,be);
        require(AesaArrayBlockEntity.ticks==1,"shared mounting ticker invoked");
        List<Component> tooltip=new ArrayList<>();
        block.appendHoverText(ItemStack.EMPTY,null,tooltip,null);
        require(tooltip.size()==2&&tooltip.stream().allMatch(c->c.key.startsWith("block.radaraddon.n001.")),"N001 tooltip keys");
        AnimatableManager.ControllerRegistrar controllers=new AnimatableManager.ControllerRegistrar();
        be.registerControllers(controllers);
        require(controllers.additions==0,"authored static asset has no assumed idle clip");

        N001Model model=N001Model.INSTANCE;
        require(model.MODEL.toString().equals("radaraddon:models/meshes/n001.bbmodel"),"N001 free mesh path");
        require(model.TEXTURE.toString().equals("radaraddon:textures/block/n001.png"),"N001 atlas path");
        require(!model.MODEL.equals(Sapfir23Model.MODEL),"hardware assets remain separate");
        PoseStack pose=new PoseStack();MultiBufferSource buffers=new MultiBufferSource(){};
        model.render(pose,buffers,123,Direction.NORTH);
        require(BBModelRenderer.calls==0&&pose.depth==0,"unloaded asset leaves caller pose intact");
        RegisterClientReloadListenersEvent reload=new RegisterClientReloadListenersEvent();
        RadarAddonClientEvents.onRegisterReloadListeners(reload);
        require(reload.listeners.contains(model)&&reload.listeners.contains(Sapfir23Model.INSTANCE),"both hardware reload listeners registered");
        model.load(id->{require(id.equals(model.MODEL),"N001 actual resource lookup");return new Resource();});
        N001Renderer renderer=new N001Renderer(new BlockEntityRendererProvider.Context());
        require(renderer.shouldRenderOffScreen(be)&&renderer.shouldRender(be,new Vec3(30000000,0,30000000)),"VS shipyard rendering contract");
        require(renderer.getViewDistance()==160,"existing antenna draw distance");
        for(Direction facing:Direction.values()){
            BlockState facingState=block.defaultBlockState().setValue(AesaArrayBlock.FACING,facing);
            renderer.render(new N001BlockEntity(BlockPos.ZERO,facingState),.5f,pose,buffers,123,0);
            require(BBModelRenderer.lastModel.id.equals(model.MODEL),"loaded N001 asset rendered");
            require(BBModelRenderer.lastBuffers==buffers&&BBModelRenderer.lastLight==123,"caller buffers and light forwarded");
            near(BBModelRenderer.lastPose[0],.5,"mount x");near(BBModelRenderer.lastPose[2],.5,"mount z");
            near(BBModelRenderer.lastPose[1],-.55/16.0,"approved model translated onto mount");
            near(BBModelRenderer.lastPose[3],180-facing.toYRot(),"authored -Z front follows block facing");
            require(pose.depth==0&&BBModelRenderer.lastTime==0,"static model and balanced pose stack");
            var shape=block.getShape(facingState,null,BlockPos.ZERO,null);
            near(shape.bounds[1],0,"collision mounting plane");near(shape.bounds[4],.9439379375,"approved height");
            boolean side=facing==Direction.EAST||facing==Direction.WEST;
            near(shape.bounds[3]-shape.bounds[0],side?1.5:.937875875,"approved x extent");
            near(shape.bounds[5]-shape.bounds[2],side?.937875875:1.5,"approved z extent");
        }
        EntityRenderersEvent.RegisterRenderers event=new EntityRenderersEvent.RegisterRenderers();
        RadarAddonClientEvents.onRegisterRenderers(event);
        require(event.renderers.get(RadarAddonMod.N001_ENTITY.get()) instanceof N001Renderer,"N001 renderer factory registered");
        require(event.renderers.get(RadarAddonMod.SAPFIR_23_ENTITY.get()) instanceof Sapfir23Renderer,"Sapfir renderer retained");
        ArrayList<IClientItemExtensions> extensions=new ArrayList<>();
        new N001BlockItem(block,new Item.Properties()).initializeClient(extensions::add);
        require(extensions.size()==1&&extensions.get(0) instanceof N001ItemClient,"N001 client item extension");
        var itemRenderer=extensions.get(0).getCustomRenderer();
        require(itemRenderer instanceof N001ItemRenderer&&itemRenderer==extensions.get(0).getCustomRenderer(),"cached N001 item renderer");
        itemRenderer.renderByItem(ItemStack.EMPTY,ItemDisplayContext.GUI,pose,buffers,321,0);
        require(BBModelRenderer.lastLight==321&&BBModelRenderer.lastBuffers==buffers,"item light/buffer forwarded");
        near(BBModelRenderer.lastPose[3],0,"inventory uses same authored front");
        require(pose.depth==0,"item pose restored");
        require(CreativeSubTabRules.classify("n001")==CreativeSubTab.SENSORS,"production N001 creative category");
        require(CreativeSubTabRules.section(CreativeSubTab.SENSORS,"n001").equals("radar"),"production N001 radar section");
        require(CreativeSubTabRules.classify("sapfir_23")==CreativeSubTab.SENSORS,"Sapfir category retained");
        System.out.println("PASS "+checks+" N001 boundary/classification assertions (explicit API fixtures)");
    }
}
"""


def source_contract(root: Path) -> None:
    java = root / "src/main/java/com/yourname/radaraddon"
    shared.source_contract(root)
    registry = (java / "RadarAddonMod.java").read_text(encoding="utf-8")
    for kind, group in (("BLOCK", "BLOCKS"), ("ITEM", "ITEMS"), ("ENTITY", "BLOCK_ENTITIES")):
        assert re.search(r"N001_" + kind + r"\s*=\s*" + group + r'\.register\(\s*"n001"', registry), "N001 registration " + kind
    assert "N001BlockEntity::new" in registry
    assert re.search(r'N001BlockItem\([^;]*N001_BLOCK', registry)
    assert "RadarAddonMod.N001_ITEM" in (java / "RadarAddonCreativeTabs.java").read_text(encoding="utf-8")
    gate = (root / "gradle/n001-assets.gradle").read_text(encoding="utf-8")
    assert "apply from: 'gradle/n001-assets.gradle'" in (root / "build.gradle").read_text(encoding="utf-8")
    assert "inputs.files" in gate and "inputs.dir" not in gate
    assert "tasks.named('processResources')" in gate and "dependsOn tasks.named('verifyN001Assets')" in gate
    print("PASS N001 registry/native-item/creative/six-file packaging gate; Sapfir source contracts retained")


def resource_wiring(root: Path) -> None:
    resource = root / "src/main/resources"
    assets = resource / "assets/radaraddon"
    data = resource / "data/radaraddon"
    def read(path: Path):
        return json.loads(path.read_bytes())
    variants = read(assets / "blockstates/n001.json")["variants"]
    assert set(variants) == {"facing=" + facing for facing in ("north", "east", "south", "west")}
    assert all(value["model"] == "radaraddon:block/n001" for value in variants.values())
    assert read(assets / "models/item/n001.json")["parent"] == "builtin/entity"
    assert read(assets / "models/block/n001.json")["textures"]["particle"] == "radaraddon:block/n001"
    for language in ("en_us", "zh_cn"):
        raw = (assets / "lang" / (language + ".json")).read_text(encoding="utf-8")
        entries = json.loads(raw)
        for key in ("block.radaraddon.n001", "item.radaraddon.n001", "block.radaraddon.n001.tooltip", "block.radaraddon.n001.tooltip2"):
            assert entries.get(key) and raw.count('"' + key + '"') == 1, (language, key)
        assert entries.get("block.radaraddon.sapfir_23"), "Sapfir language retained"
    recipe = read(data / "recipes/n001.json")
    assert recipe["result"] == {"item": "radaraddon:n001", "count": 1}
    assert {cell for row in recipe["pattern"] for cell in row if cell != " "} == set(recipe["key"])
    assert recipe["key"]["A"]["item"] == "radaraddon:sapfir_23", "N001 upgrade input"
    assert read(data / "advancements/recipes/n001.json")["rewards"]["recipes"] == ["radaraddon:n001"]
    assert read(data / "loot_tables/blocks/n001.json")["pools"][0]["entries"][0]["name"] == "radaraddon:n001"
    assert {"radaraddon:n001", "radaraddon:sapfir_23"}.issubset(read(resource / "data/minecraft/tags/blocks/mineable/pickaxe.json")["values"])
    print("PASS N001 JSON links/four facings/bilingual keys/upgrade recipe/unlock/self-drop/tool tag")


def art_assets(root: Path) -> list[Path]:
    assets = root / "src/main/resources/assets/radaraddon"
    source = root / "art/n001/v1.0"
    geometry = assets / "models/meshes/n001.bbmodel"
    texture = assets / "textures/block/n001.png"
    required = (geometry, texture, assets / "models/meshes/n001.import.json", source / "N001.bbmodel",
                source / "asset-manifest.json", source / "approval.json", source.parent / ".gitattributes")
    missing = [path for path in required if not path.is_file()]
    if missing:
        for path in missing:
            print("BLOCKED approved N001 V1.0 asset missing: " + str(path.relative_to(root)))
        return missing
    spec = importlib.util.spec_from_file_location("n001_import", root / "tools/ai/import_n001_art.py")
    importer = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(importer)
    for path, expected in importer.expected(root).items():
        assert path.read_bytes() == expected, "runtime asset differs from approved derivation: " + str(path)
    manifest = json.loads((source / "asset-manifest.json").read_bytes())
    for name in ("README.md", "model-data.json", "approval.json"):
        assert hashlib.sha256((source / name).read_bytes()).hexdigest() == manifest["files_sha256"][name], "source metadata changed: " + name
    document = json.loads(geometry.read_bytes())
    assert len(document["elements"]) == 78 and document["meta"]["model_format"] == "free"
    faces = [face for element in document["elements"] for face in element["faces"].values()]
    assert len(faces) == 816 and all(len(face["vertices"]) == 4 for face in faces)
    assert sum(len(set(face["vertices"])) - 2 for face in faces) == 1552
    assert all(all(0 <= value <= 256 for value in uv) for face in faces for uv in face["uv"].values())
    assert all(t["name"] == "radaraddon:textures/block/n001.png" and t["uv_width"] == t["uv_height"] == 256 for t in document["textures"])
    assert shared.verify_png(texture) == (256, 256)
    print("PASS approved N001 V1.0 source/approval/SHA/exact derivation: 78 meshes, 1552 visible triangles, unchanged 256x256 atlas/UVs")
    return []


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    root = args.root.resolve()
    failures = []
    for name, check in (("N001 Java fixture boundary", lambda: shared.compile_boundary(root, args.java, HARNESS, "N001IntegrationProbe")),
                        ("N001 source contracts", lambda: source_contract(root)),
                        ("N001 resource wiring", lambda: resource_wiring(root))):
        try:
            check()
        except (AssertionError, OSError, ValueError) as error:
            failures.append(name)
            print("FAIL " + name + ": " + str(error))
    try:
        missing = art_assets(root)
    except (AssertionError, OSError, ValueError) as error:
        failures.append("N001 art validity")
        missing = []
        print("FAIL N001 art validity: " + str(error))
    if not missing and "N001 art validity" not in failures:
        try:
            paths = [Path("art/n001/.gitattributes")]
            paths.extend(Path("art/n001/v1.0") / name for name in ("N001.bbmodel", "n001-atlas.png", "asset-manifest.json", "approval.json", "README.md", "model-data.json"))
            shared.git_checkout_bytes(root, "n001", "N001", tuple(paths))
        except (AssertionError, OSError, ValueError) as error:
            failures.append("N001 Git byte preservation")
            print("FAIL N001 Git byte preservation: " + str(error))
    print("NOT_RUN real Forge/GeckoLib ABI, Gradle execution, GPU pose/UV inspection and game runtime")
    if failures:
        print("RESULT FAIL: " + ", ".join(failures))
        return 1
    if missing:
        print("RESULT BLOCKED: approved N001 V1.0 source/runtime assets required")
        return 2
    print("RESULT PASS: N001 offline code/wiring/assets only; runtime remains NOT_RUN")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
