package org.aion.mobile;
public final class GestureBackendProbe {
    static void check(boolean x,String reason){if(!x)throw new AssertionError(reason);}
    public static void main(String[] args){
        var backend=new GestureBackend();
        check(backend.duration(400,true,false)==420&&backend.directSwipe(),"simple direct first swipe");
        check(!backend.stagedProbe()&&backend.rampDuration(950)==140,"first contact uses one compatible finite stroke");
        backend.completed();check(!backend.continuous(),"callback is not visual proof");
        backend.completed();check(!backend.directSwipe()&&!backend.continuous()&&!backend.stagedProbe(),"unknown motion tries finite hold");
        backend.result(true);check(backend.continuous(),"verified movement promotes");
        check(backend.duration(620,false,false,true)==420,"combat feedback shortened only when continuous");
        check(backend.duration(620,true,false,false)==620,"safe travel interval preserved");
        backend.result(false);backend.result(false);check(!backend.continuous(),"stationary fallback");
        check(backend.radius(100)<100,"alternate offset");
        for(int i=0;i<3;i++){backend.completed();backend.result(true);}
        check(backend.continuous(),"recovery promotion");
        backend.failure();check(!backend.continuous()&&!backend.stagedProbe(),"cancelled continuation fallback");
        check(backend.duration(400,true,true)<=300,"reactive safety");
        backend.reset();backend.result(false);backend.result(false);
        float r1=backend.radius(100);int d1=backend.duration(400,true,false);
        backend.result(false);backend.result(false);
        float r2=backend.radius(100);int d2=backend.duration(400,true,false);
        backend.result(false);backend.result(false);
        float r3=backend.radius(100);int d3=backend.duration(400,true,false);
        check(r1!=r2&&r2!=r3&&r3!=r1&&d1!=d2&&d2!=d3,"three observable stationary recovery profiles");
        check(!backend.continuous()&&backend.stagedProbe(),"stationarity enables alternative staged probe without premature promotion");
        backend.failure();check(!backend.continuous()&&backend.profile()!=0&&!backend.stagedProbe(),"cancellation disables split probe");
        backend.reset();backend.failure();
        int working=backend.profile();
        for(int i=0;i<5;i++)backend.completed();
        backend.result(true);
        check(!backend.continuous()&&backend.profile()==working,"unknown callbacks do not count as verified recovery");
        backend.completed();backend.result(true);
        check(!backend.continuous()&&backend.profile()==working,"hold the working profile until third proof");
        backend.completed();backend.result(true);
        check(backend.continuous(),"three verified displacements re-enable continuation");
        check(TouchGeometry.compatible(1536,691,1600,720),"landscape scale");
        check(Math.abs(TouchGeometry.map(578,1536,1600)-602.08)<.1,"start scaled into display");
        check(!TouchGeometry.compatible(1536,691,720,1600),"portrait blocked");
        check(TouchGeometry.lobbyAllowed(new MatchPolicy.Move("Buscar partida",new MatchPolicy.Control("HUD/PROFILE_START",578,575),0,0,90),1536,691,true),"start permitted");
        check(!TouchGeometry.lobbyAllowed(new MatchPolicy.Move("Buscar partida",new MatchPolicy.Control("COMENZAR JUEGO",758,640),0,0,90),1536,691,true),"misrecognized Facebook blocked");
        check(!TouchGeometry.lobbyAllowed(new MatchPolicy.Move("Buscar partida",new MatchPolicy.Control("COMENZAR JUEGO",1392,573),0,0,90),1536,691,true),"Facebook panel blocked");
        var trace=new MotionTrace();trace.begin(1,100,1000,false,false,new MatchPolicy.Control("MAP_SELF",200,200),1,0);
        trace.accepted(1);trace.complete(1,false);
        check(trace.verified()==0,"acceptance is not movement");
        trace.observe(new MatchPolicy.Control("MAP_SELF",220,200),1200);
        check(trace.verified()==1,"visual motion verified");
        System.out.println("GestureBackendProbe OK");
    }
}

