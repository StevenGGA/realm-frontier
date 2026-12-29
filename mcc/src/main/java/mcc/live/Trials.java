package mcc.live;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import java.util.*;
import static mcc.live.Arts.*;

final class Trials {
    static final class Storm {
        final long tick;
        final BlockPos rod;
        final int cores;
        UUID result;
        Storm(ServerPlayer p,BlockPos rod) {
            this.rod=rod.immutable();
            tick=time(p);
            cores=p.getInventory().countItem(ItemRegistry.ENERGIZED_CORE.get());
        }
        boolean confirms(ServerPlayer p) {
            return result!=null && time(p)-tick<=1 && p.level().isLoaded(rod)
                && !p.level().getBlockState(rod).is(Blocks.LIGHTNING_ROD)
                && p.getInventory().countItem(ItemRegistry.ENERGIZED_CORE.get())<cores
                && p.serverLevel().getEntity(result) instanceof ItemEntity drop
                && drop.getItem().is(ItemRegistry.LIGHTNING_ROD_STAFF.get());
        }
    }
    private static final Map<Projectile,Vec3> launches=new WeakHashMap<>();
    private static boolean real(ServerPlayer p) {
        return !(p instanceof FakePlayer) && !p.isSpectator() && p.isAlive() && Mcc.ready(p);
    }
    private static boolean trial(ServerPlayer p,int n) {
        return real(p) && allowed(p,n) && !learned(p,n);
    }
    private static boolean fortress(ServerPlayer p,BlockPos at) {
        return TrialSites.fortress(p,at);
    }
    private static boolean lit(ServerPlayer p,BlockPos pos) {
        if (pos==null || !p.level().isLoaded(pos)) return false;
        var block=p.level().getBlockState(pos);
        return block.is(Blocks.SOUL_CAMPFIRE) && block.getValue(CampfireBlock.LIT)
                && p.level().getBiome(pos).is(Biomes.SOUL_SAND_VALLEY);
    }
    private static boolean rod(ServerPlayer p,BlockPos pos) {
        if (!p.level().isLoaded(pos) || !p.level().getBlockState(pos).is(Blocks.END_ROD)) return false;
        var below=p.level().getBlockState(pos.below());
        return below.is(Blocks.PURPUR_BLOCK) || below.is(Blocks.PURPUR_PILLAR);
    }

    static void damage(ServerPlayer p,LivingEntity victim,DamageSource src) {
        if (Mcc.casting() || !real(p) || !(victim instanceof net.minecraft.world.entity.monster.Enemy)
                || victim instanceof IMagicSummon || victim instanceof OwnableEntity own && own.getOwnerUUID()!=null) return;
        if (src.getDirectEntity() instanceof PotatoProjectileEntity potato) MechTrial.hitEnemy(p,potato);
        if (src instanceof SpellDamageSource spell && spell.spell()!=null
                && spell.spell().getSchoolType()==SchoolRegistry.ICE.get() && trial(p,8)
                && victim.level().getBiome(victim.blockPosition()).value().coldEnoughToSnow(victim.blockPosition())) {
            // Spell post-hit effects can apply freezing after the NeoForge damage event returns.
            state(p).iceImpacts.put(victim.getUUID(),time(p)+2);
        }
        if (src.getDirectEntity()!=p || !src.is(DamageTypes.PLAYER_ATTACK) || !trial(p,3)) return;
        var s=state(p);
        long t=time(p);
        if (s.lastTrialHit==t) return;
        s.lastTrialHit=t;
        s.melee.addLast(t);
        while (!s.melee.isEmpty() && t-s.melee.getFirst()>100) s.melee.removeFirst();
        if (s.melee.size()>=6) { s.melee.clear(); learn(p,3); }
    }

    private static boolean collectsSouls(ServerPlayer p){
        return allowed(p,9) && learned(p,9) && (skill(p,1)==9 || origin(p,9)&&skill(p,2)==9);
    }
    private static void gainSoul(ServerPlayer p){
        State s=state(p);
        s.lastSoul=time(p);
        if(s.souls<3){
            s.souls++;
            hint(p,"百鬼渡河 · 战魂 "+s.souls+"/3");
        }
    }
    static void summonHit(ServerPlayer p,LivingEntity victim){
        if(Mcc.casting() || !real(p) || !collectsSouls(p) || p.level()!=victim.level()
                || !hostile(p,victim))return;
        long now=time(p);
        data(p).putLong("artCombatEnd",now+200);
        if((victim.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES) || DStudy.boss(victim))
                && state(p).summons.hit(now))gainSoul(p);
    }
    static void death(LivingDeathEvent event) {
        LivingEntity victim=event.getEntity();
        if (victim instanceof ServerPlayer dead) {
            cleanup(dead); Lights.leave(dead);
        }
        var src=event.getSource();
        Entity killer=src.getEntity();
        if (killer instanceof IMagicSummon summon) killer=summon.getSummoner();
        if (!(killer instanceof ServerPlayer p) || !real(p) || victim==p || p.isAlliedTo(victim)) return;
        var s=state(p);
        if (!Mcc.casting() && victim instanceof net.minecraft.world.entity.monster.Enemy
                && !(victim instanceof IMagicSummon) && !(victim instanceof OwnableEntity own && own.getOwnerUUID()!=null)
                && !victim.isAlliedTo(p) && collectsSouls(p)) gainSoul(p);
        if (Mcc.casting() || src.getEntity()!=p) return;
        if (p.level().dimension()==Level.NETHER) {
            if (src.getDirectEntity()==p && src.is(DamageTypes.PLAYER_ATTACK) && trial(p,2)) {
                int bit=victim.getType()==EntityType.HOGLIN?1:victim.getType()==EntityType.WITHER_SKELETON?2:victim.getType()==EntityType.BLAZE?4:0;
                int old=data(p).getInt("artHunts");
                if ((old|bit)!=old) {
                    data(p).putInt("artHunts",old|bit);
                    Mcc.tell(p,"法天象地 · 下界淬体 "+Integer.bitCount(old|bit)+"/3");
                }
            }
            if (trial(p,9) && victim.getType().is(EntityTypeTags.UNDEAD) && lit(p,s.camp)
                    && victim.position().distanceToSqr(Vec3.atCenterOf(s.camp))<=256) {
                if(++s.undead>=3) learn(p,9); else hint(p,"百鬼渡河 · "+s.undead+"/3");
            }
        }
        if (src.getDirectEntity() instanceof AbstractArrow a && trial(p,4) && launches.containsKey(a)
                && victim.position().distanceToSqr(launches.get(a))>=900 && victim instanceof net.minecraft.world.entity.monster.Enemy) {
            int n=data(p).getInt("artSnipes")+1;
            data(p).putInt("artSnipes",n);
            if(n>=3) learn(p,4); else hint(p,"百步穿杨 · "+n+"/3");
        }
    }

    static void launch(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof ItemEntity drop && drop.isCurrentlyGlowing()
                && drop.getItem().is(ItemRegistry.LIGHTNING_ROD_STAFF.get())) {
            states.forEach((p,s)->{
                if (s.storm!=null && p.level()==drop.level() && time(p)==s.storm.tick
                        && drop.position().distanceToSqr(Vec3.atBottomCenterOf(s.storm.rod.above()))<0.01)
                    s.storm.result=drop.getUUID();
            });
        }
        if (event.getEntity() instanceof AbstractArrow a && !(a instanceof ThrownTrident) && a.getOwner() instanceof ServerPlayer p
                && trial(p,4)) launches.put(a,a.position());
    }
    static void impact(ProjectileImpactEvent e) {
        var projectile=e.getProjectile();
        if (!(projectile.getOwner() instanceof ServerPlayer p) || !real(p)) return;
        if (projectile instanceof AbstractArrow && e.getRayTraceResult() instanceof BlockHitResult b
                && trial(p,4) && launches.containsKey(projectile)
                && b.getLocation().distanceToSqr(launches.get(projectile))>=900
                && p.level().getBlockState(b.getBlockPos()).is(Blocks.TARGET)) {
            var v=b.getLocation().subtract(Vec3.atCenterOf(b.getBlockPos()));
            double miss=switch(b.getDirection().getAxis()) {
                case X -> Math.max(Math.abs(v.y),Math.abs(v.z));
                case Y -> Math.max(Math.abs(v.x),Math.abs(v.z));
                case Z -> Math.max(Math.abs(v.x),Math.abs(v.y));
            };
            if (miss<1.0/30) learn(p,4);
        }
        if (projectile instanceof Snowball && trial(p,8) && e.getRayTraceResult() instanceof EntityHitResult h
                && h.getEntity() instanceof LivingEntity foe && hostile(p,foe)) {
            var at=p.getOnPos();
            var ground=p.level().getBlockState(at);
            if (p.level().getBiome(at).value().coldEnoughToSnow(at) && (ground.is(Blocks.ICE)||ground.is(Blocks.PACKED_ICE)||ground.is(Blocks.BLUE_ICE))) {
                var snow=state(p).snow;
                if (snow.add(foe.getUUID())) hint(p,"千里冰封 · 雪球命中 "+snow.size()+"/3");
                if (snow.size()>=3) learn(p,8);
            }
        }
    }
    static void pearl(EntityTeleportEvent.EnderPearl e) {
        ServerPlayer p=e.getPlayer();
        if (!trial(p,10) || p.level().dimension()!=Level.END || p.position().distanceToSqr(e.getTarget())<576) return;
        State s=state(p);
        s.pearlTarget=e.getTarget(); s.pearlAt=time(p); s.land=false;
    }
    static void chest(PlayerContainerEvent.Open e) {
        if (e.getEntity() instanceof ServerPlayer p && trial(p,10) && p.level().dimension()==Level.END
                && data(p).getBoolean("artPearlSurvived") && e.getContainer() instanceof ChestMenu menu
                && menu.getContainer()==p.getEnderChestInventory()) learn(p,10);
    }

    static void place(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !real(p)) return;
        BlockPos at=e.getPos().immutable();
        if (p.level().dimension()==Level.NETHER) {
            if(e.getPlacedBlock().is(Blocks.LIGHTNING_ROD) && trial(p,7) && fortress(p,at)) {
                state(p).rod=at;
                Mcc.tell(p,"引雷仪式 · 携带 4 红石粉，持烈焰棒右键此针。");
            }
            if(e.getPlacedBlock().is(Blocks.SOUL_CAMPFIRE) && trial(p,9) && lit(p,at)) {
                State s=state(p); s.camp=at; s.undead=0;
                Mcc.tell(p,"百鬼渡河 · 在此灵魂营火 16 格内击杀 3 名亡灵。");
            }
        }
        if (p.level().dimension()==Level.END && e.getPlacedBlock().is(Blocks.END_ROD) && trial(p,11)
                && rod(p,at) && data(p).getBoolean("artVisitedCity")) {
            var list=state(p).stars;
            list.removeIf(v->!rod(p,v) || v.equals(at));
            list.add(at);
            if(list.size()>3) list.removeFirst();
            if(list.size()==3) Mcc.tell(p,"星海无岸 · 确认三边均为 4 至 12 格，站到三角形中心。");
        }
    }
    private static boolean pay(ServerPlayer p,Item material,int amount) {
        if (p.getInventory().countItem(material)<amount) return false;
        for (int i=0;i<p.getInventory().getContainerSize() && amount>0;i++) {
            ItemStack stack=p.getInventory().getItem(i);
            if (!stack.is(material)) continue;
            int take=Math.min(stack.getCount(),amount); stack.shrink(take); amount-=take;
        }
        return amount==0;
    }
    static void use(ServerPlayer p,PlayerInteractEvent.RightClickBlock e) {
        if (!real(p) || !p.canInteractWithBlock(e.getPos(),1)) return;
        if (e.getItemStack().is(ItemRegistry.ENERGIZED_CORE.get()) && trial(p,7) && p.level().isThundering()
                && p.level().getBlockState(e.getPos()).is(Blocks.LIGHTNING_ROD)) {
            // Observe the actual Iron's Spellbooks recipe. No synthetic lightning, items or block changes.
            state(p).storm=new Storm(p,e.getPos());
        }
        if (e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (!learned(p,5) && (e.getItemStack().is(Items.DIAMOND) || item(e.getItemStack()).equals("create:precision_mechanism")))
            MechTrial.interact(p,e);
        if (e.isCanceled() || p.level().dimension()!=Level.NETHER) return;
        var item=e.getItemStack();
        if (trial(p,2) && data(p).getInt("artHunts")==7 && p.isShiftKeyDown() && item.is(Items.MAGMA_CREAM)
                && (p.level().getBiome(p.blockPosition()).is(Biomes.BASALT_DELTAS) || fortress(p,p.blockPosition()))) {
            if (!pay(p,Items.GOLD_BLOCK,1)) { hint(p,"淬体需要 1 金块"); return; }
            item.shrink(1); learn(p,2);
        } else if (trial(p,7) && e.getPos().equals(state(p).rod) && item.is(Items.BLAZE_ROD)
                && p.level().getBlockState(e.getPos()).is(Blocks.LIGHTNING_ROD) && fortress(p,e.getPos())) {
            if (!pay(p,Items.REDSTONE,4)) { hint(p,"还需 4 红石粉"); return; }
            item.shrink(1); learn(p,7);
        } else return;
        e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true);
    }

    static void tick(ServerPlayer p,State s) {
        long now=time(p);
        if (s.machine!=null && !s.machine.observe(p)) s.machine=null;
        if (s.storm!=null) {
            if (s.storm.confirms(p)) learn(p,7);
            s.storm=null;
        }
        if (!s.iceImpacts.isEmpty()) s.iceImpacts.entrySet().removeIf(entry->{
            if (now>entry.getValue() || learned(p,8)) return true;
            if (!(p.serverLevel().getEntity(entry.getKey()) instanceof LivingEntity foe)) return true;
            if (!foe.isFullyFrozen() || !hostile(p,foe)) return false;
            if (s.frozen.add(foe.getUUID())) hint(p,"千里冰封 · 冰霜法术完全冻结 "+s.frozen.size()+"/3");
            if (s.frozen.size()>=3) learn(p,8);
            return true;
        });
        if (s.souls>0 && now>=Math.max(s.lastSoul+400,data(p).getLong("artCombatEnd")+200)) s.souls=0;
        if (p.level().dimension()!=Level.END) return;
        if (s.pearlTarget!=null) {
            if (!s.land) {
                if (now-s.pearlAt>60) s.pearlTarget=null;
                else if (p.distanceToSqr(s.pearlTarget)<9 && p.onGround()) {
                    s.land=true; s.pearlAt=now;
                }
            } else if (now-s.pearlAt>=100) {
                s.pearlTarget=null;
                data(p).putBoolean("artPearlSurvived",true);
                Mcc.tell(p,"归墟 · 已安全着陆 5 秒，在末地打开末影箱。");
            }
        }
        if (now%10!=0 || !trial(p,11)) return;
        if (!data(p).getBoolean("artVisitedCity")
                && p.serverLevel().structureManager().getStructureWithPieceAt(p.blockPosition(),h->h.is(BuiltinStructures.END_CITY)).isValid())
            data(p).putBoolean("artVisitedCity",true);
        var list=s.stars;
        if (list.size()!=3) return;
        Vec3 center=Vec3.ZERO;
        for (int i=0;i<3;i++) {
            var at=list.get(i); double d=at.distSqr(list.get((i+1)%3));
            if (d<16 || d>144 || !rod(p,at)) return;
            center=center.add(Vec3.atBottomCenterOf(at));
        }
        Vec3 a=Vec3.atCenterOf(list.get(0)), b=Vec3.atCenterOf(list.get(1)), d=Vec3.atCenterOf(list.get(2));
        if (Math.abs(b.subtract(a).cross(d.subtract(a)).y)>0.01 && p.distanceToSqr(center.scale(1.0/3))<=2.25) {
            learn(p,11); list.clear();
        }
    }
}
