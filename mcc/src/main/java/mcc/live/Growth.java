package mcc.live;
import mcc.b.Cultivation;
import mcc.b.Cultivation.*;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.events.SpellHealEvent;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import java.util.Set;
import static mcc.live.Mcc.*;

public final class Growth {
    static final ResourceLocation source=ResourceLocation.fromNamespaceAndPath("mcc","cultivation");
    static void set(ServerPlayer p,Holder<Attribute> key,double amt,boolean mult){
        var a=p.getAttribute(key);if(a==null)return;
        var old=a.getModifier(source);
        if(old!=null&&old.amount()==amt)return;
        if(old!=null)a.removeModifier(source);
        if(amt!=0)a.addTransientModifier(new AttributeModifier(source,amt,mult?AttributeModifier.Operation.ADD_MULTIPLIED_BASE:AttributeModifier.Operation.ADD_VALUE));
    }
    static void stats(ServerPlayer p){
        var r=rank(p);
        set(p,Attributes.MAX_HEALTH,2*Math.floor(r/10),false);
        set(p,Attributes.KNOCKBACK_RESISTANCE,.001*r,false);
        set(p,Attributes.MOVEMENT_SPEED,.0005*r,true);
        set(p,AttributeRegistry.MAX_MANA,2*r,false);
        set(p,AttributeRegistry.SPELL_POWER,.003*r,false);
        set(p,AttributeRegistry.MANA_REGEN,.003*r,false);
    }
    static Cultivation load(CompoundTag d){
        var w=d.getCompound("window");
        return new Cultivation(new Track(d.getInt("xing"),d.getDouble("xpX")),new Track(d.getInt("ming"),d.getDouble("xpM")),
            d.getLong("lastXP"),!w.contains("t")?null:new Window(w.getLong("t"),w.getInt("x"),w.getInt("m"),w.getInt("a"),w.getInt("b"),w.getBoolean("mx"),w.getBoolean("mm")));
    }
    static boolean eligible(ServerPlayer p){
        return p!=null&&!(p instanceof FakePlayer)&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&ready(p);
    }
    static void activity(ServerPlayer p,Activity action){apply(p,action,0);}
    static void first(ServerPlayer p,String key,boolean boss){
        if(!eligible(p)||data(p).getBoolean(key))return;
        data(p).putBoolean(key,true);
        apply(p,null,boss?15:5);
        tell(p,boss?"§e首次击败首领 · 性、命经验各 +15":"§e首次完成挑战 · 性、命经验各 +5");
    }
    private static void apply(ServerPlayer p,Activity action,int first){
        if(!eligible(p))return;
        var d=data(p);var c=load(d);
        long now=Math.max(c.asOfSecond(),p.server.overworld().getGameTime()/20);
        var next=c.advance(now);
        if(action!=null){
            Match bonus=switch(action){
                case MELEE -> knows(p,"mcc:gf_00")||knows(p,"mcc:gf_19")||knows(p,"mcc:gf_26")?Match.MING:Match.NONE;
                case GATHER -> knows(p,"mcc:gf_17")||knows(p,"mcc:gf_19")?Match.MING:Match.NONE;
                case RANGED -> knows(p,"mcc:gf_41")?Match.XING:Match.NONE;
                case SPELL -> knows(p,"mcc:gf_58")||knows(p,"mcc:gf_67")?Match.XING:Match.NONE;
                case CARE -> knows(p,"mcc:gf_94")||knows(p,"mcc:gf_95")?Match.XING:Match.NONE;
                case CRAFT,MACHINE_WORK -> knows(p,"mcc:gf_53")?Match.XING:Match.NONE;
                default -> Match.NONE;
            };
            next=next.activity(now,action,bonus);
        }
        var x=next.xing().earn(first);var m=next.ming().earn(first);var w=next.window();
        d.putLong("lastXP",now);
        if(w==null)d.remove("window");
        else{
            var v=new CompoundTag();v.putLong("t",w.startSecond());v.putInt("x",w.startXing());v.putInt("m",w.startMing());v.putInt("a",w.maxXing());v.putInt("b",w.maxMing());v.putBoolean("mx",w.matchXing());v.putBoolean("mm",w.matchMing());d.put("window",v);
        }
        boolean changed=!x.equals(c.xing())||!m.equals(c.ming());
        if(changed){
            double r=mcc.b.CharacterRules.rank(x.level(),m.level());
            boolean up=r>rank(p);
            d.putInt("xing",x.level());d.putInt("ming",m.level());d.putDouble("xpX",x.remainder());d.putDouble("xpM",m.remainder());d.putDouble("rank",r);
            if(up){stats(p);tell(p,"§b性 "+x.level()+"   命 "+m.level()+"   修为 "+r);}
            sync(p);
        }
    }
    @SubscribeEvent public static void tick(PlayerTickEvent.Post e){
        if(e.getEntity() instanceof ServerPlayer p&&p.tickCount%20==0&&ready(p)){
            if(data(p).contains("window"))apply(p,null,0);
            if(p.tickCount%100==0||p.tickCount==20)stats(p);
            Mastery.refresh(p);
            if(eligible(p))GrowthLand.tick(p);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void gather(BlockDropsEvent e){
        if(!e.isCanceled())GrowthLand.harvest(e);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void build(BlockEvent.EntityPlaceEvent e){
        if(!e.isCanceled())GrowthLand.place(e);
    }
    @SubscribeEvent public static void craft(PlayerEvent.ItemCraftedEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&!e.getCrafting().isEmpty())
            activity(p,BuiltInRegistries.ITEM.getKey(e.getCrafting().getItem()).getNamespace().equals("create")
                    ?Activity.MACHINE_WORK:Activity.CRAFT);
    }
    @SubscribeEvent public static void forge(AnvilRepairEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&!e.getOutput().isEmpty()&&!e.getRight().isEmpty())
            activity(p,Activity.CRAFT);
    }
    @SubscribeEvent public static void enchant(PlayerEnchantItemEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&!e.getEnchantments().isEmpty()&&!e.getEnchantedItem().isEmpty())
            activity(p,Activity.CRAFT);
    }
    @SubscribeEvent public static void damage(LivingDamageEvent.Post e){GrowthFights.damage(e);}
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void block(LivingShieldBlockEvent e){
        if(!e.isCanceled())GrowthFights.block(e);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void boss(LivingDeathEvent e){
        if(!e.isCanceled())GrowthFights.death(e);
    }
    @SubscribeEvent public static void ironHeal(SpellHealEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&e.getHealAmount()>0)
            GrowthFights.prepareHeal(p,e.getTargetEntity());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void arsHeal(EffectResolveEvent.Pre e){
        if(!e.isCanceled())GrowthFights.ars(e);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void healed(LivingHealEvent e){
        if(!e.isCanceled()&&e.getAmount()>0)GrowthFights.healed(e.getEntity());
    }
    @SubscribeEvent public static void protect(MobEffectEvent.Added e){GrowthFights.protect(e);}
    @SubscribeEvent public static void endTick(ServerTickEvent.Post e){GrowthFights.finish(e.getServer());}
    /** Called only after an actual shield spend or an observed health increase. */
    public static void support(ServerPlayer caster,LivingEntity ally,float effective){
        GrowthFights.support(caster,ally,effective);
    }
    // Non-kill, personal milestones only. A boss death must never double as a 5-point challenge.
    private static final Set<String> CHALLENGES=Set.of("minecraft:adventure/adventuring_time",
            "minecraft:nether/explore_nether","minecraft:nether/all_potions","minecraft:husbandry/balanced_diet",
            "minecraft:end/find_end_city","minecraft:adventure/trim_with_all_exclusive_armor_patterns");
    @SubscribeEvent public static void challenge(AdvancementEvent.AdvancementEarnEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!eligible(p))return;
        String id=e.getAdvancement().id().toString();
        if(CHALLENGES.contains(id))first(p,"challenge_"+id,false);
    }
    @SubscribeEvent public static void realm(PlayerEvent.PlayerChangedDimensionEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!eligible(p)||e.getTo().equals(Level.OVERWORLD))return;
        String key="travel_"+e.getTo().location();
        if(data(p).getBoolean(key))return;
        activity(p,Activity.EXPLORE);
        first(p,key,false);
    }
}
