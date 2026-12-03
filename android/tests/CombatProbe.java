package org.aion.mobile;
class CombatProbe {
 public static void main(String[] args){
    var controls=OnlinePolicyProbe.fight(30,28);
    var s=OnlinePolicy.State.from(controls,1000);
    var c=new OnlinePolicy.Choice(new MatchPolicy().decide(controls,0),"attack",s);
    CombatNetwork model=new CombatNetwork();
    float before=model.predict(c);
    for(int i=0;i<64;i++)model.train(c,.8);
    float after=model.predict(c);
    CombatNetwork restored=new CombatNetwork();restored.restore(model.encode());
    if(after<.6 || restored.predict(c)!=after)throw new AssertionError();
    Policy tactical=Policy.newCombatPolicy();
    double initial=tactical.preference(c);
    for(int i=0;i<64;i++)tactical.experience(c,s,.8);
    Policy copy=Policy.newCombatPolicy();copy.resume(tactical.snapshot());
    if(tactical.preference(c)<=initial || copy.preference(c)!=tactical.preference(c))throw new AssertionError();
    System.out.printf("actor_value %.4f -> %.4f%n",initial,tactical.preference(c));
    double sum=0;for(int i=0;i<3000;i++)sum+=model.predict(c)+tactical.preference(c);
    long start=System.nanoTime();
    for(int i=0;i<20000;i++)sum+=model.predict(c)+tactical.preference(c);
    System.out.printf("parameters=%d score=%.4f -> %.4f mean_us=%.2f checksum=%.1f%n",CombatNetwork.PARAMETERS+Policy.COMBAT_PARAMETERS,before,after,(System.nanoTime()-start)/2e7,sum);
 }
}
