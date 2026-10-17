package com.yourname.radaraddon.deadlystrike.learn;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.util.*;

/** Schema 2 snapshot: strict bounded JSON, complete observations and independent round outcomes. */
public final class DsLearnLog {
    public static final int MAX_BYTES=65536;
    private DsLearnLog() {}
    public static boolean save(DsLearnEpisode ep,Path dest) {
        if(ep==null||dest==null)return false;
        Path tmp=null;
        try {
            byte[] raw;
            synchronized(DsLearnTrace.LOCK) { raw=text(ep).getBytes(StandardCharsets.UTF_8); }
            if(raw.length>MAX_BYTES)throw new java.io.IOException("episode size");
            Path target=dest.toAbsolutePath();Files.createDirectories(target.getParent());
            tmp=Files.createTempFile(target.getParent(),"ds-episode-",".tmp");
            try(var out=FileChannel.open(tmp,StandardOpenOption.WRITE)) {
                ByteBuffer data=ByteBuffer.wrap(raw);while(data.hasRemaining())out.write(data);out.force(true);
            }
            Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch(Exception ex) { ep.truncated=true; return false; }
        finally { if(tmp!=null)try{Files.deleteIfExists(tmp);}catch(java.io.IOException ignored){} }
    }
    public static boolean writeRaw(Path dest, byte[] raw) {
        if (dest == null || raw == null || raw.length == 0 || raw.length > MAX_BYTES) return false;
        Path tmp = null;
        try {
            Path target = dest.toAbsolutePath(); Files.createDirectories(target.getParent());
            tmp = Files.createTempFile(target.getParent(), "ds-episode-", ".tmp");
            try (var out = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ByteBuffer data = ByteBuffer.wrap(raw); while (data.hasRemaining()) out.write(data); out.force(true);
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception ex) { return false; }
        finally { if (tmp != null) try { Files.deleteIfExists(tmp); } catch (java.io.IOException ignored) {} }
    }
    public static byte[] snapshot(DsLearnEpisode ep) {
        if (ep == null) return null;
        try {
            byte[] raw;
            synchronized (DsLearnTrace.LOCK) { raw = text(ep).getBytes(StandardCharsets.UTF_8); }
            if (raw.length > MAX_BYTES) { ep.truncated = true; return null; }
            return raw;
        } catch (RuntimeException ex) { ep.truncated = true; return null; }
    }
    public static DsLearnEpisode load(Path source) {
        if(source==null)return null;
        byte[] raw;
        try(var in=Files.newInputStream(source)) { raw=in.readNBytes(MAX_BYTES+1); }
        catch(java.io.IOException ex){return null;}
        try {
            if(raw.length>MAX_BYTES)throw new IllegalArgumentException("size");
            Map<?,?> root=map(DsLearnJson.parse(new String(raw,StandardCharsets.UTF_8)));
            if(number(root,"schema",2,2)!=2)throw new IllegalArgumentException("schema");
            DsLearnEpisode ep=DsLearnEpisode.restore(number(root,"id",1,Long.MAX_VALUE-1),number(root,"ship",1,Long.MAX_VALUE),
                    (int)number(root,"gen",1,Integer.MAX_VALUE));
            ep.sealed=flag(root,"sealed");ep.frozen=flag(root,"frozen");ep.truncated=flag(root,"truncated");
            ep.rtb=flag(root,"rtb");ep.unload=flag(root,"unload");
            ep.drops=(int)number(root,"drops",0,Integer.MAX_VALUE);ep.late=(int)number(root,"late",0,Integer.MAX_VALUE);
            ep.sealTick=number(root,"sealTick",-1,Long.MAX_VALUE);ep.settleUntil=number(root,"settleUntil",-1,Long.MAX_VALUE);
            ep.damageCredit=decimal(root,"damageCredit");ep.kills=(int)number(root,"kills",0,DsLearnBudget.MAX_EPISODE_SHOTS);
            if(root.containsKey("effectDrops"))ep.effectDrops=(int)number(root,"effectDrops",0,Integer.MAX_VALUE);
            ep.truth=decimal(root,"truth");
            if(!Double.isFinite(ep.damageCredit)||ep.damageCredit<0||ep.damageCredit>DsLearnReward.DAMAGE_CAP
                    ||(ep.frozen&&!ep.sealed)||(ep.sealed&&(ep.sealTick<0||ep.settleUntil<ep.sealTick)))throw new IllegalArgumentException("state");
            List<?> rows=list(root,"rows",DsLearnBudget.MAX_EPISODE_ROWS);long decision=0,lastTick=-1;
            for(Object item:rows) {
                Map<?,?> r=map(item);long d=number(r,"decision",1,Long.MAX_VALUE);long tick=number(r,"tick",0,Long.MAX_VALUE);
                if(d<=decision||tick<lastTick)throw new IllegalArgumentException("order");decision=d;lastTick=tick;
                DsLearnObs obs=flag(r,"obs")?new DsLearnObs(flag(r,"lost"),flag(r,"threatened"),flag(r,"closing"),
                        flag(r,"aligned"),flag(r,"ammo"),decimal(r,"range"),decimal(r,"lead")):null;
                String action=string(r,"proposed");DsRuleAction proposed=action.equals("NONE")?null:DsRuleAction.valueOf(action);
                int spawned=(int)number(r,"spawned",-1,Integer.MAX_VALUE);long first=number(r,"shot",0,Long.MAX_VALUE);
                DsLearnTransition row=new DsLearnTransition(d,tick,obs,proposed,flag(r,"executed"),spawned,first,DsLearnKind.valueOf(string(r,"outcome")));
                if((!row.executed&&spawned>0)||(spawned<=0&&first!=0))throw new IllegalArgumentException("receipt");
                ep.rows.add(row);ep.lastTick=tick;
            }
            for(Object item:list(root,"rounds",DsLearnBudget.MAX_EPISODE_SHOTS)) {
                Map<?,?> r=map(item);long id=number(r,"id",1,Long.MAX_VALUE),tick=number(r,"tick",0,Long.MAX_VALUE);
                DsLearnKind outcome=DsLearnKind.valueOf(string(r,"outcome"));
                if(ep.outcomes.putIfAbsent(id,outcome)!=null)throw new IllegalArgumentException("duplicate shot");
                ep.shotTicks.put(id,tick);
                if(r.containsKey("effect")) {
                    Map<?,?> effect=map(required(r,"effect"));
                    number(effect,"version",1,1);
                    if(ep.effects.size()>=32)throw new IllegalArgumentException("effect budget");
                    ep.effects.put(id,new DsShotEffect(string(effect,"victim"),string(effect,"unit"),
                            decimal(effect,"applied"),number(effect,"tick",tick,Long.MAX_VALUE),flag(effect,"killed")));
                }
                if(r.containsKey("source")) {
                    String guide=string(r,"source"); if(!DsLearnGuide.known(guide))throw new IllegalArgumentException("source");
                    long target=r.containsKey("target")?number(r,"target",0,Long.MAX_VALUE):0L;
                    long team=r.containsKey("team")?number(r,"team",0,Long.MAX_VALUE):0L;
                    int generation=(int)(r.containsKey("generation")?number(r,"generation",0,Integer.MAX_VALUE):ep.generation);
                    String provider=r.containsKey("provider")?string(r,"provider"):"unknown";
                    double range=r.containsKey("range")?decimal(r,"range"):Double.NaN;
                    ep.contracts.put(id,new DsLearnContract(id,target,provider,team,generation,guide,range,tick));
                }
                boolean found=false;
                for(var row:ep.rows)if(id>=row.shotId&&row.shotId>0&&id-row.shotId<row.spawned) {
                    if(row.tick!=tick||(id==row.shotId&&row.outcome!=outcome))throw new IllegalArgumentException("shot mismatch");
                    ep.byShot.put(id,row);found=true;break;
                }
                if(!found && outcome!=DsLearnKind.REJECT) { if(!ep.truncated)throw new IllegalArgumentException("orphan shot");ep.dropped.put(id,outcome); }
            }
            for(var row:ep.rows)if(row.spawned>0&&!ep.truncated) {
                if(row.spawned>DsLearnBudget.MAX_SHOTS_PER_RECEIPT||row.shotId<=0)throw new IllegalArgumentException("missing shots");
                for(int i=0;i<row.spawned;i++)if(!ep.outcomes.containsKey(row.shotId+i))throw new IllegalArgumentException("missing shot");
            }
            if (root.containsKey("auditVersion")) {
                number(root,"auditVersion",1,1);
                ep.auditDrops=(int)number(root,"auditDrops",0,Integer.MAX_VALUE);
                long previous=-1;
                for(Object item:list(root,"audit",8)) {
                    Map<?,?> r=map(item);
                    long tick=number(r,"tick",0,Long.MAX_VALUE);
                    if(tick<=previous)throw new IllegalArgumentException("audit order");
                    previous=tick;
                    Map<String,String> facts=new LinkedHashMap<>();
                    for(var entry:map(required(r,"facts")).entrySet()) {
                        if(!(entry.getKey() instanceof String k) || !(entry.getValue() instanceof String v))
                            throw new IllegalArgumentException("audit fact");
                        facts.put(k,v);
                    }
                    ep.audit.add(new DsDecisionEvidence(tick,string(r,"actionId"),facts));
                    ep.lastTick=Math.max(ep.lastTick,tick);
                }
            }
            return ep;
        } catch(RuntimeException ex) { // Legacy schema omitted observations; never fabricate them as training data.
            DsLearnEpisode bad=DsLearnEpisode.restore(0,0,1);bad.truncated=true;bad.sealed=true;bad.frozen=true;return bad;
        }
    }
    private static String text(DsLearnEpisode ep) {
        StringBuilder b=new StringBuilder("{\"schema\":2,\"id\":").append(ep.id).append(",\"ship\":").append(ep.shipId).append(",\"gen\":").append(ep.generation);
        b.append(",\"sealed\":").append(ep.sealed).append(",\"frozen\":").append(ep.frozen).append(",\"truncated\":").append(ep.truncated)
         .append(",\"drops\":").append(ep.drops).append(",\"late\":").append(ep.late).append(",\"unload\":").append(ep.unload)
         .append(",\"rtb\":").append(ep.rtb).append(",\"sealTick\":").append(ep.sealTick).append(",\"settleUntil\":").append(ep.settleUntil)
         .append(",\"damageCredit\":").append(jsonNumber(ep.damageCredit)).append(",\"kills\":").append(ep.kills).append(",\"truth\":").append(jsonNumber(ep.truth)).append(",\"rows\":[");
        boolean first=true;
        for(var r:ep.rows) {
            if(!first)b.append(',');first=false;var o=r.obs;
            b.append("{\"decision\":").append(r.decisionId).append(",\"tick\":").append(r.tick).append(",\"obs\":").append(o!=null)
             .append(",\"lost\":").append(o!=null&&o.lost).append(",\"threatened\":").append(o!=null&&o.threatened)
             .append(",\"closing\":").append(o!=null&&o.closing).append(",\"aligned\":").append(o!=null&&o.aligned).append(",\"ammo\":").append(o!=null&&o.ammo)
             .append(",\"range\":").append(jsonNumber(o==null?Double.NaN:o.range)).append(",\"lead\":").append(jsonNumber(o==null?Double.NaN:o.lead))
             .append(",\"proposed\":\"").append(r.proposed==null?"NONE":r.proposed.name()).append("\",\"executed\":").append(r.executed)
             .append(",\"spawned\":").append(r.spawned).append(",\"shot\":").append(r.shotId).append(",\"outcome\":\"").append(r.outcome.name()).append("\"}");
        }
        b.append("],\"rounds\":[");first=true;
        for(long id:new java.util.TreeSet<>(ep.outcomes.keySet())) {
            if(!first)b.append(',');first=false;DsLearnContract c=ep.contracts.get(id);
            b.append("{\"id\":").append(id).append(",\"tick\":").append(ep.shotTicks.get(id))
             .append(",\"outcome\":\"").append(ep.outcomes.get(id).name()).append("\",\"source\":\"")
             .append(c==null?"NONE":c.source).append("\",\"target\":").append(c==null?0:c.target)
             .append(",\"provider\":\"").append(c==null?"unknown":c.provider).append("\",\"team\":").append(c==null?0:c.team)
             .append(",\"generation\":").append(c==null?ep.generation:c.generation)
             .append(",\"range\":").append(jsonNumber(c==null?Double.NaN:c.range));
            DsShotEffect effect=ep.effects.get(id);
            if(effect!=null)b.append(",\"effect\":{\"version\":1,\"victim\":").append(quote(effect.victim()))
                    .append(",\"unit\":").append(quote(effect.unit())).append(",\"applied\":").append(jsonNumber(effect.applied()))
                    .append(",\"tick\":").append(effect.tick()).append(",\"killed\":").append(effect.killed()).append('}');
            b.append('}');
        }
        b.append("],\"effectDrops\":").append(ep.effectDrops).append(",\"auditVersion\":1,\"auditDrops\":").append(ep.auditDrops).append(",\"audit\":[");
        first=true;
        for(DsDecisionEvidence evidence:ep.audit) {
            if(!first)b.append(',');first=false;
            b.append("{\"tick\":").append(evidence.tick).append(",\"actionId\":").append(quote(evidence.actionId))
                    .append(",\"facts\":{");
            boolean factFirst=true;
            for(var entry:evidence.facts.entrySet()) {
                if(!factFirst)b.append(',');factFirst=false;
                b.append(quote(entry.getKey())).append(':').append(quote(entry.getValue()));
            }
            b.append("}}");
        }
        return b.append("]}").toString();
    }
    private static String quote(String value) {
        StringBuilder b=new StringBuilder("\"");
        for(int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if(c=='"' || c=='\\')b.append('\\').append(c);
            else if(c<32)b.append(String.format(java.util.Locale.ROOT,"\\u%04x",(int)c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
    private static String jsonNumber(double n){return Double.isFinite(n)?Double.toString(n):"null";}
    private static Map<?,?> map(Object o){if(o instanceof Map<?,?> m)return m;throw new IllegalArgumentException("object");}
    private static Object required(Map<?,?> m,String k){if(!m.containsKey(k))throw new IllegalArgumentException(k);return m.get(k);}
    private static long number(Map<?,?> m,String k,long min,long max){Object o=required(m,k);if(!(o instanceof Long n)||n<min||n>max)throw new IllegalArgumentException(k);return n;}
    private static double decimal(Map<?,?> m,String k){Object o=required(m,k);if(o==null)return Double.NaN;if(o instanceof Number n)return n.doubleValue();throw new IllegalArgumentException(k);}
    private static boolean flag(Map<?,?> m,String k){Object o=required(m,k);if(o instanceof Boolean b)return b;throw new IllegalArgumentException(k);}
    private static String string(Map<?,?> m,String k){Object o=required(m,k);if(o instanceof String s)return s;throw new IllegalArgumentException(k);}
    private static List<?> list(Map<?,?> m,String k,int max){Object o=required(m,k);if(o instanceof List<?> l&&l.size()<=max)return l;throw new IllegalArgumentException(k);}
}
