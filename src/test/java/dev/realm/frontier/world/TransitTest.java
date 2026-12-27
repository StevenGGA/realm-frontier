package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import java.util.UUID;

/** Real vehicle/NBT integration lives in the optional RailProof fixture. */
public final class TransitTest {
    private static void require(boolean value){if(!value)throw new AssertionError("Transit state invariant");}
    private static Dock dock(WorldLedger a,UUID owner,int index,int mode){
        Dock d=new Dock();
        d.operator=owner;d.town=index;d.mode=mode;d.seal=new UUID(mode,index);d.x=index*18;d.y=70;
        a.docks.put(d.key(),d);return d;
    }
    public static void main(String[] args){
        for(int mode=1;mode<=2;mode++){
            UUID operator=new UUID(1,1),vehicle=new UUID(2,2);
            var a=WorldLedger.fresh(17,0,0,0);
            var from=dock(a,operator,0,mode);var to=dock(a,operator,1,mode);
            to.z=5;require(a.schedule(operator,vehicle,from,to,Goods.COAL)==null);to.z=0;
            require(a.schedule(vehicle,vehicle,from,to,Goods.COAL)==null);
            var r=a.schedule(operator,vehicle,from,to,Goods.IRON);
            require(r!=null&&a.runs(r)&&a.schedule(operator,vehicle,from,to,Goods.BLADE)==null);
            require(!a.mayBook(operator,vehicle,from,to));
            Town capital=a.make("delegating state",5000,5000,0,new UUID(3,3));
            capital.marshal=operator;
            a.orderPolicy(capital,a.towns.get(1),WAR);
            require(!a.runs(r));
            a.orderPolicy(capital,a.towns.get(1),NEUTRAL);
            require(a.runs(r));
            r.backhaul=Goods.COAL;r.depart(7);
            a.orderPolicy(a.towns.get(0),a.towns.get(1),WAR);
            a=LedgerCodec.decode(LedgerCodec.encode(a));r=a.lines.get(vehicle);
            require(!a.runs(r)&&r.count==7&&r.product()==Goods.IRON);
            a.orderPolicy(a.towns.get(0),a.towns.get(1),NEUTRAL);
            require(a.runs(r));r.arrive(80);
            require(r.count==0&&r.ready==120&&r.product()==Goods.COAL&&r.from()==1);
            boolean rejected=false;
            try{r.arrive(81);}catch(IllegalStateException expected){rejected=true;}
            require(rejected);
            r.depart(3);a=LedgerCodec.decode(LedgerCodec.encode(a));r=a.lines.get(vehicle);
            require(r.returning&&r.count==3);
            r.arrive(200);require(r.trips==1&&!r.moving&&!r.returning&&r.from()==0);
            if(mode==2){a.towns.get(1).berth=false;require(!a.runs(r));a.towns.get(1).berth=true;}
            r.paused=true;require(!a.runs(r));r.paused=false;require(a.runs(r));
            a.dock(operator,0,mode).seal=vehicle;
            require(!a.runs(r));
            rejected=false;
            try{LedgerCodec.decode(LedgerCodec.encode(a));}catch(IllegalArgumentException expected){rejected=true;}
            require(rejected);
        }
        System.out.println("TransitTest OK: authorisation, stops, war, reload, backhaul, duplicate and seal refusal");
    }
}
