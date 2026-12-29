package com.yourname.radaraddon.dhground.client;

import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.core.api.ships.ServerShip;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Isolated TK-017 copy only. Single world, one real VS hull and a controlled Create bearing. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class VesselProbe {
    private static volatile int age, stage;
    private static volatile ServerShip ship;
    private static volatile ControlledContraptionEntity part;
    private static int frames;
    private static final AtomicInteger written=new AtomicInteger();
    private static BlockState state(String id) {
        var block=BuiltInRegistries.BLOCK.get(new ResourceLocation(id));
        if(block==Blocks.AIR) throw new IllegalArgumentException(id);
        return block.defaultBlockState();
    }
    private static void build(ServerLevel level) {
        var set=new java.util.LinkedHashSet<BlockPos>();
        for (int x=-32;x<=32;x++) for (int z=-21;z<=21;z++) for (int y=0;y<=8;y++) {
            BlockState s=null;
            if (Math.abs(x)<=2 && y<=2) s=Blocks.WHITE_CONCRETE.defaultBlockState();
            if (Math.abs(x)<=1 && y==3 && z<0) s=state("copycats:copycat_block");
            if (y==1 && Math.abs(z-Math.abs(x)/4)<=2 && Math.abs(x)>2)
                s=Math.abs(x)>27 ? state("copyfoxies:copyfox_centered_half_panel") : state("copycats:copycat_slab");
            if (z>=15 && x==0 && y>=3) s=Blocks.BLUE_CONCRETE.defaultBlockState();
            if (x==0 && y==3 && z==3) s=state("create:mechanical_bearing").setValue(BlockStateProperties.FACING,Direction.UP);
            if (x==0 && y==1 && z==21) s=state("radaraddon:rocket_thruster");
            if (x==0 && z==21 && y==8) s=Blocks.SEA_LANTERN.defaultBlockState();
            if (s==null) continue;
            var pos=new BlockPos(x,190+y,z);
            level.setBlock(pos,s,3);
            var be=ExistingBlockEntities.get(level,pos);
            if (be!=null && BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().startsWith("copy")) {
                var tag=be.saveWithoutMetadata();
                var material=NbtUtils.writeBlockState((x<0?Blocks.BLUE_CONCRETE:Blocks.ORANGE_CONCRETE).defaultBlockState());
                tag.put("Material",material);
                var bag=tag.getCompound("material_data");
                for (String key:bag.getAllKeys()) bag.getCompound(key).put("material",material.copy());
                be.load(tag);
                be.setChanged();
            }
            set.add(pos);
        }
        ship=(ServerShip)VS2ShipOps.createShipWithBlocks(level,new BlockPos(0,190,0),set);
        if(ship==null)throw new AssertionError("assembly");
        VsPhysics.setStatic(ship,true);
    }
    private static void bearing(ServerLevel level) {
        var b=ship.getShipAABB();
        var pos=new BlockPos(b.minX()+32,b.minY()+3,b.minZ()+24);
        if (!(ExistingBlockEntities.get(level,pos) instanceof MechanicalBearingBlockEntity ctrl)) return;
        var body=new BearingContraption(false,Direction.UP);
        body.anchor=pos.above();
        for (int i=0;i<=16;i++) {
            var offset=new BlockPos(i,0,0);
            var paint=(i==16?Blocks.SEA_LANTERN:Blocks.RED_CONCRETE).defaultBlockState();
            body.getBlocks().put(offset,new StructureBlockInfo(offset,paint,null));
        }
        var e=ControlledContraptionEntity.create(level,ctrl,body);
        e.setPos(pos.getX(),pos.getY()+1,pos.getZ());
        e.setRotationAxis(Direction.Axis.Y);
        ctrl.attach(e);
        level.addFreshEntity(e);
        part=e;
    }
    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || stage==0 || stage>=9) return;
        var server=event.getServer();
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        var p=server.getPlayerList().getPlayers().get(0);
        var level=server.overworld();
        int t=++age;
        if (t==1) {
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(level,0,204,2,180,20);
            level.setDayTime(6000);
            level.setWeatherParameters(5000,0,false,false);
        }
        if (t==42) build(level);
        if (ship==null) return;
        if (t>48 && part==null && ship.getShipAABB()!=null) bearing(level);
        if (part!=null) part.setAngle(stage<=2?8:stage==3?82:age*3%360);
        if (t==80) p.teleportTo(level,0,275,130,180,32);
        if (stage==4) {
            level.setDayTime(18000);
            VsPhysics.setStatic(ship,false);
            VsPhysics.testFlight(ship,16057,new Vec3(0,0,-12),new org.joml.Quaterniond(),null);
        }
        if (stage==5) {
            VsPhysics.setStatic(ship,true);
            var at=ship.getTransform().getPositionInWorld();
            p.teleportTo(level,at.x(),at.y()+38,at.z()+50,180,36);
            stage=6;
        }
        if (stage==7) { VS2ShipOps.deleteShip(level,ship); stage=8; }
    }
    private static void shoot(Minecraft mc,String name) {
        Screenshot.grab(mc.gameDirectory,name+".png",mc.getMainRenderTarget(),msg->written.incrementAndGet());
        frames=0;
        stage++;
    }
    @SubscribeEvent public static void camera(TickEvent.RenderTickEvent event) throws Exception {
        if(event.phase!=TickEvent.Phase.END || stage>=10)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.getOverlay()!=null)return;
        mc.options.hideGui=true;
        frames++;
        if(stage==0) {
            if(mc.screen==null && frames>30){ mc.setScreen(new FarAtmosphereScreen(null)); frames=0; }
            if(mc.screen instanceof FarAtmosphereScreen screen) {
                if(frames==8) {
                    var slider=screen.children().stream().filter(w->w instanceof VsDistanceSlider)
                            .map(w->(VsDistanceSlider)w).findFirst().orElseThrow();
                    double x=slider.getX(), y=slider.getY()+10;
                    slider.mouseClicked(x+170,y,0);
                    slider.mouseDragged(x+4,y,0,-166,0);
                    slider.mouseReleased(x+4,y,0);
                    if(DhGroundConfig.vsLodSwitchDist()!=128)throw new AssertionError("slider");
                }
                if(frames==16) shoot(mc,"01-settings");
            }
        } else if(stage==1) {
            if(mc.screen!=null) mc.setScreen(null);
            if(age>130 && frames>12 && ship!=null && part!=null
                    && VesselRenderer.replaces(ship.getId()) && VesselRenderer.replacesPart(part.getId()))
                shoot(mc,"02-paint");
        } else if(stage==2 && frames>12) shoot(mc,"03-bearing");
        else if(stage==3 && frames>18) shoot(mc,"04-rotated");
        else if(stage==4 && frames>20) shoot(mc,"05-night");
        else if(stage==6 && frames>16 && !VesselRenderer.replaces(ship.getId())) shoot(mc,"06-near");
        else if(stage==8 && frames>16 && VesselRenderer.used==0 && VesselRenderer.jobs==0) shoot(mc,"07-removed");
        else if(stage==9 && written.get()==7 && frames>12) {
            var path=Path.of("vessel.done");
            Files.writeString(Path.of("vessel.tmp"),"seven shots, used=0 jobs=0");
            Files.move(Path.of("vessel.tmp"),path,StandardCopyOption.ATOMIC_MOVE);
            stage=10;
        }
    }
}
