package org.aion.mobile;

/** One activation request may lead to one confirmation. Only the user can
 * enable the service in Settings and explicitly authorize a session. */
final class SessionActivation {
    enum Access { OFF, DISCONNECTED, INCOMPLETE, READY }
    enum Step { NONE, SETTINGS, WAIT, RECONNECT, CONFIRM }
    static final long CONNECT_MS=6000;
    private long deadline=-1;

    static boolean listed(String enabled,String fullId,String shortId){
        if(enabled!=null)for(String entry:enabled.split(":")){
            if(fullId.equals(entry)||shortId.equals(entry))return true;
        }
        return false;
    }
    static Access access(boolean enabled,boolean connected,boolean gestures,boolean windows,boolean capture){
        if(!connected)return enabled?Access.DISCONNECTED:Access.OFF;
        return gestures&&windows&&capture?Access.READY:Access.INCOMPLETE;
    }
    boolean waiting(){return deadline>=0;}
    void cancel(){deadline=-1;}
    Step request(Access state,long now,boolean fromSettings){
        cancel();
        if(state==Access.OFF&&!fromSettings)return Step.SETTINGS;
        deadline=now+CONNECT_MS;
        return poll(state,now);
    }
    Step poll(Access state,long now){
        if(!waiting())return Step.NONE;
        if(state==Access.READY){cancel();return Step.CONFIRM;}
        if(state==Access.INCOMPLETE){cancel();return Step.RECONNECT;}
        if(now<deadline)return Step.WAIT;
        cancel();
        return state==Access.OFF?Step.SETTINGS:Step.RECONNECT;
    }
}
