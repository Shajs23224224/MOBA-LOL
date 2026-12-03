package org.aion.mobile;
/** Conservative continuous-time trajectory sampling. Screen-normalized units;
 * latency and speed are estimates, not game-engine ground truth. */
final class EvasionForecast {
    record Result(double clearance,double exitTime,double exposure){}
    static Result evaluate(double px,double py,double vx,double vy,double radius,
                           double dx,double dy,boolean dash,boolean projectile,double latency,double horizon){
        double clearance=1,exit=horizon,exposure=0,finalClear=-1;
        int n=24;double step=horizon/n;
        for(int i=0;i<=n;i++){
            double t=step*i,active=Math.max(0,t-latency);
            double travel=dash?Math.min(.13,active*.65):Math.min(.14*horizon,active*.14);
            double d=Math.hypot(px+vx*t-dx*travel,py+vy*t-dy*travel)-radius-.012;
            if(d<0){exposure+=step;exit=t+step;}
            clearance=Math.min(clearance,d);finalClear=d;
        }
        // For static areas, initial overlap is unavoidable. Maximize escape speed
        // and final clearance instead of comparing identical initial distances.
        return new Result(projectile?clearance:finalClear,Math.min(horizon,exit),exposure);
    }
}
