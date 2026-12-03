package org.aion.mobile;
/** Conservative continuous-time trajectory sampling. Screen-normalized units;
 * latency and speed are estimates, not game-engine ground truth. */
final class EvasionForecast {
    record Result(double clearance,double exitTime,double exposure){}
    static final int SAMPLES=48;
    static Result evaluate(double px,double py,double vx,double vy,double radius,
                           double dx,double dy,boolean dash,boolean projectile,double latency,double horizon){
        double clearance=1,exit=horizon,exposure=0,finalClear=-1;
        int n=SAMPLES;double step=horizon/n;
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
    static Result robust(double px,double py,double vx,double vy,double radius,double dx,double dy,boolean dash,boolean projectile,double latency,double horizon){
        Result center=evaluate(px,py,vx,vy,radius,dx,dy,dash,projectile,latency,horizon);
        double speed=Math.hypot(vx,vy);double ex=speed>.001?-vy/speed*.045:0,ey=speed>.001?vx/speed*.045:0;
        Result slow=evaluate(px,py,vx*.86+ex,vy*.86+ey,radius+.004,dx,dy,dash,projectile,latency+.035,horizon);
        Result fast=evaluate(px,py,vx*1.14-ex,vy*1.14-ey,radius+.004,dx,dy,dash,projectile,latency+.015,horizon);
        double min=Math.min(center.clearance,Math.min(slow.clearance,fast.clearance));
        return new Result(.65*center.clearance+.35*min,Math.max(center.exitTime,Math.max(slow.exitTime,fast.exitTime)),.55*center.exposure+.45*Math.max(slow.exposure,fast.exposure));
    }
}
