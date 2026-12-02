package org.aion.mobile;
import java.util.List;
class MatchPolicyProbe {
    static MatchPolicy.Control c(String label,int x,int y){return new MatchPolicy.Control(MatchPolicy.normalize(label),x,y);}
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        MatchPolicy p=new MatchPolicy();
        var menu=List.of(c("Jugar de nuevo",180,50));
        var replay=p.decide(menu,100);
        check(replay!=null && replay.control().x()==180);
        p.completed(replay,150);
        check(p.decide(menu,200)==null && p.decide(menu,3900)!=null);
        var fight=List.of(c("joystick",50,180),c("player",200,100),c("objetivo",300,140),c("atacar",510,180));
        check(p.decide(fight,4000).dx()>0.9f);
        check(p.decide(List.of(c("regalo",10,10)),4200)==null);
        check(p.decide(List.of(c("atacar",20,20),c("vida baja",5,2),c("regresar a base",70,70)),5000).control().x()==70);
    }
}
