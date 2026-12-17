package org.aion.mobile;

import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Auxiliary buttons have independent availability/feedback. In particular
 * recall is never confused with regeneration or the battle spell. */
final class HudActionPolicy {
    private static final String[] IDS={"RECALL","REGEN","REVITALIZE","MAP_EXPAND"};
    private final Map<String,Long> last=new HashMap<>();
    private final Map<String,Integer> streak=new HashMap<>();
    private final Map<String,Boolean> wentDark=new HashMap<>();
    private long mapMissing=-1;
    private boolean mapOpenRequested,verifiedMapClose;
    private String pending="",note="Recursos en espera";
    private long pendingAt;
    private int beforeHp=-1,confirmed,unverified;
    private static boolean valid(Control c,Control evidence,int w){
        return c!=null&&evidence!=null&&evidence.barWidth()>0&&Math.hypot(c.x()-evidence.x(),c.y()-evidence.y())<w*.012;
    }
    private static boolean cooldownText(List<Control> c,Control target,int w){
        return target!=null&&c.stream().anyMatch(t->t.label().matches("TEXT/[0-9]{1,3}(\\.[0-9])?")&&Math.hypot(t.x()-target.x(),t.y()-target.y())<w*.018);
    }
    void observe(List<Control> c,OnlinePolicy.State s,long now){
        if(get(c,"MAP_CLOSE","CERRAR MAPA","CLOSE MAP")!=null)verifiedMapClose=true;
        if(!inMatch(s.stage())||s.player()==null){
            streak.clear();mapMissing=-1;
            if(LobbyPolicy.strongMenu(c)){last.clear();wentDark.clear();pending="";mapOpenRequested=false;verifiedMapClose=false;}
            return;
        }
        if(s.map()!=null)mapMissing=-1;else if(mapMissing<0)mapMissing=now;
        for(String k:IDS){
            Control button=get(c,k),signal=get(c,"HUD/CONTROL/"+k);
            boolean visible=valid(button,signal,s.screenWidth())&&!cooldownText(c,button,s.screenWidth());
            if(visible)streak.put(k,Math.min(3,streak.getOrDefault(k,0)+1));
            else{
                streak.put(k,0);
                if(signal!=null&&last.containsKey(k))wentDark.put(k,true);
            }
        }
        if(!pending.isEmpty()){
            Control hp=get(c,"HUD/HP_PERCENT");
            int health=hp==null?-1:hp.barWidth();
            if(now-pendingAt<=4500&&health>=0&&beforeHp>=0&&health-beforeHp>=3){confirmed++;note=pending+" · recuperación visual observada";pending="";}
            else if(now-pendingAt>4500){unverified++;note=pending+" · resultado no confirmado";pending="";}
        }
    }
    private boolean ready(String k,List<Control> c,OnlinePolicy.State s,long now){
        Control tap=get(c,k),signal=get(c,"HUD/CONTROL/"+k);
        if(!valid(tap,signal,s.screenWidth())||cooldownText(c,tap,s.screenWidth())||streak.getOrDefault(k,0)<2)return false;
        Long at=last.get(k);if(at==null)return true;
        long age=now-at;
        // After a confirmed dark->bright transition a resource may recover earlier.
        // Until then use cautious bounded retries rather than spamming a ready-looking icon.
        return age>=1800&&wentDark.getOrDefault(k,false)||age>=(k.equals("RECALL")?12000:k.equals("MAP_EXPAND")?45000:90000);
    }
    private static OnlinePolicy.Choice tap(String k,String name,List<Control> c,OnlinePolicy.State s){
        Control b=get(c,k);return b==null?null:new OnlinePolicy.Choice(new Move(name,b,0,0,90),"hud/"+k.toLowerCase(Locale.ROOT),s);
    }
    OnlinePolicy.Choice recover(List<Control> c,OnlinePolicy.State s,long now,boolean underThreat,boolean towerDanger,boolean retreat){
        if(!inMatch(s.stage())||s.player()==null)return null;
        Control hp=get(c,"HUD/HP_PERCENT");if(hp==null||hp.barWidth()<0||hp.barWidth()>100)return null;
        int health=hp.barWidth();
        Control home=get(c,"MAP_ALLY_CORE");
        if(health==0||s.enemy()==null&&s.map()!=null&&home!=null&&Math.hypot(s.map().x()-home.x(),s.map().y()-home.y())<=65)return null;
        if(health<=36&&(underThreat||s.enemy()!=null)&&ready("REVITALIZE",c,s,now))return tap("REVITALIZE","Revitalizar para sobrevivir",c,s);
        if(underThreat||towerDanger||s.enemy()!=null||!pending.isEmpty()&&now-pendingAt<1500)return null;
        if(health<=60&&ready("REGEN",c,s,now))return tap("REGEN","Regenerar salud",c,s);
        if(retreat&&health<=30&&ready("RECALL",c,s,now))
            return tap("RECALL","Regresar a base",c,s);
        if(health<=35&&ready("REVITALIZE",c,s,now))return tap("REVITALIZE","Revitalizar antes de retirarse",c,s);
        return null;
    }
    OnlinePolicy.Choice map(List<Control> c,OnlinePolicy.State s,long now,boolean safe){
        // Close only a real accessibility/vision control, never tap guessed content.
        Control close=get(c,"MAP_CLOSE","CERRAR MAPA","CLOSE MAP");
        if(close!=null&&mapOpenRequested&&now-last.getOrDefault("MAP_EXPAND",now)>=650){
            return new OnlinePolicy.Choice(new Move("Cerrar minimapa",close,0,0,80),"hud/map_close",s);
        }
        // Don't risk an overlay deadlock in an unfamiliar UI. A close mechanism
        // must have been observed in this session before automated expansion.
        if(!safe||s.enemy()!=null||s.player()==null||mapOpenRequested||!verifiedMapClose||mapMissing<0||now-mapMissing<7000||!ready("MAP_EXPAND",c,s,now))return null;
        return tap("MAP_EXPAND","Inspeccionar minimapa",c,s);
    }
    void completed(OnlinePolicy.Choice c,long now,List<Control> frame){
        if(!c.arm().startsWith("hud/"))return;
        String id=c.arm().substring(4).toUpperCase(Locale.ROOT);
        if(id.equals("MAP_CLOSE")){mapOpenRequested=false;note="Mapa cerrado por gesto; verificar vista";return;}
        last.put(id,now);wentDark.put(id,false);streak.put(id,0);
        if(id.equals("MAP_EXPAND")){mapOpenRequested=true;note="Inspección del mapa; esperando cierre confirmado";return;}
        if(id.equals("REGEN")||id.equals("REVITALIZE")){
            if(!pending.isEmpty())unverified++;
            Control hp=get(frame,"HUD/HP_PERCENT");beforeHp=hp==null?-1:hp.barWidth();pending=id;pendingAt=now;note="Esperando efecto de "+id;
        }
    }
    String status(){return note+" · efectos vistos "+confirmed+" · no confirmados "+unverified;}
}
