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
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import static mcc.live.Practice.*;
import static mcc.live.DStudy.*;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import io.redspace.ironsspellbooks.api.events.*;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.entity.mobs.*;
import io.redspace.ironsspellbooks.entity.spells.summoned_weapons.SummonedWeaponEntity;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;

/** Each transient reference is scoped to one player and one dimension. No item clones or fake citizens. */
final class DSpirits {
    private record Pending(UUID id,long expires) {}
    private record Flight(Vec3 from,Vec3 end,long at,String blade,boolean launchHit) {}
    private static class Bond {
        List<Pending> pending=new ArrayList<>();
        List<Flight> flights=new ArrayList<>();
        Map<UUID,Float> solo=new HashMap<>();
        final Map<UUID,Long> renewal=new HashMap<>();
        UUID lifted, companion, lastAttacked, spirit, lastFoe;
        long liftEnd, companionAt, lastHelp, lastContact, blinkAt, shadowUntil, soulUntil, lastRescue;
        boolean rodeBlade;
        Vec3 start,blinkFrom,blinkTo,shadow,trip;
        boolean dodging;
        float souls;
    }
    private static final Map<ServerPlayer,Bond> bonds=new WeakHashMap<>();
    private static Bond bond(ServerPlayer p){return bonds.computeIfAbsent(p,k->new Bond());}
    static void clear(ServerPlayer p){bonds.remove(p);}
    private static boolean ours(ServerPlayer p,LivingEntity v) {
        if (v instanceof IMagicSummon summon) return summon.getSummoner()==p && !TY.equals(Mcc.origin(p));
        return v instanceof TamableAnimal pet && pet.isTame() && p.getUUID().equals(pet.getOwnerUUID());
    }
    private static boolean patient(ServerPlayer p,LivingEntity v) {
        if (!v.isAlive() || v.isSpectator()) return false;
        if (v instanceof AbstractEntityCitizen c) {
            var colony=DLegacy.colony(p);
            return colony!=null && c.getCitizenData()!=null && colony.getCitizenManager().getCitizens().contains(c.getCitizenData());
        }
        return v==p || v instanceof Villager || p.isAlliedTo(v) || ours(p,v);
    }
    private static List<LivingEntity> team(ServerPlayer p,Vec3 at,double radius) {
        return p.level().getEntitiesOfClass(LivingEntity.class,new AABB(at,at).inflate(radius),
                v->v.distanceToSqr(at)<=radius*radius && patient(p,v));
    }
    private static List<Mob> pets(ServerPlayer p) {
        return p.level().getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(16),m->m.isAlive() && ours(p,m));
    }
    static void toss(ServerPlayer p,ItemEntity item) {
        if (!p.isShiftKeyDown() || !item.getItem().is(Items.FEATHER) || TY.equals(Mcc.origin(p))) return;
        Bond b=bond(p);b.lifted=item.getUUID();b.liftEnd=now(p)+100;b.start=item.position();
        Mcc.tell(p,"驭物 · 潜行引导羽毛，将它放到两格以外的标靶上。");
    }
    private static void carry(ServerPlayer p,Bond b) {
        if (b.lifted==null) return;
        if (now(p)>b.liftEnd || !p.isShiftKeyDown() || !(p.serverLevel().getEntity(b.lifted) instanceof ItemEntity item)
                || !item.isAlive() || !item.getItem().is(Items.FEATHER) || item.getOwner()!=p || p.distanceToSqr(item)>144) {
            b.lifted=null;return;
        }
        boolean stable=active(p,79);
        HitResult ray=p.pick(stable?10:5,1,false);
        Vec3 goal=ray.getLocation().add(0,.15,0);
        if (ray instanceof BlockHitResult block && ray.getType()==HitResult.Type.BLOCK
                && block.getDirection()==Direction.UP && p.level().getBlockState(block.getBlockPos()).is(Blocks.TARGET)
                && goal.distanceToSqr(b.start)>=4 && item.distanceToSqr(goal)<.5) {
            double range=b.start.distanceTo(goal);
            item.setDeltaMovement(Vec3.ZERO); item.hurtMarked=true;
            prove(p,79);
            if (stable && range>=6) trial(p,79,4);
            b.lifted=null;return;
        }
        Vec3 velocity=goal.subtract(item.position()).scale(stable?.38:.23);
        if (velocity.lengthSqr()>1) velocity=velocity.normalize();
        item.setDeltaMovement(velocity.add(0,.04,0));item.hurtMarked=true;
    }
    static void blink(ServerPlayer p,EntityTeleportEvent e) {
        if (TY.equals(Mcc.origin(p)) || e.getTarget().distanceToSqr(e.getPrev())<4) return;
        Bond b=bond(p);b.blinkAt=now(p)+1;b.blinkFrom=e.getPrev();b.blinkTo=e.getTarget();
        b.dodging=!enemies(p,p.position(),5).isEmpty();
        if (e instanceof EntityTeleportEvent.EnderPearl) b.blinkAt=-(now(p)+1);
    }
    private static void confirmBlink(ServerPlayer p,Bond b) {
        long t=now(p);
        if (b.blinkAt!=0 && t>=Math.abs(b.blinkAt)) {
            boolean pearl=b.blinkAt<0; b.blinkAt=0;
            if (p.distanceToSqr(b.blinkTo)>4 || p.distanceToSqr(b.blinkFrom)<4) return;
            if (pearl) prove(p,80);
            if (b.dodging || p.distanceToSqr(b.blinkFrom)>=24*24) prove(p,81);
            if (Mcc.data(p).getBoolean("legacy_07") && b.dodging) prove(p,82);
            if (active(p,80)) buff(p,MobEffects.MOVEMENT_SPEED,50,0);
            if (active(p,81)) {b.shadow=b.blinkFrom;b.shadowUntil=t+100;}
        }
        if (b.shadow!=null && (!active(p,81) || t>b.shadowUntil || p.distanceToSqr(b.shadow)>48*48)) b.shadow=null;
        if (b.shadow==null || t%5!=0) return;
        Vec3 pos=b.shadow;
        p.serverLevel().sendParticles(ParticleTypes.PORTAL,pos.x,pos.y+1,pos.z,12,.25,.7,.25,.05);
        for (Mob m:enemies(p,pos,5)) if (m.getTarget()==p && !boss(m))
            m.getNavigation().moveTo(pos.x,pos.y,pos.z,1.0);
    }
    static void launch(ServerPlayer p,AbstractArrow arrow) {
        Bond b=bond(p);
        if (active(p,83) && p.isShiftKeyDown() && b.shadow!=null && now(p)<=b.shadowUntil
                && safe(p,b.shadow) && p.distanceToSqr(b.shadow)<32*32) {
            Vec3 exit=b.shadow.add(0,1.25,0);
            if (p.level().noCollision(arrow,arrow.getBoundingBox().move(exit.subtract(arrow.position())))) {
                arrow.setPos(exit); b.shadow=null;
            }
        }
    }
    static void summon(ServerPlayer p,LivingEntity v) {
        if (TY.equals(Mcc.origin(p)) || v==null) return;
        Bond b=bond(p); if (b.pending.size()<24) b.pending.add(new Pending(v.getUUID(),now(p)+10));
    }
    private static void confirmSummons(ServerPlayer p,Bond b,long t) {
        for (var it=b.pending.iterator();it.hasNext();) {
            var x=it.next();
            if (t>x.expires) {it.remove();continue;}
            if (!(p.serverLevel().getEntity(x.id) instanceof LivingEntity v) || !v.isAlive()
                    || !(v instanceof IMagicSummon pet) || pet.getSummoner()!=p) continue;
            it.remove();
            prove(p,86);
            if (active(p,86)) buff(v,MobEffects.DAMAGE_RESISTANCE,200,0);
            if (distinct(p,"spirits",type(v),3)>=2 && (hasPair(p,90) || Mcc.data(p).getBoolean("legacy_06"))) prove(p,90);
            if (active(p,91) && b.souls>0 && t<b.soulUntil) {
                buff(v,MobEffects.DAMAGE_BOOST,160,0);b.souls=0;
            }
        }
    }
    static void tame(ServerPlayer p,Animal animal) {
        distinct(p,"tamed",type(animal),4);
    }
    static void use(ServerPlayer p,PlayerInteractEvent.RightClickBlock e) {
        if (!p.isShiftKeyDown()) return;
        Bond b=bond(p); long t=now(p);
        if (active(p,82) && e.getItemStack().is(Items.ECHO_SHARD) && b.shadow!=null && t<=b.shadowUntil
                && safe(p,b.shadow) && safe(p,p.position()) && !p.isPassenger() && trigger(p,"shadow",100)) {
            Vec3 old=p.position(), dest=b.shadow;
            p.teleportTo(dest.x,dest.y,dest.z);b.shadow=old;
            if (p.level().dimension()==Level.END && p.distanceToSqr(dest)<1) prove(p,83);
            consumed(e);return;
        }
        Block block=p.level().getBlockState(e.getPos()).getBlock();
        if (block==Blocks.SOUL_SAND && e.getItemStack().is(Items.BONE) && p.getOffhandItem().is(Items.WRITTEN_BOOK)
                && level(p,90)>0 && !TY.equals(Mcc.origin(p))) {
            for (Mob m:pets(p)) {
                if (!(m instanceof SummonedSkeleton || m instanceof SummonedVex || m instanceof SummonedZombie)
                        || m.distanceToSqr(p)>16 || m.isPassenger() || m.isVehicle() || m.hasCustomName()) continue;
                io.redspace.ironsspellbooks.capabilities.magic.SummonManager.removeSummon(m);
                m.discard();prove(p,91);consumed(e);
                if (active(p,91)) {b.souls=1;b.soulUntil=t+300;}
                Mcc.tell(p,"祭魂 · 送别己方临时亡灵。");return;
            }
        }
        if (block==Blocks.TARGET && sword(e.getItemStack()) && p.getOffhandItem().is(Items.AMETHYST_SHARD)
                && level(p,79)>0 && !TY.equals(Mcc.origin(p))) {
            fly(p,Vec3.atCenterOf(e.getPos()));consumed(e);
        }
    }
    static void release(ServerPlayer p,PlayerInteractEvent.RightClickItem e) {
        if (e.getHand()!=InteractionHand.MAIN_HAND || !p.isShiftKeyDown() || !sword(e.getItemStack()) ||
                !p.getOffhandItem().is(Items.AMETHYST_SHARD) || level(p,79)==0 || TY.equals(Mcc.origin(p))) return;
        fly(p,p.pick(active(p,84)&&level(p,84)>=2?16:10,1,false).getLocation());
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
    }
    private static void fly(ServerPlayer p,Vec3 goal) {
        if (goal.distanceToSqr(p.getEyePosition())<4 || !trigger(p,"flyingSword",26)) return;
        String blade=item(p.getMainHandItem());
        if (!active(p,84) && !p.level().getBlockState(BlockPos.containing(goal)).is(Blocks.TARGET)) {
            Mcc.tell(p,"先用剑指向标靶，练习飞剑复返。");return;
        }
        Bond b=bond(p); Vec3 start=p.getEyePosition();
        boolean first=active(p,84) && slash(p,start,goal,false);
        b.flights.add(new Flight(start,goal,now(p)+(level(p,84)>=2?7:12),blade,first));
        trace(p,start,goal);
        p.getMainHandItem().hurtAndBreak(1,p,EquipmentSlot.MAINHAND);
    }
    private static void trace(ServerPlayer p,Vec3 a,Vec3 b) {
        for (int i=0;i<=12;i++) {
            Vec3 point=a.lerp(b,i/12.0);
            p.serverLevel().sendParticles(ParticleTypes.ENCHANTED_HIT,point.x,point.y,point.z,1,.02,.02,.02,.01);
        }
    }
    private static boolean slash(ServerPlayer p,Vec3 a,Vec3 z,boolean back) {
        Vec3 end=p.level().clip(new ClipContext(a,z,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
        int max=level(p,84)>=3?3:1;boolean hit=false;
        for (Mob m:enemies(p,p.position(),18)) {
            if (m.getBoundingBox().inflate(level(p,84)>=4?.85:.35).clip(a,end).isEmpty()) continue;
            float value=back?level(p,84)>=5?10:6:4;
            boolean solo=boss(m) && m.getHealth()==bond(p).solo.getOrDefault(m.getUUID(),m.getMaxHealth());
            if (Mcc.hit(p,m,value)) {
                hit=true;
                if (solo && !m.isAlive()) trial(p,84,5);
                if (solo && m.isAlive()) bond(p).solo.put(m.getUUID(),m.getHealth());
                else bond(p).solo.remove(m.getUUID());
            }
            if (--max<=0) break;
        }
        return hit;
    }
    private static void returning(ServerPlayer p,Bond b,long t) {
        for (var it=b.flights.iterator();it.hasNext();) {
            Flight flight=it.next(); if(t<flight.at) continue;
            it.remove();
            if (!flight.blade.equals(item(p.getMainHandItem())) || p.distanceToSqr(flight.end)>20*20) continue;
            Vec3 to=p.getEyePosition();trace(p,flight.end,to);
            if (level(p,84)==0) {prove(p,84);continue;}
            if (!active(p,84)) continue;
            boolean hit=slash(p,flight.end,to,true);
            if (hit && active(p,85) && bound(p) && trigger(p,"seek",60)) {
                List<Mob> foes=enemies(p,p.position(),12);
                foes.sort(Comparator.comparingDouble(m->m.distanceToSqr(flight.end)));
                int swords=2;
                for (Mob foe:foes) if (foe.getTarget()==p) {
                    trace(p,p.getEyePosition(),foe.getEyePosition());
                    Mcc.hit(p,foe,5);
                    if (--swords==0) break;
                }
            }
            if (hit) trial(p,84,2);
            if (hit && flight.launchHit) trial(p,84,3);
            if (hit && flight.blade.equals("tconstruct:sword") && DLegacy.made(p,p.getMainHandItem())) {
                trial(p,84,4);prove(p,85);
                net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,p.getMainHandItem(),
                        n->n.putUUID("mccFlight",p.getUUID()));
                journal(p).putString("boundBlade",flight.blade);
            }
        }
    }
    private static ServerPlayer master(Entity entity) {
        if (entity instanceof IMagicSummon summon && summon.getSummoner() instanceof ServerPlayer p) return p;
        if (entity instanceof TamableAnimal pet && pet.getOwner() instanceof ServerPlayer p) return p;
        return null;
    }
    static void assist(LivingEntity v,DamageSource src,float dealt) {
        ServerPlayer p=master(src.getEntity());
        if (p==null || !eligible(p) || !enemy(p,v) || !(src.getEntity() instanceof LivingEntity a) || !ours(p,a)) return;
        Bond b=bond(p);
        if (v.getUUID().equals(b.lastFoe) && now(p)-b.lastContact<=120) {
            if (a instanceof TamableAnimal && journal(p).getCompound("tamed").size()>=2) prove(p,51);
            if (active(p,52)) buff(a,MobEffects.DAMAGE_BOOST,60,0);
            if (active(p,90) && trigger(p,"chorus",80)) {
                for (Mob partner:pets(p)) if (partner.getType()!=a.getType() && partner.getHealth()<partner.getMaxHealth()) {
                    partner.heal(2);break;
                }
            }
            if (a.getUUID().equals(b.companion)) {
                b.lastAttacked=v.getUUID();b.lastHelp=now(p);
                if (active(p,89) && strong(v)) {
                    var known=journal(p).getCompound("bondVictims");
                    if (!known.contains(type(v)) && known.size()<5) {
                        known.putBoolean(type(v),true);journal(p).put("bondVictims",known);
                        buff(a,MobEffects.DAMAGE_RESISTANCE,120,0);
                    }
                }
            }
            if (active(p,89) && a.getUUID().equals(b.companion) && trigger(p,"partner",80)) {
                for (Mob m:enemies(p,v.position(),4)) if (m!=v) {Mcc.hit(p,m,Math.min(6,dealt));break;}
            }
            if (distinct(p,"assistTypes",type(a),3)>=2 && pets(p).stream().map(DStudy::type).distinct().count()>=2) prove(p,92);
            if (strong(v) && pets(p).size()>=2 && level(p,92)>0) trial(p,92,5);
        }
    }
    static void petKill(DamageSource src,LivingEntity v) {
        ServerPlayer p=master(src.getEntity());
        if (p==null || !eligible(p) || !enemy(p,v) || !strong(v)) return;
        Bond b=bond(p);
        if (v.getUUID().equals(b.lastFoe) && now(p)-b.lastContact<=120) companionWin(p,v,src.getEntity());
    }
    static void companionWin(ServerPlayer p,LivingEntity v,Entity partner) {
        if (partner instanceof IMagicSummon && pets(p).stream().filter(a->a instanceof IMagicSummon).count()==1 && !TY.equals(Mcc.origin(p))) {
            prove(p,87);trial(p,87,4);
        }
        if (partner instanceof TamableAnimal) trial(p,51,4);
        if (boss(v) && partner.getUUID().equals(bond(p).companion)) prove(p,89);
    }
    static void hit(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (!enemy(p,v)) return;
        Bond b=bond(p);b.lastFoe=v.getUUID();b.lastContact=now(p);
        if (active(p,51) && v.isAlive() && !(v instanceof IMagicSummon))
            for (Mob m:pets(p)) if (m instanceof TamableAnimal pet && !pet.isOrderedToSit() && pet.canAttack(v)) pet.setTarget(v);
        if (active(p,88) && trigger(p,"share",60)) {
            if (b.companion!=null && p.serverLevel().getEntity(b.companion) instanceof LivingEntity ally && ours(p,ally)
                    && p.distanceToSqr(ally)<16*16) {
                buff(ally,MobEffects.MOVEMENT_SPEED,60,0);buff(p,MobEffects.MOVEMENT_SPEED,60,0);
            }
        }
        if (Mcc.population(p)>=10 && DLegacy.building(p,"barracks") && v instanceof Mob foe &&
                foe.getTarget()!=null && foe.getTarget()!=p && patient(p,foe.getTarget())) prove(p,52);
    }
    static void attack(ServerPlayer p,LivingEntity v,LivingDamageEvent.Pre e) {
        Bond b=bond(p);
        if (active(p,89) && v.getUUID().equals(b.lastAttacked) && now(p)-b.lastHelp<=40) {
            b.lastAttacked=null;
            e.setNewDamage(e.getNewDamage()*(1.1f+.02f*journal(p).getCompound("bondVictims").size()));
        }
        if (active(p,91) && b.souls>0 && now(p)<=b.soulUntil && e.getSource() instanceof SpellDamageSource) {
            b.souls=0;e.setNewDamage(e.getNewDamage()*1.25f);
        }
    }
    static void protect(LivingEntity v,LivingDamageEvent.Pre e) {
        ServerPlayer p=master(e.getSource().getEntity());
        if (p!=null && eligible(p) && enemy(p,v) && e.getSource().getEntity() instanceof IMagicSummon && !TY.equals(Mcc.origin(p))) {
            List<Mob> crew=pets(p);
            if (active(p,87) && crew.stream().filter(a->a instanceof IMagicSummon).count()==1) e.setNewDamage(e.getNewDamage()*1.22f);
            if (active(p,90) && crew.stream().map(DStudy::type).distinct().count()>=2) e.setNewDamage(e.getNewDamage()*1.15f);
        }
        if (v instanceof ServerPlayer owner && eligible(owner) && active(owner,85) && e.getSource().getDirectEntity() instanceof AbstractArrow
                && bound(owner) && trigger(owner,"bladeGuard",60)) {
            e.setNewDamage(0);
            owner.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK,owner.getX(),owner.getY()+1,owner.getZ(),2,.3,.2,.3,0);
        }
    }
    static boolean bound(ServerPlayer p) {
        var hand=p.getMainHandItem();
        if (!journal(p).getString("boundBlade").equals(item(hand))) return false;
        var tag=hand.getOrDefault(DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        return tag.hasUUID("mccFlight") && tag.getUUID("mccFlight").equals(p.getUUID());
    }
    static void kill(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (!enemy(p,v) || !strong(v)) return;
        for (Mob pet:pets(p)) if (pet.getLastHurtMob()==v && pet.tickCount-pet.getLastHurtMobTimestamp()<=120)
            companionWin(p,v,pet);
    }
    static void medicine(ServerPlayer p,PlayerInteractEvent.EntityInteract e) {
        if (!p.isShiftKeyDown() || e.getHand()!=InteractionHand.MAIN_HAND || !(e.getTarget() instanceof LivingEntity v)
                || !patient(p,v) || v==p || p.distanceToSqr(v)>16) return;
        ItemStack stack=e.getItemStack();
        if (stack.is(Items.NAME_TAG) && ours(p,v) && level(p,88)>0) {
            var j=journal(p);
            if (!j.hasUUID("chosen") || !v.getUUID().equals(j.getUUID("chosen"))) j.remove("bondVictims");
            j.putUUID("chosen",v.getUUID());
            bond(p).companion=v.getUUID();bond(p).trip=p.position();bond(p).companionAt=now(p);
            e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
            Mcc.tell(p,"本命伙伴 · "+v.getName().getString());return;
        }
        if (!(stack.is(Items.HONEY_BOTTLE)||stack.is(Items.MILK_BUCKET)||stack.is(Items.GOLDEN_CARROT))) return;
        boolean injured=v.getHealth()<v.getMaxHealth();
        var illness=v.getActiveEffects().stream().filter(a->a.getEffect().value().getCategory()==MobEffectCategory.HARMFUL)
                .filter(a->Set.of(MobEffects.POISON,MobEffects.WEAKNESS,MobEffects.MOVEMENT_SLOWDOWN,MobEffects.HUNGER,
                        MobEffects.DIG_SLOWDOWN,MobEffects.WITHER).contains(a.getEffect())).findFirst();
        if ((!injured && illness.isEmpty()) || !trigger(p,"treat",20)) return;
        boolean critical=v.getHealth()<v.getMaxHealth()*.25f;
        if (active(p,95)) Mcc.tell(p,"青囊 · "+v.getName().getString()+" 气血 "+Math.round(v.getHealth())+"/"+Math.round(v.getMaxHealth()));
        Item returned=stack.is(Items.HONEY_BOTTLE)?Items.GLASS_BOTTLE:stack.is(Items.MILK_BUCKET)?Items.BUCKET:Items.AIR;
        stack.shrink(1);if(returned!=Items.AIR) p.getInventory().placeItemBackInInventory(new ItemStack(returned));
        e.setCancellationResult(InteractionResult.SUCCESS);e.setCanceled(true);
        float before=v.getHealth();
        v.heal(active(p,97)?8:active(p,95)?6:4);
        if (illness.isPresent() && v.removeEffect(illness.get().getEffect()))
            distinct(p,"cures",illness.get().getEffect().getRegisteredName(),6);
        if (v.getHealth()>before || illness.isPresent()) {
            if (v instanceof Villager || v instanceof AbstractEntityCitizen) prove(p,95);
            if (journal(p).getCompound("cures").size()>=2 && DLegacy.building(p,"hospital")) prove(p,96);
            int treated=distinct(p,"rescues",v.getUUID().toString(),8);
            if (critical && treated>=5) prove(p,97);
            if (active(p,96)) {
                buff(v,MobEffects.REGENERATION,100,0);
                int others=active(p,97)&&critical?3:1;
                for (LivingEntity ally:team(p,v.position(),5)) if (ally!=v && ally.getHealth()<ally.getMaxHealth()) {
                    buff(ally,MobEffects.REGENERATION,60,0);if (--others==0) break;
                }
            }
            if (Mcc.data(p).getBoolean("crowned") && v instanceof AbstractEntityCitizen) {
                journal(p).putBoolean("royalShelter",true);prove(p,93);
            }
        }
    }
    static void heal(ServerPlayer p,SpellHealEvent e) {
        LivingEntity v=e.getTargetEntity();
        if (v==null || !patient(p,v) || e.getHealAmount()<=0 || TY.equals(Mcc.origin(p))) return;
        if (e.getSchoolType()==SchoolRegistry.HOLY.get() && v.getHealth()<v.getMaxHealth()) prove(p,94);
        if (active(p,94) && v.getHealth()+e.getHealAmount()>v.getMaxHealth()
                && !v.hasEffect(MobEffects.ABSORPTION) && trigger(p,"overflow",160)) buff(v,MobEffects.ABSORPTION,100,0);
    }
    static void tick(ServerPlayer p) {
        Bond b=bond(p);long t=now(p);
        carry(p,b);confirmBlink(p,b);confirmSummons(p,b,t);returning(p,b,t);
        if (p.onGround()) b.rodeBlade=false;
        else if (!b.rodeBlade && active(p,85) && bound(p) && p.isShiftKeyDown() && !p.isPassenger()
                && !p.isInWater() && !p.isFallFlying() && p.getDeltaMovement().y<-.1 && !p.getAbilities().flying
                && p.getOffhandItem().is(Items.AMETHYST_SHARD) && trigger(p,"rideBlade",60)) {
            b.rodeBlade=true;
            p.setDeltaMovement(p.getLookAngle().scale(.8).add(0,.32,0));p.hurtMarked=true;
            trace(p,p.position(),p.position().add(p.getLookAngle().scale(2)));
        }
        if (p.tickCount%20!=0) return;
        if (level(p,92)>=5 || (level(p,92)>0 && hasPair(p,93))) prove(p,93);
        if (p.tickCount%100==0 && level(p,94)==0 && DLegacy.building(p,"hospital")) prove(p,94);
        if (level(p,50)>0 || level(p,86)>0) {
            List<Mob> pets=pets(p);
            if (!pets.isEmpty()) {
                var notes=journal(p);
                boolean fixed=notes.hasUUID("chosen");
                UUID preferred=fixed?notes.getUUID("chosen"):b.companion;
                Mob partner=pets.stream().filter(m->m.getUUID().equals(preferred)).findFirst().orElse(fixed?null:pets.get(0));
                if (partner==null) b.companion=null;
                else if (!partner.getUUID().equals(b.companion)) {
                    b.companion=partner.getUUID();b.trip=p.position();b.companionAt=t;
                } else if (t-b.companionAt>=600 && b.trip.distanceToSqr(p.position())>=64*64) {
                    prove(p,88);
                    if (level(p,88)>0 && !fixed) notes.putUUID("chosen",b.companion);
                }
                if (partner!=null && active(p,92) && pets.size()>=2 && p.hasEffect(MobEffects.REGENERATION)) {
                    b.renewal.values().removeIf(until->t>=until);
                    for (Mob m:pets) if (m.getHealth()<m.getMaxHealth() && !m.hasEffect(MobEffects.REGENERATION)) {
                        // Two heals per five seconds, matching regeneration I for immune summons.
                        if (m.getType().is(EntityTypeTags.IGNORES_POISON_AND_REGEN)) {
                            if (b.renewal.putIfAbsent(m.getUUID(),t+100)==null) m.heal(2F);
                        } else buff(m,MobEffects.REGENERATION,100,0);
                    }
                }
                if (active(p,52) && t-b.lastContact<60) for (Mob m:pets) buff(m,MobEffects.MOVEMENT_SPEED,40,0);
            }
        }
        if (active(p,93) && Mcc.population(p)>=25 && DLegacy.colony(p)!=null)
            for (LivingEntity v:team(p,p.position(),8)) if (v instanceof AbstractEntityCitizen || ours(p,v))
                buff(v,MobEffects.DAMAGE_RESISTANCE,30,0);
    }
}
