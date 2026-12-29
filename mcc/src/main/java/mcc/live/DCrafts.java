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

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.entity.spells.magic_missile.MagicMissileProjectile;
import net.minecraft.world.inventory.BrewingStandMenu;

final class DCrafts {
    static final class Workshop {
        long breath=-100, lastShot=-200, lastBlade=-200,pressUntil, arsenalUntil;
        String blade="";
        int precision, route;
        BlockPos press, arsenal;
        Vec3 seat;
        boolean running;
        final Map<UUID,Vec3> drawn=new LinkedHashMap<>();
        final Map<UUID,Long> flight=new HashMap<>();
        final Map<Integer,Long> lessons=new HashMap<>();
        int stand=-1;
        boolean brewing;
        final ItemStack[] before={ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY};
        final List<ItemStack> bottles=new ArrayList<>();
    }
    private static final Map<ServerPlayer,Workshop> shops=new WeakHashMap<>();
    static Workshop shop(ServerPlayer p){return shops.computeIfAbsent(p,x->new Workshop());}
    static void clear(ServerPlayer p){shops.remove(p);}
    static void use(ServerPlayer p,PlayerInteractEvent.RightClickBlock e) {
        var pos=e.getPos(); var b=p.level().getBlockState(pos);
        Workshop s=shop(p);
        if (e.getItemStack().isEmpty() && p.isShiftKeyDown() && b.is(Blocks.CRAFTING_TABLE)) {
            CompoundTag d=Mcc.data(p);
            if ((d.getInt("xing")>0 || d.getDouble("xpX")>0) && (d.getInt("ming")>0 || d.getDouble("xpM")>0)) {
                s.breath=now(p);
                s.seat=p.position();
                Mcc.tell(p,"吐纳 · 保持潜行静立三秒，松手或移动会停止。");
            } else Mcc.tell(p,"先亲历一次性与命的成长，再来吐纳。");
            consumed(e);return;
        }
        if (b.getBlock() instanceof CropBlock crop && crop.isMaxAge(b)
                && p.isShiftKeyDown() && active(p,49) && e.getItemStack().isEmpty()) {
            Mcc.tell(p,"神农辨识 · "+b.getBlock().getName().getString()+" 已成熟，收获后用自种粮食配药膳。");
        }
        if (p.level().getBlockEntity(pos) instanceof MechanicalPressBlockEntity) {
            if (!pos.equals(s.press) || now(p)>s.pressUntil) s.running=false;
            s.press=pos.immutable(); s.pressUntil=now(p)+600;
            Mcc.tell(p,"机工观摩 · 在动力辊压机旁观察带料传送带完成一次加工。");
        }
        if (p.isShiftKeyDown() && b.is(Blocks.DISPENSER)
                && journal(p).getLong("placedDispenser")==pos.asLong()
                && journal(p).getString("placedDim").equals(p.level().dimension().location().toString())) {
            s.arsenal=pos.immutable();s.arsenalUntil=now(p)+1200;
            Mcc.tell(p,"阵地已定位。一分钟内在发射器附近以机械武器击中强敌，箭矢需实际装填。");
        }
    }
    static void place(ServerPlayer p,BlockEvent.EntityPlaceEvent e) {
        var b=e.getPlacedBlock(); CompoundTag j=journal(p);
        if (b.is(Blocks.DISPENSER)) {
            j.putLong("placedDispenser",e.getPos().asLong());
            j.putString("placedDim",p.level().dimension().location().toString());
        }
        if (b.getBlock() instanceof CropBlock && p.level().getBlockState(e.getPos().below()).is(Blocks.FARMLAND)) {
            j.putBoolean("farm",true);j.putLong("sown",e.getPos().asLong());
            j.putString("farmDim",p.level().dimension().location().toString());
            if (j.getCompound("brews").size()>=2) prove(p,47);
        }
    }
    static void harvest(ServerPlayer p,BlockEvent.BreakEvent e) {
        var j=journal(p);
        if (e.getState().getBlock() instanceof CropBlock crop && crop.isMaxAge(e.getState()) &&
                j.getString("farmDim").equals(p.level().dimension().location().toString()) &&
                j.getLong("sown")==e.getPos().asLong()) {
            j.putBoolean("homeGrown",true);
            j.remove("sown");
        }
    }
    // A bottle lifted from a slot may have been inserted already finished. Require a real transition.
    private static void watchBrew(ServerPlayer p,Workshop w) {
        if (!(p.containerMenu instanceof BrewingStandMenu stand)) {
            w.stand=-1; w.brewing=false; w.bottles.clear();return;
        }
        if (stand.containerId!=w.stand) {
            w.stand=stand.containerId; w.brewing=false;w.bottles.clear();
        }
        if (stand.getBrewingTicks()>0) {
            if (!w.brewing) {
                for (int i=0;i<3;i++) w.before[i]=stand.getSlot(i).getItem().copy();
                w.brewing=true;
            }
        } else if (w.brewing) {
            w.brewing=false;w.bottles.clear();
            for (int i=0;i<3;i++) {
                var item=stand.getSlot(i).getItem();
                if (w.before[i].getItem() instanceof PotionItem && item.getItem() instanceof PotionItem &&
                        !ItemStack.isSameItemSameComponents(w.before[i],item)) w.bottles.add(item.copy());
            }
        }
    }
    static void brew(ServerPlayer p,ItemStack potion) {
        Workshop w=shop(p);
        var result=w.bottles.stream().filter(x->ItemStack.isSameItemSameComponents(x,potion)).findFirst();
        if (result.isEmpty()) return;
        w.bottles.remove(result.get());
        var j=journal(p);
        var pc=potion.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY);
        String id=pc.potion().map(v->v.getRegisteredName()).orElse("");
        if (id.isEmpty() || !pc.hasEffects()) return;
        int kinds=distinct(p,"brews",id,10);
        if (kinds>=2 && j.getBoolean("farm")) prove(p,47);
        if (kinds>=3 && j.getBoolean("homeGrown")) trial(p,47,3);
        for (var effect:pc.getAllEffects()) {
            if (effect.getEffect().value().getCategory()==MobEffectCategory.HARMFUL &&
                    distinct(p,"toxins",effect.getEffect().getRegisteredName(),2)>=2) prove(p,48);
        }
        if (potion.is(Items.SPLASH_POTION)) j.putBoolean("splash",true);
        if (potion.is(Items.LINGERING_POTION)) j.putBoolean("linger",true);
        if (hasPair(p,49) && j.getBoolean("homeGrown")) prove(p,49);
    }
    static void drank(ServerPlayer p,ItemStack food) {
        var pc=food.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY);
        if (food.getItem() instanceof PotionItem && pc.hasEffects() && active(p,47)) {
            for (var dose:pc.getAllEffects()) {
                var present=p.getEffect(dose.getEffect());
                if (present!=null && dose.getEffect().value().isBeneficial() && !present.isInfiniteDuration()
                        && present.getAmplifier()==dose.getAmplifier() && present.getDuration()<=dose.getDuration()+1) {
                    int extra=Math.min(600,dose.getDuration()/(active(p,49)?4:8));
                    if (extra>0) buff(p,dose.getEffect(),present.getDuration()+extra,present.getAmplifier());
                }
            }
        }
        if (food.is(Items.SUSPICIOUS_STEW) || food.is(Items.MUSHROOM_STEW) || food.is(Items.RABBIT_STEW)) {
            var j=journal(p);
            if (j.getBoolean("homeGrown") && j.getCompound("brews").size()>=3) prove(p,49);
            if (active(p,49) && j.getBoolean("homeGrown")) {
                buff(p,MobEffects.REGENERATION,120,0);
                if (p.hasEffect(MobEffects.POISON)) p.removeEffect(MobEffects.POISON);
            }
        }
    }
    static void launch(ServerPlayer p,AbstractArrow a) {
        if (a.getWeaponItem()==null || !(Launchers.bow(a.getWeaponItem()))) return;
        Workshop w=shop(p);
        if (w.drawn.size()>=32) w.drawn.remove(w.drawn.keySet().iterator().next());
        w.drawn.put(a.getUUID(),a.position());
        if (active(p,45) && a.isCritArrow() && w.flight.size()<16) w.flight.put(a.getUUID(),now(p)+40);
    }
    static void soulArrow(ServerPlayer p,MagicMissileProjectile bolt) {
        Workshop w=shop(p);
        if (w.drawn.size()>=32) w.drawn.remove(w.drawn.keySet().iterator().next());
        w.drawn.put(bolt.getUUID(),bolt.position());
        if (active(p,41)) bolt.setDeltaMovement(bolt.getDeltaMovement().scale(1.1));
        if (active(p,43)) bolt.setPierceLevel(active(p,45)?4:active(p,44)?3:2);
    }
    private static int tradition(ItemStack s) {
        String id=item(s);
        if (id.startsWith("twilightforest:")) return 1;
        if (id.startsWith("cataclysm:") || id.startsWith("irons_spellbooks:")) return 2;
        return 0;
    }
    private static boolean ammo(DispenserBlockEntity box,boolean take) {
        for (int i=0;i<box.getContainerSize();i++) if (box.getItem(i).is(Items.ARROW)) {
            if (take) {box.removeItem(i,1);box.setChanged();}
            return true;
        }
        return false;
    }
    static void hit(ServerPlayer p,LivingEntity v,DamageSource source) {
        var w=shop(p); long t=now(p); var j=journal(p);
        if (bladeHit(p,source) && sword(p.getMainHandItem()) && enemy(p,v)) {
            String blade=item(p.getMainHandItem());
            int used=distinct(p,"swordsUsed",blade,28);
            if (used>=2 && j.getCompound("swordsHeld").size()>=5) prove(p,38);
            int route=tradition(p.getMainHandItem());
            if (distinct(p,"bladeSet"+route,blade,3)>=3) prove(p,39);
            if (!w.blade.equals(blade) && t-w.lastBlade<80 && (route!=w.route)) {
                if (distinct(p,"insights",Integer.toString(route),3)>=3 && j.getBoolean("namedBlade")) prove(p,40);
                if (!active(p,40)) w.lessons.clear();
                w.lessons.put(route,t+80);
                if (active(p,39) && route==1) buff(p,MobEffects.MOVEMENT_SPEED,40,0);
            }
            w.lastBlade=t;w.blade=blade;w.route=route;
        }
        Entity direct=source.getDirectEntity();
        if (direct instanceof MagicMissileProjectile bolt && w.drawn.containsKey(bolt.getUUID()) && enemy(p,v)) {
            double range=w.drawn.get(bolt.getUUID()).distanceTo(v.position());
            if (Mcc.data(p).getBoolean("dBow") && Mcc.data(p).getBoolean("dArrow")) prove(p,41);
            if (range>=30) {prove(p,42);trial(p,41,2);}
            if (range>=25) {
                if (++w.precision>=2) trial(p,42,3);
                if (v.getDeltaMovement().horizontalDistanceSqr()>.0025) prove(p,43);
                if (range>=45) prove(p,44);
                if (range>=55 && strong(v)) trial(p,44,5);
            } else w.precision=0;
        }
        if (direct instanceof AbstractArrow a && w.drawn.containsKey(a.getUUID()) && enemy(p,v)) {
            double range=w.drawn.get(a.getUUID()).distanceTo(v.position());
            if (range>=25 && a.isCritArrow()) {
                if (++w.precision>=2) trial(p,42,3);
                if (v.getDeltaMovement().horizontalDistanceSqr()>.0025) prove(p,43);
                if (range>=45) prove(p,44);
                if (range>=55 && strong(v)) trial(p,44,5);
                if (active(p,43)) pierce(p,v,a,active(p,45)?3:active(p,44)?2:1);
            } else w.precision=0;
        }
        if (!(direct instanceof PotatoProjectileEntity || direct instanceof AbstractArrow a
                && a.getWeaponItem()!=null && Launchers.crossbow(a.getWeaponItem())) || !enemy(p,v)) return;
        if (j.getBoolean("pressRun")) prove(p,55);
        w.lastShot=t;
        if (w.arsenal==null || t>w.arsenalUntil || p.distanceToSqr(Vec3.atCenterOf(w.arsenal))>144
                || !p.level().isLoaded(w.arsenal) || !(p.level().getBlockEntity(w.arsenal) instanceof DispenserBlockEntity box)
                || !ammo(box,false)) return;
        if (strong(v) || hasPair(p,56)) prove(p,56);
        boolean fed=p.level().getBlockEntity(w.arsenal.above()) instanceof HopperBlockEntity hopper &&
                hopper.getBlockState().getValue(HopperBlock.FACING)==Direction.DOWN && hopper.hasAnyMatching(s->s.is(Items.ARROW));
        if (fed && j.getBoolean("pressRun")) prove(p,57);
        if (!active(p,56) || !trigger(p,"turret",20)) return;
        Vec3 origin=Vec3.atCenterOf(w.arsenal);
        var front=p.level().getBlockState(w.arsenal).getValue(DispenserBlock.FACING);
        Vec3 muzzle=origin.add(Vec3.atLowerCornerOf(front.getNormal()).scale(.65));
        int shots=active(p,57) && fed?2:1;
        for (Mob other:enemies(p,origin,10)) {
            if (other==v || muzzle.vectorTo(other.getEyePosition()).dot(Vec3.atLowerCornerOf(front.getNormal()))<=0
                    || p.level().clip(new ClipContext(muzzle,other.getEyePosition(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p))
                    .getType()!=HitResult.Type.MISS) continue;
            if (!ammo(box,true)) break;
            Mcc.hit(p,other,active(p,57)&&fed?7:4);
            if (--shots<=0) break;
        }
    }
    static void pierce(ServerPlayer p,LivingEntity hit,AbstractArrow a,int limit) {
        if (a.getPierceLevel()>0 || !trigger(p,"pierce",4)) return;
        Vec3 dir=a.getDeltaMovement().normalize();
        Vec3 from=hit.getBoundingBox().getCenter();
        Vec3 end=p.level().clip(new ClipContext(from,from.add(dir.scale(10)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
        var candidates=enemies(p,from,10);
        candidates.sort(Comparator.comparingDouble(m->m.distanceToSqr(from)));
        for (Mob m:candidates) if (m!=hit && m.getBoundingBox().inflate(.25).clip(from,end).isPresent()) {
            Mcc.hit(p,m,active(p,45)?6:3);
            if (--limit==0) break;
        }
    }
    static void attack(ServerPlayer p,LivingEntity v,LivingDamageEvent.Pre e) {
        Workshop w=shop(p); long t=now(p);
        if (bladeHit(p,e.getSource()) && sword(p.getMainHandItem()) && active(p,38)) {
            double b=Math.min(10,journal(p).getCompound("swordsUsed").size())*.01;
            if (active(p,39)) {
                if (w.lessons.getOrDefault(0,0L)>t) b+=Math.min(.1,v.getArmorValue()*.008);
                if (w.lessons.getOrDefault(2,0L)>t && strong(v)) b+=.1;
            }
            e.setNewDamage((float)(e.getNewDamage()*(1+b)));
        }
        Entity proj=e.getSource().getDirectEntity();
        if (proj instanceof MagicMissileProjectile bolt && w.drawn.containsKey(bolt.getUUID())) {
            double range=w.drawn.get(bolt.getUUID()).distanceTo(v.position());
            if (active(p,42) && range>=25) e.setNewDamage(e.getNewDamage()*1.12f);
            if (active(p,44)) e.setNewDamage((float)(e.getNewDamage()*(1+Math.min(.35,range/200))));
        }
        if (proj instanceof AbstractArrow a && w.drawn.containsKey(a.getUUID()) && active(p,44)) {
            double range=w.drawn.get(a.getUUID()).distanceTo(v.position());
            e.setNewDamage((float)(e.getNewDamage()*(1+Math.min(.35,range/200))));
        }
        if ((proj instanceof PotatoProjectileEntity || proj instanceof AbstractArrow arrow && arrow.getWeaponItem()!=null
                && Launchers.crossbow(arrow.getWeaponItem())) && active(p,55) && t-w.lastShot<=80)
            e.setNewDamage(e.getNewDamage()*1.15f);
    }
    static void kill(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (enemy(p,v) && strong(v) && src.getDirectEntity() instanceof MagicMissileProjectile bolt) {
            Vec3 start=shop(p).drawn.get(bolt.getUUID());
            if (start!=null && start.distanceToSqr(v.position())>=64*64) prove(p,45);
        }
        if (enemy(p,v) && strong(v) && src.getDirectEntity() instanceof AbstractArrow a && a.isCritArrow()) {
            Vec3 start=shop(p).drawn.get(a.getUUID());
            if (start!=null && start.distanceToSqr(v.position())>=64*64) prove(p,45);
        }
    }
    static void tick(ServerPlayer p) {
        Workshop s=shop(p);long t=now(p);
        if (s.stand!=-1 || p.containerMenu instanceof BrewingStandMenu) watchBrew(p,s);
        if (s.breath>=0) {
            if (!p.isShiftKeyDown() || !p.onGround() || s.seat==null || p.distanceToSqr(s.seat)>.04) s.breath=-100;
            else if (t-s.breath>=60) {
                s.breath=-100; prove(p,37);
                if (active(p,37) && trigger(p,"breath",300)) {
                    int diff=Mcc.data(p).getInt("xing")-Mcc.data(p).getInt("ming");
                    if ((diff>=0 || TY.equals(Mcc.origin(p))) && !TJ.equals(Mcc.origin(p))) p.heal(2);
                    if ((diff<=0 || TJ.equals(Mcc.origin(p))) && !TY.equals(Mcc.origin(p))) DMagic.refund(p,6);
                }
            }
        }
        s.flight.entrySet().removeIf(entry->{
            if (entry.getValue()<t || !active(p,45) || !(p.serverLevel().getEntity(entry.getKey()) instanceof AbstractArrow arrow)
                    || arrow.getDeltaMovement().lengthSqr()<.05) return true;
            arrow.setDeltaMovement(arrow.getDeltaMovement().add(0,.025,0));
            return false;
        });
        if (s.press!=null && t<=s.pressUntil && t%4==0 && p.distanceToSqr(Vec3.atCenterOf(s.press))<64 &&
                p.level().isLoaded(s.press) && p.level().getBlockEntity(s.press) instanceof MechanicalPressBlockEntity press) {
            var behaviour=press.getPressingBehaviour();
            if (behaviour.running && Math.abs(press.getSpeed())>0 &&
                    p.level().getBlockEntity(s.press.below(2)) instanceof BeltBlockEntity belt &&
                    Math.abs(belt.getSpeed())>0 && belt.getInventory()!=null) {
                for (var stack:belt.getInventory().getTransportedItems()) {
                    if (press.getRecipe(stack.stack).isPresent()) {
                        s.running=true;
                        if (stack.stack.is(Items.IRON_INGOT) || stack.stack.is(Items.COPPER_INGOT)
                                || stack.stack.is(Items.GOLD_INGOT)) journal(p).putBoolean("metalFeed",true);
                    }
                }
            }
            if (s.running && !behaviour.running && behaviour.finished) {
                journal(p).putBoolean("pressRun",true);s.running=false;s.press=null;
                Mcc.tell(p,"已见证送料与辊压成形。");
            }
        }
        if (p.tickCount%20!=0) return;
        ItemStack hand=p.getMainHandItem();
        if (sword(hand)) {
            if (distinct(p,"swordsHeld",item(hand),28)>=5 && journal(p).getCompound("swordsUsed").size()>=2) prove(p,38);
            if (tradition(hand)==2 || hand.is(Items.NETHERITE_SWORD)) journal(p).putBoolean("namedBlade",true);
        }
        if (active(p,48) && p.hasEffect(MobEffects.POISON) && trigger(p,"detox",200)) {
            p.removeEffect(MobEffects.POISON); buff(p,MobEffects.REGENERATION,60,0);
        }
    }
}
