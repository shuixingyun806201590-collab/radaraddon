package tk017.pool;

import com.google.gson.JsonParser;
import com.yourname.radaraddon.factory.FactoryBlocks;
import com.yourname.radaraddon.factory.FactoryLink;
import com.yourname.radaraddon.factory.FactoryNetwork;
import com.yourname.radaraddon.factory.client.FobTerminalScreen;
import com.yourname.radaraddon.logistics.SupplyRules;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Test driver only. One authorized pool job, one world, one VS hull and sequential PNG callbacks. */
@Mod.EventBusSubscriber(modid="tk017_driver",value=Dist.CLIENT)
public final class FobProbe {
    private static final String[] SHOTS={"01-land","02-carrier","03-orders","04-map","05-stock"};
    private static Path done;
    private static CompletableFuture<Void> work;
    private static long ship;
    private static int wait,phase,frames;
    private static boolean stopped,prepared;
    private static volatile boolean saving;
    private static volatile Throwable failure;

    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static Object field(Object obj,String name)throws Exception{
        var f=obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }
    private static void open(ServerPlayer p,BlockPos at,boolean carrier){
        var level=p.serverLevel();
        var block=Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon","barracks_core")));
        var state=block.defaultBlockState();
        check(level.setBlockAndUpdate(at,state),"place camp");
        block.setPlacedBy(level,at,state,p,new ItemStack(block));
        var backend=FactoryLink.backend();
        var data=backend.terminal(p,at);
        check(data.getBoolean("ready")&&data.getBoolean("sea")==carrier&&!data.getBoolean("airport"),"standalone camp");
        if(!carrier)check(data.getList("areas",10).size()==4,"automatic zones");
        for(String key:List.of("infantry","n54",SupplyRules.MATERIALS,SupplyRules.FUEL,"radaraddon:machinegun_normal_ammunition")){
            int n=key.equals(SupplyRules.MATERIALS)?12:key.equals(SupplyRules.FUEL)?48:key.contains("ammunition")?128:1;
            var why=backend.credit(p.server,p.getUUID(),data.getString("id"),key,n,UUID.randomUUID());
            check(why.isEmpty(),why);
        }
        if(!carrier){
            var inv=p.getInventory();
            inv.clearContent();
            inv.items.set(1,new ItemStack(FactoryBlocks.MATERIALS_ITEM.get(),5));
            check(backend.action(p,at,"deposit",SupplyRules.MATERIALS,2).contains("×2"),"server deposit");
            check(inv.items.get(1).getCount()==3&&backend.terminal(p,at).getInt("materials")==14,"legacy count");
            check(backend.action(p,at,"deposit",SupplyRules.FUEL,0).contains("没有"),"empty inventory");
            p.inventoryMenu.broadcastChanges();
        }
        FactoryNetwork.openFob(p,at);
    }
    private static void land(ServerPlayer p){
        check(FactoryBlocks.MATERIALS_ITEM.get().getMaxStackSize()==1,"industrial_materials stack size");
        check(FactoryBlocks.FUEL_ITEM.get().getMaxStackSize()==1,"fuel_supply stack size");
        var l=p.serverLevel();
        p.setInvulnerable(true);
        var floor=p.blockPosition().above(22);
        for(var at:BlockPos.betweenClosed(floor.offset(-20,0,-20),floor.offset(20,0,20)))
            l.setBlock(at,Blocks.STONE.defaultBlockState(),2);
        p.teleportTo(floor.getX()+2.5,floor.getY()+1,floor.getZ()+.5);
        var deck=floor.offset(62,5,28);
        var cells=new ArrayList<BlockPos>();
        for(var at:BlockPos.betweenClosed(deck.offset(-9,0,-9),deck.offset(9,0,9))){
            l.setBlock(at,Blocks.IRON_BLOCK.defaultBlockState(),2);
            cells.add(at.immutable());
        }
        var hull=VS2ShipOps.createShipWithBlocks(l,deck,cells);
        check(hull!=null&&VsPhysics.setStatic(hull,true),"VS assembly");
        ship=VsPhysics.shipId(hull);
        open(p,floor.above(),false);
    }
    private static void deck(ServerPlayer p){
        var hull=VsPhysics.loadedShipById(p.serverLevel(),ship);
        var box=VsPhysics.localBounds(hull);
        check(box!=null,"VS deck bounds");
        var at=BlockPos.containing(box.getCenter().x,box.minY+1,box.getCenter().z);
        var world=VsPhysics.pointToWorld(hull,Vec3.atBottomCenterOf(at.east(2)),false);
        p.teleportTo(world.x,world.y,world.z);
        open(p,at,true);
    }
    private static void click(FobTerminalScreen screen,String text)throws Exception{
        for(var control:(List<?>)field(screen,"controls")){
            if(!field(control,"text").toString().startsWith(text))continue;
            check(field(control,"action")!=null,text);
            screen.mouseClicked((int)field(control,"x")+5,(int)field(control,"y")+6,0);return;
        }
        throw new AssertionError(text);
    }
    private static void prepare(FobTerminalScreen screen)throws Exception{
        var data=(CompoundTag)field(screen,"state");
        check(data.getBoolean("sea")== (phase>0),"camp type");
        var roster=data.getList("pool",10);
        check(!roster.getCompound(0).getList("kit",10).isEmpty(),"loadout");
        if(phase==2||phase==3){
            if(phase==3){
                screen.keyPressed(256,0,0);
                click(screen,"电台面板");
            }else{
                var map=field(screen,"map");
                var unit=((Map<?,?>)field(map,"contacts")).get(roster.getCompound(0).getString("id"));
                check((boolean)field(unit,"visible"),"unit on map");
                screen.mouseClicked((int)field(unit,"sx"),(int)field(unit,"sy"),1);
                check(!((List<?>)field(screen,"menu")).isEmpty(),"right-click menu");
            }
        }
        if(phase==4)click(screen,"电台面板");
    }
    private static void stock(Minecraft mc,FobTerminalScreen screen)throws Exception{
        int seen=0;
        for(var control:(List<?>)field(screen,"controls")){
            String text=field(control,"text").toString();
            if(!text.startsWith("提交背包"))continue;
            boolean materials=text.contains("建材");
            var item=materials?FactoryBlocks.MATERIALS_ITEM.get():FactoryBlocks.FUEL_ITEM.get();
            int n=mc.player.getInventory().items.stream().filter(stack->stack.is(item)).mapToInt(ItemStack::getCount).sum();
            check(n==(materials?3:0)&&text.contains("×"+n+")")&&(field(control,"action")!=null)==materials,text);
            check(mc.font.width(text)<=(int)field(control,"w")-6,"clipping "+text);
            seen++;
        }
        check(seen==2,"deposit controls");
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END||stopped||saving||System.getProperty("tk017.slot")==null)return;
        var mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        if(server==null||mc.level==null||mc.player==null||mc.getOverlay()!=null)return;
        try{
            if(failure!=null)throw failure;
            var id=mc.player.getUUID();
            if(done==null){
                if(mc.screen!=null||++wait<50||wait%5!=0||!authorize(mc))return;
                mc.options.guiScale().set(2);mc.resizeDisplay();
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                mc.getToasts().clear();
                work=CompletableFuture.runAsync(()->land(server.getPlayerList().getPlayer(id)),server);
                return;
            }
            if(work!=null){if(!work.isDone())return;work.join();work=null;}
            if(phase==SHOTS.length){
                var tmp=Files.createTempFile(done.getParent(),"fob",".tmp");
                Files.writeString(tmp,"five FOB views");Files.move(tmp,done,StandardCopyOption.ATOMIC_MOVE);
                stopped=true;return;
            }
            if(phase==1&&!prepared){
                mc.setScreen(null);
                work=CompletableFuture.runAsync(()->deck(server.getPlayerList().getPlayer(id)),server);
                prepared=true;return;
            }
            if(!(mc.screen instanceof FobTerminalScreen screen))return;
            if(!prepared&&frames>=3){prepare(screen);prepared=true;frames=0;}
            if(phase==4&&prepared&&frames>=3&&(int)field(screen,"page")!=1){
                click(screen,"物资");frames=0;
            }
        }catch(Throwable t){stopped=true;t.printStackTrace();if(done!=null)mc.stop();}
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        if(e.phase!=TickEvent.Phase.END||stopped||saving||done==null||work!=null)return;
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof FobTerminalScreen screen)||phase>=SHOTS.length)return;
        try{
            if(++frames<14||!prepared)return;
            if(phase==1)check(((CompoundTag)field(screen,"state")).getBoolean("sea"),"carrier");
            if(phase==3)check(!(boolean)field(screen,"drawer")&&!field(field(screen,"map"),"selection").equals(""),"readout");
            if(phase==4){if((int)field(screen,"page")!=1)return;stock(mc,screen);}
            saving=true;
            String file="fob-"+SHOTS[phase++]+".png";
            prepared=false;frames=0;
            Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),r->{
                try{check(Files.size(mc.gameDirectory.toPath().resolve("screenshots").resolve(file))>1000,file);}
                catch(Throwable t){failure=t;}finally{saving=false;}
            });
        }catch(Throwable t){failure=t;saving=false;}
    }
    private static boolean authorize(Minecraft mc) throws Exception {
        String slot = System.getProperty("tk017.slot"), client = System.getProperty("tk017.clientId", "");
        Path root = Path.of(System.getProperty("tk017.root", "/tmp/tk017_pool")).normalize();
        if (!root.isAbsolute() || !root.equals(root.toRealPath()) || !slot.matches("[01]") || !client.matches("[a-f0-9]{32}")) return false;
        Path dir = root.resolve("clients").resolve(client);
        if (!dir.equals(mc.gameDirectory.toPath().toRealPath())) return false;
        Path cmd = root.resolve("slot_" + slot + "_cmd.json");
        if (!Files.isRegularFile(cmd, LinkOption.NOFOLLOW_LINKS) || Files.size(cmd) > 65536) return false;
        var json = JsonParser.parseString(Files.readString(cmd)).getAsJsonObject();
        if (!client.equals(json.get("client_id").getAsString()) || !"run".equals(json.get("action").getAsString())) return false;
        var scene = json.getAsJsonObject("scene");
        String task = json.get("task_id").getAsString();
        if (!task.matches("fob-cop-[A-Za-z0-9_-]{1,60}") || !scene.has("await_marker")
                || !(task + ".done").equals(scene.get("await_marker").getAsString())) return false;
        var candidate=dir.resolve(task+".done");
        if(Files.exists(candidate,LinkOption.NOFOLLOW_LINKS))return false;
        done=candidate;
        return true;
    }

}
