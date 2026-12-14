package com.yourname.radaraddon.industry;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;
import java.util.*;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class Industry {
    public static final boolean ENABLED=Industry.class.getResource("/radaraddon/industry.enabled")!=null;
    public static boolean hidden(String path) {
        if(ENABLED) return false;
        return path.equals("geo_scanner") || path.equals("field_extractor") || path.equals("park_console")
                || path.matches("(raw|stock|bundle)_(ferrous|cupric|silica|carbon)");
    }
    static final List<RegistryObject<Item>> ORES=new ArrayList<>();
    static final List<RegistryObject<Item>> PRODUCTS=new ArrayList<>();
    static final RegistryObject<Item> METER=RadarAddonMod.ITEMS.register("geo_scanner",SurveyItem::new);
    static final RegistryObject<Block> DRILL=RadarAddonMod.BLOCKS.register("field_extractor",ExtractorBlock::new);
    private static final int[] COLORS={0xe59669,0x50e4bd,0xabeaff,0xafa1d0};
    static final RegistryObject<Block> CONSOLE=RadarAddonMod.BLOCKS.register("park_console",ParkConsole::new);
    public static void init() {
        for(String name:List.of("ferrous","cupric","silica","carbon")) {
            ORES.add(RadarAddonMod.ITEMS.register("raw_"+name,()->new Item(new Item.Properties())));
            RadarAddonMod.ITEMS.register("bundle_"+name,()->new Item(new Item.Properties()));
            PRODUCTS.add(RadarAddonMod.ITEMS.register("stock_"+name,()->new Item(new Item.Properties())));
        }
        RadarAddonMod.ITEMS.register("field_extractor",()->new BlockItem(DRILL.get(),new Item.Properties()));
    }

    static boolean valid(Level l) {
        return VS2ReflectionHelper.isLiveMinecraftLevel(l) && l.dimension()==Level.OVERWORLD;
    }

    static boolean surface(ServerLevel l,BlockPos pos) {
        if(!CampaignChunks.loaded(l,pos)) return false;
        var s=l.getBlockState(pos);
        return (s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(BlockTags.DIRT)||s.is(BlockTags.SAND)
                ||s.is(Blocks.GRAVEL)||s.is(Blocks.CLAY)||s.is(Blocks.SNOW_BLOCK))
                && pos.getY()>=l.getHeight(Heightmap.Types.OCEAN_FLOOR,pos.getX(),pos.getZ())-7;
    }

    static void hint(Player p,String text) { p.displayClientMessage(Component.literal(text),true); }
    static Item ore(Deposit d) { return ORES.get(d.kind()).get(); }
    static Item stock(Deposit d) { return PRODUCTS.get(d.kind()).get(); }

    static void scan(ServerPlayer player,BlockPos pos,boolean harvest) {
        var l=player.serverLevel();
        if(!valid(l)) { hint(player,"勘探仪仅支持主世界"); return; }
        var data=IndustrialData.get(l);
        var site=data.field(l,pos.getX(),pos.getZ());
        int dx=site.x()-pos.getX(), dz=site.z()-pos.getZ();
        if(!site.contains(pos.getX(),pos.getZ())) {
            String dir=(dz < -9 ? "北" : dz > 9 ? "南" : "")+(dx < -9 ? "西" : dx > 9 ? "东" : "");
            hint(player,"勘探  /  "+dir+"  约 "+Math.round(Math.hypot(dx,dz)/10)*10+" 格  ·  潜行对空使用查看地图");
            return;
        }
        if(!harvest) {
            data.discover(site,player.getUUID());
            hint(player,site.label()+"  ·  右键天然地表采集");
            return;
        }
        if(!surface(l,pos)) { hint(player,"请在地表的天然土石、沙砾上采集"); return; }
        var pool=data.access(site,l.getGameTime());
        if(pool.hand<=0) { hint(player,"本轮手采额度用完，"+(5-l.getGameTime()%100/20)+" 秒后恢复"); return; }
        ItemStack stack=new ItemStack(ore(site));
        if(player.getInventory().getSlotWithRemainingSpace(stack)<0 && player.getInventory().getFreeSlot()<0 || !player.getInventory().add(stack)) { hint(player,"背包已满"); return; }
        pool.hand--;
        data.discover(site,player.getUUID());
        player.getCooldowns().addCooldown(METER.get(),10);
        hint(player,site.label()+" +1  ·  本轮剩余 "+pool.hand+"  /  熔炉加工");
    }

    @SubscribeEvent public static void collect(PlayerInteractEvent.RightClickBlock event) {
        if(!ENABLED) return;
        if(!valid(event.getLevel()) || event.getEntity().isSpectator() || !event.getEntity().mayBuild()) return;
        if(!event.getLevel().isClientSide && !CampaignChunks.loaded(event.getLevel(),event.getPos())) return;
        if(!event.getLevel().getBlockState(event.getPos()).is(DRILL.get()) && event.getItemStack().isEmpty() && event.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND
                && event.getEntity().isShiftKeyDown() && event.getEntity().getOffhandItem().isEmpty()) {
            if(event.getEntity() instanceof ServerPlayer p && surface(p.serverLevel(),event.getPos())) {
                var d=IndustrialData.get(p.serverLevel()).field(p.serverLevel(),event.getPos().getX(),event.getPos().getZ());
                if(d.contains(event.getPos().getX(),event.getPos().getZ()) && !p.getCooldowns().isOnCooldown(METER.get()))
                    scan(p,event.getPos(),true);
            }
            return;
        }
        boolean meter=event.getItemStack().is(METER.get());
        if(!meter && !event.getEntity().isShiftKeyDown()) return;
        if(event.getLevel().getBlockState(event.getPos()).is(DRILL.get())) {
            if(event.getEntity().isShiftKeyDown() && (event.getItemStack().isEmpty()
                    || PRODUCTS.stream().anyMatch(item->event.getItemStack().is(item.get()))))
                event.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.ALLOW);
            return;
        }
        if(!meter) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if(event.getEntity() instanceof ServerPlayer p && !p.getCooldowns().isOnCooldown(METER.get()))
            scan(p,event.getPos(),true);
    }

    @SubscribeEvent public static void trace(TickEvent.PlayerTickEvent event) {
        if(!ENABLED) return;
        if(event.phase!=TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p.tickCount%16!=0 || !valid(p.serverLevel()) || p.isSpectator()) return;
        var l=p.serverLevel();
        boolean holding=p.getMainHandItem().is(METER.get());
        if(!holding && p.tickCount%64!=0) return;
        var site=IndustrialData.get(l).field(l,p.getBlockX(),p.getBlockZ());
        if(Math.hypot(site.x()-p.getX(),site.z()-p.getZ())>39) return;
        int c=COLORS[site.kind()];
        var dust=new DustParticleOptions(new org.joml.Vector3f((c>>16)/255f,((c>>8)&255)/255f,(c&255)/255f),1.3f);
        var random=java.util.concurrent.ThreadLocalRandom.current();
        for(int i=0;i<(holding?12:5);i++) {
            int x=p.getBlockX()+random.nextInt(25)-12,z=p.getBlockZ()+random.nextInt(25)-12;
            if(!site.contains(x,z)||!CampaignChunks.loaded(l,new BlockPos(x,0,z))) continue;
            var ground=new BlockPos(x,l.getHeight(Heightmap.Types.OCEAN_FLOOR,x,z)-1,z);
            if(surface(l,ground)) l.sendParticles(p,dust,false,x+.5,ground.getY()+1.3,z+.5,4,.3,.15,.3,0);
        }
    }

    @SubscribeEvent public static void protect(BlockEvent.BreakEvent e) {
        if(e.getState().is(CONSOLE.get()) && e.getLevel() instanceof ServerLevel world && valid(world)) {
            ParkOps.protect(e,world);
            return;
        }
        if(!e.getState().is(DRILL.get()) || !(e.getLevel() instanceof ServerLevel l) || !valid(l)) return;
        var pos=e.getPos();
        var pool=IndustrialData.get(l).pools.get(Deposit.key(pos.getX(),pos.getZ()));
        int i=pool==null ? -1 : pool.slot(pos.asLong());
        if(i>=0 && !e.getPlayer().getUUID().equals(pool.owners[i]) && !e.getPlayer().hasPermissions(2)) {
            e.setCanceled(true);
            hint(e.getPlayer(),"仅机主可拆除");
        }
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent e) {
        if(!ENABLED) return;
        e.getDispatcher().register(Commands.literal("park").executes(c->{
            ParkOps.open(c.getSource().getPlayerOrException());
            return 1;
        }));
        e.getDispatcher().register(Commands.literal("mineral")
            .executes(c->{
                c.getSource().sendSystemMessage(Component.literal("勘探仪：工作台上排 玻璃板 / 指南针 / 玻璃板，下排 铜锭 / 红石粉 / 铜锭。对空扫描，潜行对空查看地图，右键天然地表采集，或双手空着潜行右键。原矿熔炼后用四份同类材料围住铁镐制作矿机。手持8份对应精料潜行右键矿机升级。9份精料可打包。站在已勘探矿场使用 /mineral share 玩家名 或 /mineral publish。"));
                return 1;
            })
            .then(Commands.literal("share").then(Commands.argument("player",EntityArgument.player())
                    .executes(c->share(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"player")))))
            .then(Commands.literal("publish").executes(c->share(c.getSource().getPlayerOrException(),null))));
    }

    private static int share(ServerPlayer p,ServerPlayer other) {
        var l=p.serverLevel();
        if(!valid(l)) return 0;
        var data=IndustrialData.get(l);
        Deposit site=data.field(l,p.getBlockX(),p.getBlockZ());
        if(!site.contains(p.getBlockX(),p.getBlockZ()) || !data.surveys.getOrDefault(p.getUUID(),Set.of()).contains(site.key())) {
            hint(p,"请先站在矿场内完成勘探"); return 0;
        }
        if(other==null) {
            data.published.add(site.key());
            data.setDirty();
        } else {
            data.discover(site,other.getUUID());
            other.sendSystemMessage(Component.literal(p.getGameProfile().getName()+" 分享了矿场  "+site.label()));
        }
        p.sendSystemMessage(Component.literal((other==null?"已公开 ":"已分享 ")+site.label()));
        return 1;
    }
}
