package org.aion.mobile;

/** Main-thread ownership token: a timed-out asynchronous callback cannot start another decision. */
final class OperationWatchdog {
    private long serial;
    private boolean pending;
    long begin(){pending=true;return ++serial;}
    boolean current(long id){return pending&&id==serial;}
    boolean finish(long id){if(!current(id))return false;pending=false;return true;}
    void cancel(){pending=false;++serial;}
}
