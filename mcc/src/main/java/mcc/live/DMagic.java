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

import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.*;
import io.redspace.ironsspellbooks.api.spells.*;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.neoforged.neoforge.network.PacketDistributor;
import com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile;

/** No spell dispatch from damage events. Every generated pulse uses the shared derived-hit guard. */
final class DMagic {
    private static final class Flow {
        String last="";
        Set<String> rotation=new LinkedHashSet<>(), schools=new HashSet<>();
        long lastCast=-600, lastCombat=-600, zoneEnd, lastElement=-600, groundAt, sigilUntil, lastShock, storedAt;
        int element, heat, lightning, shots, carried;
        float reserve, blood, preMana;
        UUID target;
        Vec3 site, zone, rod, crystal;
        long crystalUntil;
        int zoneType;
        boolean grounded;
    }
    private static final Map<ServerPlayer,Flow> flows=new WeakHashMap<>();
    private static Flow flow(ServerPlayer p){return flows.computeIfAbsent(p,k->new Flow());}
    static void clear(ServerPlayer p){flows.remove(p);}
    static MagicData mana(ServerPlayer p){return MagicData.getPlayerMagicData(p);}
    // Iron's 3.16.5 passes its mutable map directly to the asynchronous encoder.
    // A second cast (or cooldown removal) can otherwise invalidate a pending packet.
    private static void syncCooldowns(ServerPlayer p) {
        var snapshot=new io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns();
        mana(p).getPlayerCooldowns().getSpellCooldowns().forEach((spell,cd)->
                snapshot.addCooldown(spell,cd.getSpellCooldown(),cd.getCooldownRemaining()));
        snapshot.syncToPlayer(p);
    }
    static float max(ServerPlayer p){return (float)p.getAttributeValue(AttributeRegistry.MAX_MANA);}
    static void refund(ServerPlayer p,float amount) {
        if (amount<=0 || TY.equals(Mcc.origin(p))) return;
        var data=mana(p);
        if (data.getMana()>=max(p)) return;
        data.setMana(Math.min(max(p),data.getMana()+amount));
        PacketDistributor.sendToPlayer(p,new SyncManaPacket(data));
    }
    private static boolean small(String id) {
        return switch(id) {
            case "irons_spellbooks:magic_missile","irons_spellbooks:icicle","irons_spellbooks:firebolt","irons_spellbooks:fire_arrow",
                    "irons_spellbooks:ice_spikes","irons_spellbooks:lightning_lance","irons_spellbooks:blood_slash" -> true;
            default -> false;
        };
    }
    private static int element(SchoolType school) {
        if (school==SchoolRegistry.FIRE.get()) return 67;
        if (school==SchoolRegistry.ICE.get()) return 71;
        if (school==SchoolRegistry.LIGHTNING.get()) return 75;
        return 0;
    }
    static void cast(ServerPlayer p,SpellOnCastEvent e) {
        if (TY.equals(Mcc.origin(p)) || e.getManaCost()<=0 || e.getCastSource()!=CastSource.SPELLBOOK ||
                mana(p).getPlayerRecasts().hasRecastForSpell(e.getSpellId())) return;
        Flow f=flow(p); long t=now(p);
        String id=e.getSpellId();
        boolean low=small(id);
        int cost=e.getManaCost(), saved=0;
        f.preMana=mana(p).getMana();
        if (t-f.lastCast>160 || !low || id.equals(f.last)) { f.rotation.clear(); f.schools.clear(); }
        if (low) {
            boolean next=!id.equals(f.last) && small(f.last) && t-f.lastCast<=160;
            if (!f.rotation.add(id)) {f.rotation.clear();f.rotation.add(id);f.schools.clear();}
            f.schools.add(e.getSchoolType().getId().toString());
            if (f.rotation.size()>=3) prove(p,59);
            if (f.rotation.size()>=4) {prove(p,60);trial(p,59,4);}
            if (f.rotation.size()>=3 && f.schools.size()>=3) {
                prove(p,61);
                if (active(p,61) && trigger(p,"extraSpell",160)) {
                    // Restore one already paid small spell. The repeat must be cast and paid for normally.
                    var cds=mana(p).getPlayerCooldowns();
                    if (cds.removeCooldown(f.last)) {
                        syncCooldowns(p); Mcc.tell(p,"千转 · 上一小术可重新施放");
                    }
                    f.carried=active(p,62)?3:0;
                    f.rotation.clear();f.schools.clear();
                }
            }
            if (active(p,59) && next) {
                saved+=Math.max(1,cost/10);
                var cds=mana(p).getPlayerCooldowns();
                var cd=cds.getSpellCooldowns().get(f.last);
                if (cd!=null && cd.getCooldownRemaining()>1) {
                    cd.decrementBy(Math.min(cd.getCooldownRemaining()-1,active(p,60)?10:4));
                    syncCooldowns(p);
                }
            }
            if (active(p,62) && f.carried>0 && next) {saved+=cost/5;f.carried--;}
        } else f.carried=0;
        if (f.preMana>=max(p)*.8 && cost>=40) {trial(p,63,4);prove(p,64);}
        if (active(p,64) && f.reserve>0) {
            int used=Math.min(cost/4,(int)f.reserve);
            saved+=used;f.reserve-=used;
        }
        if (active(p,99) && f.blood>0) {
            int used=Math.min(cost/4,(int)f.blood);
            saved+=used;f.blood-=used;
        }
        if (active(p,66)) {
            if (f.site==null || p.distanceToSqr(f.site)>9 || t-f.lastCast>100) {
                f.site=p.position();f.shots=0;
            }
            if (++f.shots>=2) {saved+=cost/8;f.sigilUntil=t+80;}
        }
        int element=element(e.getSchoolType());
        if (element==67) {
            f.heat=t-f.lastCast<=80?Math.min(4,f.heat+1):1;
            if (active(p,70) && f.heat==4) {
                f.heat=0; zone(p,f,p.pick(10,1,false).getLocation(),70);
            }
        } else f.heat=0;
        if (e.getSchoolType()==SchoolRegistry.BLOOD.get() && p.getHealth()<p.getMaxHealth()*.5) prove(p,98);
        if (saved>0) e.setManaCost(Math.max(1,cost-Math.min(saved,cost/2)));
        f.last=id; f.lastCast=t;
    }
    static void use(ServerPlayer p,PlayerInteractEvent.RightClickBlock e) {
        if (TY.equals(Mcc.origin(p))) return;
        var level=p.serverLevel(); var b=level.getBlockState(e.getPos()); var j=journal(p);
        if (e.getItemStack().is(Items.HEART_OF_THE_SEA) && level.getBlockEntity(e.getPos()) instanceof SourceJarTile jar
                && jar.getSource()>0) prove(p,63);
        if (b.is(Blocks.LIGHTNING_ROD) && level.isThundering() && level.canSeeSky(e.getPos().above())) {
            flow(p).rod=Vec3.atCenterOf(e.getPos());
            if (b.getValue(LightningRodBlock.POWERED)) {prove(p,75);j.putBoolean("chargedRod",true);}
        }
        if (e.getItemStack().is(Items.SPYGLASS) && b.is(Blocks.CARTOGRAPHY_TABLE) && !level.isDay()
                && level.canSeeSky(e.getPos().above()) && DLegacy.building(p,"university")) prove(p,66);
        if (p.isShiftKeyDown() && b.is(Blocks.OBSIDIAN) && e.getItemStack().is(Items.REDSTONE)
                && active(p,98) && !TJ.equals(Mcc.origin(p)) && p.getHealth()>2
                && mana(p).getMana()<max(p)*.25 && trigger(p,"blood",100)) {
            // Iron's rejects insufficient mana before SpellOnCast. Exchange deliberately, before the cast.
            consumed(e);
            float hp=p.getHealth(); p.setHealth(hp-2);
            if (p.getHealth()<=hp-1.99f) refund(p,12);
        }
    }
    static void attack(ServerPlayer p,LivingEntity target,LivingDamageEvent.Pre e) {
        if (TY.equals(Mcc.origin(p))) return;
        if (hammerContact(p,e.getSource()) && target.getTicksFrozen()>0 && active(p,71)
                && (DMartial.heavy(p.getMainHandItem()) || p.getMainHandItem().is(ItemTags.AXES))) {
            e.setNewDamage(e.getNewDamage()*1.24f);
        }
        if (!(e.getSource() instanceof SpellDamageSource src) || src.spell()==null) return;
        Flow f=flow(p);
        double added=0;
        if (active(p,63) && now(p)-f.lastCast<=100 && f.last.equals(src.spell().getSpellId()))
            added+=Math.min(.2,f.preMana/Math.max(1,max(p))*.2);
        if (active(p,77) && element(src.spell().getSchoolType())==75 && f.lightning>0) {
            added+=.1*f.lightning;f.lightning=0;
        }
        if (added>0) e.setNewDamage((float)(e.getNewDamage()*(1+added)));
    }
    static void defend(ServerPlayer p,LivingDamageEvent.Pre e) {
        var f=flow(p);f.lastCombat=now(p);
        if (!(e.getSource().getEntity() instanceof LivingEntity caster) || !enemy(p,caster)
                || TY.equals(Mcc.origin(p)) || !(e.getSource() instanceof SpellDamageSource || e.getSource().is(DamageTypes.INDIRECT_MAGIC)
                || e.getSource().is(DamageTypes.MAGIC))) return;
        if (holds(p,"irons_spellbooks:ancient_knowledge_fragment")) prove(p,65);
        if (active(p,65) && trigger(p,"absorb",40)) {
            refund(p,Math.min(8,e.getNewDamage()*.5f));e.setNewDamage(e.getNewDamage()*.82f);
        }
    }
    static void hit(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (TY.equals(Mcc.origin(p)) || !enemy(p,v)) return;
        var f=flow(p); long t=now(p);f.lastCombat=t;
        var j=journal(p);
        if (hammerContact(p,src) && v.getTicksFrozen()>0 &&
                (DMartial.heavy(p.getMainHandItem()) || p.getMainHandItem().is(ItemTags.AXES))) {
            j.putBoolean("shattered",true);
            if (j.getBoolean("queen")) prove(p,73);
            if (active(p,71)) {
                v.setTicksFrozen(0);
                for (Mob m:enemies(p,v.position(),3)) if (m!=v) frost(m,60);
                if (active(p,73)) {f.crystal=v.position();f.crystalUntil=t+80;}
            }
        }
        if (!(src instanceof SpellDamageSource spell) || spell.spell()==null) return;
        int current=element(spell.spell().getSchoolType());
        if (active(p,99)) f.blood=Math.min(40,f.blood+2);
        if (current==0) return;
        boolean successive=t-f.lastElement<=80;
        if (current==67) {
            if (v.isOnFire() && has(p,Items.BLAZE_POWDER) && (has(p,Items.MAGMA_CREAM)||has(p,Items.MAGMA_BLOCK))) prove(p,68);
            if (v.isOnFire() && successive && f.element==67) trial(p,67,3);
            if (strong(v) && v.isOnFire() && f.heat>=3) prove(p,69);
        } else if (current==71) {
            if (v.canFreeze() && (v.getTicksFrozen()>0 || spell.getFreezeTicks()>0)) {
                if (j.getBoolean("snowRuin")) prove(p,71);
                if (successive && f.element==71 && (has(p,Items.PACKED_ICE) || has(p,Items.ICE)) && has(p,Items.SNOWBALL)) {
                    prove(p,72);trial(p,71,3);
                }
                if (active(p,72)) frost(v,100);
                if (p.getY()>130 && p.level().getBiome(p.blockPosition()).value().coldEnoughToSnow(p.blockPosition())
                        && strong(v) && j.getBoolean("shattered")) prove(p,74);
                if (active(p,74) && trigger(p,"frostField",140)) zone(p,f,v.position(),74);
            }
        } else if (current==75) {
            boolean conductive=v.isInWaterOrRain() || v.getArmorValue()>=6 ||
                    (f.rod!=null && f.rod.distanceToSqr(v.position())<36);
            if (conductive) {prove(p,76);trial(p,75,3);}
            if (p.level().isThundering() && p.level().canSeeSky(v.blockPosition()) && f.lightning>0) prove(p,77);
            if (conductive && active(p,76) && trigger(p,"conduct",20)) {
                int left=3;
                for (Mob m:enemies(p,v.position(),5)) if (m!=v && (m.isInWaterOrRain() || m.getArmorValue()>0)) {
                    discharge(p,m,3);
                    if (--left<=0) break;
                }
            }
        }
        if (successive && f.element!=current && v.getUUID().equals(f.target)) {
            prove(p,78);
            if (active(p,78) && trigger(p,"reaction",40)) {
                int both=f.element+current;
                if (both==138) {v.clearFire();frost(v,80);p.serverLevel().sendParticles(ParticleTypes.CLOUD,v.getX(),v.getY()+1,v.getZ(),12,.4,.4,.4,.02);}
                if (both==146 || both==142) for (Mob m:enemies(p,v.position(),3)) if (m!=v) {
                    if (both==146) frost(m,60);
                    discharge(p,m,both==142?4:2);
                }
            }
        }
        f.lastElement=t; f.target=v.getUUID(); f.element=current;
    }
    private static boolean hammerContact(ServerPlayer p,DamageSource src) {
        return meleeHit(p,src) || (TJ.equals(Mcc.origin(p)) && src.getDirectEntity()==p && src.is(DamageTypes.INDIRECT_MAGIC));
    }
    static void ignite(ServerPlayer p,LivingEntity v) {
        if (active(p,69) && trigger(p,"embers",80)) zone(p,flow(p),v.position(),69);
    }
    private static void zone(ServerPlayer p,Flow f,Vec3 pos,int kind) {
        f.zone=pos; f.zoneEnd=now(p)+80; f.zoneType=kind;
    }
    private static void frost(Mob m,int ticks) {frost((LivingEntity)m,ticks);}
    private static void frost(LivingEntity m,int ticks) {
        if (!m.canFreeze()) return;
        m.setTicksFrozen(Math.min(200,m.getTicksFrozen()+ticks));
        buff(m,MobEffects.MOVEMENT_SLOWDOWN,40,boss(m)?0:1);
    }
    private static void discharge(ServerPlayer p,Mob m,float amount) {
        p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK,m.getX(),m.getY()+1,m.getZ(),8,.3,.35,.3,.02);
        Mcc.hit(p,m,amount);
    }
    static void kill(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (!enemy(p,v) || TY.equals(Mcc.origin(p))) return;
        var f=flow(p);var j=journal(p);
        if (type(v).equals("twilightforest:hydra")) prove(p,69);
        if (type(v).equals("cataclysm:ignis")) prove(p,70);
        if (type(v).equals("twilightforest:snow_queen")) {j.putBoolean("queen",true);if(j.getBoolean("shattered")) prove(p,73);}
        if (v.isOnFire() && active(p,68)) for (Mob m:enemies(p,v.position(),4)) if (m!=v && !m.isOnFire()) {
            m.igniteForSeconds(3);break;
        }
        if (src instanceof SpellDamageSource spell && spell.spell()!=null) {
            if (boss(v) && small(spell.spell().getSpellId())) prove(p,62);
            if (strong(v) && spell.spell().getSchoolType()==SchoolRegistry.BLOOD.get()) prove(p,99);
            if (active(p,99)) f.blood=Math.min(40,f.blood+8);
        }
    }
    static void tick(ServerPlayer p) {
        if (TY.equals(Mcc.origin(p))) return;
        Flow f=flow(p);long t=now(p);
        if (f.rod!=null && level(p,75)==0 && p.level().isThundering() && p.distanceToSqr(f.rod)<24*24) {
            var at=BlockPos.containing(f.rod);
            if (p.level().isLoaded(at)) {
                var rod=p.level().getBlockState(at);
                if (rod.is(Blocks.LIGHTNING_ROD) && rod.getValue(LightningRodBlock.POWERED)) prove(p,75);
            }
        }
        if (f.crystal!=null && t<f.crystalUntil && active(p,74) && p.distanceToSqr(f.crystal)<32*32) {
            for (var shot:p.level().getEntitiesOfClass(io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile.class,
                    new AABB(f.crystal,f.crystal).inflate(1.8))) {
                if (shot.getOwner()!=p || shot.getPersistentData().getBoolean("mccRefracted") ||
                        !(shot instanceof io.redspace.ironsspellbooks.entity.spells.icicle.IcicleProjectile ||
                                shot instanceof io.redspace.ironsspellbooks.entity.spells.magic_missile.MagicMissileProjectile)) continue;
                for (Mob m:enemies(p,f.crystal,7)) {
                    if (!m.hasLineOfSight(shot) || m.distanceToSqr(shot)<1) continue;
                    shot.setDeltaMovement(m.getEyePosition().subtract(shot.position()).normalize().scale(shot.getDeltaMovement().length()));
                    shot.getPersistentData().putBoolean("mccRefracted",true);shot.hurtMarked=true;break;
                }
            }
        }
        if (p.tickCount%10!=0) return;
        if (level(p,58)>0 && level(p,71)==0 && p.tickCount%40==0 &&
                p.serverLevel().structureManager().getStructureWithPieceAt(p.blockPosition(),h->h.is(BuiltinStructures.IGLOO)).isValid())
            journal(p).putBoolean("snowRuin",true);
        if (p.level().isThundering() && p.level().canSeeSky(p.blockPosition()) && p.tickCount%40==0) {
            f.lightning=Math.min(3,f.lightning+1);
            if (active(p,77) && f.lightning>=3) for (Mob mob:enemies(p,p.position(),8)) {
                if (mob.getTarget()!=p) continue;
                f.lightning=0;discharge(p,mob,5);break;
            }
        }
        if (active(p,64) && t-f.lastCombat>120 && mana(p).getMana()>=max(p)-.1f) {
            f.reserve=Math.min(max(p)*.2f,f.reserve+1); f.storedAt=t;
        } else if (t-f.storedAt>400 || !active(p,64)) f.reserve=0;
        if (!active(p,99)) f.blood=0;
        if (f.crystal!=null && f.crystalUntil>t && active(p,73)) {
            for (Mob m:enemies(p,f.crystal,1.8)) frost(m,40);
            p.serverLevel().sendParticles(ParticleTypes.SNOWFLAKE,f.crystal.x,f.crystal.y+1,f.crystal.z,5,.2,.3,.2,.01);
        }
        if (f.zone!=null && t<f.zoneEnd && active(p,f.zoneType) && p.distanceToSqr(f.zone)<24*24) {
            boolean ice=f.zoneType==74;
            p.serverLevel().sendParticles(ice?ParticleTypes.SNOWFLAKE:ParticleTypes.FLAME,f.zone.x,f.zone.y+.5,f.zone.z,12,1.5,.3,1.5,.01);
            for (Mob m:enemies(p,f.zone,3.5)) {
                if (ice) frost(m,30);
                else if (t%20==0) {m.igniteForSeconds(2);Mcc.hit(p,m,f.zoneType==70?4:2);}
            }
        }
        if (f.sigilUntil>t && f.site!=null && active(p,66))
            p.serverLevel().sendParticles(ParticleTypes.END_ROD,f.site.x,f.site.y+.15,f.site.z,5,1,.05,1,.01);
    }
}
