package mcc.live;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.*;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import static mcc.live.Practice.*;
import static mcc.live.DStudy.*;

import slimeknights.tconstruct.tables.block.entity.inventory.TinkerStationContainerWrapper;

/** Server-confirmed weapon contact, footwork, guarding and smithing. */
final class DMartial {
    private record Follow(UUID target,int book,long at,float amount,Vec3 start,boolean movement) {}
    private static final class Form {
        String weapon="", damage="";
        UUID foe,blocked,attacker,opening;
        long last=-200, blockAt=-200, hurtAt=-500, stanceAt=-300, lastHeavy=-400, lastFist=-500;
        int chain,guards,adapt,fists,breaches,charge,turns,steps,airTicks;
        boolean danger,landed=true,hitWall;
        long until,moveAt,lastDash,stayed;
        Vec3 snow, position, punch,water;
        final List<Follow> follows=new ArrayList<>();
    }
    private static final Map<ServerPlayer,Form> forms=new WeakHashMap<>();
    private static Form f(ServerPlayer p){return forms.computeIfAbsent(p,x->new Form());}
    static void clear(ServerPlayer p){forms.remove(p);}
    static boolean hammer(ItemStack s){return Set.of("tconstruct:sledge_hammer","tconstruct:vein_hammer","minecraft:mace").contains(item(s));}
    static boolean heavy(ItemStack s){return hammer(s) || Set.of("tconstruct:cleaver","tconstruct:broad_axe","cataclysm:the_incinerator").contains(item(s));}
    private static boolean simple(ItemStack s) {
        String id=item(s);
        return (id.startsWith("minecraft:wooden_") || id.startsWith("minecraft:stone_")) && (sword(s)||tool(s));
    }
    private static boolean dagger(ItemStack s){return item(s).endsWith("dagger") || item(s).endsWith("_knife");}
    private static boolean behind(ServerPlayer p,LivingEntity v) {
        return v.getLookAngle().dot(p.position().subtract(v.position()).normalize())< -0.35;
    }
    static void craft(ServerPlayer p,PlayerEvent.ItemCraftedEvent e) {
        ItemStack s=e.getCrafting();
        CompoundTag j=journal(p);
        if (hammer(s)) j.putBoolean("madeHammer",true);
        if (heavy(s)) j.putBoolean("madeHeavy",true);
        if (e.getInventory() instanceof TinkerStationContainerWrapper tc) {
            if (j.getBoolean("madeHammer") && (!hammer(s) || !tc.getTinkerableStack().isEmpty())) prove(p,35);
            boolean atForge=p.containerMenu instanceof slimeknights.tconstruct.tables.menu.TinkerStationContainerMenu menu
                    && menu.getTile()!=null && Set.of("tconstruct:tinkers_anvil","tconstruct:scorched_anvil").contains(
                        BuiltInRegistries.BLOCK.getKey(menu.getTile().getBlockState().getBlock()).toString());
            if (atForge) j.putBoolean("atAnvil",true);
            if ((sword(s)||heavy(s)||s.is(ItemTags.AXES)||dagger(s)) && atForge
                    && distinct(p,"smithWeapons",item(s),2)>=2) prove(p,36);
        }
    }
    static void use(ServerPlayer p,PlayerInteractEvent.RightClickBlock e) {
        Block b=p.level().getBlockState(e.getPos()).getBlock();
        String id=BuiltInRegistries.BLOCK.getKey(b).toString();
        if (id.equals("tconstruct:tinkers_anvil") || id.equals("tconstruct:scorched_anvil"))
            journal(p).putBoolean("atAnvil",true);
        if (b==Blocks.BOOKSHELF && TrialSites.manor(p))
            journal(p).putBoolean("manor",true);
        if (b==Blocks.TARGET && p.isShiftKeyDown() && e.getItemStack().isEmpty()) {
            journal(p).putBoolean("stanceLesson",true);
            Mcc.tell(p,"站桩 · 双脚着地，以盾正面格挡敌人，保持站稳。");
        }
    }
    static void guard(LivingShieldBlockEvent e) {
        if (!e.getBlocked() || e.getBlockedDamage()<=0) return;
        if (e.getDamageSource().getEntity() instanceof ServerPlayer a && eligible(a)
                && e.getEntity() instanceof Enemy && a.getMainHandItem().is(ItemTags.AXES)) {
            trial(a,17,2); prove(a,18);
            if (active(a,18)) e.getEntity().stopUsingItem();
        }
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p)
                || !(e.getDamageSource().getEntity() instanceof LivingEntity foe) || !enemy(p,foe)) return;
        Form s=f(p);
        s.blockAt=now(p); s.blocked=foe.getUUID();
        if (p.onGround() && !p.isSprinting()) {
            if (journal(p).getBoolean("stanceLesson")) prove(p,33);
            if (++s.guards>=2) trial(p,33,2);
            if (s.guards>=3) {prove(p,34); trial(p,26,3);}
            if (e.getBlockedDamage()>=8 || strong(foe)) {trial(p,26,4);prove(p,28);}
        }
        if (p.getTicksUsingItem()<=10) {
            prove(p,27);
            s.stanceAt=now(p);
            if (active(p,27)) foe.knockback(0.8,p.getX()-foe.getX(),p.getZ()-foe.getZ());
            if (active(p,10) && level(p,10)>=4) {
                if (!foe.getUUID().equals(s.opening)) s.breaches=0;
                s.opening=foe.getUUID(); s.breaches=Math.min(4,s.breaches+1);
            }
        }
    }
    static void hurt(ServerPlayer p,DamageSource src,float amount) {
        if (!(src.getEntity() instanceof LivingEntity foe) || !enemy(p,foe) || p.getHealth()<=0) return;
        Form s=f(p);
        String kind=src.getMsgId();
        if (now(p)-s.hurtAt>160) {s.turns=0;s.danger=false;s.adapt=0;}
        s.attacker=foe.getUUID(); s.hurtAt=now(p);
        s.adapt=s.damage.equals(kind) && p.onGround()?Math.min(4,s.adapt+1):1;
        s.damage=kind;
        if (p.getHealth()<=p.getMaxHealth()*0.2) s.danger=true;
        if (amount>=p.getMaxHealth()*0.35 && p.onGround()) prove(p,28);
    }
    static void defend(ServerPlayer p,LivingDamageEvent.Pre e) {
        if (!(e.getSource().getEntity() instanceof LivingEntity foe) || !enemy(p,foe)) return;
        Form s=f(p);
        double reduce=0;
        if (active(p,34)) reduce+=p.getArmorValue()<=6?0.12:0.06;
        if (active(p,28)) reduce+=Math.min(0.12,p.getMaxHealth()/400);
        if (active(p,29) && s.damage.equals(e.getSource().getMsgId()) && now(p)-s.hurtAt<160) {
            reduce+=0.025*s.adapt;
            if (s.adapt>=3 && p.onGround() && trigger(p,"roar",100))
                for (Mob m:enemies(p,p.position(),4)) m.knockback(0.9,p.getX()-m.getX(),p.getZ()-m.getZ());
        }
        if (active(p,5) && s.steps>=4 && p.isSprinting() && trigger(p,"dodge",100)) {
            reduce+=0.22;
            p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE,p.getX(),p.getY()+1,p.getZ(),8,.3,.5,.3,.02);
        }
        if (reduce>0) e.setNewDamage(e.getNewDamage()*(float)(1-Math.min(.35,reduce)));
    }
    static void attack(ServerPlayer p,LivingEntity v,LivingDamageEvent.Pre e) {
        Form s=f(p);
        ItemStack w=p.getMainHandItem();
        long t=now(p);
        double bonus=0;
        if (active(p,12) && dagger(w) && (behind(p,v) || v instanceof Mob m && m.getTarget()!=p)) bonus+=.3;
        if (active(p,13) && simple(w)) {
            double plain=item(w).contains("wooden")?.003:.002;
            bonus+=Mcc.rank(p)*plain*(active(p,14)?1.7:1);
        }
        if (active(p,18) && w.is(ItemTags.AXES)) bonus+=Math.min(.20,v.getArmorValue()*.01);
        if (active(p,10) && sword(w) && v.getUUID().equals(s.opening)
                && t-s.last<=(level(p,10)>=2?100:60)) {
            if (level(p,10)>=3) bonus+=Math.min(.24,s.breaches*v.getArmorValue()*.004);
            if (s.breaches>=3) bonus+=level(p,10)>=5?.28:.12;
            if (active(p,11) && v.getUUID().equals(s.blocked) && t-s.blockAt<=30) {
                v.stopUsingItem(); bonus+=.15;
            }
        }
        if (active(p,27) && t-s.stanceAt<30 && v.getUUID().equals(s.blocked)) {bonus+=.22;s.stanceAt=-300;}
        if (heavy(w)) {
            if (active(p,35) && t-s.last>=16) bonus+=.1;
            if (active(p,36) && s.charge>=2 && t-s.lastHeavy>=20) bonus+=.18;
            if (active(p,23)) bonus+=(.04+Mcc.rank(p)*.0015)*(hammer(w)?1.3:1);
            if (active(p,24) && level(p,24)>=3 && t-s.last>=24) bonus+=.16;
        }
        if (active(p,31) && t<s.until && p.getHealth()>=p.getMaxHealth()*.5) bonus+=.12;
        if (active(p,32) && t-s.hurtAt<160) bonus+=.025*s.turns;
        if (bonus>0) e.setNewDamage(e.getNewDamage()*(float)(1+bonus));
    }
    static void follow(ServerPlayer p,LivingEntity v,int book,float damage,boolean moving) {
        Form s=f(p);
        if (s.follows.size()<12 && v.isAlive() && enemy(p,v))
            s.follows.add(new Follow(v.getUUID(),book,now(p)+11,damage,v.position(),moving));
    }
    static void strike(ServerPlayer p,LivingEntity v,float damage) {
        Form s=f(p); CompoundTag j=journal(p); long t=now(p); ItemStack w=p.getMainHandItem();
        boolean fresh=s.last!=t;
        boolean linked=t-s.last<=40;
        boolean swapped=linked && !s.weapon.equals(item(w));
        boolean change=linked && !v.getUUID().equals(s.foe);
        boolean counter=t-s.blockAt<=40 && v.getUUID().equals(s.blocked);
        if (w.is(ItemTags.AXES)) {
            if (enemy(p,v)) trial(p,17,2);
            if (v.getArmorValue()>=10 && damage>=4) prove(p,18);
        }
        if (dagger(w) && behind(p,v)) {
            j.putBoolean("rear",true);
            if (j.getCompound("hunt").size()>=2) prove(p,12);
        }
        if (sword(w) || dagger(w)) {
            if (fresh) s.chain=linked?Math.min(10,s.chain+1):1;
            if (s.chain>=3) trial(p,1,3);
            if (swapped && s.chain>=2) prove(p,2);
            if (change && s.chain>=3) prove(p,3);
            if (s.chain>=5 && change && enemy(p,v)) trial(p,3,5);
            if (s.chain>=6 && strong(v) && level(p,3)==5) prove(p,4);
            if (active(p,2) && swapped && s.chain>=3) follow(p,v,2,damage*.25f,false);
            if (active(p,3) && change && s.chain>=3) buff(p,MobEffects.MOVEMENT_SPEED,24,0);
            if (active(p,4) && s.chain>=4 && p.getAttributeValue(Attributes.ATTACK_SPEED)>1.6 && trigger(p,"extraCut",12))
                follow(p,v,4,(float)Math.min(6,(p.getAttributeValue(Attributes.ATTACK_SPEED)-1.6)*2),false);
            if (p.isSprinting() && j.getBoolean("manor") && enemy(p,v)) prove(p,8);
            if (active(p,8)) follow(p,v,8,Math.max(1,damage*.2f),true);
            if (counter && sword(w)) {
                trial(p,9,4); trial(p,8,4);
                if (t-s.blockAt<=20 && enemy(p,v)) prove(p,10);
                if (t-s.blockAt<=15 && enemy(p,v)) {prove(p,11);trial(p,10,4);}
            }
            if (sword(w) && enemy(p,v)) {
                if (!v.getUUID().equals(s.opening) || !linked) s.breaches=0;
                s.opening=v.getUUID(); s.breaches=Math.min(4,s.breaches+1);
                if (s.breaches>=3) trial(p,10,2);
                if (s.breaches>=3 && v.getArmorValue()>0) trial(p,10,3);
            }
        } else if (fresh) s.chain=0;
        if (!enemy(p,v)) {s.last=t;s.weapon=item(w);s.foe=v.getUUID();return;}
        if (w.isEmpty() && fresh) {
            Vec3 dir=p.getLookAngle();
            s.fists=t-s.lastFist<=40?s.fists+1:1;
            if (s.fists>=2 && s.punch!=null && s.punch.dot(dir)<.75) {trial(p,20,3);prove(p,21);}
            if (s.fists>=3 && (v.getArmorValue()>0 || strong(v))) prove(p,22);
            if (active(p,21) && s.fists>=2) v.knockback(.6,-dir.x,-dir.z);
            if (active(p,22) && s.fists>=2) follow(p,v,22,(float)Math.min(7,2+v.getArmorValue()*.18),false);
            s.lastFist=t;s.punch=dir;
        }
        if (t-s.hurtAt<=60 && v.getUUID().equals(s.attacker) && s.adapt>=3 && p.onGround()) prove(p,29);
        if (counter && s.guards>=2) prove(p,27);
        if (heavy(w)) {
            if (j.getBoolean("atAnvil")) prove(p,23);
            if (j.getBoolean("madeHeavy") && (v.getBbHeight()>=2.3 || strong(v))) {
                trial(p,23,4); prove(p,24);
            }
            if (active(p,23)) v.knockback(.3+Mcc.rank(p)/200,p.getX()-v.getX(),p.getZ()-v.getZ());
            if (active(p,24) && t-s.last>=18 && trigger(p,"quake",20)) {
                int stage=level(p,24);
                if (stage>=2) for (Mob m:enemies(p,v.position(),stage>=4?4:2.5)) {
                    if (m!=v) Mcc.hit(p,m,damage*(stage>=5?.45f:.28f));
                }
                if (active(p,25)) {
                    Vec3 path=p.getLookAngle().multiply(1,0,1).normalize();
                    for (Mob m:enemies(p,p.position(),9)) if (m!=v && m.onGround() && m.distanceToSqr(v)>16
                            && m.position().subtract(p.position()).normalize().dot(path)>.90) Mcc.hit(p,m,damage*.6f);
                    p.serverLevel().sendParticles(ParticleTypes.CRIT,v.getX(),v.getY()+.2,v.getZ(),16,1,.1,1,.05);
                }
            }
            if (level(p,24)>0 && fresh) {
                trial(p,24,2);
                if (t-s.last>=24) trial(p,24,3);
                if (enemies(p,p.position(),5).size()>=3) trial(p,24,4);
            }
            if (fresh) {s.charge=t-s.lastHeavy>80 || (s.charge>=2 && t-s.lastHeavy>=20)?1:s.charge+1; s.lastHeavy=t;}
        }
        if (active(p,30) && p.getHealth()<p.getMaxHealth()*.5 && fresh) {
            trial(p,30,2);
            if (strong(v)) trial(p,30,3);
            if (p.getHealth()<p.getMaxHealth()*.2) trial(p,30,4);
            if (level(p,30)>=3) p.heal(Math.min(2,damage*(level(p,30)>=4?.16f:.08f)));
        }
        s.last=t;s.weapon=item(w);s.foe=v.getUUID();
    }
    static void kill(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (!meleeHit(p,src)) return;
        ItemStack w=p.getMainHandItem();
        if (distinct(p,"hunt",type(v),2)>=2 && journal(p).getBoolean("rear")) prove(p,12);
        if (!enemy(p,v)) return;
        if (simple(w) && strong(v) && distinct(p,"plainWins",item(w),5)>=5) {
            prove(p,13);
            if (boss(v)) {trial(p,13,5);prove(p,14);}
        }
        if (sword(w) && boss(v) && distinct(p,"swordBosses",type(v),5)>=5) trial(p,10,5);
        if (heavy(w) && strong(v) && level(p,24)>0 && distinct(p,"giants",type(v),3)>=3) trial(p,24,5);
        if (type(v).equals("cataclysm:netherite_monstrosity") && heavy(w)) prove(p,25);
        if (p.getHealth()<p.getMaxHealth()*.1 && strong(v)) trial(p,30,5);
    }
    static void tick(ServerPlayer p) {
        Form s=f(p); long t=now(p);
        for (Iterator<Follow> it=s.follows.iterator();it.hasNext();) {
            Follow a=it.next(); if (t<a.at) continue;
            it.remove();
            if (t==a.at && active(p,a.book) && p.serverLevel().getEntity(a.target) instanceof LivingEntity v
                    && enemy(p,v) && p.distanceToSqr(v)<144 && p.hasLineOfSight(v)
                    && (!a.movement || v.distanceToSqr(a.start)>.25)) Mcc.hit(p,v,a.amount);
        }
        if (s.danger && p.getHealth()>=p.getMaxHealth()*.5) {
            s.danger=false;
            if (t-s.hurtAt<=160) {
                prove(p,31); s.until=t+60;
                s.turns=Math.min(9,s.turns+1);
                if (s.turns>=2) prove(p,32);
            }
        }
        if (t-s.hurtAt>160) s.turns=0;
        if (p.tickCount%4!=0) return;
        if (active(p,11) && sword(p.getMainHandItem()) && p.isShiftKeyDown()) {
            for (AbstractArrow a:p.level().getEntitiesOfClass(AbstractArrow.class,p.getBoundingBox().inflate(1.7))) {
                if (a.getOwner() instanceof LivingEntity foe && enemy(p,foe) && a.getDeltaMovement().lengthSqr()>.1
                        && a.getDeltaMovement().dot(p.getLookAngle())<-.4 && trigger(p,"parry",15)) {
                    a.discard();break;
                }
            }
        }
        double moved=s.position==null?0:s.position.distanceToSqr(p.position());
        s.position=p.position();
        s.steps=p.isSprinting() && moved>.10 && moved<16 && !p.isPassenger()?Math.min(6,s.steps+1):0;
        var mul=AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        modifier(p,Attributes.JUMP_STRENGTH,"gf_05",active(p,5) && s.steps>=3?.14:0,mul);
        modifier(p,Attributes.KNOCKBACK_RESISTANCE,"gf_33",p.onGround() && active(p,33)?.16:0,AttributeModifier.Operation.ADD_VALUE);
        modifier(p,Attributes.KNOCKBACK_RESISTANCE,"gf_29",p.onGround() && active(p,29) && t-s.hurtAt<160?s.adapt*.05:0,AttributeModifier.Operation.ADD_VALUE);
        modifier(p,Attributes.ATTACK_SPEED,"gf_30",active(p,30) && level(p,30)>=2 && (p.getHealth()<p.getMaxHealth()*.5
                || ((level(p,30)==5 || active(p,31)) && t<s.until))?.1:0,mul);
        if (p.isPassenger() || p.isFallFlying() || !permitted(p,gf(5))) return;
        if (p.onGround()) {s.landed=true;s.airTicks=0;}
        BlockPos at=p.blockPosition();
        if (p.onGround() && p.getY()>100 && (p.level().getBiome(at).value().coldEnoughToSnow(at)
                || p.level().getBlockState(at.below()).is(Blocks.SNOW_BLOCK))) {
            if (s.snow==null) s.snow=p.position();
            if (s.snow.distanceToSqr(p.position())>=32*32) {
                prove(p,5);
                if (level(p,5)>0 && s.steps>=3) trial(p,5,4);
            }
        }
        if (p.isSprinting() && (p.isInWater() || p.level().getFluidState(at.below()).is(FluidTags.WATER))) {
            if (s.water==null) s.water=p.position();
            if (s.water.distanceToSqr(p.position())>=12*12) prove(p,6);
            if (active(p,6) && !p.isUnderWater() && s.airTicks++<6 && p.getDeltaMovement().y<0) {
                p.setDeltaMovement(p.getDeltaMovement().multiply(1,0,1).add(0,.15,0));p.hurtMarked=true;
            }
        } else s.water=null;
        if (p.horizontalCollision && !p.onGround() && p.isSprinting() && s.landed && active(p,6)) {
            s.landed=false; p.setDeltaMovement(p.getDeltaMovement().add(0,.42,0));p.hurtMarked=true;
            if (p.getY()>130) trial(p,6,5);
        }
        if (p.getY()>150 && p.onGround() && s.steps>=4) prove(p,7);
        if (active(p,7) && !p.onGround() && p.isShiftKeyDown() && p.getDeltaMovement().y<0 && s.landed) {
            for (Entity e:p.level().getEntities(p,p.getBoundingBox().inflate(.65).move(0,-.6,0))) {
                if (e.getY()<=p.getY() && (e instanceof AbstractArrow || e instanceof net.minecraft.world.entity.item.FallingBlockEntity
                        || e instanceof LivingEntity l && enemy(p,l))) {
                    p.setDeltaMovement(p.getDeltaMovement().multiply(1,0,1).add(0,.58,0));p.hurtMarked=true;s.landed=false;break;
                }
            }
        }
    }
}
