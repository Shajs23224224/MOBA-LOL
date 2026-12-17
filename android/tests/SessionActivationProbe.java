package org.aion.mobile;

import static org.aion.mobile.SessionActivation.*;

public final class SessionActivationProbe {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    public static void main(String[] args){
        String full="org.aion.mobile/org.aion.mobile.AgentService";
        String brief="org.aion.mobile/.AgentService";
        String other="org.aion.mobile.test/org.aion.mobile.AgentService";
        check(!listed(null,full,brief)&&!listed(other,full,brief),"other install is not AION");
        check(listed(other+":"+brief,full,brief)&&listed(full+":"+other,full,brief),"both Android component formats");
        check(access(false,false,false,false,false)==Access.OFF,"disabled");
        check(access(true,false,true,true,true)==Access.DISCONNECTED,"switch alone is insufficient");
        check(access(true,true,true,true,true)==Access.READY,"live service");
        for(int cap=0;cap<7;cap++)
            check(access(true,true,(cap&1)!=0,(cap&2)!=0,(cap&4)!=0)==Access.INCOMPLETE,"capabilities "+cap);
        var a=new SessionActivation();
        check(a.poll(Access.READY,0)==Step.NONE,"opening the screen must not start anything");
        check(a.request(Access.OFF,100,false)==Step.SETTINGS&&!a.waiting(),"explain missing service immediately");
        check(a.poll(Access.READY,150)==Step.NONE,"no start after dismissing settings prompt");
        check(a.request(Access.OFF,200,true)==Step.WAIT,"allow binding delay on return");
        check(a.poll(Access.DISCONNECTED,500)==Step.WAIT,"registered but not connected");
        check(a.poll(Access.READY,900)==Step.CONFIRM,"ask for consent when ready");
        check(a.poll(Access.READY,1200)==Step.NONE,"no duplicate confirmation");
        check(a.request(Access.DISCONNECTED,2000,false)==Step.WAIT,"already enabled");
        check(a.poll(Access.DISCONNECTED,7999)==Step.WAIT,"bounded grace period");
        check(a.poll(Access.DISCONNECTED,8000)==Step.RECONNECT&&!a.waiting(),"explain stale binding");
        check(a.poll(Access.READY,8100)==Step.NONE,"late callback ignored");
        check(a.request(Access.OFF,9000,true)==Step.WAIT&&a.poll(Access.OFF,15000)==Step.SETTINGS,"permission declined");
        check(a.request(Access.INCOMPLETE,16000,false)==Step.RECONNECT,"missing gestures or vision");
        a.request(Access.DISCONNECTED,17000,false);a.cancel();
        check(a.poll(Access.READY,17100)==Step.NONE,"cancelled wait must not launch");
        check(a.request(Access.READY,18000,false)==Step.CONFIRM,"one tap when ready");
        System.out.println("Activation: service identity, capabilities, delayed binding, timeout, cancellation and confirmation OK");
    }
}
