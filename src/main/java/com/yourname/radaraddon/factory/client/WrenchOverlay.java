package com.yourname.radaraddon.factory.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import com.yourname.radaraddon.factory.FactoryNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;

/** Client preview only. The server owns the scope, current membership and final selection. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class WrenchOverlay {
    private static final ResourceLocation WRENCH = new ResourceLocation("create","wrench");
    static final String[] NAMES = {"直升机停机坪","物资仓","维修站","步兵营地","机场跑道"};
    // Match SupplyRules. In the HUD dimensions are X × Z × Y, including both clicked cells.
    private static final int[] SPAN = {15,9,12,11,15}, HEIGHT = {8,5,6,5,8};
    private static final int MINT=0xFF74FFBF, GOLD=0xFFFFCE79, BLUE=0xFF75BAFF, RED=0xFFF68972;
    private static final AABB[] AREAS = new AABB[5];
    private static final MultiBufferSource.BufferSource LINES = MultiBufferSource.immediate(new BufferBuilder(16384));
    private static ClientLevel level;
    private static BlockPos core, first, target;
    private static AABB anchor, preview;
    private static int type, radius, poll, lease, mask, locateTicks;
    private static BlockPos camp;
    private static double worldX, worldZ;
    private static boolean aboard, pressed;
    private static Object ship;
    private static String problem;

    private WrenchOverlay() {}

    private static void clear() {
        core=first=target=null;
        anchor=preview=null;
        lease=type=radius=mask=locateTicks=0;camp=null;
        ship=null;
        problem=null;
        pressed=aboard=false;
        Arrays.fill(AREAS,null);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        level=null;
        poll=0;
    }

    private static boolean holding(Minecraft mc) {
        return mc.player!=null && mc.level!=null && mc.screen==null && mc.player.isAlive() && !mc.player.isSpectator()
                && WRENCH.equals(ForgeRegistries.ITEMS.getKey(mc.player.getMainHandItem().getItem()));
    }

    static void locate(CompoundTag snapshot,int slot,boolean manual){
        var mc=Minecraft.getInstance();
        clear();
        level=mc.level;
        if(level==null||mc.player==null)return;
        core=BlockPos.of(snapshot.getLong("anchor"));
        type=slot;
        locateTicks=manual?600:240;
        update(snapshot);
    }
    private static boolean viewing(Minecraft mc){
        return locateTicks>0&&mc.player!=null&&mc.level!=null&&mc.screen==null&&mc.player.isAlive();
    }
    private static boolean active(Minecraft mc) {
        if (core==null || level!=mc.level || !holding(mc)&&!viewing(mc) || lease<=0) return false;
        double dx=mc.player.getX()-worldX, dz=mc.player.getZ()-worldZ;
        if(dx*dx+dz*dz<=radius*radius)return true;
        if(camp==null)return false;
        var at=aboard?VsPhysics.pointToWorld(ship,Vec3.atCenterOf(camp),true):Vec3.atCenterOf(camp);
        return at!=null&&Math.hypot(mc.player.getX()-at.x,mc.player.getZ()-at.z)<=radius;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(locateTicks>0)locateTicks--;
        boolean held=holding(mc)||viewing(mc);
        if (level!=mc.level || !held) {
            if (level!=null) { clear(); level=null; poll=0; }
            if (!held) return;
        }
        level=mc.level;
        if (!mc.options.keyUse.isDown()) pressed=false;
        if (core!=null) {
            lease--;
            // Keep the horizontal test in world space while a carrier moves between server replies.
            if (aboard) {
                ship=VsPhysics.shipAt(level,core);
                Vec3 center=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(core),true);
                if (center!=null) { worldX=center.x; worldZ=center.z; }
            }
            if (!active(mc)) clear();
            else aim(mc);
        }
        if (holding(mc)&&--poll<=0) {
            FactoryNetwork.scope();
            poll=8;
        }
    }

    /** Called on the game thread by FactoryClient. An empty scope immediately returns control to Create. */
    public static void update(CompoundTag scope) {
        var mc=Minecraft.getInstance();
        if (level!=mc.level || !holding(mc)&&!viewing(mc) || scope==null || !scope.contains("core",Tag.TAG_LONG)
                || scope.getInt("radius")<=0) {
            clear();
            return;
        }
        BlockPos pos=BlockPos.of(scope.getLong("anchor"));
        int available=scope.getInt("zoneMask");
        if(available==0){clear();return;}
        boolean changed=!pos.equals(core)||(available&1<<type)==0;
        if(changed)clear();
        mask=available;
        core=pos;
        camp=scope.contains("camp")?BlockPos.of(scope.getLong("camp")):null;
        anchor=box(pos,scope.getInt("radius")==96?pos.offset(1,1,1):pos);
        radius=scope.getInt("radius");
        worldX=scope.contains("worldX") ? scope.getDouble("worldX") : pos.getX()+.5;
        worldZ=scope.contains("worldZ") ? scope.getDouble("worldZ") : pos.getZ()+.5;
        aboard=VsPhysics.isShipyardBlock(level,pos);
        ship=aboard ? VsPhysics.shipAt(level,pos) : null;
        lease=Math.max(locateTicks,32);
        if (!active(mc)) { clear(); return; }
        Arrays.fill(AREAS,null);
        var list=scope.getList("areas",Tag.TAG_COMPOUND);
        for (int i=0;i<Math.min(AREAS.length,list.size());i++) {
            var row=list.getCompound(i);
            int k=row.getInt("type");
            if (k>=0 && k<AREAS.length && row.contains("a") && row.contains("b"))
                AREAS[k]=box(BlockPos.of(row.getLong("a")),BlockPos.of(row.getLong("b")));
        }
        if (changed) {
            type=Integer.numberOfTrailingZeros(mask);
            for(int i=0;i<5;i++)if((mask&1<<i)!=0&&AREAS[i]==null){type=i;break;}
        }
        aim(mc);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        var mc=Minecraft.getInstance();
        if (!active(mc) || !holding(mc) || Integer.bitCount(mask)<2 || !Screen.hasShiftDown() || event.getScrollDelta()==0) return;
        event.setCanceled(true);
        first=null;
        do{type=(type+(event.getScrollDelta()>0?4:1))%5;}while((mask&1<<type)==0);
        aim(mc);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void click(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide || event.getHand()!=InteractionHand.MAIN_HAND) return;
        var mc=Minecraft.getInstance();
        if (event.getEntity()!=mc.player || !active(mc)||!holding(mc)||!mc.player.isShiftKeyDown()) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (pressed) return; // Vanilla repeats a held use key. A second corner needs a second press.
        pressed=true;
        var p=event.getPos().immutable();
        String reason=check(p);
        if (p.equals(first)) first=null;
        else if (reason!=null) mc.player.displayClientMessage(Component.literal(reason),true);
        else if (first==null) first=p;
        else {
            FactoryNetwork.select(core,type,first,p);
            first=null;
        }
        aim(mc);
    }

    private static AABB box(BlockPos a,BlockPos b) {
        return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
                Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);
    }

    private static String dims(int x,int z,int y) { return x+"×"+z+"×"+y; }

    private static String check(BlockPos p) {
        if (level.isOutsideBuildHeight(p) || !level.hasChunkAt(p)) return "角点不可用";
        if (aboard) {
            if (ship==null || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=VsPhysics.shipId(ship))
                return "请选择同一航母的甲板";
        } else if (VsPhysics.isShipyardBlock(level,p)) return "陆地区域不可跨船";
        AABB b=box(first==null?p:first,p);
        // Same inclusive cell test as SupplyZone.inside, including the two unclicked X/Z corners.
        BlockPos center=type==4||camp==null?core:camp;
        double dx=Math.max(Math.abs(b.minX-center.getX()),Math.abs(b.maxX-1-center.getX()));
        double dz=Math.max(Math.abs(b.minZ-center.getZ()),Math.abs(b.maxZ-1-center.getZ()));
        if (dx*dx+dz*dz>radius*radius || b.minY<center.getY()-radius || b.maxY-1>center.getY()+radius)
            return "超出作用域";
        if (b.intersects(anchor)) return "选区占用核心";
        for (int i=0;i<AREAS.length;i++) {
            if (i!=type && AREAS[i]!=null && b.intersects(AREAS[i])) return "与"+NAMES[i]+"重叠";
        }
        if (first!=null) {
            int x=Math.max(0,SPAN[type]-(int)b.getXsize()), z=Math.max(0,SPAN[type]-(int)b.getZsize());
            int h=Math.max(0,HEIGHT[type]-(int)b.getYsize());
            if (x+z+h>0) return "还缺 "+dims(x,z,h);
        }
        return null;
    }

    private static void aim(Minecraft mc) {
        if(!holding(mc)){target=null;preview=null;problem=null;return;}
        target=mc.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK ? h.getBlockPos() : null;
        problem=target==null ? null : check(target);
        // A ray can switch between a shipyard and the surrounding terrain.
        // Never draw a line crossing those unrelated coordinate spaces.
        preview=target==null || target.distSqr(core)>9.0*radius*radius
                ? null : box(first==null ? target : first,target);
    }

    private static int tint() { return problem!=null ? RED : first==null ? GOLD : MINT; }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (mc.options.hideGui || !active(mc)) return;
        var g=event.getGuiGraphics();
        var f=mc.font;
        String title=NAMES[type]+"   最小 "+dims(SPAN[type],SPAN[type],HEIGHT[type]);
        var area=AREAS[type];
        if(area!=null)title=NAMES[type]+"   "+dims((int)area.getXsize(),(int)area.getZsize(),(int)area.getYsize());
        String tag=(AREAS[type]!=null ? "已划定" : "待划定")+"   R "+radius;
        String prompt=(Integer.bitCount(mask)==1 ? "" : "Shift+滚轮 换区   ")+"Shift+"
                +(first==null ? "右键 起点" : first.equals(target) ? "右键 取消" : "右键 对角点");
        String state=problem;
        if (state==null) {
            if (target==null) state="指向方块";
            else if (first==null) state="可选";
            else state="达标";
        }
        if (preview!=null && first!=null)
            state=dims((int)preview.getXsize(),(int)preview.getZsize(),(int)preview.getYsize())+"   "+state;
        if(!holding(mc)){prompt="手持机械动力扳手可微调";state="定位 "+((locateTicks+19)/20)+"s";}
        int max=g.guiWidth()-12;
        if (f.width(prompt)+f.width(state)+22>max) prompt=prompt.substring(prompt.indexOf("右键"));
        int w=Math.min(max,Math.max(242,Math.max(f.width(title)+f.width(tag),f.width(prompt)+f.width(state))+22));
        int x=(g.guiWidth()-w)/2, y=Math.max(5,g.guiHeight()-101);
        g.fill(x,y,x+w,y+28,0xED0C1618);
        g.fill(x,y,x+w,y+14,0xFF0C2824);
        g.fill(x,y,x+w,y+1,RadarGuiTheme.C_BORDER);
        g.fill(x,y,x+2,y+28,tint());
        g.drawString(f,title,x+7,y+3,0xFFDFEAE5,false);
        g.drawString(f,tag,x+w-6-f.width(tag),y+3,AREAS[type]!=null?BLUE:GOLD,false);
        g.drawString(f,prompt,x+7,y+17,0xFF96ACA7,false);
        g.drawString(f,state,x+w-6-f.width(state),y+17,tint(),false);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent e) {
        if (e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var mc=Minecraft.getInstance();
        if (mc.options.hideGui || !active(mc) || (aboard && ship==null)) return;
        var lines=LINES.getBuffer(RenderType.lines());
        try {
            wire(e,lines,anchor,BLUE,.72f);
            for (int i=0;i<AREAS.length;i++) {
                if (AREAS[i]!=null&&(locateTicks==0||i==type)) wire(e,lines,AREAS[i],i==type ? MINT : BLUE,i==type ? .82f : .5f);
            }
            if (first!=null) wire(e,lines,new AABB(first),GOLD,1);
            if (preview!=null && !target.equals(first)) wire(e,lines,preview,tint(),1);
        } finally {
            LINES.endBatch(RenderType.lines());
        }
    }

    private static void wire(RenderLevelStageEvent e,VertexConsumer lines,AABB bounds,int rgb,float alpha) {
        var pose=e.getPoseStack();
        var camera=e.getCamera().getPosition();
        var box=bounds.inflate(.016);
        float r=((rgb>>16)&255)/255f, g=((rgb>>8)&255)/255f, b=(rgb&255)/255f;
        if (!aboard) {
            LevelRenderer.renderLineBox(pose,lines,box.move(-camera.x,-camera.y,-camera.z),r,g,b,alpha);
            return;
        }
        // Transform all corners, retaining the rotation of the carrier deck.
        var points=new Vec3[8];
        for (int i=0;i<8;i++) {
            Vec3 local=new Vec3((i&1)==0 ? box.minX : box.maxX,(i&2)==0 ? box.minY : box.maxY,
                    (i&4)==0 ? box.minZ : box.maxZ);
            Vec3 world=VsPhysics.pointToWorld(ship,local,true);
            if (world==null) return;
            points[i]=world.subtract(camera);
        }
        var matrix=pose.last().pose();
        var normal=pose.last().normal();
        for (int i=0;i<8;i++) for (int bit=1;bit<=4;bit<<=1) {
            if ((i&bit)!=0) continue;
            Vec3 a=points[i], z=points[i|bit], n=z.subtract(a).normalize();
            lines.vertex(matrix,(float)a.x,(float)a.y,(float)a.z).color(r,g,b,alpha)
                    .normal(normal,(float)n.x,(float)n.y,(float)n.z).endVertex();
            lines.vertex(matrix,(float)z.x,(float)z.y,(float)z.z).color(r,g,b,alpha)
                    .normal(normal,(float)n.x,(float)n.y,(float)n.z).endVertex();
        }
    }
}
