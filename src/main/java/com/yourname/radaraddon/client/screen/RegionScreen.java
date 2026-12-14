package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;

import java.util.*;
import static com.yourname.radaraddon.network.RegionRequest.*;

/** A single server-backed panel, scoped to one opening of one game device. */
public final class RegionScreen extends Screen {
    private static final String[] MODES={"推进","驻留","集结","撤回"};
    private static final String[] OPS={"advance","hold","gather","return"};
    private static final String[] TYPES={"步兵","车辆","直升机","战斗机","轰炸机"};
    private static final String[] PRIORITY={"低","中","高"};
    private final Screen parent;
    private final BlockPos station;
    private final int source;
    private final UUID session=UUID.randomUUID();
    private final List<BlockPos> points=new ArrayList<>();
    private final List<String> names=new ArrayList<>();
    private CompoundTag data=new CompoundTag(),plan=new CompoundTag();
    private int age,noticeUntil,point,page,tab,left,top,w,h,rows,confirm;
    private String notice="正在同步…";
    private boolean received;

    public RegionScreen(Screen parent,int source,BlockPos station,BlockPos at) {
        super(Component.literal("区域指挥"));
        this.parent=parent; this.source=source; this.station=station==null?BlockPos.ZERO:station;
        if(at!=null) {points.add(at);names.add(source==HAND?"准星":"地图");}
        if(source==HAND)for(RadioMarkSnap m:RadioNetClient.marks) {
            if(m.iff!=RadioNetClient.iff() || m.iff<=0)continue;
            points.add(BlockPos.containing(m.x,m.y,m.z)); names.add("标记 "+m.code);
        }
    }
    public static void receive(RegionSnapshot response) {
        if(!(Minecraft.getInstance().screen instanceof RegionScreen s) || !s.session.equals(response.screen()))return;
        s.data=response.data(); s.plan=s.data.getCompound("plan");
        s.received=true;
        String reply=s.data.getString("reply");
        if(!reply.isEmpty()){s.notice=reply;s.noticeUntil=s.age+65;}
        s.layout();
    }
    private void request(String op,String arg,CompoundTag task) {
        BlockPos goal=points.isEmpty()?BlockPos.ZERO:points.get(point);
        UUID id=task.hasUUID("id")?task.getUUID("id"):NEW;
        RadioNetChannel.sendToServer(new RegionRequest(source,station,session,op,goal.getX(),goal.getZ(),id,task.getLong("version"),arg));
        if(!op.equals("read"))confirm=0;
    }
    private void send(String op) {request(op,"",plan);}
    private boolean current(){return plan.hasUUID("id");}
    private boolean editor(){return current() && data.getBoolean("leader");}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.setScreen(parent);}
    @Override protected void init() {
        w=Math.min(width-12,428);h=Math.min(height-10,310);
        left=(width-w)/2;top=(height-h)/2;
        layout();send("read");
    }
    @Override public void tick() {
        if(++age%20==0)send("read");
        if(confirm!=0 && age>confirm){confirm=0;layout();}
    }
    private void slot(int i,int count,int y,String label,boolean enabled,Runnable action) {
        int x=left+8+i*(w-14)/count;
        int size=left+8+(i+1)*(w-14)/count-x-2;
        var b=Button.builder(Component.literal(font.plainSubstrByWidth(label,size-6)),ignore->action.run())
                .bounds(x,top+y,size,17).build();
        b.active=enabled;
        addRenderableWidget(b);
    }
    private ListTag entries() {
        if(!current())return data.getList("options",10);
        return tab==0?data.getList("members",10):plan.getList("queue",10);
    }
    private void layout() {
        clearWidgets();
        boolean ok=received && !data.contains("error");
        boolean move=ok && !points.isEmpty() && (!current() || editor());
        slot(3,4,5,"返回",true,this::onClose);
        if(source==HAND && points.size()>1)
            slot(3,4,25,"切换标记",true,()->point=(point+1)%points.size());
        for(int i=0;i<4;i++) {
            int index=i;
            slot(i,4,54,MODES[i],move,()->send(OPS[index]));
        }
        boolean advanced=source==RADIO && current();
        if(current()) {
            slot(advanced?3:0,advanced?4:1,74,editor()?(confirm>age?"确认取消":"取消任务"):"退出编组",ok,()->{
                if(editor() && confirm<=age){confirm=age+60;layout();return;}
                send(editor()?"cancel":"leave");
            });
        }
        if(advanced) {
            slot(0,4,74,"追加目标",move && plan.getInt("order")==0,()->send("enqueue"));
            slot(1,4,74,"撤销队尾",editor() && !plan.getList("queue",10).isEmpty(),()->send("pop"));
            slot(2,4,74,"优先级 "+PRIORITY[plan.getInt("priority")],editor(),()->send("priority"));
            for(int i=0;i<5;i++) {
                int bit=1<<i;
                slot(i,5,94,((plan.getInt("mask")&bit)!=0?"✓ ":"")+TYPES[i],editor(),
                        ()->request("type",Integer.toString(bit),plan));
            }
            slot(0,3,114,data.getBoolean("manual")?"恢复自动":"自动编组",editor(),()->send("auto"));
            slot(1,3,114,"成员 "+plan.getInt("size")+"/8",true,()->{tab=page=0;layout();});
            slot(2,3,114,"队列 "+plan.getList("queue",10).size()+"/12",true,()->{tab=1;page=0;layout();});
        }
        int y=advanced?136:96;
        rows=Math.max(1,(h-y-36)/18);
        ListTag entries=entries();
        int pages=Math.max(1,(entries.size()+rows-1)/rows);
        page=Math.min(page,pages-1);
        for(int i=0;i<rows && page*rows+i<entries.size();i++) {
            int pos=page*rows+i;
            CompoundTag row=entries.getCompound(pos);
            int dy=y+18*i;
            if(!current()) {
                slot(0,1,dy,"加入 "+row.getString("name")+"   "+coords(row)+"   "+row.getString("phase"),ok,
                    ()->request("join","",row));
            } else if(tab==0) {
                String key=row.getString("key");
                String shortKey=key.substring(0,Math.min(6,key.length()));
                String title=(row.getBoolean("chosen")?"✓ ":"")+row.getString("name")+"  "+shortKey+"   "
                    +row.getString("state")+(row.contains("distance")?"   "+row.getInt("distance")+" m":"");
                slot(0,1,dy,title,editor() && !key.isEmpty(),()->request("unit",key,plan));
            } else slot(0,1,dy,(pos+1)+"    "+coords(row),false,()->{});
        }
        if(pages>1) {
            slot(0,3,h-34,"上一页",page>0,()->{page--;layout();});
            slot(1,3,h-34,(page+1)+" / "+pages,false,()->{});
            slot(2,3,h-34,"下一页",page+1<pages,()->{page++;layout();});
        }
    }
    private static String coords(CompoundTag row) {
        return (row.getInt("sector")>=0?"区 "+(row.getInt("sector")+1)+"  ":"野外  ")+row.getInt("x")+", "+row.getInt("z");
    }
    private void line(GuiGraphics g,String value,int y,int color,int max) {
        g.drawString(font,font.plainSubstrByWidth(value,max),left+10,top+y,color,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        g.fill(0,0,width,height,0x9904070b);
        g.fill(left,top,left+w,top+h,0xfa142125);
        g.fill(left,top,left+w,top+2,0xff7fd0b0);
        line(g,"区域指挥    /    "+(source==RADIO?"战术电台":source==HALL?"战略地图":"对讲机"),10,0xffb3f2db,w*3/4-12);
        String target=points.isEmpty()?"未选点，请对准地面或选标记":names.get(point)+"    X "+points.get(point).getX()+"   Z "+points.get(point).getZ();
        line(g,target,29,0xfff0d397,w*3/4-8);
        String status=current()?MODES[plan.getInt("order")]+"   "+coords(plan)+"   "+plan.getString("phase")
            +"   "+plan.getInt("size")+" 组 / "+plan.getInt("players")+" 人":"新建任务，或在下方加入同队任务";
        line(g,status,42,0xffe2ebed,w-20);
        if(!current())line(g,"可加入的任务   "+entries().size(),80,0xff91b8be,w-20);
        else if(source!=RADIO) {
            line(g,"阶段 "+(plan.getInt("stage")+1)+"    后续区域 "+plan.getList("queue",10).size(),101,0xffb5d5db,w-20);
            line(g,"在战术电台中查看成员与队列",119,0xff91b8be,w-20);
        }
        String tip=!received?"正在同步…":data.contains("error")?data.getString("error"):age<noticeUntil?notice:
            editor() && source==RADIO?(tab==0?"点成员指定编组，新指令清空队列":"回地图选点后可追加目标"):
            "沿用现有单位，单独指令优先";
        line(g,tip,h-12,0xffe3c388,w-20);
        super.render(g,mx,my,partial);
    }
}
