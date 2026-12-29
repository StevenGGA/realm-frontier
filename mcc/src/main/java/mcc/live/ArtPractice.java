package mcc.live;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import static mcc.live.Practice.*;

/** Read-only cast snapshot. Never spends a trial resource, awards practice or alters slots. */
final class ArtPractice {
    private ArtPractice() {}

    // One contribution per lineage, including when a lower core is carried by its upgrade.
    private static int top(ServerPlayer p, int first, int last) {
        for (int i=last; i>=first; --i) if (active(p,i)) return i;
        return -1;
    }
    private static String book(int i) { return name(gf(i)); }
    private static String relic(int i) { return name(legacy(i)); }
    private static double strength(ServerPlayer p,int i,double base) {
        return base + .01 * Math.clamp(level(p,i)-1,0,4);
    }
    private static void power(ServerPlayer p,ArtBuild b,int first,int last,double base) {
        int i=top(p,first,last);
        if (i>=0) b.add(book(i),strength(p,i,base) + .01*(i-first));
    }
    private static void infuse(ServerPlayer p,ArtBuild b,int first,int last,String key) {
        int i=top(p,first,last);
        if (i>=0) b.effect(book(i),key,Math.min(3,1+(i-first)+(level(p,i)>=4?1:0)));
    }

    static void apply(ServerPlayer p,int n,boolean magic,ArtBuild b) {
        var hand=p.getMainHandItem();
        boolean wounded=p.getHealth()<.5f*p.getMaxHealth();
        if (n==1 || n==3 || n==6) {
            power(p,b,38,40,.04);
            infuse(p,b,10,11,"break");
            if (hand.is(Items.WOODEN_SWORD) || hand.is(Items.STONE_SWORD)) power(p,b,13,14,.08);
        }
        if (!magic && wounded) {
            int i=top(p,30,32);
            if (i>=0) {
                b.add(book(i),strength(p,i,.08));
                if (i>=31) b.effect(book(i),"leech",1);
            }
        }
        switch(n) {
            case 1 -> {
                if (active(p,9)) b.effect(book(9),"crit",level(p,9)>=4?2:1);
                if (active(p,0)) b.cool(book(0),.03);
            }
            case 2 -> {
                power(p,b,23,25,.06);
                if (hand.isEmpty()) infuse(p,b,20,22,"break");
                if (active(p,19)) b.buff(book(19),"resist",1);
            }
            case 3 -> {
                power(p,b,1,4,.04);
                if (active(p,0)) b.buff(book(0),"haste",1);
                if (active(p,4)) b.effect(book(4),"echo",1);
            }
            case 4 -> {
                power(p,b,41,45,.04);
                if (active(p,42)) b.effect(book(42),"crit",1);
                if (Launchers.crossbow(hand) && active(p,54)) b.cool(book(54),.05);
            }
            case 5 -> {
                power(p,b,54,57,.06);
                if (active(p,55)) b.cool(book(55),.04);
            }
            case 6 -> {
                power(p,b,84,85,.06);
                if (active(p,85)) b.effect(book(85),"echo",1);
            }
            case 7 -> {
                power(p,b,75,77,.04);
                if (active(p,80)) b.buff(book(80),"speed",1);
            }
            case 8 -> power(p,b,71,74,.04);
            case 9 -> {
                power(p,b,86,86,.06);
                power(p,b,88,89,.05);
                var state=Arts.states.get(p);
                if (active(p,91) && state!=null && state.souls>0) b.effect(book(91),"echo",1);
            }
            case 10 -> {
                power(p,b,79,79,.06);
                int i=top(p,80,83);
                if (i>=0) b.cool(book(i),.04+.01*(i-80));
            }
            case 11 -> {
                power(p,b,66,66,.08);
                if (active(p,15)) b.buff(book(15),"speed",1);
            }
            case 12 -> {
                int i=top(p,95,97);
                if (i>=0) b.support(book(i),strength(p,i,.08)+.02*(i-95));
                if (active(p,94)) b.support(book(94),.10);
                if (active(p,93) && Mcc.population(p)>0) b.support(book(93),.12);
            }
        }
        if ((n==2 || n==5) && active(p,28)) b.buff(book(28),"resist",1);
        if (n==9 || n==12) {
            if (active(p,90)) b.cool(book(90),.04);
            if (active(p,52)) b.buff(book(52),"haste",1);
        }
        // Elemental practice also carries into spell-driven bows and artillery.
        // Physical variants and the healing ward are not sources of elemental procs.
        if (magic && n!=12) {
            infuse(p,b,67,70,"fire");
            infuse(p,b,71,74,"frost");
            infuse(p,b,75,77,"shock");
            if (active(p,99)) b.effect(book(99),"leech",1);
            else if (active(p,98) && DMagic.mana(p).getMana()<DMagic.max(p)*.25) b.effect(book(98),"leech",1);
            if (active(p,63) && DMagic.max(p)>0 && DMagic.mana(p).getMana()>=DMagic.max(p)*.75)
                b.add(book(63),strength(p,63,.05));
        }
        if (magic && active(p,58)) b.cool(book(58),.04);

        // Practice.worn verifies ownership, origin compatibility, and the second slot.
        if (n==2 && !p.onGround() && worn(p,1)) b.add(relic(1),.10);
        if ((n==10 || n==11) && worn(p,2)) b.add(relic(2),.08);
        if ((n==1 || n==3 || n==4 || n==5 || n==6) && worn(p,3)) b.effect(relic(3),"fire",1);
        if ((n==3 || n==5 || n==6) && worn(p,4)) b.effect(relic(4),"echo",1);
        if (n!=12 && wounded && worn(p,5)) b.effect(relic(5),"leech",1);
        if (n==12 && worn(p,6)) b.buff(relic(6),"regen",1);
        if ((n==7 || n==10 || n==11) && worn(p,7)) b.buff(relic(7),"speed",1);
        if (n<=6 && worn(p,8) && DLegacy.made(p,hand)) b.add(relic(8),.07);
        if ((n==1 || n==2 || n==5) && worn(p,9)) b.buff(relic(9),"resist",1);
        if (n==12 && worn(p,10) && Mcc.population(p)>0) b.support(relic(10),.10);
        if (n==12 && worn(p,11)) b.cool(relic(11),.05);
        if (n==12 && worn(p,12) && p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION))
            b.support(relic(12),.08);
    }
}
