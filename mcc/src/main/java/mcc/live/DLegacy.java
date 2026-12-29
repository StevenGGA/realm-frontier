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

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.tables.block.entity.inventory.TinkerStationContainerWrapper;
import slimeknights.tconstruct.smeltery.block.entity.controller.SmelteryBlockEntity;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;

/** Late trials. No synthetic progress from team tasks. No cross-dimension inventory lookups. */
final class DLegacy {
    private static final class Journey {
        long combat=-400, controlAt, freedom, focus, homeSample, nextCheck;
        float suffered;int will;
        Raid raid;
        String defended="", activeJobs="";
        BlockPos press, basin, town, camp;
        boolean molten;
        Vec3 sailing,sprintFrom;
        Map<String,Integer> melt=new HashMap<>();
        int cold,sea,overflow;
        long gardenId;
        boolean picked;
    }
    private static final Map<ServerPlayer,Journey> journeys=new WeakHashMap<>();
    private static Journey j(ServerPlayer p){return journeys.computeIfAbsent(p,x->new Journey());}
    static void clear(ServerPlayer p){journeys.remove(p);}
    static String city(IColony c){return c.getDimension().location()+"/"+c.getID();}
    static IColony colony(ServerPlayer p) {
        String id=Mcc.data(p).getString("colonyKey");
        if (id.isEmpty()) return null;
        var c=IColonyManager.getInstance().getColonyByPosFromWorld(p.serverLevel(),p.blockPosition());
        if (c==null || c.isRemote() || !id.equals(city(c)) || !c.isCoordInColony(p.level(),p.blockPosition())) return null;
        var permissions=c.getPermissions();UUID who=p.getUUID();
        if (who.equals(permissions.getOwner())) return c;
        if (!permissions.getPlayers().containsKey(who)) return null;
        var rank=permissions.getRank(who);
        return rank!=null && !rank.isHostile() && rank.getId()!=permissions.getRankNeutral().getId()
                && permissions.hasPermission(rank,Action.PLACE_BLOCKS)?c:null;
    }
    private static boolean building(IColony c,String name) {
        if (c==null) return false;
        for (var b:c.getServerBuildingManager().getBuildings().values())
            if (b!=null && b.isBuilt() && b.getBuildingLevel()>0 && b.getBuildingType().getRegistryName().getPath().equals(name)) return true;
        return false;
    }
    static boolean building(ServerPlayer p,String name){return building(colony(p),name);}
    private static Set<String> staff(IColony c) {
        Set<String> result=new TreeSet<>();
        for (var citizen:c.getCitizenManager().getCitizens()) {
            var work=citizen.getWorkBuilding();var job=citizen.getJob();
            if (job==null || work==null || !work.isBuilt() || work.getBuildingLevel()<1) continue;
            result.add(job.getJobRegistryEntry().getKey().getPath());
        }
        return result;
    }
    static void craft(ServerPlayer p,PlayerEvent.ItemCraftedEvent e) {
        ItemStack out=e.getCrafting();var d=journal(p);
        if (out.is(Items.BREWING_STAND)) d.putBoolean("brewStand",true);
        if (!(e.getInventory() instanceof TinkerStationContainerWrapper tc) || !(out.getItem() instanceof IModifiable)
                || !ToolStack.isInitialized(out)) return;
        if (tc.getTinkerableStack().isEmpty() || !(tc.getTinkerableStack().getItem() instanceof IModifiable)) {
            distinct(p,"builtTools",item(out),48);
            CustomData.update(DataComponents.CUSTOM_DATA,out,n->n.putUUID("mccMaker",p.getUUID()));
        } else {
            for (var mod:ToolStack.copyFrom(out).getUpgrades()) {
                if (Set.of("tconstruct:ballista","tconstruct:returning","tconstruct:crystalshot","tconstruct:channeling",
                        "tconstruct:dual_wielding","tconstruct:parrying","tconstruct:multishot","tconstruct:spilling",
                        "tconstruct:throwing").contains(mod.getId().toString())) {
                    boolean already=false;
                    for (var old:ToolStack.copyFrom(tc.getTinkerableStack()).getUpgrades())
                        if (old.getId().equals(mod.getId()) && old.getLevel()>=mod.getLevel()) already=true;
                    if (!already) d.putBoolean("advancedMod",true);
                }
            }
        }
    }
    private static CompoundTag mark(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();}
    static boolean made(ServerPlayer p,ItemStack s) {
        if (!(s.getItem() instanceof IModifiable)) return false;
        CompoundTag m=mark(s);
        return m.hasUUID("mccMaker") && p.getUUID().equals(m.getUUID("mccMaker"));
    }
    private static int mode(ServerPlayer p) {
        var s=p.getMainHandItem();
        if (!worn(p,8) || !made(p,s)) return 0;
        int n=mark(s).getInt("mccCraft");
        if (TJ.equals(Mcc.origin(p))) return n==5 ? 5 : 0;
        if (n==6) n=mark(s).getInt(p.isShiftKeyDown()?"mccAlternate":"mccDefault");
        return n==5 && TY.equals(Mcc.origin(p))?0:n;
    }
    static void place(ServerPlayer p,BlockEvent.EntityPlaceEvent e) {
        var b=e.getPlacedBlock(); var d=journal(p);
        String id=BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString();
        if (id.equals("tconstruct:smeltery_controller")) {j(p).press=e.getPos().immutable();d.putBoolean("builtSmelter",true);}
        if (id.equals("tconstruct:tinkers_anvil") || id.equals("tconstruct:scorched_anvil")) d.putBoolean("builtAnvil",true);
        if (b.is(Blocks.BARREL) && colony(p)!=null) {
            d.putLong("supply",e.getPos().asLong());d.putString("supplyColony",Mcc.data(p).getString("colonyKey"));
        }
        if (id.equals("tconstruct:seared_table") || id.equals("tconstruct:scorched_table")) j(p).basin=e.getPos().immutable();
        if (b.is(Blocks.CAMPFIRE) && b.getValue(CampfireBlock.LIT)) {
            j(p).camp=e.getPos().immutable();
            d.putLong("trialCamp",e.getPos().asLong());
            d.putString("trialCampDim",p.level().dimension().location().toString());
        }
    }
    private static void forge(ServerPlayer p,Journey s) {
        CompoundTag d=journal(p);
        if (s.press!=null && s.press.closerToCenterThan(p.position(),12) && p.level().isLoaded(s.press)
                && p.level().getBlockEntity(s.press) instanceof SmelteryBlockEntity forge
                && forge.getStructureResult()!=null && forge.getStructureResult().isSuccess()) {
            d.putBoolean("hotForge",true);
            var tank=forge.getTank();
            Map<String,Integer> current=new HashMap<>();
            for (int i=0;i<tank.getTanks();i++) {
                var fluid=tank.getFluidInTank(i);
                if (!fluid.isEmpty()) current.merge(BuiltInRegistries.FLUID.getKey(fluid.getFluid()).getPath(),fluid.getAmount(),Integer::sum);
            }
            long consumed=s.melt.entrySet().stream().filter(en->current.getOrDefault(en.getKey(),0)<en.getValue()).count();
            for (var en:current.entrySet()) if (en.getValue()>s.melt.getOrDefault(en.getKey(),0)
                    && consumed>=2 && Set.of("molten_bronze","molten_manyullyn","molten_rose_gold","molten_brass",
                    "molten_slimesteel","molten_pig_iron","molten_hepatizon","molten_netherite","molten_amethyst_bronze")
                    .contains(en.getKey())) d.putBoolean("alloy",true);
            s.melt=current;
        }
        if (s.basin!=null && s.basin.closerToCenterThan(p.position(),12) && p.level().isLoaded(s.basin)
                && p.level().getBlockEntity(s.basin) instanceof CastingBlockEntity basin) {
            if (!basin.getTank().isEmpty() && BuiltInRegistries.FLUID.getKey(basin.getTank().getFluid().getFluid()).getPath().startsWith("molten_")) s.molten=true;
            else if (s.molten && !basin.getItem(1).isEmpty()) {d.putBoolean("castMetal",true);s.molten=false;}
        }
        if (d.getBoolean("builtSmelter") && d.getBoolean("builtAnvil") && d.getBoolean("hotForge")
                && d.getBoolean("alloy") && d.getBoolean("castMetal") && d.getCompound("builtTools").size()>=5
                && d.getBoolean("advancedMod") && d.getBoolean("metalFeed") && d.getBoolean("pressRun")) receive(p,8);
    }
    private static final String[] styles={"无","轻量化","重心前移","精密研磨","千锤百炼","导魔刻纹","模块化"};
    static void use(ServerPlayer p,PlayerInteractEvent.RightClickBlock e) {
        BlockPos at=e.getPos();var b=p.level().getBlockState(at);var s=j(p);var d=journal(p);ItemStack hand=e.getItemStack();
        if (p.level().getBlockEntity(at) instanceof SmelteryBlockEntity && !at.equals(s.press)) {s.press=at.immutable();s.melt.clear();}
        if (p.level().getBlockEntity(at) instanceof CastingBlockEntity && !at.equals(s.basin)) {s.basin=at.immutable();s.molten=false;}
        if (!p.isShiftKeyDown()) return;
        if (worn(p,8) && b.is(BlockTags.ANVIL) && made(p,hand)) {
            int value=(mark(hand).getInt("mccCraft")+1)%7;
            if (value==5 && TY.equals(Mcc.origin(p))) value=6;
            if (TJ.equals(Mcc.origin(p))) value=mark(hand).getInt("mccCraft")==5?0:5;
            int style=value;
            CustomData.update(DataComponents.CUSTOM_DATA,hand,n->{
                n.putInt("mccCraft",style);
                if (style==6) {n.putInt("mccDefault",1);n.putInt("mccAlternate",2);}
            });
            Mcc.tell(p,"大师工艺 · "+styles[value]);consumed(e); return;
        }
        if (worn(p,10) && p.getOffhandItem().is(Items.PAPER)
                && (hand.isEmpty() || hand.isDamaged())
                && p.level().getBlockEntity(at) instanceof BarrelBlockEntity barrel) {
            IColony c=colony(p);
            if (c==null || !c.isCoordInColony(p.level(),at) || !c.getPermissions().getOwner().equals(p.getUUID())
                    || !city(c).equals(d.getString("supplyColony")) || d.getLong("supply")!=at.asLong()) return;
            support(p,barrel,c,hand);consumed(e);return;
        }
        if (b.is(Blocks.CAULDRON) && hand.getItem() instanceof PotionItem && p.getOffhandItem().getItem() instanceof PotionItem) {
            combine(p,hand,p.getOffhandItem()); consumed(e);return;
        }
        if (b.is(Blocks.CAMPFIRE) && b.getValue(CampfireBlock.LIT) && hand.isEmpty()) {
            // A logout or dimension change clears Journey. Re-observe an existing camp for the
            // exploration trial without granting rest or repairs before the legacy is equipped.
            if (!worn(p,11)) {
                if (d.getLong("trialCamp")==at.asLong()
                        && d.getString("trialCampDim").equals(p.level().dimension().location().toString()))
                    s.camp=at.immutable();
                return;
            }
            s.camp=at.immutable();
            if (camp(p,s) && trigger(p,"rest",600)) {
                buff(p,MobEffects.REGENERATION,160,0);
                d.putLong("base",at.asLong());d.putString("baseDim",p.level().dimension().location().toString());
                Mcc.tell(p,"营地已记录 · "+at.toShortString());
            }
            consumed(e);
        }
        if (worn(p,11) && b.is(Blocks.CAMPFIRE) && b.getValue(CampfireBlock.LIT) && hand.isDamaged()
                && hand.isDamageableItem() && !hand.isEnchanted() && p.getOffhandItem().is(Items.IRON_INGOT)
                && hand.getItem().isValidRepairItem(hand,p.getOffhandItem()) && !(hand.getItem() instanceof IModifiable)) {
            s.camp=at.immutable();
            if (camp(p,s)) {
                p.getOffhandItem().shrink(1);
                hand.setDamageValue(Math.max(0,hand.getDamageValue()-Math.max(1,hand.getMaxDamage()/4)));
                consumed(e);Mcc.tell(p,"营火修理完成，消耗一枚铁锭。");
            }
        }
    }
    static void hurt(ServerPlayer p,DamageSource src,float amount) {
        if (!(src.getEntity() instanceof LivingEntity v) || !enemy(p,v)) return;
        Journey s=j(p);
        if (now(p)-s.combat>200) s.suffered=0;
        s.combat=now(p);s.suffered+=Math.min(amount,p.getMaxHealth());
        if (s.suffered>p.getMaxHealth()) journal(p).putBoolean("endure",true);
        if (boss(v) && p.isAlive()) journal(p).putString("bossFight",v.getUUID().toString());
    }
    static void defend(ServerPlayer p,LivingDamageEvent.Pre e) {
        if (worn(p,9) && j(p).freedom>now(p) && e.getSource().getEntity() instanceof Enemy) e.setNewDamage(e.getNewDamage()*.9f);
    }
    static void attack(ServerPlayer p,LivingEntity v,LivingDamageEvent.Pre e) {
        if (!enemy(p,v)) return;
        if (meleeHit(p,e.getSource())) {
            int style=mode(p);
            if (style==2 && DMartial.heavy(p.getMainHandItem())) e.setNewDamage(e.getNewDamage()*1.14f);
            if (style==3 && p.fallDistance>0 && !p.onGround()) e.setNewDamage(e.getNewDamage()*1.1f);
            if (style==4) e.setNewDamage(e.getNewDamage()+Math.min(2,v.getArmorValue()*.1f));
        } else if (mode(p)==5 && e.getSource() instanceof SpellDamageSource) e.setNewDamage(e.getNewDamage()*1.12f);
    }
    static void hit(ServerPlayer p,LivingEntity v,DamageSource src) {
        if (!enemy(p,v)) return;
        if (boss(v)) journal(p).putString("bossFight",v.getUUID().toString());
        if (v instanceof Raider r && r.getCurrentRaid()!=null) j(p).raid=r.getCurrentRaid();
        if (meleeHit(p,src)) {
            int style=mode(p);
            if (style==2) v.knockback(.4,p.getX()-v.getX(),p.getZ()-v.getZ());
            Journey s=j(p);
            if (worn(p,9) && now(p)<s.focus) {
                s.focus=0;v.knockback(1.25,p.getX()-v.getX(),p.getZ()-v.getZ());
            }
        }
    }
    static void kill(ServerPlayer p,LivingEntity v,DamageSource src) {
        CompoundTag d=journal(p);
        if (v instanceof com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesRaider raider) {
            var c=colony(p);
            if (c!=null && raider.getColony()==c && c.getRaiderManager().isRaided()) j(p).defended=city(c);
        }
        if (!enemy(p,v)) return;
        if (v instanceof Raider r && r.getCurrentRaid()!=null) j(p).raid=r.getCurrentRaid();
        if (strong(v) && p.getHealth()<p.getMaxHealth()*.30) d.putBoolean("lastStand",true);
        if (boss(v) && v.getUUID().toString().equals(d.getString("bossFight")) &&
                !d.getCompound("fallenTo").contains(v.getUUID().toString())) d.putBoolean("cleanBoss",true);
    }
    static void controlled(ServerPlayer p) {
        var s=j(p);
        if (worn(p,9) && s.controlAt<=now(p)) {s.will=Math.min(4,s.will+1);s.controlAt=now(p)+10;}
    }
    private static void free(ServerPlayer p,Journey s) {
        if (!worn(p,9)) {s.will=0;s.freedom=0;s.focus=0;return;}
        if (p.isFullyFrozen() || p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) controlled(p);
        if (s.will>=4 && p.isShiftKeyDown() && p.isBlocking() && trigger(p,"resolve",240)) {
            s.will=0;s.freedom=now(p)+60;s.focus=now(p)+100;
            Mcc.tell(p,"钢铁意志 · 解控，下一击附带冲击。");
        }
        if (s.freedom>now(p)) {p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);p.setTicksFrozen(0);}
    }
    private static void civic(ServerPlayer p,Journey s) {
        var d=journal(p);
        if (s.raid!=null && s.raid.isVictory()) {d.putBoolean("village",true);s.raid=null;}
        if (s.raid!=null && (s.raid.isLoss() || s.raid.isStopped())) s.raid=null;
        IColony c=colony(p);
        if (c!=null) {
            s.town=c.getCenter();
            d.putLong("home",s.town.asLong());d.putString("homeDim",p.level().dimension().location().toString());
            if (city(c).equals(s.defended) && !c.getRaiderManager().isRaided() && !c.getCitizenManager().getCitizens().isEmpty()) {
                d.putString("defence",city(c));s.defended="";
            }
            if (city(c).equals(d.getString("defence")) && c.getCitizenManager().getCitizens().size()>=50
                    && building(c,"hospital") && building(c,"university") && building(c,"barracks") && building(c,"warehouse")) {
                Set<String> jobs=staff(c);
                String signature=city(c)+jobs;
                if (!s.activeJobs.equals(signature)) {s.activeJobs=signature;s.homeSample=now(p);}
                else if (jobs.size()>=5 && now(p)-s.homeSample>=600) receive(p,10);
            } else s.activeJobs="";
        } else s.activeJobs="";
        if (d.getBoolean("endure") && d.getBoolean("lastStand") && d.getBoolean("cleanBoss")
                && (d.getBoolean("village") || !d.getString("defence").isEmpty())) receive(p,9);
    }
    private static void support(ServerPlayer p,BarrelBlockEntity box,IColony c,ItemStack hand) {
        if (journal(p).getLong("next_support")>now(p)) {Mcc.tell(p,"王国支援仍在准备。");return;}
        var supply=box.getItem(0);
        boolean smith=supply.is(Items.IRON_INGOT);
        if (smith && (!hand.isDamageableItem() || !hand.isDamaged() || hand.getItem() instanceof IModifiable
                || !hand.getItem().isValidRepairItem(hand,supply))) {
            Mcc.tell(p,"铁匠支援 · 副手持纸，主手持受损且可用铁锭修复的非匠魂装备。");return;
        }
        if (!smith && !hand.isEmpty()) {Mcc.tell(p,"王国支援 · 仅铁匠修理需要主手装备，其余支援请空出主手。");return;}
        Set<String> jobs=new HashSet<>();
        for (var citizen:c.getCitizenManager().getCitizens()) {
            var workplace=citizen.getWorkBuilding();
            if (workplace==null || !workplace.isBuilt() || citizen.getJob()==null || citizen.getEntity().isEmpty()) continue;
            var worker=citizen.getEntity().get();
            if (worker.isAlive() && !worker.isSleeping() && workplace.getPosition().closerToCenterThan(worker.position(),32))
                jobs.add(citizen.getJob().getJobRegistryEntry().getKey().toString());
        }
        String job=smith?"blacksmith":"";
        if (supply.is(Items.GOLDEN_CARROT) && p.getHealth()<p.getMaxHealth()
                && Mcc.data(p).getLong("fireUntil")<=0) job="healer";
        if (supply.is(Items.BREAD) && p.getFoodData().needsFood()) job="cook";
        if (supply.is(Items.SHIELD)) job="guard";
        if (supply.is(Items.HONEY_BOTTLE) && p.hasEffect(MobEffects.POISON)) job="alchemist";
        if (supply.is(Items.IRON_BARS)) job="mechanic";
        boolean staffed=job.equals("guard") ? jobs.contains("minecolonies:knight") || jobs.contains("minecolonies:ranger")
                : !job.isEmpty() && jobs.contains("minecolonies:"+job);
        if (!staffed) {
            Mcc.tell(p,"王国支援 · 请核对在岗职业、木桶首格物资和实际需求。");return;
        }
        if (box.removeItem(0,1).isEmpty()) return;
        box.setChanged();trigger(p,"support",600);
        switch(job) {
            case "blacksmith" -> hand.setDamageValue(Math.max(0,hand.getDamageValue()-40));
            case "healer" -> p.heal(6);
            case "cook" -> p.getFoodData().eat(7,.8f);
            case "guard" -> buff(p,MobEffects.DAMAGE_RESISTANCE,300,0);
            case "alchemist" -> {p.removeEffect(MobEffects.POISON);p.getInventory().placeItemBackInInventory(new ItemStack(Items.GLASS_BOTTLE));}
            case "mechanic" -> buff(p,MobEffects.ABSORPTION,300,0);
        }
        Mcc.tell(p,"王国支援已结算，首格物资消耗一份。");
    }
    private static boolean camp(ServerPlayer p,Journey s) {
        if (s.camp==null || !s.camp.closerToCenterThan(p.position(),8) || !p.level().isLoaded(s.camp)) return false;
        var state=p.level().getBlockState(s.camp);
        if (!state.is(Blocks.CAMPFIRE) || !state.getValue(CampfireBlock.LIT)) return false;
        boolean bed=false, storage=false;
        for (BlockPos pos:BlockPos.betweenClosed(s.camp.offset(-3,-1,-3),s.camp.offset(3,1,3))) {
            if (!p.level().isLoaded(pos)) continue;
            var b=p.level().getBlockState(pos);
            bed|=b.is(BlockTags.BEDS);
            storage|=b.is(Blocks.BARREL) || b.is(Blocks.CHEST);
            if (bed && storage) return true;
        }
        return false;
    }
    private static void travel(ServerPlayer p,Journey s) {
        CompoundTag d=journal(p);
        if (p.level().dimension()==Level.NETHER) d.putBoolean("nether",true);
        var pos=p.blockPosition();var biome=p.level().getBiome(pos);
        int count=distinct(p,"biomes",biome.getRegisteredName(),15);
        int ruins=d.getCompound("ruins").size();
        if (ruins<5) {
            var registry=p.level().registryAccess().registryOrThrow(Registries.STRUCTURE);
            for (var structure:p.serverLevel().structureManager().getAllStructuresAt(pos).keySet()) {
                if (p.serverLevel().structureManager().getStructureWithPieceAt(pos,structure).isValid())
                    ruins=distinct(p,"ruins",String.valueOf(registry.getKey(structure)),5);
            }
        }
        if (biome.is(BiomeTags.IS_OCEAN) && p.getVehicle() instanceof Boat) {
            if (s.sailing==null) s.sailing=p.position();
            else if (s.sailing.distanceToSqr(p.position())>=512*512) d.putBoolean("ocean",true);
        } else s.sailing=null;
        if (d.contains("home") && d.getString("homeDim").equals(p.level().dimension().location().toString())
                && !BlockPos.of(d.getLong("home")).closerToCenterThan(p.position(),256) && camp(p,s)) d.putBoolean("camp",true);
        if (count>=15 && ruins>=5 && d.getBoolean("ocean") && d.getBoolean("nether") && d.getBoolean("camp")) receive(p,11);
    }
    private static void combine(ServerPlayer p,ItemStack a,ItemStack b) {
        var d=journal(p);boolean unlocked=worn(p,12);
        if (!unlocked && (Mcc.data(p).getBoolean("legacy_12") || !d.getBoolean("brewStand")
                || d.getCompound("brews").size()<10 || !d.getBoolean("splash") || !d.getBoolean("linger")
                || !has(p,Items.BLAZE_POWDER) || !has(p,Items.DRAGON_BREATH))) {
            Mcc.tell(p,"复方实验 · 需亲制酿造台、亲酿十种药剂、喷溅与滞留记录、烈焰粉及龙息。已学者需装备炼金贤者。");return;
        }
        if (a.getCount()!=1 || b.getCount()!=1 || a==b) return;
        PotionContents first=a.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY);
        PotionContents second=b.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY);
        if (!first.customEffects().isEmpty() || !second.customEffects().isEmpty() || !first.hasEffects() || !second.hasEffects()) return;
        Set<String> effects=new HashSet<>();
        for (var dose:List.of(first,second)) for (var effect:dose.getAllEffects()) effects.add(effect.getEffect().getRegisteredName());
        boolean compatible=false;
        for (String pair:List.of("strength speed","instant_health regeneration","fire_resistance water_breathing","poison slowness",
                "invisibility speed","instant_damage weakness")) {
            var ids=pair.split(" ");
            if (effects.equals(Set.of("minecraft:"+ids[0],"minecraft:"+ids[1]))) compatible=true;
        }
        if (!compatible) {Mcc.tell(p,"这两种药性不能调和。");return;}
        for (var effect:second.getAllEffects()) first=first.withEffectAdded(new MobEffectInstance(effect));
        a.set(DataComponents.POTION_CONTENTS,first);
        p.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.GLASS_BOTTLE));
        if (!unlocked) receive(p,12);
        Mcc.tell(p,"复方完成，沿用主手的释放方式。");
    }
    private static final net.minecraft.resources.ResourceLocation PRESSURE=
            net.minecraft.resources.ResourceLocation.parse("mcc:vortex_pressure");
    private static final Map<Mob,Long> pressure=new WeakHashMap<>();
    static void clearVortex(Mob target) {
        if (pressure.isEmpty() || pressure.remove(target)==null) return;
        var armor=target.getAttribute(Attributes.ARMOR);
        if (armor!=null) armor.removeModifier(PRESSURE);
    }
    static void expireVortex(Mob target) {
        if (pressure.isEmpty()) return;
        Long end=pressure.get(target);
        if (end!=null && target.level().getGameTime()>=end) clearVortex(target);
    }
    static void vortex(ServerPlayer p) {
        HitResult hit=p.pick(12,1f,false);
        if (hit.getType()!=HitResult.Type.BLOCK) return;
        Vec3 pos=hit.getLocation();
        int radius=p.isUnderWater()?6:4;
        for (Mob m:enemies(p,pos,radius)) {
            if (m.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)<1) continue;
            var armor=m.getAttribute(Attributes.ARMOR);
            if (armor==null || (armor.getValue()<=0 && !pressure.containsKey(m))) continue;
            armor.addOrUpdateTransientModifier(new AttributeModifier(PRESSURE,-2,AttributeModifier.Operation.ADD_VALUE));
            pressure.put(m,now(p)+60);
        }
        // Only steer already flying hostile arrows, never change shooter or spawn more projectiles.
        for (AbstractArrow a:p.serverLevel().getEntitiesOfClass(AbstractArrow.class,new AABB(pos,pos).inflate(radius))) {
            if (a instanceof ThrownTrident || !(a.getOwner() instanceof Mob m) || !enemy(p,m)
                    || Mcc.protectedTarget(p,m) || a.distanceToSqr(pos)>radius*radius
                    || a.getDeltaMovement().lengthSqr()<.0001 || !p.hasLineOfSight(a)) continue;
            Vec3 motion=a.getDeltaMovement();
            Vec3 turn=motion.add(pos.subtract(a.position()).normalize().scale(.6));
            a.setDeltaMovement(turn.normalize().scale(Math.min(turn.length(),motion.length())));
            a.hasImpulse=true;
        }
    }
    private static void tendGarden(ServerPlayer p,Session session,long t) {
        Vec3 pos=session.garden;
        if (t>session.gardenUntil || p.distanceToSqr(pos)>1024 || !worn(p,6)) {session.garden=null;return;}
        Journey s=j(p);
        if (s.gardenId!=session.gardenUntil) {
            s.gardenId=session.gardenUntil;s.overflow=0;s.picked=false;
        }
        if (t%20==0) {
            if (p.distanceToSqr(pos)<=16 && p.getHealth()>=p.getMaxHealth()
                    && Mcc.data(p).getLong("fireUntil")<=0 && s.overflow<3) s.overflow++;
            // The normal pulse runs later in this tick. Cover only missing world-clock beats.
            if (p.tickCount%5!=0 && (session.echoPos==null || t<session.echoAt)) garden(p,session,t);
        }
        if (s.overflow<3 || s.picked) return;
        if (t%5==0) p.serverLevel().sendParticles(ParticleTypes.END_ROD,pos.x,pos.y+.6,pos.z,3,.15,.2,.15,.01);
        if (p.distanceToSqr(pos)<=2.25 && !p.hasEffect(MobEffects.ABSORPTION) && p.getAbsorptionAmount()<=0) {
            buff(p,MobEffects.ABSORPTION,120,0);
            s.picked=true;
            Mcc.tell(p,"森林的祝福 · 拾取护盾果实，获得 6 秒伤害吸收。");
        }
    }
    private static void windFromSprint(ServerPlayer p,Journey s) {
        if (!p.isSprinting() || !p.onGround() || p.isPassenger() || p.isInWater() || !worn(p,4)) {
            s.sprintFrom=null;return;
        }
        if (s.sprintFrom==null) {s.sprintFrom=p.position();return;}
        Vec3 delta=p.position().subtract(s.sprintFrom);
        if (delta.horizontalDistanceSqr()<16) return;
        s.sprintFrom=p.position();
        if (delta.horizontalDistanceSqr()>100 || Math.abs(delta.y)>2) return;
        Session ss=session(p);
        if (ss.wind<4 && ss.echoPos==null && ss.lastWind!=now(p) && trigger(p,"sprintWind",40)) wind(p);
    }
    static void tick(ServerPlayer p) {
        Session session=sessions.get(p);
        if (session!=null && session.garden!=null) tendGarden(p,session,now(p));
        if (p.tickCount%5!=0) return;
        var s=j(p); var d=Mcc.data(p);
        windFromSprint(p,s);
        free(p,s);
        modifier(p,Attributes.KNOCKBACK_RESISTANCE,"legacy_09",s.freedom>now(p)?.9:0,AttributeModifier.Operation.ADD_VALUE);
        modifier(p,Attributes.ATTACK_SPEED,"legacy_08",mode(p)==1?.10:0,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (!d.getBoolean("legacy_08") && (s.press!=null || s.basin!=null || d.getCompound("dStudies").getBoolean("alloy"))) forge(p,s);
        if (p.tickCount%40==0) {
            if (!d.getBoolean("legacy_10") || !d.getBoolean("legacy_09") || !d.getBoolean("legacy_11")) civic(p,s);
            if (!d.getBoolean("legacy_11")) travel(p,s);
            if (worn(p,11)) {
                s.cold=p.level().getBiome(p.blockPosition()).value().coldEnoughToSnow(p.blockPosition())?s.cold+1:0;
                s.sea=p.isUnderWater()?s.sea+1:0;
                if (s.cold>=5) p.setTicksFrozen(Math.max(0,p.getTicksFrozen()-80));
                if (s.sea>=4) p.setAirSupply(Math.min(p.getMaxAirSupply(),p.getAirSupply()+20));
            } else {s.cold=0;s.sea=0;}
        }
    }
}
