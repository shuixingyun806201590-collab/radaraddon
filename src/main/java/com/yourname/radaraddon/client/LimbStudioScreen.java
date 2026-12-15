package com.yourname.radaraddon.client;

import com.yourname.radaraddon.limb.LimbStudioPacket;
import com.yourname.radaraddon.limb.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class LimbStudioScreen extends Screen {
    private static final String[] SCENES={"平地","上坡","横坡","村庄","台阶","急转制动","跑跳","断腿"};
    private static final String[] LABEL={"站高","外展","步幅","步频","抬脚","适应","俯仰","起伏","相位","落点","单腿抬高","关节"};
    private final LimbStageView view=new LimbStageView();
    private final double[] com=new double[3],dir=new double[3];
    private final long ship;
    private final long[] layout;
    private final ListTag rows,crew;
    private final CoreLeg[] legs;
    private final double mass;
    private final boolean seated;
    private GaitStage stage;
    private GaitProfile draft;
    private int scene,leg,joint,frame,page,member,unit,drag=-1,skip,rate=1,seek=-1;
    private boolean play=true,trails=true,orbit;
    private String message="拖动视角 · 滚轮缩放 · 拖关节改姿势";
    private String name="我的步态";
    private EditBox titleBox;
    private final Path library=Minecraft.getInstance().gameDirectory.toPath().resolve("radar-gaits");
    private List<Path> files=List.of();
    private int file=-1;
    private LimbStudioScreen(CompoundTag d){
        super(Component.literal("机械肢试验场"));
        rows=d.getList("rows",10);crew=d.getList("crew",10);
        ship=d.getLong("ship");seated=d.getBoolean("seated");
        mass=d.getDouble("mass");
        int n=d.getInt("legs");
        layout=new long[n];legs=new CoreLeg[n];
        for(int j=0;j<3;j++){com[j]=d.getDouble("c"+j);dir[j]=d.getDouble("d"+j);}
        for(int i=0;i<n;i++){
            var t=rows.getCompound(i);
            var a=t.getList("j",11);
            int[][] h=new int[a.size()][];
            for(int k=0;k<h.length;k++)h[k]=a.getIntArray(k);
            layout[i]=t.getLong("pos");
            BlockPos p=BlockPos.of(layout[i]);
            legs[i]=new CoreLeg(new double[]{p.getX(),p.getY(),p.getZ()},t.getInt("face"),h,t.getIntArray("foot"),false);
        }
        if(n>0){
            reset();
            draft=GaitProfile.capture(stage.plan);
            if(d.contains("design"))try{draft.importFrom(GaitProfile.decode(d.getByteArray("design")));}
            catch(IOException e){message="旧步态读取失败，使用默认草稿";}
            stage.plan.profile=draft;
        }else page=2;
    }
    public static void open(CompoundTag d){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null)return;
        if(mc.screen instanceof LimbStudioScreen current && current.ship==d.getLong("ship")){
            if(current.rows.size()!=d.getList("rows",10).size() || current.legs.length!=d.getInt("legs")){
                current.message="机体结构有变化，请重新打开";return;
            }
            current.crew.clear();current.crew.addAll(d.getList("crew",10));current.member=0;
            current.rows.clear(); current.rows.addAll(d.getList("rows",10));
            current.message="已同步机械肢分工";return;
        }
        if(mc.screen!=null && !(mc.screen instanceof LimbStationScreen))return;
        if(d.getList("rows",10).isEmpty()){mc.player.displayClientMessage(Component.literal("未发现已组装机械肢"),true);return;}
        mc.setScreen(new LimbStudioScreen(d));
    }
    private void reset(){stage=new GaitStage(legs,com,dir,mass,scene,leg,draft);seek=-1;}
    private void button(int x,int y,int w,String label,Runnable action){
        addRenderableWidget(Button.builder(Component.literal(label),b->action.run()).bounds(x,y,w,16).build());
    }
    private void tab(int i){if(legs.length==0 && i!=2)return;page=i;drag=-1;rebuildWidgets();}
    @Override protected void init(){
        int x=width-144;
        button(5,4,52,"步态",()->tab(0));button(59,4,52,"步态库",()->tab(1));button(113,4,52,"分工",()->tab(2));
        button(width-40,4,34,"退出",this::onClose);
        if(legs.length>0){
            button(167,4,58,"应用机体",()->submit(false));
            button(6,height-42,38,play?"暂停":"播放",()->{play=!play;seek=-1;rebuildWidgets();});
            button(46,height-42,38,"1/"+rate+"速",()->{rate=rate==4?1:rate*2;rebuildWidgets();});
            button(86,height-42,34,"重置",this::reset);
            button(122,height-42,48,SCENES[scene],()->{scene=(scene+1)%SCENES.length;reset();rebuildWidgets();});
            button(172,height-42,32,"轨迹",()->trails=!trails);
        }
        if(page==0){
            button(x,25,44,"腿 "+(leg+1),()->{leg=(leg+1)%legs.length;joint=0;if(scene==7)reset();rebuildWidgets();});
            button(x+46,25,46,"节 "+(joint+1),()->{joint=(joint+1)%legs[leg].links.count();rebuildWidgets();});
            button(x+94,25,44,"镜像",this::mirror);
        }else if(page==1){
            titleBox=new EditBox(font,x,32,136,16,Component.literal("预设名"));
            titleBox.setMaxLength(32);titleBox.setValue(name);titleBox.setResponder(s->name=s);addRenderableWidget(titleBox);
            button(x,53,136,"另存到个人库",this::save);
            button(x,72,66,"上一份",()->cycle(-1));button(x+70,72,66,"下一份",()->cycle(1));
            button(x,91,136,"载入并适配到草稿",this::loadPreset);
            button(x,112,136,"恢复机体默认步态",()->submit(true));
            button(x,132,136,"打开分享文件夹",()->{
                try{Files.createDirectories(library);net.minecraft.Util.getPlatform().openFile(library.toFile());}
                catch(IOException e){message=e.getMessage();}
            });
            button(x,153,66,"低伏",()->preset(false)); button(x+70,153,66,"重步",()->preset(true));
        }else{
            button(x,27,65,"上一肢",()->unit=Math.floorMod(unit-1,rows.size()));
            button(x+69,27,67,"下一肢",()->unit=(unit+1)%rows.size());
            button(x,88,136,"切换乘员",()->member=(member+1)%(crew.size()+1));
            button(x,107,136,"确认分配",()->{
                var t=packet();t.putLong("base",rows.getCompound(unit).getLong("pos"));
                if(member>0)t.putUUID("user",crew.getCompound(member-1).getUUID("user"));
                LimbStudioPacket.send(LimbStudioPacket.ASSIGN,t);
            });
            if(seated)button(x,128,136,"手动控制所选腿",()->{
                if(unit<legs.length){LimbFootInput.select(ship,layout[unit]);onClose();}
                else message="请先选择机械腿";
            });
        }
    }
    private void preset(boolean heavy){
        double[] values=heavy?new double[]{1.08,1,1.1,.78,1.35,.85,3,.85}:new double[]{.72,1.16,.85,1.2,.9,.75,2,.12};
        System.arraycopy(values,0,draft.style,0,8);reset();
    }
    private CompoundTag packet(){var t=new CompoundTag(); t.putLong("ship",ship);return t;}
    private void submit(boolean clear){
        try{
            var t=packet();t.putLongArray("layout",layout);
            if(!clear)t.putByteArray("design",draft.encode());
            LimbStudioPacket.send(clear?LimbStudioPacket.RESET:LimbStudioPacket.APPLY,t);
            onClose();
        }catch(IllegalArgumentException e){message=e.getMessage();}
    }
    private void mirror(){
        int other=-1;double best=Double.POSITIVE_INFINITY;
        for(int j=0;j<legs.length;j++)if(j!=leg){
            double d=Math.hypot(draft.mounts[j][0]+draft.mounts[leg][0],draft.mounts[j][1]-draft.mounts[leg][1]);
            if(d<best){other=j;best=d;}
        }
        if(other>=0){draft.copyLeg(draft,leg,other,true);draft.phase[other]=(draft.phase[leg]+.5)%1;message="镜像至腿 "+(other+1);}
    }
    private void save(){
        try{
            if(!name.matches("[\\p{L}0-9 _-]{1,32}") || name.isBlank()){message="名称仅限文字、数字、空格和 _ -";return;}
            Files.createDirectories(library);
            Files.write(library.resolve(name+".gait"),draft.encode(),StandardOpenOption.CREATE_NEW);
            message="已保存 "+name+".gait";
        }catch(FileAlreadyExistsException e){message="名称已存在，请换名另存";}
        catch(IOException|IllegalArgumentException e){message=e.getMessage();}
    }
    private void cycle(int step){
        try{
            Files.createDirectories(library);
            try(var entries=Files.list(library)){
                files=entries.filter(p->p.toString().endsWith(".gait") && Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).sorted().toList();
            }
            if(files.isEmpty()){message="个人库为空";return;}
            file=Math.floorMod(file+step,files.size());
            String f=files.get(file).getFileName().toString();
            titleBox.setValue(f.substring(0,f.length()-5));message="选中 "+f;
        }catch(IOException e){message=e.getMessage();}
    }
    private void loadPreset(){
        if(file<0 || file>=files.size()){cycle(1);if(files.isEmpty())return;}
        try(var in=Files.newInputStream(files.get(file),LinkOption.NOFOLLOW_LINKS)){
            int n=draft.importFrom(GaitProfile.decode(in.readNBytes(GaitProfile.MAX_BYTES+1)));
            reset();message="草稿已载入 · "+n+" 条腿重新适配";
        }catch(IOException e){message="读取失败，请检查预设格式";}
    }
    private double value(int i){
        if(i<8)return draft.style[i];
        return switch(i){case 8->draft.phase[leg];case 9->draft.offset[leg];case 10->draft.raise[leg];default->draft.keys[leg][frame][joint];};
    }
    private double min(int i){return i<5?.5:i==6?-15:i==9?-.35:i==10?.5:i==11?-90:0;}
    private double max(int i){return i<5?1.5:i==6?15:i==9?.35:i==10?2:i==11?90:1;}
    private void edit(int i,double x){
        double u=Math.max(0,Math.min(1,(x-width+98)/90));
        double v=min(i)+(max(i)-min(i))*u;
        if(i<8)draft.style[i]=v;
        else if(i==8)draft.phase[leg]=v;
        else if(i==9)draft.offset[leg]=v;
        else if(i==10)draft.raise[leg]=v;
        else draft.keys[leg][frame][joint]=v;
        if(i==11 || i==8)pose();
    }
    private void pose(){
        play=false;seek=-1;
        stage.plan.phase=(frame/8.0+draft.phase[leg])%1;
        for(int i=0;i<legs.length;i++){
            var l=legs[i];
            stage.plan.poses[i]=l.solve(stage.plan.home(i),draft.sample(i,stage.plan.phase));
        }
        message="关键帧 "+(frame+1)+" / 8 · 关节偏移，受限位和落脚约束";
    }
    @Override public void tick(){
        if(stage==null)return;
        if(seek>=0){
            for(int i=0;i<3 && stage.tick<seek && !stage.stopped;i++)stage.advance();
            if(stage.tick>=seek || stage.stopped)seek=-1;
        }else if(play && ++skip%rate==0){
            if(stage.tick>=160)reset();
            stage.advance();
            if(stage.stopped){play=false;message="模拟失稳 · 重置后调整姿势";}
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        g.fill(0,0,width,height,0xff091117);
        int x=width-144;
        g.fill(x-4,22,width-3,height-22,0xff132631);
        if(stage!=null){
            view.draw(g,stage,4,22,x-6,height-59,leg,joint,mx,my,trails);
            g.drawString(font,"模拟 "+stage.tick+"t   倾角 "+Math.round(stage.body.tilt())+"°   蓝=承重",9,28,0xff85decd);
            g.drawString(font,"简化惯量 · 需 VS 实测",9,height-72,0xff85aab4);
            int w=x-12;
            g.fill(6,height-55,6+w,height-49,0xff36505e);
            g.fill(6,height-55,6+w*stage.tick/160,height-49,0xff56cdb0);
        }
        if(page==0){
            int spacing=Math.min(15,Math.max(10,(height-92)/12));
            for(int i=0;i<LABEL.length;i++){
                int y=45+i*spacing;
                double v=value(i);
                int stop=x+46+(int)Math.round(90*(v-min(i))/(max(i)-min(i)));
                g.fill(x+46,y,x+136,y+10,0xff0c1820);
                g.fill(x+46,y,stop,y+10,0xff226c66);
                String value=(i==6||i==11)?Math.round(v)+"°":Math.round(v*100)+"%";
                g.drawString(font,LABEL[i],x,y+1,0xffbdd1df);
                g.drawCenteredString(font,value,x+91,y+1,0xfff4fafb);
            }
            for(int f=0;f<8;f++){
                int xx=x+f*17;
                g.fill(xx,height-40,xx+15,height-25,frame==f?0xff278c7c:0xff294351);
                g.drawCenteredString(font,""+(f+1),xx+7,height-37,0xffffffff);
            }
        }else if(page==2){
            var r=rows.getCompound(unit);
            String who="自动 / 公共";
            for(int j=0;j<crew.size();j++)if(r.hasUUID("user") && crew.getCompound(j).getUUID("user").equals(r.getUUID("user")))who=crew.getCompound(j).getString("name");
            g.drawString(font,unit<legs.length?"机械腿 "+(unit+1):"触手 "+(unit-legs.length+1),x,49,0xff9dedda);
            g.drawString(font,"当前 "+who,x,62,0xffb9cde0);
            g.drawString(font,"交给 "+(member==0?"自动 / 公共":crew.getCompound(member-1).getString("name")),x,75,0xfff3c689);
            g.drawString(font,"G 打开   R 指定落点",x,155,0xffb9cde0);
            g.drawString(font,"长按 R + 滚轮 摆腿",x,170,0xffb9cde0);
        }
        g.drawString(font,font.plainSubstrByWidth(message==null?"":message,width-12),6,height-14,0xff91dccd);
        super.render(g,mx,my,dt);
    }
    @Override public boolean mouseClicked(double x,double y,int b){
        if(super.mouseClicked(x,y,b))return true;
        if(stage==null)return false;
        if(page==0 && x>=width-144 && x<width-8){
            if(y>=height-40 && y<height-25){frame=(int)(x-width+144)/17;pose();rebuildWidgets();return true;}
            int spacing=Math.min(15,Math.max(10,(height-92)/12));
            if(x>=width-98 && y>=45 && y<45+12*spacing){drag=(int)(y-45)/spacing;edit(drag,x);return true;}
        }
        if(x>=5 && x<width-150 && y>22){
            if(y>=height-57 && y<height-46){
                int next=(int)(160*(x-6)/(width-156));
                reset();
                play=false;seek=next;rebuildWidgets();return true;
            }
            if(y<height-59){
                if(view.hitLeg>=0 && b==0){
                    leg=unit=view.hitLeg;joint=view.hitJoint;
                    if(page==0){drag=12;pose();rebuildWidgets();}
                }else orbit=true;
                return true;
            }
        }
        return false;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(orbit){view.az+=dx*.014;view.pitch=Math.max(-1.45,Math.min(1.45,view.pitch+dy*.014));return true;}
        if(drag==12){
            draft.keys[leg][frame][joint]=Math.max(-90,Math.min(90,value(11)-dy));
            pose();return true;
        }
        if(drag>=0){edit(drag,x);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        orbit=false;drag=-1;return super.mouseReleased(x,y,b);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        view.zoom=Math.max(.35,Math.min(3.5,view.zoom*Math.pow(1.1,delta)));return true;
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        if(!seated && minecraft.player!=null)minecraft.player.closeContainer();
        else super.onClose();
    }
}
