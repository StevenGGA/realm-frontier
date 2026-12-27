package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Exercises the real codec and command authority on a detached copy. No live grants, spawns or stock changes. */
public final class WarProof {
    private WarProof(){}
    private static void require(boolean ok,String stage){
        if(!ok)throw new AssertionError("WarProof: "+stage);
    }
    public static void check(ServerPlayer p,BlockPos base,boolean reload){
        require(p.server.isSameThread()&&p.serverLevel()==p.server.overworld(),"main world thread");
        WorldLedger real=WorldStore.get(p.server).sim;
        byte[] before=LedgerCodec.encode(real);
        WorldLedger a=LedgerCodec.decode(before);
        require(a!=real&&a.towns.getFirst()!=real.towns.getFirst(),"detached copy");
        UUID lord=UUID.randomUUID(),envoy=UUID.randomUUID(),marshal=UUID.randomUUID();
        Town h=a.make("试验首府",base.getX(),base.getZ(),0,lord);
        Town t=a.towns.getFirst();
        require(WarRules.appoint(a,h,lord,envoy,false)&&WarRules.appoint(a,h,lord,marshal,true),"appointments");
        require(!WarRules.appoint(a,h,p.getUUID(),null,true),"stranger denied");
        require(!h.governs(envoy)&&!h.governs(marshal),"no treasury grant");
        require(WarRules.seat(a,envoy,true)==null&&WarRules.seat(a,marshal,false)==null,"split authority");
        a.orderPolicy(WarRules.seat(a,envoy,false),t,WAR);
        require(!a.open(h,t),"embargo");
        if(reload){
            a=LedgerCodec.decode(LedgerCodec.encode(a));
            h=a.towns.get(h.id);t=a.towns.get(t.id);
            require(WarRules.seat(a,marshal,true)==h&&WarRules.seat(a,envoy,false)==h&&a.relation(h,t)==WAR,"codec reload");
        }
        require(WarRules.appoint(a,h,lord,null,true)&&WarRules.seat(a,marshal,true)==null,"recall");
        require(Arrays.equals(before,LedgerCodec.encode(real)),"live ledger untouched");
    }
}
