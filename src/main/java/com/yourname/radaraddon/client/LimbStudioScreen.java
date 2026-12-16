package com.yourname.radaraddon.client;

import com.yourname.radaraddon.limb.LimbStudioPacket;
import com.yourname.radaraddon.limb.core.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import com.yourname.radaraddon.client.screen.RadarGuiTheme;
import static com.yourname.radaraddon.client.screen.RadarWorkstationUi.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.util.*;

public final class LimbStudioScreen extends Screen {
    private static final String[] SCENES={"平地","上坡","横坡","村庄","台阶","急转制动","跑跳","断腿"};
    private static final String[] LABEL={"站高","外展","步幅","步频","抬脚","适应","俯仰","起伏","迈步时差","前后落点","抬脚","弯曲","向外落点","迈步幅度"};
    private static final int[] LEG={12,9,10,13,8,11}, BODY={0,1,2,3,4,5,6,7};
    private final Deque<byte[]> history=new ArrayDeque<>();
    private final BitSet targets=new BitSet();
    private boolean sync,edited,simple=true;
    private int handle;
    private double[] initial;
    private static final String[] FORMS={"直膝","反折","高拱","折膝","低伏"};
    private boolean shaping(){return page==0 && simple && legs.length>0;}
    private int formHeight(){return Math.min(43,(height-138)/3);}
    private void sketch(){
        if(!shaping())return;
        play=false;
        reset();
        view.solo=true;view.home(legs[leg]);
        view.models=false;
        if(draft.shaped[leg])stage.plan.poses[leg]=LegShape.outline(legs[leg],draft.keys[leg][0]);
        else if(stage.plan.poses[leg]==null)stage.plan.poses[leg]=legs[leg].solve(stage.plan.home(leg));
        message="选腿型，拖绿色关节点或脚掌，再点试走";
    }
    private void shape(double[] angles){
        LegShape.save(stage.plan,draft,leg,angles);
        var pose=LegShape.outline(legs[leg],angles);
        stage.plan.poses[leg]=pose;
        edited=true;
        message=pose.foot[1]>=legs[leg].hip[1]?"脚掌高于基座，请向下拖动":"试走会自动计算落脚和抬腿，地形或限位会改变姿势";
    }
    private void form(int i){
        remember();
        if(play || stage.tick!=0 || !view.solo)sketch();
        shape(LegShape.preset(legs[leg].links,i));rebuildWidgets();
    }
    private int bank;
    private double mouseX,mouseY,oldSpread,oldLift,oldOffset,oldBend;
    private int panel(){return width-148;}
    private int spacing(){return Math.max(12,Math.min(22,(height-146)/6));}
    private int start(){return page==0?66:39;}
    private int[] controls(){return page==0?LEG:BODY;}
    private void remember(){
        try{history.addLast(draft.encode());}
        catch(IllegalArgumentException ex){history.clear();message=ex.getMessage();}
        if(history.size()>24)history.removeFirst();
    }
    private void undo(){
        if(history.isEmpty()){message="没有更早的修改";return;}
        try{draft=GaitProfile.decode(history.removeLast());reset();sketch();rebuildWidgets();message="已撤销";}
        catch(IOException e){message="无法恢复草稿";}
    }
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
    private int scene,leg,joint,page,member,unit,drag=-1,skip,rate=1,seek=-1;
    private boolean play=false,trails=false,orbit;
    private String message="拖脚掌改落点和抬高，拖腿段调弯曲。空白处旋转，滚轮缩放";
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
        int[][][] geometry=new int[n][][];
        int[] facing=new int[n];
        layout=new long[n];legs=new CoreLeg[n];
        for(int j=0;j<3;j++){com[j]=d.getDouble("c"+j);dir[j]=d.getDouble("d"+j);}
        for(int i=0;i<n;i++){
            var t=rows.getCompound(i);
            var a=t.getList("j",11);
            int[][] h=new int[a.size()][];
            for(int k=0;k<h.length;k++)h[k]=a.getIntArray(k);
            geometry[i]=h;facing[i]=t.getInt("face");
            layout[i]=t.getLong("pos");
            BlockPos p=BlockPos.of(layout[i]);
            legs[i]=new CoreLeg(new double[]{p.getX(),p.getY(),p.getZ()},t.getInt("face"),h,t.getIntArray("foot"),false);
        }
        if(n>0){
            reset();
            draft=GaitProfile.capture(stage.plan);
            if(d.contains("design"))try{draft.importFrom(GaitProfile.decode(d.getByteArray("design")));}
            catch(IOException e){message="旧步态读取失败，使用默认草稿";}
            reset();
            try{view.model=new LimbStudioModel(ship,layout,geometry,facing,com);}
            catch(RuntimeException e){
                LogUtils.getLogger().warn("Limb snapshot unavailable",e);
                message="模型未载入，使用骨架";
            }
            sketch();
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
    private void reset(){edited=false;stage=new GaitStage(legs,com,dir,mass,scene,leg,draft);seek=-1;}
    private void button(int x,int y,int w,String label,Runnable action){
        addRenderableWidget(new RadarGuiTheme.StyledButton(x,y,w,14,Component.literal(label),b->action.run()));
    }
    private void toggle(int x,int y,int w,String label,BooleanSupplier active,Runnable action){
        addRenderableWidget(new RadarGuiTheme.SelectableButton(x,y,w,14,Component.literal(label),b->action.run(),active));
    }
    private void tab(int i){
        if(legs.length==0 && i!=2)return;
        if(i==4){targets.clear();bank=0;sync=false;}
        if(i!=0 && view.solo){view.solo=false;view.home(legs[leg]);}
        page=i;drag=-1;
        if(shaping())sketch();
        else if(legs.length>0){view.models=true;reset();}
        rebuildWidgets();
    }
    private void choose(int i){
        leg=unit=Math.floorMod(i,legs.length);joint=0;
        if(view.solo)view.home(legs[leg]);
        if(shaping())sketch();else if(scene==7)reset();
        rebuildWidgets();
    }
    private void play(){
        if(shaping()){
            if(play){sketch();rebuildWidgets();return;}
            reset();view.solo=false;view.models=true;view.home(legs[leg]);
            message="试走中，点返回摆腿可继续调整";
        }else if(stage.stopped || edited)reset();
        play=!play;seek=-1;rebuildWidgets();
    }
    private void copy(){
        if(targets.isEmpty()){message="选中要接收动作的腿，可直接点模型";return;}
        remember();
        for(int i=targets.nextSetBit(0);i>=0;i=targets.nextSetBit(i+1))draft.copyLeg(draft,leg,i,!sync);
        for(int i=targets.nextSetBit(0);i>=0;i=targets.nextSetBit(i+1))
            if(draft.shaped[i])LegShape.save(stage.plan,draft,i,draft.keys[i][0]);
        reset();tab(0);
        message="已将 "+(leg+1)+" 号腿动作复制到 "+targets.cardinality()+" 条腿";
    }
    private void target(int i){
        if(i!=leg)targets.flip(i);
    }
    @Override protected void init(){
        int x=panel();
        toggle(7,5,34,"单腿",()->page==0 || page==4,()->tab(0));
        toggle(43,5,34,"整机",()->page==3,()->tab(3));
        toggle(79,5,43,"步态库",()->page==1,()->tab(1));
        toggle(124,5,34,"分工",()->page==2,()->tab(2));
        button(width-42,5,34,"退出",this::onClose);
        if(legs.length>0){
            button(width-141,5,36,"撤销",this::undo);
            addRenderableWidget(new RadarGuiTheme.PrimaryButton(width-103,5,59,14,Component.literal("应用机体"),b->submit(false)));
            int y=height-37;
            button(9,y,31,play?(shaping()?"返回":"暂停"):"试走",this::play);
            button(42,y,32,rate==1?"常速":"1/"+rate,()->{rate=rate==4?1:rate*2;rebuildWidgets();});
            button(76,y,45,SCENES[scene],()->{scene=(scene+1)%SCENES.length;reset();if(shaping() && !play)sketch();rebuildWidgets();});
            button(123,y,31,"复位",()->{reset();if(shaping() && !play)sketch();view.home(legs[leg]);});
            toggle(10,31,32,"模型",()->view.models,()->view.models=!view.models);
            toggle(44,31,32,"轨迹",()->trails,()->trails=!trails);
            if(page==0 && !simple && width>374)toggle(144,31,64,"只看这条腿",()->view.solo,()->{
                view.solo=!view.solo;view.home(legs[leg]);
            });
        }
        if(page==0){
            button(x,32,21,"<",()->choose(leg-1));
            button(x+23,32,46,"腿 "+(leg+1),()->choose(leg+1));
            button(x+71,32,21,">",()->choose(leg+1));
            if(simple){
                button(x+94,32,42,"微调",()->{simple=false;view.models=true;rebuildWidgets();});
                for(int i=0;i<FORMS.length;i++){
                    int id=i;
                    int xx=x+(i%2)*69,yy=52+(i/2)*formHeight();
                    addRenderableWidget(new RadarGuiTheme.StyledButton(xx,yy,66,formHeight()-3,Component.literal("     "+FORMS[i]),b->form(id)));
                }
                button(x+69,52+2*formHeight(),66,"恢复",()->{
                    remember();draft.resetLeg(leg);draft.phase[leg]=stage.plan.group[leg]*.5;
                    LegShape.reheight(stage.plan,draft);sketch();rebuildWidgets();
                });
                button(x,height-57,136,"复制到指定腿",()->tab(4));
            }else{
            button(78,31,64,"摆腿",()->{simple=true;sketch();rebuildWidgets();});
            button(x+94,32,42,"节 "+(joint+1),()->{joint=(joint+1)%legs[leg].links.count();rebuildWidgets();});
            button(x,height-57,66,"重置这条腿",()->{
                remember();draft.resetLeg(leg);draft.phase[leg]=stage.plan.group[leg]*.5;reset();
            });
            button(x+69,height-57,67,"复制到…",()->tab(4));
            }
            button(x,height-38,136,"复制给其余所有腿",()->{
                targets.set(0,legs.length);targets.clear(leg);sync=false;copy();
            });
        }else if(page==4){
            for(int i=0;i<12 && bank+i<legs.length;i++){
                int k=bank+i;
                if(k!=leg)toggle(x+(i%4)*34,52+(i/4)*17,32,""+(k+1),()->targets.get(k),()->target(k));
            }
            if(legs.length>12){
                button(x,104,66,"上一组",()->{bank=Math.max(0,bank-12);rebuildWidgets();});
                button(x+69,104,67,"下一组",()->{if(bank+12<legs.length)bank+=12;rebuildWidgets();});
            }
            button(x,122,66,"全选",()->{targets.set(0,legs.length);targets.clear(leg);});
            button(x+69,122,67,"清空",targets::clear);
            button(x,139,136,sync?"同步迈步":"保留各腿迈步顺序",()->{sync=!sync;rebuildWidgets();});
            button(x,height-39,64,"返回",()->tab(0));
            button(x+68,height-39,68,"确认复制",this::copy);
        }else if(page==3){
            button(x,height-39,66,"低伏",()->preset(false));button(x+69,height-39,67,"重步",()->preset(true));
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
        remember();System.arraycopy(values,0,draft.style,0,8);reset();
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
            remember();int n=draft.importFrom(GaitProfile.decode(in.readNBytes(GaitProfile.MAX_BYTES+1)));
            reset();message="草稿已载入 · "+n+" 条腿重新适配";
        }catch(IOException e){message="读取失败，请检查预设格式";}
    }
    private double value(int i){
        if(i<8)return draft.style[i];
        return switch(i){
            case 8->draft.phase[leg]; case 9->draft.offset[leg]; case 10->draft.raise[leg];
            case 11->draft.bend(leg,joint);case 12->draft.spread[leg];default->draft.stride[leg];
        };
    }
    private double min(int i){return i<5 || i==10 || i==13?.5:i==6?-15:i==9 || i==12?-.35:i==11?-180:0;}
    private double max(int i){return i<5 || i==13?1.5:i==6?15:i==9 || i==12?.35:i==10?2:i==11?180:1;}
    private void set(int i,double v){
        v=Math.max(min(i),Math.min(max(i),v));
        if(i<8)draft.style[i]=v;
        else switch(i){
            case 8->draft.phase[leg]=v;
            case 9->draft.offset[leg]=v;
            case 10->draft.raise[leg]=v;
            case 11->draft.bend(leg,joint,v);
            case 12->draft.spread[leg]=v;
            case 13->draft.stride[leg]=v;
        }
    }
    private void edit(int i,double x){
        set(i,min(i)+(max(i)-min(i))*(x-panel()-2)/132);
        preview(i);
    }
    private void preview(int i){
        edited=true;
        // Do not run physics, rescan terrain or advance the clock from mouse events.
        int begin=page==3?0:leg,end=page==3?legs.length:leg+1;
        for(int k=begin;k<end;k++){
            var target=stage.plan.home(k);
            target[1]-=stage.plan.h0*.55*(draft.style[0]-1);
            if(i==4 || i==10 || i==14)target[1]+=CorePlanner.LIFT_MIN*draft.style[4]*draft.raise[k];
            if(i==2 || i==13){
                double distance=.35*stage.plan.strideMax*draft.stride[k]*draft.style[2];
                target[0]+=dir[0]*distance;target[2]+=dir[2]*distance;
            }
            stage.plan.poses[k]=legs[k].solve(target,draft.sample(k,stage.plan.phase),draft.shaped[k]);
        }
        if(stage.plan.poses[leg].miss>.08)message="落点超出关节行程，试走时会自动调整";
        else if(i==11 || i==15)message="关节弯曲作用于整步，落脚时受机械限位和支撑约束";
        else message="试走查看连续动作，应用机体后生效";
    }
    @Override public void tick(){
        if(stage==null || drag>=0)return;
        if(seek>=0){
            for(int i=0;i<3 && stage.tick<seek && !stage.stopped;i++)stage.advance();
            if(stage.tick>=seek || stage.stopped)seek=-1;
        }else if(play && ++skip%rate==0){
            if(stage.tick>=160)reset();
            stage.advance();
            if(stage.stopped){play=false;if(shaping())sketch();message="模拟失稳，复位后调整姿势";rebuildWidgets();}
        }
    }
    private void label(GuiGraphics g,String text,int x,int y,int color){
        g.drawString(font,font.plainSubstrByWidth(text,136),x,y,color,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        int x=panel();
        g.fill(0,0,width,height,0xff020604);
        drawMilFrame(g,2,2,width-4,height-4);
        drawGroupBox(g,font,x-5,26,146,height-45,switch(page){
            case 0->"机械腿";case 1->"个人步态库";case 2->"乘员分工";case 3->"机身与步态";default->"复制动作";
        });
        drawGroupBox(g,font,6,26,x-15,height-45,"步行试验");
        if(stage!=null){
            view.sketch=shaping() && !play && stage.tick==0;
            view.draw(g,stage,8,47,x-11,height-55,leg,joint,mx,my,trails);
            int w=x-23;
            g.fill(10,height-51,10+w,height-46,MIL_MUTED);
            g.fill(10,height-51,10+w*stage.tick/160,height-46,MIL_PHOS);
            String note=view.solo?"单腿 "+(leg+1):view.models && view.model!=null?view.model.status():"骨架";
            g.drawString(font,font.plainSubstrByWidth(note+"   倾角 "+Math.round(stage.body.tilt())+"°",w),11,49,MIL_TEXT,false);
            if(x>325)g.drawString(font,"空白旋转   滚轮缩放",157,34,MIL_MUTED,false);
            if(page==4){
                g.drawString(font,font.plainSubstrByWidth("来源 "+(leg+1)+"   已选 "+targets.stream().mapToObj(k->String.valueOf(k+1)).collect(java.util.stream.Collectors.joining(" ")),w),11,height-66,MIL_AMBER,false);
            }
            if(view.hitLeg>=0 && page==0 && !play){
                String hint=view.sketch?"按住左键拖到想要的位置":view.hitJoint<0?"左右调外展，上下调抬脚，Shift 调前后":"拖动调整第 "+(view.hitJoint+1)+" 节弯曲";
                g.drawString(font,font.plainSubstrByWidth(hint,w),11,height-66,MIL_AMBER,false);
            }
        }
        if(!shaping() && (page==0 || page==3)){
            if(page==0){
                var pose=stage.plan.poses[leg];
                String actual=pose==null?"--":Math.round(pose.pitch[joint])+"°";
                label(g,"关节 "+(joint+1)+"   实际角度 "+actual,x,51,MIL_AMBER);
            }
            int n=0,space=page==0?spacing():Math.min(22,(height-85)/8);
            for(int i:controls()){
                int y=start()+space*n++;
                double v=value(i);
                int stop=x+2+(int)Math.round(132*(v-min(i))/(max(i)-min(i)));
                boolean over=mx>=x && mx<x+136 && my>=y && my<y+space;
                int col=drag==i || over?MIL_AMBER:MIL_PHOS;
                String text=i==6 || i==11?Math.round(v)+"°":Math.round(v*100)+"%";
                g.drawString(font,LABEL[i],x+1,y,MIL_TEXT,false);
                g.drawString(font,text,x+135-font.width(text),y,col,false);
                g.fill(x+1,y+10,x+136,y+12,MIL_MUTED);
                g.fill(x+1,y+10,stop,y+12,MIL_PHOS_DIM);
                g.fill(stop-1,y+9,stop+2,y+13,col);
            }
        }else if(page==2){
            var r=rows.getCompound(unit);
            String who="自动 / 公共";
            for(int j=0;j<crew.size();j++)if(r.hasUUID("user") && crew.getCompound(j).getUUID("user").equals(r.getUUID("user")))who=crew.getCompound(j).getString("name");
            label(g,unit<legs.length?"机械腿 "+(unit+1):"触手 "+(unit-legs.length+1),x,49,MIL_PHOS);
            label(g,"当前 "+who,x,62,MIL_TEXT);
            label(g,"交给 "+(member==0?"自动 / 公共":crew.getCompound(member-1).getString("name")),x,75,MIL_AMBER);
            label(g,LimbFootInput.shortcut()+" 打开   R 指定落点",x,155,MIL_TEXT);
            label(g,"长按 R + 滚轮 摆腿",x,170,MIL_TEXT);
        }else if(page==4){
            label(g,"来源 "+(leg+1)+" 号腿   已选 "+targets.cardinality(),x,35,MIL_AMBER);
            label(g,"点编号或模型选择目标",x,164,MIL_TEXT);
        }
        g.drawString(font,font.plainSubstrByWidth(message==null?"":message,width-20),9,height-14,MIL_TEXT,false);
        super.render(g,mx,my,dt);
        if(shaping()){
            for(int i=0;i<FORMS.length;i++){
                int yy=52+i/2*formHeight();
                view.thumbnail(g,LegShape.outline(legs[leg],LegShape.preset(legs[leg].links,i)),
                        legs[leg],x+(i%2)*69+2,yy+2,24,formHeight()-7);
            }
            int y=52+3*formHeight();
            if(y+12<height-57)label(g,"拖关节定形，拖脚定站姿",x,y,MIL_TEXT);
            if(y+27<height-57)label(g,"试走时自动适应地形",x,y+15,MIL_TEXT);
            if(y+45<height-57)label(g,"微调可改步幅和迈步时差",x,y+33,MIL_MUTED);
        }
    }
    private void begin(int mode){
        remember();
        drag=mode;seek=-1;
        if(play){play=false;rebuildWidgets();}
    }
    @Override public boolean mouseClicked(double x,double y,int b){
        if(super.mouseClicked(x,y,b))return true;
        if(stage==null)return false;
        if(!shaping() && (page==0 || page==3) && b==0 && x>=panel() && x<panel()+136 && y>=start()){
            int space=page==0?spacing():Math.min(22,(height-85)/8);
            int index=(int)(y-start())/space;
            if(index<controls().length){begin(controls()[index]);edit(drag,x);return true;}
        }
        if(x>=8 && x<panel()-11 && y>46){
            if(!shaping() && y>=height-54 && y<height-43 && b==0){
                int next=Math.max(0,Math.min(160,(int)(160*(x-10)/(panel()-23))));
                reset();play=false;seek=next;rebuildWidgets();return true;
            }
            if(y<height-55){
                if(shaping() && !play){
                    if(b!=0 || view.hitLeg!=leg || view.point<1)return true;
                    var pose=stage.plan.poses[leg];
                    if(pose==null)return true;
                    handle=view.point;
                    initial=pose.pitch.clone();
                    var cursor=view.cursor(legs[leg],x,y);
                    var point=pose.points[handle];
                    var l=legs[leg];
                    mouseX=cursor[0]-(point[0]-l.hip[0])*l.fwd[0]-(point[2]-l.hip[2])*l.fwd[2];
                    mouseY=cursor[1]-point[1]+l.hip[1];
                    begin(17);return true;
                }
                if(view.hitLeg<0 || b!=0){orbit=true;return true;}
                if(page==4){target(view.hitLeg);return true;}
                if(shaping()){choose(view.hitLeg);return true;}
                unit=view.hitLeg;
                if(page!=0)return true;
                if(unit!=leg)choose(unit);
                mouseX=x;mouseY=y;
                if(view.hitJoint>=0){
                    joint=view.hitJoint;oldBend=value(11);
                    view.startBend(stage.plan.poses[leg],legs[leg],joint,x,y);
                    begin(15);rebuildWidgets();
                }else{
                    oldSpread=value(12);oldLift=value(10);oldOffset=value(9);
                    begin(hasShiftDown()?16:14);
                }
                return true;
            }
        }
        return false;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(orbit){view.az+=dx*.014;view.pitch=Math.max(-1.45,Math.min(1.45,view.pitch+dy*.014));return true;}
        if(drag==17){
            var cursor=view.cursor(legs[leg],x,y);
            shape(LegShape.pull(legs[leg].links,initial,handle,cursor[0]-mouseX,cursor[1]-mouseY));
            return true;
        }
        if(drag==15){
            set(11,oldBend+view.bendChange(x,y,x-mouseX,y-mouseY)*(hasShiftDown()?.2:1));
            preview(15);return true;
        }
        if(drag==14 || drag==16){
            if(drag==14){
                set(12,oldSpread+(x-mouseX)/(view.scale*legs[leg].length*view.outward(legs[leg])));
                set(10,oldLift+(mouseY-y)/Math.max(12,view.scale*CorePlanner.LIFT_MIN*draft.style[4]));
            }else set(9,oldOffset+(x-mouseX)/Math.max(35,view.scale*stage.plan.strideMax));
            preview(drag);return true;
        }
        if(drag>=0){edit(drag,x);return true;}
        return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int b){
        orbit=false;
        if(drag>=0){drag=-1;return true;}
        return super.mouseReleased(x,y,b);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(stage==null || drag>=0 || x>=panel()-10)return false;
        view.zoom=Math.max(.35,Math.min(3.5,view.zoom*Math.pow(1.1,delta)));return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(page!=1 && stage!=null && hasControlDown() && key==org.lwjgl.glfw.GLFW.GLFW_KEY_Z){undo();return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        if(!seated && minecraft.player!=null)minecraft.player.closeContainer();
        else super.onClose();
    }
}
