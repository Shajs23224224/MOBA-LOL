package org.aion.mobile;
public final class GestureBackendProbe {
    static void check(boolean x,String reason){if(!x)throw new AssertionError(reason);}
    public static void main(String[] args){
        var backend=new GestureBackend();
        check(backend.duration(400,true,false)>=950,"sustained first probe");
        backend.completed();check(!backend.continuous(),"callback is not visual proof");
        backend.result(true);check(backend.continuous(),"verified movement promotes");
        check(backend.duration(620,false,false,true)==420,"combat feedback shortened only when continuous");
        check(backend.duration(620,true,false,false)==620,"safe travel interval preserved");
        backend.result(false);backend.result(false);check(!backend.continuous(),"stationary fallback");
        check(backend.radius(100)<100,"alternate offset");
        for(int i=0;i<3;i++){backend.completed();backend.result(true);}
        check(backend.continuous(),"recovery promotion");
        backend.failure();check(!backend.continuous(),"cancelled continuation fallback");
        check(backend.duration(400,true,true)<=300,"reactive safety");
        var trace=new MotionTrace();trace.begin(1,100,1000,false,false,new MatchPolicy.Control("MAP_SELF",200,200),1,0);
        trace.accepted(1);trace.complete(1,false);
        check(trace.verified()==0,"acceptance is not movement");
        trace.observe(new MatchPolicy.Control("MAP_SELF",220,200),1200);
        check(trace.verified()==1,"visual motion verified");
        System.out.println("GestureBackendProbe OK");
    }
}
