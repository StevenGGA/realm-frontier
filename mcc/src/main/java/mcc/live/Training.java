package mcc.live;

import java.util.BitSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import static mcc.live.Practice.*;

/** Server practice for a directly equipped book. No login, timer or client request can grant points. */
public final class Training {
    private Training() {}
    private static final String SAVE="dTraining";
    // Costs to leave each stage. Points in a book never pay for another book.
    private static final int[] COST={0,8,18,36,64};
    private static final int INTERVAL=20;
    private enum Action { SWORD, AXE, HEAVY, FIST, MELEE, GUARD, CLIMB, ARROW, BOLT, SPELL, WORK, CROP, BREW, CARE, TEAM }
    private enum Path {
        SWORD("剑击敌怪",Action.SWORD),
        STEP("疾跑跳上高处或近战伤敌",Action.CLIMB,Action.MELEE),
        AXE("斧击敌怪",Action.AXE),
        BODY("近战伤敌或举盾半秒内格挡敌怪",Action.MELEE,Action.GUARD),
        FIST("空手击中敌怪",Action.FIST),
        HEAVY("重器击中敌怪",Action.HEAVY),
        FIGHT("近战伤敌",Action.MELEE),
        BALANCE("近战、弓箭或法术伤敌",Action.MELEE,Action.ARROW,Action.SPELL),
        ARCHERY("弓箭或灵箭伤敌",Action.ARROW),
        HERBS("收成熟作物、酿药或施药救治",Action.CROP,Action.BREW,Action.CARE),
        BEAST("携伴伤敌或施药救治",Action.TEAM,Action.CARE),
        CRAFT("制工具、红石器件或弩箭伤敌",Action.WORK,Action.BOLT),
        SPELL("用法术书施法伤敌",Action.SPELL),
        BLADE("剑击或法术书施法伤敌",Action.SWORD,Action.SPELL),
        SPIRIT("携伴伤敌或法术书施法伤敌",Action.TEAM,Action.SPELL),
        HEAL("施药救治或酿药",Action.CARE,Action.BREW);
        final String hint;
        final int mask;
        Path(String hint,Action... actions) {
            this.hint=hint;
            int bits=0;
            for (Action a:actions) bits|=bit(a);
            mask=bits;
        }
    }
    private static int bit(Action a) {return 1<<a.ordinal();}
    private static Path path(int n) {
        return switch(n) {
            case 0,1,2,3,4,8,9,10,11,13,14,38,39,40 -> Path.SWORD;
            case 5,6,7,15,16 -> Path.STEP;
            case 17,18 -> Path.AXE;
            case 19,26,27,28,29,33,34 -> Path.BODY;
            case 20,21,22 -> Path.FIST;
            case 23,24,25,35,36 -> Path.HEAVY;
            case 12,30,31,32 -> Path.FIGHT;
            case 37 -> Path.BALANCE;
            case 41,42,43,44,45 -> Path.ARCHERY;
            case 46,47,48,49 -> Path.HERBS;
            case 50,51,52,88,89 -> Path.BEAST;
            case 53,54,55,56,57 -> Path.CRAFT;
            case 58,59,60,61,62,63,64,65,66,67,68,69,70,71,72,73,74,75,76,77,78,79,80,81,82,83,98,99 -> Path.SPELL;
            case 84,85 -> Path.BLADE;
            case 86,87,90,91,92,93 -> Path.SPIRIT;
            case 94,95,96,97 -> Path.HEAL;
            default -> throw new IllegalArgumentException("unknown practice "+n);
        };
    }

    // No strong player/entity references. Only transient flags live here, never earned points.
    private static final class State {
        long tick=-1, syncAt=-1, ironUntil=-1, arsUntil=-1;
        String ironSpell="";
        final BitSet learned=new BitSet(), advanced=new BitSet();
        void at(long now) {
            if (tick!=now) {tick=now;learned.clear();advanced.clear();}
        }
    }
    private static final Map<ServerPlayer,State> states=new WeakHashMap<>();
    private static State state(ServerPlayer p) {
        State s=states.computeIfAbsent(p,k->new State());
        s.at(now(p));
        return s;
    }
    static void clear(ServerPlayer p) {states.remove(p);}
    static void learned(ServerPlayer p,int n) {state(p).learned.set(n);}
    static void tick(ServerPlayer p) {
        State s=states.get(p);
        if (s!=null && s.syncAt>=0 && now(p)>=s.syncAt) {
            s.syncAt=-1;
            Mcc.sync(p);
        }
    }
    private static int index(String id) {
        if (id.length()!=9 || !id.startsWith("mcc:gf_") || !BOOKS.containsKey(id)) return -1;
        return 10*(id.charAt(7)-'0')+id.charAt(8)-'0';
    }
    private static boolean equipped(ServerPlayer p,int n) {
        if (n<0 || n>=100 || !eligible(p)) return false;
        String id=gf(n);
        if (!Mcc.knows(p,id) || !active(p,n)) return false;
        var d=Mcc.data(p);
        String first=d.getString("book1");
        return id.equals(first) || (YY.equals(Mcc.origin(p)) && id.equals(d.getString("book2"))
                && !root(first).equals(root(id)));
    }
    private static int proof(ServerPlayer p,int n) {
        int v=Mcc.data(p).getCompound("dStudies").getInt("stage"+n);
        return v>=2 && v<=5?v:0;
    }

    /** Pure view. Can be called for every catalog row, even before a player learns a book. */
    public static String progress(ServerPlayer p,int n) {
        if (n<0 || n>=100 || !BOOKS.containsKey(gf(n))) return "";
        if (!permitted(p,gf(n))) return "命格禁修";
        int r=level(p,n);
        if (r>=5) return "圆满 · 已修至第五境";
        if (r<1) return (Folios.earned(p,n)?Mcc.data(p).getCompound("folios").getInt("serial"+n)>0?"先右击研读并装备，再":"先领书研读并装备，再":"先完成试炼、研读并装备，再")+path(n).hint;
        int xp=Mcc.data(p).getCompound(SAVE).getInt(key(gf(n)));
        int saved=proof(p,n);
        String trial=saved>r?" · 潜行实修可追认至"+DStudy.REALMS.get(saved):"";
        return (!eligible(p)?"生存模式实修 ":equipped(p,n)?"实修 ":"直接装备后实修 ")+xp+"/"+COST[r]+" → "+DStudy.REALMS.get(r+1)
                +" · "+path(n).hint+trial;
    }
    static void status(ServerPlayer p) {
        for (String slot:new String[]{"book1","book2"}) {
            int n=index(Mcc.data(p).getString(slot));
            if (equipped(p,n)) Mcc.tell(p,name(gf(n))+" · "+progress(p,n));
        }
    }

    // Special trials can still jump multiple ranks. A proof earned before learning, off-slot or
    // in the acquisition event is banked, not applied until the player actually trains the book.
    static void promote(ServerPlayer p,int n,int dest) {
        if (dest<2 || dest>5 || Mcc.casting() || !equipped(p,n) || level(p,n)>=dest) return;
        State s=state(p);
        if (s.learned.get(n)) return;
        var d=Mcc.data(p);
        d.putInt(key(gf(n)),dest);
        System.out.println("[MCC] folio trained "+p.getScoreboardName()+" "+gf(n)+" realm="+dest);
        d.getCompound(SAVE).remove(key(gf(n)));
        s.advanced.set(n);
        s.syncAt=now(p); // send the final value once, even when a hit qualifies for several trials
        refresh(p);
        Mcc.tell(p,"修习「"+name(gf(n))+"」· "+DStudy.REALMS.get(dest));
    }
    private static void credit(ServerPlayer p,int mask,int points) {
        if (mask==0 || points<=0 || Mcc.casting() || !eligible(p)) return;
        CompoundTag d=Mcc.data(p);
        int slots=YY.equals(Mcc.origin(p))?2:1;
        for (int slot=1;slot<=slots;slot++) {
            int n=index(d.getString(slot==1?"book1":"book2"));
            if (n<0 || (path(n).mask & mask)==0 || !equipped(p,n)) continue;
            int r=level(p,n);
            if (r<1 || r>=5) continue;
            State s=state(p);
            if (s.learned.get(n) || s.advanced.get(n)) continue;
            if (!d.contains(SAVE,10)) d.put(SAVE,new CompoundTag());
            var store=d.getCompound(SAVE);
            long t=now(p);
            String k=key(gf(n)), next="next"+n;
            if (store.getLong(next)>t) continue;
            store.putLong(next,t+INTERVAL);
            if (p.isShiftKeyDown() && proof(p,n)>r) {
                promote(p,n,proof(p,n));
                continue;
            }
            int xp=Math.clamp(store.getInt(k),0,COST[r]-1)+points;
            if (xp>=COST[r]) promote(p,n,r+1);
            else {
                store.putInt(k,xp);
                if (s.syncAt<0) s.syncAt=t+100;
            }
        }
    }

    // An offensive spell needs both a recent manual cast and a real hostile hit.
    // Spend the matching ticket once, so lingering fields cannot train unattended.
    static void cast(ServerPlayer p,String ironSpell) {
        State s=state(p);
        if (ironSpell!=null) {s.ironSpell=ironSpell;s.ironUntil=now(p)+120;}
        else s.arsUntil=now(p)+120;
    }
    private static boolean spell(ServerPlayer p,DamageSource src) {
        State s=states.get(p);
        if (s==null) return false;
        if (src instanceof SpellDamageSource hit && now(p)<=s.ironUntil && hit.spell()!=null
                && s.ironSpell.equals(hit.spell().getSpellId())) {
            s.ironUntil=-1;return true;
        }
        if (src instanceof com.hollingsworth.arsnouveau.api.util.DamageUtil.SpellDamageSource && now(p)<=s.arsUntil) {
            s.arsUntil=-1;return true;
        }
        return false;
    }
    private static boolean wantsTeam(ServerPlayer p) {
        var d=Mcc.data(p);
        int first=index(d.getString("book1")),second=index(d.getString("book2"));
        return (first>=0 && (path(first).mask & bit(Action.TEAM))!=0)
                || (second>=0 && (path(second).mask & bit(Action.TEAM))!=0);
    }
    static void hit(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (Mcc.casting() || src.getEntity()!=p || !DStudy.enemy(p,v)) return;
        int mask=0;
        var w=p.getMainHandItem();
        if (DStudy.bladeHit(p,src)) {
            mask|=bit(Action.MELEE);
            if (sword(w)) mask|=bit(Action.SWORD);
            if (w.is(ItemTags.AXES)) mask|=bit(Action.AXE);
            if (DMartial.heavy(w)) mask|=bit(Action.HEAVY);
            if (w.isEmpty()) mask|=bit(Action.FIST);
        }
        var direct=src.getDirectEntity();
        if (direct instanceof AbstractArrow a && a.getOwner()==p && a.getWeaponItem()!=null) {
            if (Launchers.bow(a.getWeaponItem())) mask|=bit(Action.ARROW);
            if (Launchers.crossbow(a.getWeaponItem())) mask|=bit(Action.BOLT);
        }
        if (direct instanceof io.redspace.ironsspellbooks.entity.spells.magic_missile.MagicMissileProjectile bolt
                && bolt.getOwner()==p && bolt.getPersistentData().getBoolean("mccSoulBolt")) {
            if (TJ.equals(Mcc.origin(p)) && DCrafts.shop(p).drawn.containsKey(bolt.getUUID())) mask|=bit(Action.ARROW);
        } else if (!TY.equals(Mcc.origin(p)) && spell(p,src)) mask|=bit(Action.SPELL);
        if (mask==0) return;
        if (wantsTeam(p) && !p.level().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(16),
                a->a.isAlive() && a.distanceToSqr(p)<=256 &&
                ((a instanceof TamableAnimal pet && pet.isTame() && p.getUUID().equals(pet.getOwnerUUID()))
                || (a instanceof IMagicSummon summon && summon.getSummoner()==p && !TY.equals(Mcc.origin(p))))).isEmpty())
            mask|=bit(Action.TEAM);
        credit(p,mask,DStudy.boss(v)?3:DStudy.strong(v)?2:1);
    }
    static void guard(ServerPlayer p,LivingEntity foe) {
        if (p.isUsingItem() && p.getTicksUsingItem()<=10 && DStudy.enemy(p,foe))
            credit(p,bit(Action.GUARD),1);
    }
    static void climb(ServerPlayer p) {credit(p,bit(Action.CLIMB),1);}
    static void craft(ServerPlayer p,ItemStack s) {
        if (tool(s) || sword(s) || DMartial.heavy(s) || Launchers.crossbow(s)
                || s.is(Items.REDSTONE_TORCH) || s.is(Items.REPEATER) || s.is(Items.COMPARATOR)
                || s.is(Items.PISTON) || s.is(Items.DISPENSER) || s.is(Items.OBSERVER)
                || s.is(Items.DROPPER) || s.is(Items.REDSTONE_LAMP)) credit(p,bit(Action.WORK),1);
    }
    static void harvest(ServerPlayer p,BlockDropsEvent e) {
        if (e.isCanceled() || e.getDrops().isEmpty()) return;
        var b=e.getState();
        if ((b.getBlock() instanceof CropBlock c && c.isMaxAge(b))
                || (b.getBlock() instanceof NetherWartBlock && b.getValue(NetherWartBlock.AGE)==NetherWartBlock.MAX_AGE))
            credit(p,bit(Action.CROP),1);
    }
    static void brewed(ServerPlayer p) {credit(p,bit(Action.BREW),2);}
    static long ailments(LivingEntity ally) {
        return ally.getActiveEffects().stream().filter(e->e.getEffect().value().getCategory()
                ==net.minecraft.world.effect.MobEffectCategory.HARMFUL).count();
    }
    static void treated(ServerPlayer p) {credit(p,bit(Action.CARE),2);}
}
