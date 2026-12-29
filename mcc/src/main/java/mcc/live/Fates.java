package mcc.live;

import com.hollingsworth.arsnouveau.api.entity.ISummon;
import com.hollingsworth.arsnouveau.api.event.SummonEvent;
import com.hollingsworth.arsnouveau.api.event.ManaRegenCalcEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.event.SpellResolveEvent;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.events.SetSummonOwnerEvent;
import io.redspace.ironsspellbooks.api.events.SpellDamageEvent;
import io.redspace.ironsspellbooks.capabilities.magic.SummonManager;
import io.redspace.ironsspellbooks.entity.mobs.SummonedVex;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.entity.spells.magic_missile.MagicMissileProjectile;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.*;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;
import static mcc.live.Mcc.*;

/** All authoritative effects run on the logical server. World time survives clone and relog. */
public final class Fates {
    private static final String BODY="mcc:origin_01", SEA="mcc:origin_02", STAR="mcc:origin_03",
        LIGHT="mcc:origin_04", MIND="mcc:origin_05", ECHO="mcc:origin_06",
        FIRE="mcc:origin_07", SOUL="mcc:origin_10";
    // Trial tuning for the open coefficients in sections 5.2–5.4.
    private static final int LIFE_COST=10, STAR_MANA=15, COMBAT=240, BURN=120;
    private static final ResourceLocation TRAIT=ResourceLocation.fromNamespaceAndPath("mcc","fate");
    private static long now(ServerPlayer p) {return p.level().getGameTime();}
    private static void hint(ServerPlayer p,String s) {p.displayClientMessage(Component.literal(s),true);}
    private static MagicData magic(ServerPlayer p) {return MagicData.getPlayerMagicData(p);}
    private static float cap(ServerPlayer p) {return (float)p.getAttributeValue(MAX_MANA);}
    private static float mana(ServerPlayer p) {return magic(p).getMana();}
    static boolean busy(ServerPlayer p) {
        var d=data(p);
        var actions=Arts.states.get(p);
        return p.isUsingItem() || magic(p).isCasting() || d.getLong("fateFight")>now(p)
                || (actions!=null && !actions.after.isEmpty())
                || (FIRE.equals(origin(p)) && burning(d))
                || (SOUL.equals(origin(p)) && (d.getBoolean("soulSpent") || mana(p)<=0));
    }

    /** Change only the active fate. Learned entries, item receipts and cooldowns survive. */
    static void reselect(ServerPlayer p,String next) {
        var d=data(p);
        String old=origin(p);
        float health=Math.min(1F,p.getHealth()/Math.max(1F,p.getMaxHealth()));
        float reserve=mana(p);
        if (SOUL.equals(old)) {
            health=Math.min(health,mana(p)/Math.max(1F,cap(p)));
            // Never convert projected soul life into free conventional mana.
            reserve=Math.min(reserve,d.getFloat("preSoulMana"));
            d.remove("preSoulMana");
        }
        if (ECHO.equals(old) && d.hasUUID(BOND)) {
            for (var level:p.serverLevel().getServer().getAllLevels()) {
                if (level.getEntity(d.getUUID(BOND)) instanceof LivingEntity v && owner(v)==p) {
                    mod(v,Attributes.ATTACK_DAMAGE,0,ADD_VALUE);
                    mod(v,Attributes.MAX_HEALTH,0,ADD_VALUE);
                    v.getPersistentData().remove(MASTER);
                    if (v.getHealth()>v.getMaxHealth()) v.setHealth(v.getMaxHealth());
                    break;
                }
            }
        }
        for (var type:List.of(Attributes.MAX_HEALTH,Attributes.ATTACK_SPEED,Attributes.ARMOR,
                Attributes.KNOCKBACK_RESISTANCE,MAX_MANA,SPELL_POWER,CAST_TIME_REDUCTION))
            mod(p,type,0,ADD_VALUE);
        for (String key:List.of("soulBorn","soulSpent","soulWarn","soulWarnEnd","soulArmed","soulConsent","soulWard",
                "fireUntil","firePower","fireBuff","fireStartHp","fireHp","fireTick","fireKills","lightUntil",
                "infuse","infuseAt","infusionSpell","embersEnd","embersX","embersY","embersZ","embersLevel",
                "stars","starlight","thoughts","lastThought","echoes",BOND,"bondSeen")) d.remove(key);
        d.putString("origin",next);
        Reselection.reconcileSlots(p);
        Growth.stats(p);
        Practice.refresh(p);
        Mastery.refresh(p);
        if (BODY.equals(next)) body(p);
        if (SEA.equals(next)) mod(p,MAX_MANA,.5,ADD_MULTIPLIED_TOTAL);
        p.setHealth(health*p.getMaxHealth());
        if (SOUL.equals(next)) {
            d.putFloat("preSoulMana",reserve);
            soul(p,d);
            d.putFloat("soulWard",0);
        } else if (!BODY.equals(next)) mana(p,reserve);
    }
    private static void mana(ServerPlayer p,float v) {
        MagicData m=magic(p);
        float next=Math.clamp(v,0f,cap(p));
        if(m.getMana()==next)return;
        m.setMana(next);
        PacketDistributor.sendToPlayer(p,new SyncManaPacket(m));
    }
    private static void mod(LivingEntity p,Holder<Attribute> type,double value,AttributeModifier.Operation op) {
        AttributeInstance a=p.getAttribute(type);
        if(a==null||!Double.isFinite(value))return;
        AttributeModifier old=a.getModifier(TRAIT);
        if(value==0) {if(old!=null)a.removeModifier(TRAIT);return;}
        if(old==null||old.amount()!=value||old.operation()!=op)
            a.addOrUpdateTransientModifier(new AttributeModifier(TRAIT,value,op));
    }
    private static double extra(ServerPlayer p,Holder<Attribute> type) {
        return Math.max(0,p.getAttributeValue(type)-type.value().getDefaultValue());
    }
    public static double martialCdr(ServerPlayer p) {
        return BODY.equals(origin(p))?Math.min(.25,extra(p,COOLDOWN_REDUCTION)*.5):0;
    }
    public static void status(ServerPlayer p) {
        CompoundTag d=data(p);
        String line=switch(origin(p)) {
            case BODY -> String.format(Locale.ROOT,"天厌 · 禁法，法力 0，转化生命 +%.1f、物伤 +%.1f%%、治疗 +%.1f%%、攻速 +%.1f%%、武道冷却 -%.1f%%",
                cap(p)*.02,extra(p,SPELL_POWER)*50,Math.min(100,extra(p,MANA_REGEN)*50),
                Math.min(120,extra(p,CAST_TIME_REDUCTION)*50),martialCdr(p)*100);
            case SEA -> "沧溟 · 法力上限 +50%。潜行施放火球、飞弹、冰锥、火焰箭或治疗可灌注，副手持物灌一阶，空手按余量灌至三阶";
            case STAR -> "星之子 · 星辉 "+d.getInt("stars")+"/7，每颗 "+STAR_MANA+" 法力";
            case LIGHT -> "烛照 · 完美窗口延长 3 刻，提前满弓、精准格挡反击并加速下次施术";
            case MIND -> "一念千机 · 轮换飞弹、冰锥、火焰箭，消耗法力追加小术。心念 "+
                (d.getString("thoughts").isBlank()?"无":d.getString("thoughts").replace("irons_spellbooks:magic_missile","飞弹")
                .replace("irons_spellbooks:icicle","冰锥").replace("irons_spellbooks:firebolt","火焰箭").replace(",","、"));
            case ECHO -> "永恒回响 · 待唤醒 "+d.getInt("echoes")+"/3。潜行空手右击自己的召唤物绑定本命，击伤敌人唤醒灵体";
            case FIRE -> "黄泉借火 · "+(burning(d)?"借命中":d.getLong("fireUsedUntil")>now(p)?"本场机会已用":"可借命 6 秒");
            case "mcc:origin_08" -> "凡骨 · 可装备两种不同传承";
            case "mcc:origin_09" -> "阴阳两仪 · 双功法与双奥义";
            case SOUL -> "天眷 · 灵命 "+(int)mana(p)+"/"+(int)cap(p)+"，灵盾 "+(int)d.getFloat("soulWard")+
                "。每点伤害消耗 "+LIFE_COST+" 法力。攻击施术，潜行右击剑发剑气，弓可无箭施放，持盾格挡耗蓝";
            default -> "尚未选择命格";
        };
        tell(p,line);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void change(ChangeManaEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        if(BODY.equals(origin(p)))e.setNewMana(0);
        else if(SOUL.equals(origin(p))&&data(p).getBoolean("soulBorn")&&e.getOldMana()>0&&e.getNewMana()<=0)
            data(p).putBoolean("soulSpent",true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void before(SpellPreCastEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        if(BODY.equals(origin(p))) {
            e.setCanceled(true);hint(p,"天厌 · 无法施法");
        } else if(SOUL.equals(origin(p))&&e.getCastSource().consumesMana()
                &&!magic(p).getPlayerRecasts().hasRecastForSpell(e.getSpellId())
                &&mana(p)<SpellRegistry.getSpell(e.getSpellId()).getManaCost(e.getSpellLevel())+1) {
            if(confirmBurn(p,e.getSpellId()))data(p).putString("soulArmed",e.getSpellId());
            else e.setCanceled(true);
        } else if(SOUL.equals(origin(p)))data(p).remove("soulArmed");
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void arsCast(SpellCastEvent e) {
        if(e.getEntity() instanceof ServerPlayer p && BODY.equals(origin(p))) {
            e.setCanceled(true);hint(p,"天厌 · 无法施法");
        } else if(e.getEntity() instanceof ServerPlayer p&&SOUL.equals(origin(p))&&e.context!=null
                &&e.context.getUnwrappedCaster()==p&&!p.isCreative()) {
            int cost=new com.hollingsworth.arsnouveau.api.spell.SpellResolver(e.context).getResolveCost();
            if(cost>0&&mana(p)<cost+1) {
                e.setCanceled(true);hint(p,"天眷 · 魔艺施术需保留最后 1 点法力");
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void arsResolve(SpellResolveEvent.Pre e) {
        if(e.shooter instanceof ServerPlayer p && BODY.equals(origin(p)))e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void arsRegen(ManaRegenCalcEvent e) {
        if(e.getEntity() instanceof ServerPlayer p && BODY.equals(origin(p)))e.setRegen(0);
    }
    private static void body(ServerPlayer p) {
        // Do not zero MAX_MANA itself. It is the one source of base + rank + gear capacity.
        if(magic(p).isCasting())io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(p);
        mana(p,0);
        var ars=CapabilityRegistry.getMana(p);
        if(ars!=null&&ars.getCurrentMana()!=0)ars.setMana(0);
        mod(p,Attributes.MAX_HEALTH,cap(p)*.02,ADD_VALUE);
        mod(p,Attributes.ATTACK_SPEED,Math.min(1.2,extra(p,CAST_TIME_REDUCTION)*.5),ADD_MULTIPLIED_TOTAL);
    }
    private static void soul(ServerPlayer p,CompoundTag d) {
        if(d.getBoolean("soulSpent")){p.kill();return;}
        float birthRatio=p.getHealth()/Math.max(1,p.getMaxHealth());
        // The virtual health bar is the mana equivalent. Exclude our own projection before
        // converting health to capacity, so percentage-based healing and wards see one pool.
        Source health=source(p,Attributes.MAX_HEALTH);
        mod(p,MAX_MANA,Math.max(1,health.value())*LIFE_COST,ADD_VALUE);
        if(health.scale()>0)mod(p,Attributes.MAX_HEALTH,(cap(p)/LIFE_COST-health.value())/health.scale(),ADD_VALUE);
        String weapon=BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).getPath();
        double staff=weapon.endsWith("staff")||weapon.endsWith("wand")?.15:0;
        mod(p,SPELL_POWER,Math.min(1,extra(p,Attributes.ATTACK_DAMAGE)*.025+staff),ADD_VALUE);
        mod(p,CAST_TIME_REDUCTION,Math.min(.5,extra(p,Attributes.ATTACK_SPEED)*.125),ADD_VALUE);
        float wardMax=wardCapacity(p);
        if(!d.getBoolean("soulBorn")) {
            d.putBoolean("soulBorn",true);mana(p,cap(p)*birthRatio);
            d.putFloat("soulWard",wardMax);
        }
        float ward=Math.min(wardMax,d.getFloat("soulWard"));
        if(ward<wardMax&&p.tickCount%20==0&&d.getLong("wardWait")<=now(p))ward=Math.min(wardMax,ward+5);
        if(d.getFloat("soulWard")!=ward)d.putFloat("soulWard",ward);
        if(mana(p)<=0) {p.kill();return;}
        if(mana(p)>cap(p))mana(p,cap(p));
        float hp=p.getMaxHealth()*mana(p)/Math.max(1,cap(p));
        if(p.getHealth()!=hp)p.setHealth(hp);
        if(p.tickCount%20==0&&d.getLong("fateFight")>now(p))
            hint(p,"§b灵命 "+(int)mana(p)+"/"+(int)cap(p)+"    §3灵盾 "+(int)ward);
    }
    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if(e.getEntity() instanceof ServerPlayer p&&!e.isEndConquered()){
            data(p).remove("soulBorn");data(p).remove("fireUntil");data(p).remove("fireUsedUntil");
            data(p).remove("soulSpent");data(p).remove("soulArmed");data(p).remove("soulWarn");
            data(p).remove("fireBuff");data(p).remove("fateFight");
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void heal(LivingHealEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isAlive()||e.getAmount()<=0)return;
        switch(origin(p)) {
            case FIRE -> {if(burning(data(p)))e.setCanceled(true);}
            case SOUL -> {
                if(!data(p).getBoolean("soulBorn"))return;
                e.setCanceled(true);
                if(mana(p)>0)mana(p,mana(p)+LIFE_COST*e.getAmount());
            }
            case BODY -> e.setAmount(e.getAmount()*(float)(1+Math.min(1,extra(p,MANA_REGEN)*.5)));
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void life(LivingDamageEvent.Pre e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!SOUL.equals(origin(p))||
                e.getNewDamage()<=0||!data(p).getBoolean("soulBorn")||bypass(e.getSource()))return;
        // NeoForge 21.1 applies absorption AFTER Pre. Keep the absorbed part for vanilla to consume.
        float shield=Math.min(p.getAbsorptionAmount(),e.getNewDamage());
        float cost=(e.getNewDamage()-shield)*LIFE_COST;
        if(cost<=0)return;
        CompoundTag d=data(p);
        d.putLong("wardWait",now(p)+COMBAT);
        float ward=Math.min(d.getFloat("soulWard"),cost);
        d.putFloat("soulWard",d.getFloat("soulWard")-ward);
        cost-=ward;
        if(cost<=0){e.setNewDamage(shield);return;}
        float left=Math.max(0,mana(p)-cost);
        mana(p,left);
        if(left<=0)e.setNewDamage(shield+p.getHealth()+1);
        else {
            float shown=p.getMaxHealth()*left/Math.max(1,cap(p));
            e.setNewDamage(shield+Math.max(0,p.getHealth()-shown));
        }
    }
    private static boolean bypass(DamageSource s) {
        return s.is(DamageTypes.GENERIC_KILL)||s.is(DamageTypes.FELL_OUT_OF_WORLD);
    }
    private static ServerPlayer owner(Entity e) {
        if(e instanceof ServerPlayer p)return p;
        if(e instanceof IMagicSummon m && m.getSummoner() instanceof ServerPlayer p)return p;
        if(e instanceof OwnableEntity o && o.getOwner() instanceof ServerPlayer p)return p;
        return null;
    }
    private static boolean enemy(ServerPlayer p, LivingEntity v) {
        return v instanceof Enemy && !p.isAlliedTo(v)&&!v.isAlliedTo(p)&&!(v instanceof IMagicSummon)
            &&!(v instanceof ISummon)&&!(v instanceof OwnableEntity o&&o.getOwnerUUID()!=null);
    }
    private static boolean arcane(DamageSource s) {
        if(s.is(DamageTypes.MAGIC)||s.is(DamageTypes.INDIRECT_MAGIC))return true;
        String ns=s.typeHolder().unwrapKey().map(k->k.location().getNamespace()).orElse("");
        return ns.equals("irons_spellbooks")||ns.equals("ars_nouveau")||ns.equals("ars_n_spells");
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void attack(LivingIncomingDamageEvent e) {
        if(e.getEntity().level().isClientSide()||e.getEntity() instanceof ArmorStand)return;
        DamageSource s=e.getSource();
        ServerPlayer p=owner(s.getEntity());
        if(s.getEntity() instanceof SummonedVex v&&v.getPersistentData().getBoolean(GHOST)
                &&(p==null||!enemy(p,e.getEntity()))) {e.setCanceled(true);return;}
        if(p==null||casting())return;
        if(s.getDirectEntity() instanceof MagicMissileProjectile shot&&
                shot.getPersistentData().getBoolean("mccSoulBolt")&&protectedTarget(p,e.getEntity())) {
            e.setCanceled(true);return;
        }
        String f=origin(p);
        if(BODY.equals(f)) {
            if(arcane(s)||s.getEntity() instanceof IMagicSummon||s.getEntity() instanceof ISummon)e.setCanceled(true);
            else if(s.getEntity()==p)e.setAmount((float)(e.getAmount()*(1+.5*extra(p,SPELL_POWER))));
        } else if(SOUL.equals(f)&&s.getEntity()==p&&(s.is(DamageTypes.PLAYER_ATTACK)||s.is(DamageTypes.ARROW)||s.is(DamageTypes.TRIDENT))) {
            e.setCanceled(true);
        } else if(FIRE.equals(f)&&data(p).getLong("fireBuff")>now(p)) {
            e.setAmount(e.getAmount()*(1+data(p).getFloat("firePower")));
        }
    }
    private static boolean burning(CompoundTag d){return d.getLong("fireUntil")>0;}
    private static void engage(ServerPlayer p) {
        if(!ready(p))return;
        CompoundTag d=data(p);long t=now(p);
        if(d.getLong("fateFight")<=t)d.putInt("fireKills",0);
        d.putLong("fateFight",t+COMBAT);
        if(d.getLong("fireUsedUntil")>t)d.putLong("fireUsedUntil",t+COMBAT);
    }
    @SubscribeEvent
    public static void damage(LivingDamageEvent.Post e) {
        if(e.getNewDamage()<=0)return;
        ServerPlayer p=owner(e.getSource().getEntity());
        if(p!=null&&enemy(p,e.getEntity())) {
            engage(p);
            if(!casting()&&ECHO.equals(origin(p))&&e.getSource().getEntity()==p&&e.getEntity().isAlive())
                awaken(p,e.getEntity());
        }
        if(e.getEntity() instanceof ServerPlayer v&&e.getSource().getEntity() instanceof LivingEntity t&&enemy(v,t))engage(v);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void borrow(LivingDeathEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!FIRE.equals(origin(p))||bypass(e.getSource()))return;
        CompoundTag d=data(p); long t=now(p);
        if(burning(d)||d.getLong("fireUsedUntil")>t)return;
        if(d.getLong("fateFight")<=t&&!(e.getSource().getEntity() instanceof LivingEntity v&&enemy(p,v)))return;
        e.setCanceled(true);
        d.putLong("fireUsedUntil",t+COMBAT);d.putLong("fireUntil",t+BURN);
        d.putFloat("fireStartHp",p.getMaxHealth());d.putFloat("fireHp",p.getMaxHealth());
        d.putLong("fireTick",t);
        p.setHealth(p.getMaxHealth());hint(p,"§c黄泉借火 · 6 秒内击杀敌人还阳");
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void finish(LivingDeathEvent e) {
        ServerPlayer p=owner(e.getSource().getEntity());
        if(p==null||!p.isAlive()||!FIRE.equals(origin(p))||!enemy(p,e.getEntity()))return;
        CompoundTag d=data(p);long t=now(p);
        engage(p);int kills=d.getInt("fireKills")+1;d.putInt("fireKills",kills);
        if(!burning(d)||t>=d.getLong("fireUntil")||!burn(p,d))return;
        d.remove("fireUntil");
        int score=Math.min(100,20+Math.min(30,10*kills)+Math.min(25,(int)e.getEntity().getMaxHealth()/2)
            +(p.getHealth()<p.getMaxHealth()*.25?15:0)+(e.getEntity().getMaxHealth()>=100?10:0));
        d.putFloat("firePower",score>=90?.4f:score>=75?.3f:score>=60?.2f:score>=40?.1f:0);
        d.putLong("fireBuff",t+160);
        tell(p,"黄泉还阳 · 评价 "+score+"，余生 "+Math.ceil(p.getHealth()));
    }
    private static boolean burn(ServerPlayer p,CompoundTag d) {
        long t=now(p),left=d.getLong("fireUntil")-t;
        float hp=Math.min(p.getHealth(),d.getFloat("fireHp"))-d.getFloat("fireStartHp")*(t-d.getLong("fireTick"))/BURN;
        if(left<=0||hp<=0) {p.kill();return false;}
        d.putLong("fireTick",t);d.putFloat("fireHp",hp);p.setHealth(hp);
        if(left%10==0)hint(p,"§c借命 · "+left/20.0+" 秒");
        return true;
    }
    private static void star(ServerPlayer p,CompoundTag d) {
        int count=d.getInt("stars");float missing=cap(p)-mana(p);
        if(count>0&&missing>=STAR_MANA) {
            mana(p,mana(p)+STAR_MANA);d.putInt("stars",count-1);
            hint(p,"§b星辉 · "+(count-1)+"/7");return;
        }
        if(p.tickCount%20!=0||d.getLong("fateFight")<=now(p))return;
        if(missing>0)mana(p,mana(p)+4);
        else if(count<7) {
            int progress=d.getInt("starlight")+(p.level().isNight()?6:3);
            if(progress>=STAR_MANA) {
                progress-=STAR_MANA;d.putInt("stars",count+1);hint(p,"§b星辉 · "+(count+1)+"/7");
            }
            d.putInt("starlight",progress);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(PlayerTickEvent.Post e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isAlive()||!ready(p))return;
        CompoundTag d=data(p);
        // Practice.tick (normal priority) has already validated the gaze and started its cooldown.
        if(d.getLong("dVortexNext")==now(p)+120 && Practice.eligible(p) && Practice.worn(p,2))
            DLegacy.vortex(p);
        switch(origin(p)) {
            case BODY -> body(p);
            case SOUL -> soul(p,d);
            case FIRE -> {
                if(burning(d))burn(p,d);
                float boost=d.getLong("fireBuff")>now(p)?d.getFloat("firePower"):0;
                mod(p,Attributes.ATTACK_SPEED,boost>=.2f?boost*.5:0,ADD_MULTIPLIED_TOTAL);
                mod(p,CAST_TIME_REDUCTION,boost>=.3f?.15:0,ADD_VALUE);
                mod(p,Attributes.KNOCKBACK_RESISTANCE,boost>=.4f?1:0,ADD_VALUE);
            }
            case LIGHT -> mod(p,CAST_TIME_REDUCTION,d.getLong("lightUntil")>now(p)?.2:0,ADD_VALUE);
            case STAR -> star(p,d);
            case ECHO -> {
                if(d.hasUUID(BOND)&&p.tickCount%40==0)refreshBond(p,d);
            }
            case SEA -> {
                mod(p,MAX_MANA,.5,ADD_MULTIPLIED_TOTAL);
                if(d.contains("embersEnd"))embers(p,d);
            }
        }
    }

    private static final Set<String> SMALL=Set.of("irons_spellbooks:magic_missile",
        "irons_spellbooks:icicle","irons_spellbooks:firebolt");
    private static final String BALL="irons_spellbooks:fireball";
    private static final Set<String> HEALS=Set.of("irons_spellbooks:heal","irons_spellbooks:greater_heal");
    private static final ThreadLocal<Boolean> EXTRA=ThreadLocal.withInitial(()->false);

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void spell(SpellOnCastEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isAlive()||casting()||EXTRA.get())return;
        CompoundTag d=data(p);
        String id=e.getSpellId();
        if(LIGHT.equals(origin(p)))d.remove("lightUntil");
        if(!e.getCastSource().consumesMana()||magic(p).getPlayerRecasts().hasRecastForSpell(id))return;
        switch(origin(p)) {
            case SOUL -> {
                if(e.getManaCost()>0&&mana(p)<e.getManaCost()+1) {
                    if(id.equals(d.getString("soulArmed"))&&d.getLong("soulConsent")>=now(p))d.putBoolean("soulSpent",true);
                    else e.setManaCost(Math.max(0,(int)mana(p)-1));
                }
                d.remove("soulArmed");
            }
            case SEA -> {
                if(!p.isShiftKeyDown()||e.getManaCost()<=0||
                    !(SMALL.contains(id)||BALL.equals(id)||HEALS.contains(id)))return;
                int base=e.getManaCost(),free=(int)mana(p)-base;
                int tier=free>=4L*base?3:free>=2L*base?2:free>=base?1:0;
                if(!p.getOffhandItem().isEmpty())tier=Math.min(tier,1);
                if(tier==0)return;
                e.setManaCost(base*(tier==3?5:tier+1));
                if(HEALS.contains(id)) {
                    // Spread healing only to explicitly allied players in sight.
                    for(var ally:p.serverLevel().players()) {
                        if(ally!=p&&p.isAlliedTo(ally)&&ally.isAlive()&&p.distanceToSqr(ally)<=16*tier*tier
                                &&p.hasLineOfSight(ally))ally.heal(2+tier);
                    }
                    e.setSpellLevel(Math.max(e.getSpellLevel(),Math.min(SpellRegistry.getSpell(id).getMaxLevel(),e.getSpellLevel()+1)));
                } else {
                    d.putLong("infuseAt",now(p));d.putInt("infuse",tier);d.putString("infusionSpell",id);
                }
                hint(p,"§3沧溟 · 灌注 "+tier+" 阶，消耗 "+e.getManaCost());
            }
            case MIND -> {
                if(e.getManaCost()<=0||!SMALL.contains(id))return;
                List<String> remembered=new ArrayList<>();
                for(String key:d.getString("thoughts").split(","))if(SMALL.contains(key)&&!remembered.contains(key))remembered.add(key);
                if(id.equals(d.getString("lastThought"))) {
                    if(!remembered.isEmpty())remembered.removeFirst();
                } else {
                    // Direct onCast only for audited, stateless projectile spells. Each echo pays
                    // its own level-1 cost, while the original cost remains reserved for Iron.
                    int cost=0,shots=0;
                    for(String key:remembered) {
                        if(key.equals(id))continue;
                        var spell=SpellRegistry.getSpell(key);
                        int price=spell.getManaCost(1);
                        if(price<=0||!key.equals(spell.getSpellId())||mana(p)<e.getManaCost()+cost+price)continue;
                        EXTRA.set(true);
                        try {spell.onCast(p.level(),1,p,CastSource.SPELLBOOK,magic(p));}
                        finally {EXTRA.remove();}
                        cost+=price;shots++;
                    }
                    e.setManaCost(e.getManaCost()+cost);
                    remembered.remove(id);remembered.add(id);
                    if(shots>0)hint(p,"§b千机 · 追加 "+shots+" 道，额外消耗 "+cost);
                }
                d.putString("lastThought",id);d.putString("thoughts",String.join(",",remembered));
            }
        }
    }
    @SubscribeEvent
    public static void projectile(EntityJoinLevelEvent e) {
        if(e.getLevel().isClientSide()||e.loadedFromDisk())return;
        if((e.getEntity() instanceof ISummon||e.getEntity() instanceof IMagicSummon)
                &&e.getEntity() instanceof LivingEntity v&&owner(v) instanceof ServerPlayer summoner) {
            if(BODY.equals(origin(summoner)))e.setCanceled(true);
            else track(summoner,v);
            return;
        }
        if(!(e.getEntity() instanceof AbstractMagicProjectile shot)||!(shot.getOwner() instanceof ServerPlayer p))return;
        if(BODY.equals(origin(p))) {e.setCanceled(true);return;}
        if(!SEA.equals(origin(p)))return;
        CompoundTag d=data(p);
        int tier=d.getInt("infuse");
        if(tier<1||d.getLong("infuseAt")!=now(p))return;
        String id=d.getString("infusionSpell");
        if(!(shot instanceof MagicFireball && BALL.equals(id)
                ||shot instanceof MagicMissileProjectile && id.endsWith(":magic_missile")
                ||shot instanceof io.redspace.ironsspellbooks.entity.spells.firebolt.FireboltProjectile && id.endsWith(":firebolt")
                ||shot instanceof io.redspace.ironsspellbooks.entity.spells.icicle.IcicleProjectile && id.endsWith(":icicle")))return;
        d.remove("infuse");
        if(shot instanceof MagicFireball) {
            shot.setExplosionRadius(shot.getExplosionRadius()+(tier==1?1:tier==2?1.75f:2.25f));
            if(tier==3)shot.getPersistentData().putBoolean("mccEmbers",true);
        } else {
            shot.setPierceLevel(Math.max(shot.getPierceLevel(),tier>=2?2:1));
            shot.setDamage(shot.getDamage()*(tier==1?1.2f:tier==2?1.35f:1.45f));
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void magicDamage(SpellDamageEvent e) {
        DamageSource s=e.getSpellDamageSource();
        if(s==null||!(s.getEntity() instanceof ServerPlayer p))return;
        if(BODY.equals(origin(p))||s.getDirectEntity() instanceof MagicMissileProjectile shot&&
                shot.getPersistentData().getBoolean("mccSoulBolt")&&protectedTarget(p,e.getEntity()))e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent e) {
        if(!(e.getProjectile() instanceof MagicFireball b)||!(b.getOwner() instanceof ServerPlayer p)
                ||!b.getPersistentData().getBoolean("mccEmbers")||!SEA.equals(origin(p)))return;
        b.getPersistentData().remove("mccEmbers");
        kindle(p,e.getRayTraceResult().getLocation());
    }
    private static void kindle(ServerPlayer p,Vec3 at) {
        CompoundTag d=data(p);
        d.putLong("embersEnd",now(p)+80);d.putString("embersLevel",p.level().dimension().location().toString());
        d.putDouble("embersX",at.x);d.putDouble("embersY",at.y);d.putDouble("embersZ",at.z);
    }
    // Iron 3.16.5 skips ProjectileImpactEvent on a block. Use the projectile's own collision
    // segment, and only accept a same-tick discard without a preceding entity impact.
    private record FireHit(long tick,Vec3 at) {}
    private static final Map<MagicFireball,FireHit> fireHits=new WeakHashMap<>();
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void fireFlight(EntityTickEvent.Pre e) {
        if(!(e.getEntity() instanceof MagicFireball b)||b.level().isClientSide()
                ||!b.getPersistentData().getBoolean("mccEmbers"))return;
        Vec3 from=b.position(),to=from.add(b.getDeltaMovement());
        if(!b.level().isLoaded(net.minecraft.core.BlockPos.containing(to)))return;
        var hit=b.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,b));
        if(hit.getType()==HitResult.Type.BLOCK)
            fireHits.put(b,new FireHit(b.level().getGameTime(),hit.getLocation().relative(hit.getDirection(),.15)));
    }
    // A single short-lived area per caster. No block edits, no chunk loading, no friendly fire.
    private static void embers(ServerPlayer p,CompoundTag d) {
        long left=d.getLong("embersEnd")-now(p);
        if(left<=0||!p.level().dimension().location().toString().equals(d.getString("embersLevel"))) {
            d.remove("embersEnd");return;
        }
        if(left%10!=0)return;
        Vec3 at=new Vec3(d.getDouble("embersX"),d.getDouble("embersY")+.1,d.getDouble("embersZ"));
        if(p.distanceToSqr(at)>4096||!p.serverLevel().isPositionEntityTicking(net.minecraft.core.BlockPos.containing(at)))return;
        p.serverLevel().sendParticles(ParticleTypes.FLAME,at.x,at.y,at.z,22,1.35,.18,1.35,.02);
        int hits=0;
        for(var v:p.level().getEntitiesOfClass(LivingEntity.class,AABB.ofSize(at,6,3,6))) {
            if(!enemy(p,v)||protectedTarget(p,v)||v.distanceToSqr(at)>9||v.fireImmune())continue;
            if(p.level().clip(new ClipContext(at,v.getEyePosition(),ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;
            v.igniteForSeconds(2);
            if(++hits>=16)break;
        }
    }

    @SubscribeEvent
    public static void loose(ArrowLooseEvent e) {
        if(e.getEntity() instanceof ServerPlayer p&&LIGHT.equals(origin(p))&&e.getCharge()>=17&&e.getCharge()<=23) {
            e.setCharge(Math.max(20,e.getCharge()));
            data(p).putLong("lightUntil",now(p)+80);
            hint(p,"§e烛照 · 满弓，下一术加速");
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(LivingShieldBlockEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!e.getBlocked()||e.getBlockedDamage()<=0)return;
        if(SOUL.equals(origin(p))) {
            float cost=Math.max(1,(float)Math.ceil(e.getBlockedDamage()*2));
            e.setShieldDamage(0);
            if(mana(p)<cost+1) {
                e.setBlocked(false);e.setBlockedDamage(0);
                hint(p,"§c法力不足 · 屏障破碎");
            } else {
                mana(p,mana(p)-cost);
                hint(p,"§b屏障 · 消耗 "+(int)cost+" 法力");
            }
            return;
        }
        if(!LIGHT.equals(origin(p))||p.getTicksUsingItem()>10||!(e.getDamageSource().getEntity() instanceof LivingEntity t)
                ||!enemy(p,t)||casting())return;
        data(p).putLong("lightUntil",now(p)+80);
        e.setShieldDamage(0);
        if(p.distanceToSqr(t)<36&&p.hasLineOfSight(t))hit(p,t,Math.min(6,e.getBlockedDamage()*.4f));
        hint(p,"§e烛照 · 格挡反击，下一术加速");
    }
    @SubscribeEvent
    public static void aim(LivingEntityUseItemEvent.Tick e) {
        if(e.getEntity() instanceof ServerPlayer p&&LIGHT.equals(origin(p))&&Launchers.bow(e.getItem())
                &&p.getTicksUsingItem()==17)hint(p,"§e✦ 满弓");
    }

    private static final String GHOST="mccEchoSpirit", MASTER="mccEchoMaster", BOND="mccBond";
    private static void track(ServerPlayer p,LivingEntity v) {
        if(!ECHO.equals(origin(p))||v.getPersistentData().getBoolean(GHOST))return;
        v.getPersistentData().putUUID(MASTER,p.getUUID());
    }
    @SubscribeEvent
    public static void ironSummon(SetSummonOwnerEvent e) {
        if(e.getOwner() instanceof ServerPlayer p&&e.getSummon() instanceof LivingEntity v&&v instanceof IMagicSummon)track(p,v);
    }
    @SubscribeEvent
    public static void arsSummon(SummonEvent e) {
        if(e.shooter instanceof ServerPlayer p&&e.summon instanceof LivingEntity v)track(p,v);
    }
    @SubscribeEvent
    public static void bind(PlayerInteractEvent.EntityInteract e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!ECHO.equals(origin(p))||!p.isShiftKeyDown()
                ||!e.getItemStack().isEmpty()||!(e.getTarget() instanceof LivingEntity v)
                ||!(v instanceof IMagicSummon||v instanceof ISummon)||v.getPersistentData().getBoolean(GHOST)
                ||owner(v)!=p||!v.isAlive())return;
        CompoundTag d=data(p);
        if(d.hasUUID(BOND)&&!d.getUUID(BOND).equals(v.getUUID())) {
            hint(p,"已有本命召唤物，待其消散后再绑定");return;
        }
        if(!d.hasUUID(BOND)) {
            d.putUUID(BOND,v.getUUID());d.putLong("bondSeen",now(p));track(p,v);
            CompoundTag tag=v.getPersistentData();
            boolean first=!tag.getBoolean("mccBonded");
            tag.putBoolean("mccBonded",true);
            if(first&&v instanceof ISummon a&&a.getTicksLeft()>0&&a.getTicksLeft()<1_000_000)
                a.setTicksLeft(a.getTicksLeft()+a.getTicksLeft()/4);
            bondStats(p,v);
            if(first)v.heal(p.getMaxHealth()*.25f);
            hint(p,"§b本命 · "+v.getName().getString());
        }
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);e.setCanceled(true);
    }
    private static void bondStats(ServerPlayer p,LivingEntity v) {
        mod(v,Attributes.ATTACK_DAMAGE,Math.min(8,p.getAttributeValue(Attributes.ATTACK_DAMAGE)*.25),ADD_VALUE);
        mod(v,Attributes.MAX_HEALTH,p.getMaxHealth()*.25,ADD_VALUE);
    }
    private static void refreshBond(ServerPlayer p,CompoundTag d) {
        // A timed-out summon may vanish while its owner is offline. Never force-load it.
        Entity entity=p.serverLevel().getEntity(d.getUUID(BOND));
        if(entity instanceof LivingEntity v&&v.isAlive()&&owner(v)==p) {
            d.putLong("bondSeen",now(p));bondStats(p,v);
        } else if(now(p)-d.getLong("bondSeen")>=600) {
            d.remove(BOND);hint(p,"本命已离开，可重新绑定");
        }
    }
    private static void leaveEcho(LivingEntity v) {
        if(v.level().isClientSide()||!(v instanceof IMagicSummon||v instanceof ISummon))return;
        CompoundTag tag=v.getPersistentData();
        if(!tag.hasUUID(MASTER)||tag.getBoolean(GHOST))return;
        ServerPlayer p=v.getServer().getPlayerList().getPlayer(tag.getUUID(MASTER));
        tag.remove(MASTER); // death and removal may both fire
        if(p==null||!ECHO.equals(origin(p)))return;
        CompoundTag d=data(p);
        boolean bonded=d.hasUUID(BOND)&&d.getUUID(BOND).equals(v.getUUID());
        if(bonded)d.remove(BOND);
        d.putInt("echoes",Math.min(3,d.getInt("echoes")+(bonded?2:1)));
        hint(p,"§b余音 · "+d.getInt("echoes")+"/3");
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void fallen(LivingDeathEvent e) {leaveEcho(e.getEntity());}
    @SubscribeEvent
    public static void expired(EntityLeaveLevelEvent e) {
        if(e.getEntity() instanceof MagicFireball b&&!b.level().isClientSide()) {
            FireHit hit=fireHits.remove(b);
            if(hit!=null && b.getRemovalReason()==Entity.RemovalReason.DISCARDED
                    && b.getPersistentData().getBoolean("mccEmbers") && b.getOwner() instanceof ServerPlayer p
                    && p.level()==b.level() && p.isAlive() && SEA.equals(origin(p)) && hit.tick()==now(p))
                kindle(p,hit.at());
        }
        if(e.getEntity() instanceof Mob m&&!m.level().isClientSide())DLegacy.clearVortex(m);
        if(e.getEntity() instanceof LivingEntity v&&(v.getRemovalReason()==Entity.RemovalReason.DISCARDED||
                v.getRemovalReason()==Entity.RemovalReason.KILLED))leaveEcho(v);
    }
    static void awaken(ServerPlayer p,LivingEntity target) {
        CompoundTag d=data(p);int n=d.getInt("echoes");
        if(n<=0||d.getLong("echoWait")>now(p)||!p.isAlive()||p.distanceToSqr(target)>576||!p.hasLineOfSight(target))return;
        SummonedVex ghost=new SummonedVex(io.redspace.ironsspellbooks.registries.EntityRegistry.SUMMONED_VEX.get(),p.level());
        var tag=ghost.getPersistentData();
        tag.remove(MASTER);tag.putBoolean(GHOST,true);tag.putLong("mccFade",now(p)+160);
        SummonManager.setOwner(ghost,p);
        ghost.setPos(p.getEyePosition());ghost.setTarget(target);ghost.setCustomName(Component.literal("回响灵体"));
        if(!p.serverLevel().addFreshEntity(ghost)){SummonManager.removeSummon(ghost);return;}
        SummonManager.setDuration(ghost,160);
        d.putInt("echoes",n-1);d.putLong("echoWait",now(p)+40);
        hint(p,"§b回响 · 灵体苏醒");
    }
    @SubscribeEvent
    public static void fade(EntityTickEvent.Post e) {
        if(e.getEntity() instanceof Mob m&&!m.level().isClientSide())DLegacy.expireVortex(m);
        if(e.getEntity() instanceof SummonedVex v&&!v.level().isClientSide()&&v.getPersistentData().getBoolean(GHOST)
                &&v.level().getGameTime()>=v.getPersistentData().getLong("mccFade"))v.discard();
    }

    /** Reconstruct source attributes without this fate's output to avoid conversion loops. */
    private record Source(double value,double scale) {}
    private static Source source(ServerPlayer p,Holder<Attribute> key) {
        var a=p.getAttribute(key);
        if(a==null)return new Source(0,1);
        double raw=a.getBaseValue(),baseScale=1,totalScale=1;
        for(var m:a.getModifiers()) {
            if(m.id().equals(TRAIT))continue;
            switch(m.operation()) {
                case ADD_VALUE -> raw+=m.amount();
                case ADD_MULTIPLIED_BASE -> baseScale+=m.amount();
                case ADD_MULTIPLIED_TOTAL -> totalScale*=1+m.amount();
            }
        }
        return new Source(raw*baseScale*totalScale,baseScale*totalScale);
    }
    private static float wardCapacity(ServerPlayer p) {
        double armor=Math.clamp(source(p,Attributes.ARMOR).value(),0,30);
        mod(p,Attributes.ARMOR,armor>0?-1:0,ADD_MULTIPLIED_TOTAL);
        return (float)armor*5;
    }

    // Only an unshifted failed attempt followed by a distinct crouched attempt can confirm.
    // Holding use while crouched never opts in. The choice is scoped to the same action.
    private static boolean confirmBurn(ServerPlayer p,String action) {
        CompoundTag d=data(p);
        long t=now(p);
        if(p.isShiftKeyDown()&&action.equals(d.getString("soulWarn"))&&d.getLong("soulWarnEnd")>=t
                &&d.getLong("soulWarnEnd")-t<=90) {
            d.remove("soulWarn");d.putLong("soulConsent",t+200);
            return true;
        }
        if(!p.isShiftKeyDown()) {
            d.putString("soulWarn",action);d.putLong("soulWarnEnd",t+100);
            tell(p,"§c法力不足，已保留最后 1 点。5 秒内潜行重试同一招可选择「燃尽」，释放后死亡。");
        } else hint(p,"天眷 · 法力不足，已中止施放");
        return false;
    }
    private static boolean pay(ServerPlayer p,String action,int price) {
        CompoundTag d=data(p);
        if(!p.isAlive()||p.isSpectator()||d.getBoolean("soulSpent")||d.getLong("soulNext")>now(p))return false;
        if(mana(p)<price+1) {
            if(!confirmBurn(p,action))return false;
            d.putBoolean("soulSpent",true);
        }
        d.putLong("soulNext",now(p)+10);
        mana(p,mana(p)-price);
        return true;
    }
    private static float power(ServerPlayer p) {return (float)Math.clamp(p.getAttributeValue(SPELL_POWER),.1,3);}
    private static void shoot(ServerPlayer p,float damage,boolean arrow) {
        var bolt=new MagicMissileProjectile(p.level(),p);
        bolt.setPos(p.getEyePosition().add(p.getLookAngle().scale(.25)));
        bolt.setDamage(damage*power(p));
        bolt.shoot(p.getLookAngle());
        if(arrow)bolt.setPierceLevel(1);
        bolt.getPersistentData().putBoolean("mccSoulBolt",true);
        p.serverLevel().addFreshEntity(bolt);
        p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
            net.minecraft.sounds.SoundSource.PLAYERS,.65f,1.6f);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void medium(AttackEntityEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!SOUL.equals(origin(p))
                ||!(e.getTarget() instanceof LivingEntity t)||t instanceof ArmorStand||casting())return;
        e.setCanceled(true);
        if(protectedTarget(p,t)||!p.canInteractWithEntity(t,0)||!p.hasLineOfSight(t))return;
        ItemStack hand=p.getMainHandItem();
        String id=BuiltInRegistries.ITEM.getKey(hand.getItem()).getPath();
        boolean hammer=id.contains("hammer")||hand.is(Items.MACE);
        boolean dagger=id.contains("dagger");
        int price=hammer?16:hand.isEmpty()?5:dagger?6:9;
        if(!pay(p,id,price))return;
        if(hand.isEmpty())shoot(p,3,false);
        else {
            float dmg=(hammer?6:dagger?4:5)*power(p);
            t.hurt(p.damageSources().indirectMagic(p,p),dmg);
            p.serverLevel().sendParticles(ParticleTypes.ENCHANTED_HIT,t.getX(),t.getY(.5),t.getZ(),12,.25,.35,.25,.12);
            if(hammer)for(var other:p.level().getEntitiesOfClass(LivingEntity.class,t.getBoundingBox().inflate(2))) {
                if(other!=t&&enemy(p,other)&&!protectedTarget(p,other)&&p.hasLineOfSight(other))
                    other.hurt(p.damageSources().indirectMagic(p,p),dmg*.5f);
            }
            if(hand.isDamageableItem())hand.hurtAndBreak(1,p,EquipmentSlot.MAINHAND);
        }
    }
    @SubscribeEvent
    public static void blade(PlayerInteractEvent.RightClickItem e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!SOUL.equals(origin(p))
                ||!e.getItemStack().is(ItemTags.SWORDS)||e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return;
        if(!p.isShiftKeyDown()) {
            // Issue a warning only. Never consume the normal right-click (shield, item use).
            if(p.isAlive()&&!p.isSpectator()&&mana(p)<13&&p.getOffhandItem().isEmpty()
                    &&data(p).getLong("soulWarnEnd")<now(p))confirmBurn(p,"sword_beam");
            return;
        }
        if(pay(p,"sword_beam",12)) {
            shoot(p,6,false);
            e.getItemStack().hurtAndBreak(1,p,EquipmentSlot.MAINHAND);
        }
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void nock(ArrowNockEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!SOUL.equals(origin(p))||e.hasAmmo())return;
        // Vanilla never posts ArrowLoose for an empty quiver. Cast immediately on nock instead.
        if(pay(p,"soul_arrow",12)) {
            shoot(p,6,true);
            e.getBow().hurtAndBreak(1,p,e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND?
                EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND);
        }
        e.setAction(InteractionResultHolder.success(e.getBow()));e.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void magicArrow(ArrowLooseEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!SOUL.equals(origin(p)))return;
        e.setCanceled(true);
        float charge=BowItem.getPowerForTime(e.getCharge());
        if(charge>=.1f&&pay(p,"soul_arrow",12)) {
            shoot(p,4+5*charge,true);
            e.getBow().hurtAndBreak(1,p,p.getMainHandItem()==e.getBow()?EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND);
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void totem(LivingUseTotemEvent e) {
        if(e.getEntity() instanceof ServerPlayer p&&
                ((FIRE.equals(origin(p))&&burning(data(p)))||(SOUL.equals(origin(p))&&mana(p)<=0)))e.setCanceled(true);
    }
}
