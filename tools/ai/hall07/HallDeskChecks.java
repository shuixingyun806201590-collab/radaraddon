package com.yourname.radaraddon.client.screen;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

import static com.yourname.radaraddon.client.screen.HallDeskHotspot.*;

/** Run from the project root with Java 17 and HallCanvas, HallDeskHotspot, HallMilu only. */
public final class HallDeskChecks {
    private static final Path ASSETS=Path.of("src/main/resources/assets/radaraddon");
    private static final Path SCREENS=Path.of("src/main/java/com/yourname/radaraddon/client/screen");
    private static final long T=4_000_000_000L; // A long-running client must not wrap at Integer.MAX_VALUE.
    private static final String IDLE="milu_idle", GLITCH="milu_glitch_yandere", WIDE="milu_yandere_wide";
    private static final String LINE="前线态势已同步，等待下一次指令。".repeat(4);
    private static final String[] PRIORITY={"milu_alert_smirk","milu_shadow_serious",
            "milu_yandere_frown","milu_yandere_smile","milu_yandere_gaze"};
    private static final Set<String> CUES=Set.of("power","radar","terminal","map","folder","fax","glitch","alert");

    private static void expect(boolean ok,String reason) {
        if(!ok) throw new AssertionError(reason);
    }

    private static boolean update(HallMilu milu,long now,int mask) {
        return milu.update(now,(mask&1)!=0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0,(mask&16)!=0);
    }

    private static void checkPriority() {
        for(int mask=0;mask<32;mask++) {
            var milu=new HallMilu();
            String pose=mask==0 ? IDLE : PRIORITY[Integer.numberOfTrailingZeros(mask)];
            expect(milu.sprite(T,"").equals(IDLE),"initial pose");
            expect(update(milu,T,mask)==(mask!=0),"transition for mask "+mask);
            var offsets=new HashSet<Integer>();
            for(int ms=0;ms<140;ms++) {
                long now=T+ms;
                expect(!update(milu,now,mask),"repeated alarm cue for "+pose);
                expect(milu.sprite(now,"").equals(mask==0 ? IDLE : GLITCH),"glitch length for "+pose);
                offsets.add(milu.shake(now));
            }
            expect(offsets.equals(mask==0 ? Set.of(0) : Set.of(-2,2)),"glitch movement for "+pose);
            expect(milu.shake(T+140)==0 && milu.sprite(T+140,"").equals(pose),"priority for mask "+mask);
            expect(!update(milu,T+141,0) && milu.sprite(T+141,"").equals(IDLE),"return to idle");
        }
        var milu=new HallMilu();
        update(milu,T,16);
        expect(update(milu,T+150,17),"mission supersedes capital");
        expect(!update(milu,T+180,31),"lower-priority changes must not restart glitch");
        expect(milu.sprite(T+290,"").equals(PRIORITY[0]),"mission after capital");
        expect(update(milu,T+300,30) && milu.sprite(T+440,"").equals(PRIORITY[1]),"resume shortage");
    }

    private static void checkClicks() {
        var milu=new HallMilu();
        milu.click(T);
        expect(!milu.takeTalk(T+539) && milu.takeTalk(T+540) && !milu.takeTalk(T+541),"single click once");
        milu.click(T+600);
        milu.cancelTalk();
        expect(!milu.takeTalk(T+1200),"cancelled click");
        milu.click(T+1300);
        milu.click(T+1400);
        expect(!milu.takeTalk(T+1939) && milu.takeTalk(T+1940) && !milu.takeTalk(T+2000),
                "short burst opens dialogue once after the last click");

        // The previous pair has expired. Only five consecutive new clicks may override all alarms.
        long fifth=T+2500;
        for(int i=4;i>=0;i--) {
            long now=fifth-100L*i;
            milu.click(now);
            expect(milu.staring(now)==(i==0),"five-click threshold");
        }
        expect(update(milu,fifth,31),"stare starts with glitch");
        for(int ms=0;ms<2140;ms++) {
            long now=fifth+ms;
            if(ms==200) milu.click(now); // A sixth click used to open dialogue mid-stare.
            expect(milu.staring(now) && !milu.takeTalk(now),"stare interrupted at "+ms);
            expect(!update(milu,now,31),"stare cue repeated");
            expect(milu.sprite(now,LINE).equals(ms<140 ? GLITCH : WIDE),"140 ms glitch + 2 s stare at "+ms);
        }
        long end=fifth+2140;
        expect(!milu.staring(end) && !milu.takeTalk(end),"stare must expire cleanly");
        expect(update(milu,end,31) && milu.sprite(end+140,"").equals(PRIORITY[0]),"resume mission");
        milu.click(end+200);
        expect(milu.takeTalk(end+740),"dialogue after stare");
    }

    private static void checkSpeech(int mask,String closed,String open) {
        var milu=new HallMilu();
        update(milu,T,mask);
        long start=T+140;
        String previous=milu.sprite(start,LINE);
        int changes=0,last=0;
        for(int ms=1;ms<=3200;ms++) {
            String sprite=milu.sprite(start+ms,LINE);
            expect(sprite.equals(closed) || sprite.equals(open),"incorrect mouth for "+closed);
            if(!previous.equals(sprite)) {
                if(changes>0) expect(ms-last==180,"mouth cadence for "+closed+" at "+ms);
                changes++;
                last=ms;
                previous=sprite;
            }
        }
        expect(changes>=16,"mouth failed to animate for "+closed);
        for(int ms=3200;ms<4000;ms+=30)
            expect(milu.sprite(start+ms,LINE).equals(closed),"same text restarted speech");
        boolean spoke=false;
        for(int ms=4000;ms<4360;ms+=30) spoke|=milu.sprite(start+ms,"新情报").equals(open);
        expect(spoke && milu.sprite(start+4360," ").equals(closed),"changed text and silence");
    }

    private static void checkHotspots() {
        var order=new HallDeskHotspot[]{FOLDER,TERMINAL,MAP,NEWS,RADAR,MILU};
        expect(java.util.Arrays.equals(values(),order),"folder > terminal > map > fax > radar > Milu");
        double[][] boxes={{.088,.755,.275,.915},{.032,.410,.295,.752},{.276,.680,.762,.912},
                {.765,.578,.975,.815},{.765,.088,.962,.438}};
        for(int i=0;i<order.length;i++) {
            var h=order[i];
            expect(h.l>=0 && h.t>=0 && h.r<=1 && h.b<=1 && !h.title.isBlank() && !h.hint.isBlank(),"bounds/hint "+h);
            if(i<boxes.length) {
                double[] b=boxes[i];
                expect(h.l==b[0] && h.t==b[1] && h.r==b[2] && h.b==b[3],"calibrated rectangle "+h);
            }
            double x=(h.l+h.r)/2,y=(h.t+h.b)/2;
            expect(at(h.l,y)==h && at(x,h.t)==h && at(h.r,y)!=h && at(x,h.b)!=h,"half-open edges "+h);
        }
        // The map overlaps the keyboard. Its upper left corner belongs to the terminal.
        expect(at(.276,.680)==TERMINAL && at(.2949,.7519)==TERMINAL,"keyboard over map");
        expect(at(.295,.680)==MAP && at(.276,.752)==MAP,"map immediately beyond keyboard");
        expect(at(.270,.754)==null && at(.270,.755)==FOLDER && at(.275,.800)==null,"folder margins");
        expect(at(.5,HallCanvas.DESK_Y-.0001)==MILU && at(.5,HallCanvas.DESK_Y)==null,"Milu clipped at desk edge");
    }

    private static void close(double actual,double expected,double tolerance,String area) {
        expect(Math.abs(actual-expected)<=tolerance,area+" expected "+expected+", found "+actual);
    }

    private static void checkCalibration() {
        var c=HallCanvas.fit(1920,1080);
        close(c.y(HallCanvas.DESK_Y),718,.1,"portrait cut at desk edge");
        close(c.x(HallCanvas.CRT_L),198,.1,"CRT left");
        close(c.x(HallCanvas.CRT_R),414,.1,"CRT right");
        close(c.y(HallCanvas.CRT_T),487,.1,"CRT top");
        close(c.y(HallCanvas.CRT_B),662,.1,"CRT bottom");
        for(int row=0;row<=8;row++) {
            double v=row/8d;
            close(HallCanvas.mapY(v),.690+.210*v,.00001,"map row");
            for(int col=0;col<=8;col++) {
                double u=col/8d;
                double x=HallCanvas.mapX(u,v);
                close(x,(.350+.305*u)*(1-v)+(.265+.480*u)*v,.00001,"perspective map column");
                // The left edge of the paper runs behind the folder and its narrow margin.
                if(col>0) expect(at(x,HallCanvas.mapY(v))==MAP,"flag outside map at "+u+","+v);
            }
        }
    }

    private static final int[][] SIZES={{320,240},{427,240},{540,960},{854,480},{960,540},{1280,720},
            {1365,767},{1920,1080},{2560,1080},{3840,2160}};
    private static void checkCanvas() {
        checkHotspots();
        checkCalibration();
        for(int[] size:SIZES) {
            int w=size[0],h=size[1];
            var c=HallCanvas.fit(w,h);
            double vw=c.x(1)-c.x(0),vh=c.y(1)-c.y(0);
            expect(c.scale()>0 && c.width()==w && c.height()==h,"invalid viewport "+c);
            close(vw,1920*c.scale(),.001,"room width");
            close(vh,1080*c.scale(),.001,"room height");
            close(vw/vh,16d/9,.00001,"room aspect ratio");
            close(c.x(.5),w*.5,.51,"room center x");
            close(c.y(.5),h*.5,.51,"room center y");
            if(Math.abs(w/(double)h-16d/9)<.003)
                expect(vw>=w-.01 && vh>=h-.01,"cover near 16:9 "+c);
            expect(vw>=w-.51 || vh>=h-.51,"unexpected border on all sides "+c);
            for(var spot:values()) {
                int x=(int)Math.round(c.x((spot.l+spot.r)/2)),y=(int)Math.round(c.y((spot.t+spot.b)/2));
                expect(x>=0 && x<w && y>=20 && y<h-(h<280?19:23) && c.hit(x,y)==spot,"click "+spot+" "+c);
            }
            // Independent artwork landmarks in original 1920 x 1080 pixels.
            anchor(c,300,565,TERMINAL);
            anchor(c,548,754,TERMINAL);
            anchor(c,348,902,FOLDER);
            anchor(c,950,850,MAP);
            anchor(c,1710,762,NEWS);
            anchor(c,1600,283,RADAR);
            anchor(c,960,390,MILU);
            anchor(c,1400,546,null);
            expect(c.hit(w/2d,19)==null && c.hit(c.x(.20),h-(h<280?19:23))==null
                    && c.hit(0,h/2d)==null && c.hit(-1,0)==null,"HUD and margins "+c);
        }
    }

    private static void anchor(HallCanvas c,int x,int y,HallDeskHotspot expected) {
        double sx=c.x(x/1920d),sy=c.y(y/1080d);
        close(sx,c.left()+x*c.scale(),.001,"screen x");
        close(sy,c.top()+y*c.scale(),.001,"screen y");
        expect(c.hit(Math.round(sx),Math.round(sy))==expected,"desk point "+x+","+y+" on "+c);
    }

    private static Set<String> names(Path dir,String suffix) throws IOException {
        var ids=new HashSet<String>();
        if(Files.exists(dir)) try(var paths=Files.walk(dir)) {
            for(Path path:paths.filter(Files::isRegularFile).toList()) {
                String file=dir.relativize(path).toString();
                if(file.endsWith(suffix)) ids.add(file.substring(0,file.length()-suffix.length()));
            }
        }
        return ids;
    }

    private static long checkPortrait(Path path) throws IOException {
        var image=ImageIO.read(path.toFile());
        expect(image!=null && image.getWidth()==768 && image.getHeight()==1024 && image.getColorModel().hasAlpha(),
                "portrait size/alpha "+path);
        int clear=0,ink=0,green=0;
        var crc=new CRC32();
        for(int y=0;y<1024;y++) for(int x=0;x<768;x++) {
            int pixel=image.getRGB(x,y);
            int a=pixel>>>24,r=(pixel>>>16)&255,g=(pixel>>>8)&255,b=pixel&255;
            if(a==0) clear++;
            if(a==255 && g<40) ink++;
            if(a>192 && g>160 && g>r+50 && g>b+20) green++;
            crc.update(a);
            crc.update(r);
            crc.update(g);
            crc.update(b);
        }
        expect(clear>300_000 && ink>300_000 && green>10_000,"transparent surround / dark fill / green lines "+path);
        checkSampling(path);
        return crc.getValue();
    }

    private static void checkSampling(Path path) throws IOException {
        String metadata=Files.readString(Path.of(path+".mcmeta")).replaceAll("\\s+","");
        expect(metadata.contains("\"blur\":true") && metadata.contains("\"clamp\":true"),"sampling "+path);
    }

    private static void checkRoom(Path path) throws IOException {
        var room=ImageIO.read(path.toFile());
        expect(room!=null && room.getWidth()==1920 && room.getHeight()==1080 && !room.getColorModel().hasAlpha(),
                "clean 1920 x 1080 room RGB texture");
        // The clean supplied file must not be replaced by the annotated or pre-composited example.
        var crc=new CRC32();
        crc.update(Files.readAllBytes(path));
        expect(crc.getValue()==0x6758870cL,"room must be the original clean company_hall_room_3d.png");
        checkSampling(path);
    }

    private static void checkTextures() throws IOException {
        ImageIO.setUseCache(false);
        var ids=new HashSet<>(Set.of(PRIORITY));
        ids.addAll(Set.of(IDLE,GLITCH,WIDE,"milu_talk","milu_yandere_talk"));
        Path dir=ASSETS.resolve("textures/gui/company_hall");
        var textures=new HashSet<>(ids);
        textures.add("room_3d");
        expect(textures.equals(names(dir,".png")) && textures.equals(names(dir,".png.mcmeta")),"room and portrait inventory");
        checkRoom(dir.resolve("room_3d.png"));
        var distinct=new HashSet<Long>();
        for(String id:ids) expect(distinct.add(checkPortrait(dir.resolve(id+".png"))),"duplicate portrait "+id);
    }

    // Walk the Ogg lacing tables to check for truncated pages and a usable final sample count.
    private static long checkCue(Path path) throws IOException {
        byte[] bytes=Files.readAllBytes(path);
        var data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int rate=0;
        long samples=0;
        boolean ended=false;
        for(int p=0;p<bytes.length;) {
            expect(!ended && p+27<=bytes.length && data.getInt(p)==0x5367674f,"Ogg header "+path);
            int segments=bytes[p+26]&255;
            int payload=p+27+segments;
            expect(payload<=bytes.length,"Ogg segment table "+path);
            int next=payload;
            for(int i=p+27;i<payload;i++) next+=bytes[i]&255;
            expect(next<=bytes.length,"truncated Ogg "+path);
            if(p==0) {
                expect(next-payload>=30 && data.getInt(payload)==0x726f7601 && data.getInt(payload+3)==0x73696272,
                        "Vorbis identification "+path);
                rate=data.getInt(payload+12);
                expect(bytes[payload+11]==1 && rate>=22050 && rate<=96000,"mono cue/sample rate "+path);
            }
            ended=(bytes[p+5]&4)!=0;
            samples=data.getLong(p+6);
            p=next;
        }
        expect(ended && samples>rate/20 && samples<rate*5,"short complete UI cue "+path);
        var crc=new CRC32();
        crc.update(bytes);
        return crc.getValue();
    }

    private static void checkSounds() throws IOException {
        Path dir=ASSETS.resolve("sounds/hall07");
        expect(names(dir,".ogg").equals(CUES),"cue inventory");
        String catalog=Files.readString(ASSETS.resolve("sounds.json")).replaceAll("\\s+","");
        String audio=Files.readString(SCREENS.resolve("HallAudio.java")).replaceAll("\\s+","");
        String screen=Files.readString(SCREENS.resolve("CompanyHallScreen.java")).replaceAll("\\s+","");
        var distinct=new HashSet<Long>();
        for(String id:CUES) {
            String key="\"hall07."+id+"\"";
            String name=id.toUpperCase(Locale.ROOT);
            expect(catalog.contains(key+":{\"sounds\":[\"radaraddon:hall07/"+id+"\"]}")
                    && catalog.indexOf(key)==catalog.lastIndexOf(key),"sound mapping "+id);
            expect(audio.contains(name+"(\""+id+"\",") && screen.contains("HallAudio."+name+".play()"),"unused "+id);
            expect(distinct.add(checkCue(dir.resolve(id+".ogg"))),"duplicate audio "+id);
        }
    }

    private static void checkLegacyRemoved() throws IOException {
        expect(names(ASSETS.resolve("textures/gui/hall"),".png").isEmpty(),"old static desk / frames still bundled");
        expect(names(ASSETS.resolve("hall_cutscenes"),".json").isEmpty(),"old storyboards still bundled");
        String art=Files.readString(SCREENS.resolve("HallDeskArt.java")).replaceAll("\\s+","");
        expect(art.contains("\"room_3d\"") && art.contains(".blit(ROOM,"),"3D room layer missing");
        expect(!art.contains("voidroom(") && !art.contains("voidtable(")
                && !art.contains(".bezel(") && !art.contains(".trapezoid("),"obsolete wireframe shells");
        expect(!art.contains("声望") && !art.contains("RouletteScreen"),"retired HUD elements");
        for(String file:Set.of("CompanyHallScreen.java","HallDeskArt.java")) {
            String source=Files.readString(SCREENS.resolve(file));
            expect(!source.contains("textures/gui/hall/") && !source.contains("HallCutscene")
                    && !source.contains("hall_cutscenes/"),"old desk reference in "+file);
        }
    }

    public static void main(String[] args) throws IOException {
        checkPriority();
        checkClicks();
        checkSpeech(0,IDLE,"milu_talk");
        checkSpeech(1,PRIORITY[0],"milu_yandere_talk");
        checkCanvas();
        checkTextures();
        checkSounds();
        checkLegacyRemoved();
        System.out.println("PASS 32 priorities, 140 ms glitch, 2 s stare, click routing, 180 ms speech, "
                +SIZES.length+" 16:9 projections, 6 hotspots, CRT, map trapezoid, desk clipping, "
                +"clean room, 10 portraits, 8 Vorbis cues, legacy assets removed");
    }
}
