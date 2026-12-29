package mcc.live;

import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import top.theillusivec4.curios.api.CuriosApi;

import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.*;
import static mcc.live.RelicRules.*;

public final class Expedition {
    private Expedition(){}
    private static String id(ItemStack stack){return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();}
    private static void take(Kit kit, ItemStack stack, String slot){
        if(stack==null||stack.isEmpty())return;
        if(stack.getItem() instanceof IModifiable && (!ToolStack.isInitialized(stack)||ToolStack.copyFrom(stack).isBroken()))return;
        kit.add(id(stack),slot);
    }
    private static Worn worn(Player p,ItemStack missile) {
        Kit k=new Kit();
        var main=p.getMainHandItem();
        take(k,main,"main");
        var off=p.getOffhandItem();
        if(missile==null || !isAmmo(off))take(k,off,"off");
        for(var s:p.getArmorSlots())take(k,s,"wear");
        CuriosApi.getCuriosInventory(p).ifPresent(c->{
            var equipped=c.getEquippedCurios();
            for(int i=0;i<equipped.getSlots();i++)take(k,equipped.getStackInSlot(i),"wear");
        });
        if(missile!=null)take(k,missile,"ammo");
        else if(Launchers.ranged(main) && !isAmmo(off)){
            var selected=p.getProjectile(main);
            // The vanilla creative fallback produces an arrow even with an empty inventory.
            if(!p.getAbilities().instabuild || p.getInventory().contains(selected))take(k,selected,"ammo");
        }
        return k.resolve();
    }
    private static boolean isAmmo(ItemStack s){
        Item a=s.isEmpty()?null:DATA.items().get(id(s));
        return a!=null&&a.slot().equals("ammo");
    }
    private static boolean active(ServerPlayer p){
        return p.isAlive()&&!p.isSpectator()&&!(p instanceof FakePlayer)&&Mcc.ready(p);
    }
    private static final Worn EMPTY=new Kit().resolve();
    // Only server-thread accesses. No strong player/world references in either value.
    private static final Map<ServerPlayer,Worn> last=new WeakHashMap<>();
    private static final Map<Projectile,Worn> released=new WeakHashMap<>();
    private record Stat(String key,Holder<Attribute> type,double factor,AttributeModifier.Operation op,ResourceLocation id){
        Stat(String key, Holder<Attribute> type,double factor,boolean base){
            this(key,type,factor,base?AttributeModifier.Operation.ADD_MULTIPLIED_BASE:AttributeModifier.Operation.ADD_VALUE,
                    ResourceLocation.parse("mcc:gear/"+key));
        }
        Stat(String key, Holder<Attribute> type){this(key,type,.01,false);}
        void apply(ServerPlayer p,Worn w){
            var a=p.getAttribute(type);
            if(a==null)return;
            double value=w.v(key)*factor;
            var old=a.getModifier(id);
            if(value==0){if(old!=null)a.removeModifier(id);}
            else if(old==null||Double.compare(old.amount(),value)!=0)
                a.addOrUpdateTransientModifier(new AttributeModifier(id,value,op));
        }
    }
    private static final class Stats {
        static final List<Stat> ALL=List.of(
            new Stat("armour",Attributes.ARMOR,1,false),new Stat("tough",Attributes.ARMOR_TOUGHNESS,1,false),
            new Stat("hp",Attributes.MAX_HEALTH,1,false),new Stat("mana",MAX_MANA,1,false),
            new Stat("speed",Attributes.MOVEMENT_SPEED,.01,true),new Stat("haste",Attributes.ATTACK_SPEED,.01,true),
            new Stat("knock",Attributes.KNOCKBACK_RESISTANCE),new Stat("dig",Attributes.BLOCK_BREAK_SPEED,.01,true),
            new Stat("luck",Attributes.LUCK,1,false),new Stat("spell",SPELL_POWER),new Stat("ice",ICE_SPELL_POWER),
            new Stat("firepower",FIRE_SPELL_POWER),new Stat("storm",LIGHTNING_SPELL_POWER),new Stat("holy",HOLY_SPELL_POWER),
            new Stat("blood",BLOOD_SPELL_POWER),new Stat("nature",NATURE_SPELL_POWER),new Stat("ender",ENDER_SPELL_POWER),
            new Stat("evoke",EVOCATION_SPELL_POWER),new Stat("summon",SUMMON_DAMAGE),new Stat("regenmana",MANA_REGEN),
            new Stat("cast",CAST_TIME_REDUCTION));
    }
    static Worn refresh(ServerPlayer p){
        // Better Combat temporarily aliases a single offhand stack into BOTH
        // slots while resolving a hit. Do not treat that as a kit change.
        // Distinct copies of the same weapon still take the normal path.
        ItemStack hand=p.getMainHandItem();
        if(!hand.isEmpty() && hand==p.getOffhandItem() && active(p))
            return last.getOrDefault(p,EMPTY);
        Worn now=active(p)?worn(p,null):EMPTY;
        Worn before=last.put(p,now);
        if(!now.equals(before)){
            for(Stat s:Stats.ALL)s.apply(p,now);
            if(p.getHealth()>p.getMaxHealth())p.setHealth(p.getMaxHealth());
        }
        return now;
    }
    @SubscribeEvent public static void equip(LivingEquipmentChangeEvent e){
        if(e.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer))refresh(p);
    }
    @SubscribeEvent public static void tick(PlayerTickEvent.Post e){
        // Curios, broken tools, ammunition and command-side swaps do not all emit equipment changes.
        if(e.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer) && p.tickCount%5==0)refresh(p);
    }
    @SubscribeEvent public static void projectile(EntityJoinLevelEvent e){
        if(e.getLevel().isClientSide() || e.loadedFromDisk() || Mcc.casting()
            || !(e.getEntity() instanceof Projectile q) || !(q.getOwner() instanceof ServerPlayer p) || !active(p))return;
        released.put(q,worn(p,q instanceof AbstractArrow arrow?arrow.getPickupItemStackOrigin():null));
    }
    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void damage(LivingDamageEvent.Pre event){
        if(event.getNewDamage()<=0 || Mcc.casting())return;
        var victim=event.getEntity();
        var source=event.getSource();
        if(victim instanceof ServerPlayer p && active(p) && source.getEntity() instanceof LivingEntity m && Arts.hostile(p,m)){
            event.setNewDamage((float)(event.getNewDamage()*(1-refresh(p).v("ward")*.01)));
        } else if(source.getEntity() instanceof ServerPlayer p && active(p) && Arts.hostile(p,victim)){
            Worn w;
            boolean ranged=source.getDirectEntity() instanceof Projectile;
            if(ranged){
                w=released.get((Projectile)source.getDirectEntity());
                if(w==null)return;
            }else if(source.getDirectEntity()==p && source.is(DamageTypes.PLAYER_ATTACK))w=refresh(p);
            else return;
            double gain=w.attack(ranged,victim.getHealth()/Math.max(1F,victim.getMaxHealth()),
                victim.getArmorValue()>0,victim.isOnFire(),victim.isInWaterOrRain(),
                p.getHealth()<p.getMaxHealth()*.5f,p.distanceToSqr(victim)>64);
            if(gain>0)event.setNewDamage((float)(event.getNewDamage()*(1+gain)));
        }
    }
    private static final List<String> PROCS=List.of("crit","break","guard","resist","rush","swift","regen","echo","fire","frost","shock","leech");
    static void arts(ServerPlayer p,ArtBuild b){
        Worn w=refresh(p);
        String label="装备与套装";
        double specific=w.v(b.art<10?"art0"+b.art:"art"+b.art);
        if(b.art==12)b.support(label,(w.v("heal")+specific)*.01);
        else b.add(label,(w.v("power")+specific)*.01);
        b.cool(label,w.v("cool")*.01);
        for(String key:PROCS){
            int level=(int)w.v(key);
            if(level==0)continue;
            if(b.art==12&&!Set.of("resist","swift","rush","regen").contains(key))continue;
            if(!b.magic && Set.of("fire","frost","shock","leech").contains(key))continue;
            b.effect(label,switch(key){case "rush"->"haste";case "swift"->"speed";default->key;},level);
        }
    }
    @SubscribeEvent public static void tooltip(ItemTooltipEvent e){
        Player p=e.getEntity();
        if(p==null||!p.level().isClientSide()||e.getItemStack().isEmpty())return;
        Item i=DATA.items().get(id(e.getItemStack()));
        if(i==null)return;
        var lines=e.getToolTip();
        lines.add(Component.literal("§6"+i.name()+"  §8"+DATA.slots().get(i.slot())));
        lines.add(Component.literal("§b"+i.text()));
        if(i.set()!=null){
            var f=DATA.sets().get(i.set());
            int n=worn(p,null).counts().getOrDefault(i.set(),0);
            lines.add(Component.literal("§e"+f.name()+"  §7已装备 "+n+" 件"));
            for(Tier t:f.tiers())lines.add(Component.literal((n>=t.n()?"§a":"§8")+t.n()+" 件  "+t.text()));
        }
        if(!i.route().isBlank())lines.add(Component.literal("§7额外寻获  "+i.route()));
    }
    static List<String> rows(ServerPlayer p){
        Worn w=refresh(p);
        List<String> rows=new ArrayList<>();
        rows.add("远征装备  "+w.pieces().size()+" 件   同物品只计一次，各档累加");
        w.counts().forEach((k,n)->{
            var f=DATA.sets().get(k);
            for(Tier t:f.tiers())rows.add((n>=t.n()?"已启用 ":"未达成 ")+f.name()+"  "+t.n()+" 件  "+t.text());
        });
        for(String key:w.pieces()){
            Item i=DATA.items().get(key);
            rows.add(i.label()+"  "+i.name()+"  "+i.text());
        }
        return rows;
    }
    static void status(ServerPlayer p){
        for(String row:rows(p))Mcc.tell(p,(row.startsWith("未达成")?"§7":row.startsWith("已启用")?"§a":"§e")+row);
    }
}
