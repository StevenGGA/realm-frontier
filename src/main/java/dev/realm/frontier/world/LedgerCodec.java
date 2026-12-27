package dev.realm.frontier.world;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class LedgerCodec {
    private static final Gson JSON = new Gson();
    static byte[] encode(WorldLedger a){return JSON.toJson(a).getBytes(StandardCharsets.UTF_8);}
    static WorldLedger decode(byte[] bytes){
        WorldLedger a=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),WorldLedger.class);
        if(a==null||a.towns.size()<6||a.towns.size()>WorldLedger.LIMIT||a.step<0) throw new IllegalArgumentException("Missing cities");
        Set<Long> ids=new HashSet<>();
        for(int i=0;i<a.towns.size();i++){
            var t=a.towns.get(i);
            if(t.id!=i||t.type<0||t.type>=WorldLedger.GOODS.length||t.ruler==null||t.treasury<0||t.people<0
                    ||t.guards<0||t.name==null||t.stock.length!=WorldLedger.GOODS.length||Arrays.stream(t.stock).anyMatch(v->v<0))
                throw new IllegalArgumentException("Invalid city "+i);
        }
        for(var o:a.orders) {
            if(o.src<0||o.src>=a.towns.size()||o.dst<0||o.dst>=a.towns.size()||o.src==o.dst||!ids.add(o.id)
                    ||o.id>a.serial||o.good==null||o.rate<=0||o.left<=0||o.cargo<0||o.cargo>o.left||o.payment!=(long)o.cargo*o.rate
                    ||o.escrow!=(long)o.left*o.rate || (o.carrier!=null&&o.moving()))
                throw new IllegalArgumentException("Invalid trade "+o.id);
        }
        for(var entry:a.docks.entrySet()) {
            var d=entry.getValue();
            if(!d.key().equals(entry.getKey())||d.operator==null||d.seal==null||d.town<0||d.town>=a.towns.size()||d.mode<1||d.mode>2)
                throw new IllegalArgumentException("Invalid dock");
        }
        for(var entry:a.dispatch.entrySet()) {
            var m=entry.getValue();
            if(m.operator==null||!entry.getKey().equals(m.vehicle)||m.src<0||m.src>=a.towns.size()||m.dst<0||m.dst>=a.towns.size()
                ||m.src==m.dst||m.mode<1||m.mode>2||m.destinationSeal==null||m.good==null||m.count<1||m.count>64
                ||m.id>a.serial||!ids.add(m.id))throw new IllegalArgumentException("Invalid dispatch");
        }
        if(a.lines==null||a.lines.size()>128)throw new IllegalArgumentException("Invalid line count");
        for(var entry:a.lines.entrySet()){
            var r=entry.getValue();
            if(r==null||r.operator==null||!entry.getKey().equals(r.vehicle)||r.good==null||r.src<0||r.dst<0
                ||r.src>=a.towns.size()||r.dst>=a.towns.size()||r.src==r.dst||r.mode<1||r.mode>2||r.ready<0
                ||r.count<0||r.count>16||(!r.moving&&r.count!=0)||(r.moving&&!r.returning&&r.count==0)
                ||(r.count>0&&r.product()==null)||r.trips<0||a.dispatch.containsKey(r.vehicle)||!a.intact(r))
                throw new IllegalArgumentException("Invalid freight line");
        }
        WarFront.validate(a);
        return a;
    }
}
