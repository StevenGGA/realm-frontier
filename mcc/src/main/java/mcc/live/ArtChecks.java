package mcc.live;

import java.util.*;

/** Side-effect-free checks shared by the live events and the offline verification. */
final class ArtChecks {
    private ArtChecks() {}
    static double reduction(int art,long elapsed,boolean ended){
        if(ended || elapsed<0)return 0;
        return switch(art){
            case 2 -> elapsed<160?.35:0;
            case 3 -> elapsed<48?.60:0;
            case 5 -> elapsed<160?.25:0;
            default -> 0;
        };
    }
    // Iron's Spellbooks 3.16.5 applies the input factor 0.2 + CASTING_MOVESPEED - 1.
    static double castingBonus(double base){
        if(base<=0 || base>=1.8)return 0;
        return .8*(1.8-base)/base;
    }

    /** Third pulse shares a hit with the blast only for enemies inside the inner ring. */
    static double abyssEnd(boolean full,boolean inner,int manaLayers,int projectiles) {
        int layers=Math.min(3,Math.max(0,manaLayers)+Math.max(0,projectiles)/4);
        return (full?1:0)+(inner?4+.5*layers:0);
    }

    /** One timeline per summoner. Multiple hits in the same tick cannot advance it. */
    static final class SummonStreak {
        private long anchor=-1,last=-1;
        boolean hit(long tick) {
            if (last<0 || tick-last>40 || tick<last) anchor=tick;
            last=tick;
            if(tick-anchor<60)return false;
            anchor+=60;
            return true;
        }
    }

    static final class SwordTrial {
        private final Map<UUID,Long> blocked=new HashMap<>();
        private UUID primary;
        private long sweepTick;
        private Object source;
        private final Set<UUID> struck = new HashSet<>(3);

        void block(UUID attacker,long tick) {
            blocked.put(attacker,tick);
        }

        boolean counter(UUID victim,long tick) {
            Long blockTick=blocked.get(victim);
            if (blockTick==null || tick<blockTick || tick-blockTick>40) return false;
            blocked.remove(victim);
            return true;
        }

        void attack(UUID target,long tick,boolean sweeping) {
            primary=sweeping?target:null;
            sweepTick=tick;
            source=null;
            struck.clear();
        }

        // One native attack shares the exact DamageSource across primary and sweep victims.
        boolean sweep(UUID victim,long tick,Object damageSource) {
            if (primary==null || tick!=sweepTick || damageSource==null) return false;
            if (source==null && primary.equals(victim)) source=damageSource;
            if (source!=damageSource || !struck.add(victim) || struck.size()!=3) return false;
            attack(null,tick,false);
            return true;
        }

        void expire(long tick) {
            if (primary!=null && sweepTick<tick) attack(null,tick,false);
            if (!blocked.isEmpty()) blocked.values().removeIf(start->tick-start>40);
        }
    }

    /** Mechanical rounds are aimed every 8 ticks. Batch by victim without resetting global hurt immunity. */
    static final class Battery {
        @FunctionalInterface
        interface Impact {
            boolean apply(UUID victim,double multiplier,boolean finisher);
        }
        private final Map<UUID,Integer> marks=new HashMap<>();
        private final Map<UUID,List<Boolean>> pending=new HashMap<>();
        private final Map<UUID,Long> next=new HashMap<>();
        private int power=100;
        private long ready;
        int power() { return power; }
        boolean fire(long tick,boolean shoulder) {
            int cost=shoulder?30:5;
            if (tick<ready || power<cost) return false;
            power-=cost;
            ready=tick+8;
            return true;
        }
        void target(UUID victim,boolean shoulder) {
            pending.computeIfAbsent(victim,k->new ArrayList<>(2)).add(shoulder);
        }
        void drain(long tick,Impact emit) {
            for (var it=pending.entrySet().iterator();it.hasNext();) {
                var entry=it.next();
                UUID victim=entry.getKey();
                if (tick<next.getOrDefault(victim,0L)) continue;
                int layers=marks.getOrDefault(victim,0);
                double amount=0;
                boolean finisher=false;
                // A gun and a shoulder round may share one damage window. Keep firing order.
                for(boolean shoulder:entry.getValue()){
                    if(shoulder){
                        amount+=4+.6*layers;
                        layers=0;
                        finisher=true;
                    }else{
                        amount+=.8;
                        layers=Math.min(4,layers+1);
                    }
                }
                it.remove();
                next.put(victim,tick+10);
                if(emit.apply(victim,amount,finisher)){
                    if(layers==0)marks.remove(victim);
                    else marks.put(victim,layers);
                }
            }
        }
        boolean empty() { return pending.isEmpty(); }
    }
    private static final Map<String,Integer> CORE=Map.of(
        "create:brass_ingot",16, "create:precision_mechanism",4,
        "create:iron_sheet",16, "minecraft:redstone_block",2);

    /** Plan slot debits without mutating any stacks. Empty means reject the entire assembly. */
    static Map<Integer,Integer> coreCost(List<String> ids,List<Integer> counts,int held) {
        if (ids.size()!=counts.size() || held<0 || held>=ids.size()
                || !"minecraft:diamond".equals(ids.get(held)) || counts.get(held)<1) return Map.of();
        Map<String,Integer> remaining=new HashMap<>(CORE);
        Map<Integer,Integer> plan=new HashMap<>();
        plan.put(held,1);
        for (int slot=0;slot<ids.size();slot++) {
            String id=ids.get(slot);
            int needed=remaining.getOrDefault(id,0);
            int take=Math.min(needed,counts.get(slot));
            if (take<=0) continue;
            plan.put(slot,take);
            if (take==needed) remaining.remove(id);
            else remaining.put(id,needed-take);
        }
        return remaining.isEmpty()?Map.copyOf(plan):Map.of();
    }
}
