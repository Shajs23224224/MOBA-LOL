package org.aion.mobile;
import java.util.*;
import static org.aion.mobile.MatchPolicy.*;

/** Associate a real red health bar with a nearby known minimap structure, rather than
 * identifying walls/rocks by their shape. Conservative two-frame association with hero veto. */
final class StructureLink {
    private Control lastMap,lastBar;
    private long seen;
    private int consecutive;
    void fuse(List<Control> controls,int w,long now){
        Control player=get(controls,"PLAYER","JUGADOR"),self=get(controls,"MAP_SELF");
        if(player==null||self==null){lastMap=lastBar=null;consecutive=0;return;}
        Control bestMap=null,bestBar=null;double best=1e9;
        for(Control m:controls)if(TargetSafety.mapStructure(m)){
            double mx=m.x()-self.x(),my=m.y()-self.y(),md=Math.hypot(mx,my);
            if(md<25||md>125)continue;
            boolean heroNear=false;for(Control c:controls)if(c.label().equals("MAP_ENEMY_HERO")&&Math.hypot(c.x()-m.x(),c.y()-m.y())<110)heroNear=true;
            if(heroNear)continue;
            for(Control b:controls)if(b.label().equals("ENEMY")&&b.barWidth()>=22&&TargetSafety.visibleHostile(b,controls,w)){
                double x=(b.x()-player.x())*1536./w,y=(b.y()-player.y())*1536./w;
                // Isometric projection is approximate: require direction and estimated distance to agree.
                double px=mx*6.3,py=my*4.0;
                double len=Math.hypot(x,y),plen=Math.hypot(px,py);
                if(len<45||plen<45||(x*px+y*py)/(len*plen)<.91||len/plen<.60||len/plen>1.50)continue;
                double error=Math.hypot(x-px,y-py)/plen;
                if(error<best){best=error;bestMap=m;bestBar=b;}
            }
        }
        if(bestMap==null||bestBar==null||best>.52){lastMap=lastBar=null;consecutive=0;return;}
        boolean same=lastMap!=null&&lastBar!=null&&now-seen<1300&&Math.hypot(bestMap.x()-lastMap.x(),bestMap.y()-lastMap.y())<35
            &&Math.hypot(bestBar.x()-lastBar.x(),bestBar.y()-lastBar.y())<w*.095;
        consecutive=same?consecutive+1:1;seen=now;lastMap=bestMap;lastBar=bestBar;
        if(consecutive>=2){
            int i=controls.indexOf(bestBar);
            controls.set(i,new Control(bestMap.label().equals("MAP_ENEMY_CORE")?"ENEMY CORE":"ENEMY TURRET",bestBar.x(),bestBar.y(),bestBar.barWidth()));
        }
    }
}
