package mcc.live;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hollingsworth.arsnouveau.api.event.ManaRegenCalcEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.events.SpellSummonEvent;
import io.redspace.ironsspellbooks.damage.SpellDamageSource;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import java.io.InputStreamReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.ArrowLooseEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.brewing.PlayerBrewedPotionEvent;
import io.redspace.ironsspellbooks.api.events.SpellHealEvent;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Server-only progression. The registry supplies identity, lineage and compatibility, never a grant. */
public class Practice {
    static final String TY = "mcc:origin_01", FG = "mcc:origin_08",
            YY = "mcc:origin_09", TJ = "mcc:origin_10";
    static final Map<String,JsonObject> BOOKS = registry("books");
    static final Map<String,JsonObject> LEGACIES = registry("legacy");
    static final Set<String> SWORDS = registry("swords").keySet();
    static Map<String,JsonObject> registry(String name) {
        Map<String,JsonObject> rows = new LinkedHashMap<>();
        try (var r = new InputStreamReader(Objects.requireNonNull(
                Practice.class.getResourceAsStream("/mccdata/" + name + ".json")), StandardCharsets.UTF_8)) {
            for (JsonElement el : JsonParser.parseReader(r).getAsJsonArray()) {
                JsonObject row = el.getAsJsonObject();
                rows.put(row.get("id").getAsString(), row);
            }
        } catch (IOException e) { throw new IllegalStateException(name, e); }
        return rows;
    }
    static String gf(int n) { return "mcc:gf_" + (n < 10 ? "0" : "") + n; }
    static String key(String id) { return id.substring(4); }
    static boolean eligible(ServerPlayer p) {
        return !(p instanceof FakePlayer) && !p.isSpectator() && !p.isCreative() && p.isAlive()
                && Mcc.ready(p) && !Mcc.origin(p).isEmpty();
    }
    static String name(String id) {
        JsonObject row = BOOKS.getOrDefault(id, LEGACIES.get(id));
        return row == null ? "空" : row.get("name").getAsString();
    }
    static String root(String id) {
        return BOOKS.containsKey(id) ? BOOKS.get(id).getAsJsonArray("lineage").get(0).getAsString() : "";
    }
    static boolean permitted(ServerPlayer p, String id) {
        String origin = Mcc.origin(p);
        if (BOOKS.containsKey(id)) {
            String driver = BOOKS.get(id).get("driver").getAsString();
            return !(TY.equals(origin) && "法".equals(driver) || TJ.equals(origin) && "武".equals(driver));
        }
        if (!LEGACIES.containsKey(id)) return false;
        if (TJ.equals(origin)) return LegacyRules.soulAllowed(id);
        JsonObject rules = LEGACIES.get(id).getAsJsonObject("compatibility");
        if (!rules.has(origin)) return true;
        JsonElement allow = rules.getAsJsonObject(origin).get("allowed");
        return !allow.isJsonNull() && allow.getAsBoolean();
    }
    public static void status(ServerPlayer p) {
        if (!Mcc.ready(p)) { Mcc.tell(p, "请先确认命格。"); return; }
        CompoundTag d = Mcc.data(p);
        StringJoiner learned = new StringJoiner("、"), owned = new StringJoiner("、");
        for (String id : BOOKS.keySet()) {
            int level = d.getInt(key(id));
            if (level > 0) learned.add(key(id) + " " + name(id) + "·" +
                    List.of("入门","小成","登堂","大成","圆满").get(Math.min(5,level)-1));
        }
        for (String id : LEGACIES.keySet()) if (d.getBoolean(key(id))) owned.add(key(id) + " " + name(id));
        Mcc.tell(p,"在练 " + name(d.getString("book1")) +
                (YY.equals(Mcc.origin(p)) ? " / " + name(d.getString("book2")) : "") +
                "　已学 " + learned.setEmptyValue("无"));
        Training.status(p);
        Mcc.tell(p,"传承 " + name(d.getString("legacy1")) +
                (FG.equals(Mcc.origin(p)) ? " / " + name(d.getString("legacy2")) : "") +
                "　已得 " + owned.setEmptyValue("无"));
        int waitingBooks=0,readingBooks=0;
        for(int n=0;n<100;n++)if(level(p,n)==0&&Folios.earned(p,n)){
            if(d.getCompound("folios").getInt("serial"+n)>0)readingBooks++;
            else waitingBooks++;
        }
        if(waitingBooks+readingBooks>0)Mcc.tell(p,"藏经阁 · 待领取 "+waitingBooks+" 门，待研读 "+readingBooks+" 门。按 I 选功法，领书后手持右击。");
        if (!Folios.earned(p,0) && permitted(p, gf(0)))
            Mcc.tell(p, d.getBoolean("dSword") ? "试剑篇 · 已亲手铸剑，再以剑有效命中野外生物。"
                    : "试剑篇 · 亲手合成一把剑，再以剑有效命中野外生物。");
        if (!Folios.earned(p,19) && permitted(p,gf(19)))
            Mcc.tell(p,"锻体诀 · 亲手砍树、挖土或采石，并完成一次有效近战。");
        if (d.getInt("gf_53")==0) Mcc.tell(p,"巧手篇 · 合成镐、斧、锹或锄，再制红石火把等器件。");
        if (d.getInt("gf_58")==0 && permitted(p,gf(58))) Mcc.tell(p,"养气诀 · 用铁魔法或魔艺的法术书施法。");
        if (d.getInt("gf_33")==0 && permitted(p,gf(33))) Mcc.tell(p,"站桩功 · 潜行空手右击标靶，随后双脚着地格挡敌人。");
        if (d.getInt("gf_37")==0) Mcc.tell(p,"吐纳 · 有性、命经历后潜行空手右击工作台，静立三秒。");
        if (d.getInt("gf_79")==0 && permitted(p,gf(79))) Mcc.tell(p,"驭物篇 · 潜行丢出一根羽毛，瞄准两格外标靶顶面。");
        var records=DStudy.journal(p);
        if (records.contains("base") && worn(p,11)) Mcc.tell(p,"营地记录 · "+records.getString("baseDim")+" "+BlockPos.of(records.getLong("base")).toShortString());
        if (records.contains("waiting",10) && !records.getCompound("waiting").isEmpty()) {
            StringJoiner waiting=new StringJoiner("、");
            for (String k:records.getCompound("waiting").getAllKeys()) if (BOOKS.containsKey("mcc:"+k)) waiting.add(name("mcc:"+k));
            Mcc.tell(p,"试炼已记，待补前置 · "+waiting);
        }
        usage(p,d.getString("legacy1"));
        if (FG.equals(Mcc.origin(p))) usage(p,d.getString("legacy2"));
    }
    public static void equip(ServerPlayer p, String id, int slot) {
        if (!Mcc.ready(p) || Mcc.origin(p).isEmpty()) { Mcc.tell(p,"请先确认命格。"); return; }
        boolean legacy = LEGACIES.containsKey(id);
        if (!legacy && !BOOKS.containsKey(id)) { Mcc.tell(p,"未登记的功法或传承。"); return; }
        if (slot != 1 && !(slot == 2 && (legacy ? FG : YY).equals(Mcc.origin(p)))) {
            Mcc.tell(p, legacy ? "仅凡骨有第二个传承槽。" : "仅阴阳两仪有第二个功法槽。"); return;
        }
        CompoundTag d = Mcc.data(p);
        if (!permitted(p,id)) {
            Mcc.tell(p, legacy && TJ.equals(Mcc.origin(p)) ? "天眷无法驱动这项传承。" : "命格不允许修习此项。");
            return;
        }
        if (legacy ? !d.getBoolean(key(id)) : d.getInt(key(id)) < 1) {
            Mcc.tell(p, legacy ? "尚未得到此传承。" : "尚未领悟此功法。"); return;
        }
        String prefix = legacy ? "legacy" : "book";
        if (id.equals(d.getString(prefix + slot))) return;
        String other = d.getString(prefix + (3 - slot));
        if (legacy ? id.equals(other) : root(id).equals(root(other))) {
            Mcc.tell(p, legacy ? "不能重复装备相同传承。" : "同源进阶共用一槽，请在原槽替换。"); return;
        }
        replace(p,legacy,slot,id);
        refresh(p);
        Mcc.sync(p);
        Mcc.tell(p,"已装备「" + name(id) + "」");
    }

    // Both the individual equip and an already validated loadout use the same passive cleanup.
    static void replace(ServerPlayer p,boolean legacy,int slot,String id){
        var d=Mcc.data(p);
        String field=(legacy?"legacy":"book")+slot;
        String replaced=d.getString(field);
        if(id.equals(replaced))return;
        if(id.isEmpty())d.remove(field);else d.putString(field,id);
        if (gf(26).equals(replaced) && sessions.containsKey(p)) session(p).guard = 0;
        if (gf(67).equals(root(replaced)) && sessions.containsKey(p)) session(p).embers = 0;
        if (gf(75).equals(root(replaced)) && sessions.containsKey(p)) {
            session(p).charge = 0;
            session(p).movePos = null;
        }
        if (legacy) {
            // Changing the second slot must not reset the first slot or refresh a book.
            Session s = sessions.get(p);
            if (s != null) {
                switch (replaced) {
                    case "mcc:legacy_01" -> s.glideStart = 0;
                    case "mcc:legacy_02" -> s.lookPos = null;
                    case "mcc:legacy_03" -> s.seed = null;
                    case "mcc:legacy_04" -> { s.echoPos = null; s.wind = 0; }
                    case "mcc:legacy_05" -> s.debts.clear();
                    case "mcc:legacy_06" -> s.garden = null;
                    case "mcc:legacy_07" -> s.anchor = null;
                    default -> {}
                }
            }
            if(!id.isEmpty())usage(p,id);
        }
    }
    static void learn(ServerPlayer p, int n) {
        Folios.qualify(p,n);
    }
    // First applied technique is the 小成 proof. R is guidance, never a grant.
    static void applied(ServerPlayer p, int n) {
        if (level(p,n)==1) Training.promote(p,n,2);
    }
    static int level(ServerPlayer p,int n) { return Mcc.data(p).getInt(key(gf(n))); }
    static boolean active(ServerPlayer p,int n) {
        String id = gf(n);
        if (Mcc.data(p).getInt(key(id)) < 1 || !permitted(p,id)) return false;
        String first = Mcc.data(p).getString("book1");
        if (carries(p,first,id)) return true;
        if (!YY.equals(Mcc.origin(p))) return false;
        String second = Mcc.data(p).getString("book2");
        return !root(first).equals(root(second)) && carries(p,second,id);
    }
    // A learned lower core is included once by its equipped upgrade. Branches never inherit.
    static boolean carries(ServerPlayer p,String selected,String core) {
        if (!BOOKS.containsKey(selected) || !Mcc.knows(p,selected) || !permitted(p,selected)) return false;
        if (selected.equals(core)) return true;
        for (JsonElement ancestor : BOOKS.get(selected).getAsJsonArray("lineage"))
            if (ancestor.getAsString().equals(core)) return true;
        return false;
    }
    static boolean sword(ItemStack s) {
        return !s.isEmpty() && (s.is(ItemTags.SWORDS) || s.getItem() instanceof SwordItem
                || s.canPerformAction(ItemAbilities.SWORD_SWEEP)
                || SWORDS.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()));
    }
    static boolean tool(ItemStack s) {
        return s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.AXES) || s.is(ItemTags.HOES);
    }
    static boolean target(ServerPlayer p, LivingEntity e) {
        return (e instanceof Enemy || e instanceof Animal) && !(e instanceof IMagicSummon) && !(e instanceof OwnableEntity o && o.getOwnerUUID() != null)
                && !e.getType().getDescriptionId().startsWith("entity.minecolonies.")
                && !e.isAlliedTo(p) && !p.isAlliedTo(e) && !e.isPassenger() && !e.isVehicle();
    }
    @SubscribeEvent
    public static void craft(PlayerEvent.ItemCraftedEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p)) return;
        CompoundTag d = Mcc.data(p);
        ItemStack s = e.getCrafting();
        if (s.isEmpty()) return;
        Training.craft(p,s);
        DMartial.craft(p,e);
        DLegacy.craft(p,e);
        if (sword(s) && !d.getBoolean("dSword") && permitted(p,gf(0))) {
            d.putBoolean("dSword",true);
            Mcc.tell(p,"剑已铸成。以剑命中野外生物，再去任务书领取《试剑篇》。");
            Mcc.sync(p);
        }
        if (tool(s)) d.putBoolean("dTool",true);
        if (s.is(Items.REDSTONE_TORCH) || s.is(Items.REPEATER) || s.is(Items.COMPARATOR)
                || s.is(Items.PISTON) || s.is(Items.DISPENSER) || s.is(Items.OBSERVER)
                || s.is(Items.DROPPER) || s.is(Items.REDSTONE_LAMP)) d.putBoolean("dCircuit",true);
        if (d.getInt("gf_53") > 0 && (s.is(Items.PISTON) || s.is(Items.DISPENSER))) learn(p,54);
        if (d.getBoolean("dTool") && d.getBoolean("dCircuit")) learn(p,53);
        if (Launchers.bow(s)) d.putBoolean("dBow",true);
        if (s.is(ItemTags.ARROWS)) d.putBoolean("dArrow",true);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void work(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !eligible(p)) return;
        DCrafts.harvest(p,e);
        CompoundTag d = Mcc.data(p);
        var state = e.getState();
        if (state.is(BlockTags.LOGS)) d.putBoolean("dWood",true);
        if (state.is(BlockTags.LOGS) || (state.is(BlockTags.MINEABLE_WITH_PICKAXE)
                && p.hasCorrectToolForDrops(state,p.level(),e.getPos()))
                || state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            d.putBoolean("dLabor",true);
            if (d.getBoolean("dCombat")) learn(p,19);
        }
    }
    private record Combo(long tick, int hits) {}
    static final Map<ServerPlayer,Combo> COMBO = new WeakHashMap<>();
    static long now(ServerPlayer p) { return p.level().getGameTime(); }
    @SubscribeEvent
    public static void hit(LivingDamageEvent.Post e) {
        if (!(e.getNewDamage() > 0) || !Float.isFinite(e.getNewDamage()) || Mcc.casting()) return;
        DStudy.hit(e);
        if (e.getEntity() instanceof ServerPlayer struck && eligible(struck)
                && e.getSource().is(DamageTypes.LIGHTNING_BOLT) && struck.level().isThundering()
                && level(struck,58)>0) learn(struck,75);
        if (e.getEntity() instanceof ServerPlayer victim && eligible(victim)
                && e.getSource().getEntity() instanceof Enemy) {
            if (victim.getHealth() > 0) {
                applied(victim,19);
                if (worn(victim,5)) {
                    Session s = session(victim);
                    UUID foe = e.getSource().getEntity().getUUID();
                    Debt old = s.debts.get(foe);
                    float remaining = old != null && old.until >= now(victim) ? old.amount : 0;
                    s.debts.put(foe,new Debt(now(victim)+100,remaining+e.getNewDamage()*0.6f));
                }
            }
        }
        if (!(e.getSource().getEntity() instanceof ServerPlayer p)
                || !eligible(p) || !target(p,e.getEntity())) return;
        CompoundTag d = Mcc.data(p);
        if (e.getSource().getDirectEntity() instanceof AbstractArrow arrow
                && arrow.getWeaponItem() != null && Launchers.bow(arrow.getWeaponItem())) {
            if (d.getInt("gf_41") > 0 && e.getEntity().distanceToSqr(p) >= 30*30) {
                applied(p,41);
                learn(p,42);
            }
            if (d.getBoolean("dBow") && d.getBoolean("dArrow")) learn(p,41);
            return;
        }
        if (e.getSource().getDirectEntity() != p || !e.getSource().is(DamageTypes.PLAYER_ATTACK)) return;
        ItemStack weapon = p.getMainHandItem();
        melee(p,e.getEntity(),weapon,e.getNewDamage());
        if (sword(weapon)) {
            if (d.getBoolean("dSword")) learn(p,0);
            if (level(p,0)>=2 && e.getEntity() instanceof Enemy
                    && e.getNewDamage()>=e.getEntity().getMaxHealth() && e.getEntity().getHealth()<=0) learn(p,9);
            if (active(p,0) || active(p,1)) {
                Combo prev = COMBO.get(p);
                long t = now(p);
                if (prev == null || t != prev.tick) {
                    int hits = prev != null && t-prev.tick <= 40 ? Math.min(4,prev.hits + 1) : 1;
                    COMBO.put(p,new Combo(t,hits));
                    if (hits >= 3 && level(p,0) >= 2) learn(p,1);
                    if (hits >= 2) applied(p,0);
                    refresh(p);
                }
            }
        }
        session(p).lastMelee = now(p);
        if (weapon.is(ItemTags.AXES) && d.getBoolean("dWood") && e.getEntity() instanceof Enemy) learn(p,17);
        if (weapon.isEmpty() && level(p,19) >= 2 && e.getEntity() instanceof Enemy
                && e.getEntity().getHealth() <= 0) learn(p,20);
        d.putBoolean("dCombat",true);
        if (d.getBoolean("dLabor")) learn(p,19);
    }
    @SubscribeEvent
    public static void ironCast(SpellOnCastEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && !Mcc.casting()
                && e.getCastSource() == CastSource.SPELLBOOK && !e.getSpellId().isBlank()) {
            if (e.getManaCost()>0 && !DMagic.mana(p).getPlayerRecasts().hasRecastForSpell(e.getSpellId())) {
                Training.cast(p,e.getSpellId());
                applied(p,58);
            }
            learn(p,58);
            DMagic.cast(p,e);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void arsCast(SpellCastEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && !Mcc.casting()
                && e.context != null && e.context.getCasterTool() != null
                && e.context.getCasterTool().getItem() instanceof SpellBook) {
            Training.cast(p,null);
            applied(p,58);
            learn(p,58);
        }
    }
    @SubscribeEvent
    public static void regen(ManaRegenCalcEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && active(p,58) && e.getRegen() > 0)
            e.setRegen(e.getRegen() * (level(p,58) >= 2 ? 1.12 : 1.08));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tame(AnimalTameEvent e) {
        if (e.getTamer() instanceof ServerPlayer p && eligible(p)) {
            learn(p,50);
            DSpirits.tame(p,e.getAnimal());
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void summon(SpellSummonEvent<?> e) {
        if (!(e.getCaster() instanceof ServerPlayer p) || !eligible(p) || Mcc.casting()
                || e.getCreature() == null || !e.getCreature().isAlive() || !permitted(p,gf(86))) return;
        DSpirits.summon(p,e.getCreature());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void collect(ItemEntityPickupEvent.Post e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !eligible(p)
                || e.getOriginalStack().getCount() <= e.getCurrentStack().getCount()) return;
        ItemStack item = e.getOriginalStack();
        CompoundTag d = Mcc.data(p);
        if (item.is(ItemTags.FLOWERS)) d.putBoolean("dFlower",true);
        if (item.is(Items.BROWN_MUSHROOM) || item.is(Items.RED_MUSHROOM)) d.putBoolean("dFungus",true);
        if (item.is(Items.SUGAR_CANE) || item.is(Items.KELP) || item.is(Items.NETHER_WART)
                || item.is(Items.CACTUS) || item.is(Items.SWEET_BERRIES)) d.putBoolean("dHerb",true);
        if (d.getBoolean("dFlower") && d.getBoolean("dFungus") && d.getBoolean("dHerb")) learn(p,46);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void harvest(BlockDropsEvent e) {
        if (!(e.getBreaker() instanceof ServerPlayer p) || !eligible(p) || e.isCanceled()) return;
        Training.harvest(p,e);
        if (!e.getDrops().isEmpty() && tool(e.getTool()) && e.getTool().isCorrectToolForDrops(e.getState())) applied(p,53);
        if (!active(p,46)
                || !e.getState().is(Blocks.NETHER_WART)
                || e.getState().getValue(NetherWartBlock.AGE) < NetherWartBlock.MAX_AGE
                || p.getRandom().nextFloat() >= 0.20f) return;
        for (var drop : e.getDrops()) {
            ItemStack stack = drop.getItem();
            if (stack.is(Items.NETHER_WART) && stack.getCount() < stack.getMaxStackSize()) {
                stack.grow(1);
                break;
            }
        }
    }
    @SubscribeEvent
    public static void draw(ArrowLooseEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && e.hasAmmo()
                && Launchers.bow(e.getBow()) && e.getCharge() > 0 && e.getCharge() < 20
                && active(p,41)) e.setCharge(Math.min(20, e.getCharge() + (level(p,41) >= 2 ? 3 : 2)));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void block(LivingShieldBlockEvent e) {
        if (e.isCanceled() || !Float.isFinite(e.getBlockedDamage()) || Mcc.casting()) return;
        DMartial.guard(e);
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p) || !e.getBlocked()
                || e.getBlockedDamage() <= 0 || !(e.getDamageSource().getEntity() instanceof Enemy)) return;
        if (e.getDamageSource().getEntity() instanceof LivingEntity foe) Training.guard(p,foe);
        if (level(p,19) >= 2) learn(p,26);
        if (active(p,26)) {
            Session s = session(p);
            s.guard = Math.min(4f, e.getBlockedDamage() * 0.25f);
            s.guardUntil = now(p)+60;
        }
        if (worn(p,4)) wind(p);
    }
    @SubscribeEvent
    public static void damage(LivingDamageEvent.Pre e) {
        if (!(e.getNewDamage() > 0) || Mcc.casting()) return;
        DStudy.pre(e);
        if (e.getEntity() instanceof TamableAnimal pet && pet.isTame() && pet.getOwner() instanceof ServerPlayer owner
                && eligible(owner) && active(owner,50) && e.getSource().getEntity() instanceof Enemy)
            e.setNewDamage(e.getNewDamage()*0.9f);
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !eligible(p) || !target(p,e.getEntity())) return;
        if (e.getSource() instanceof SpellDamageSource spell && spell.spell()!=null) {
            Session s = session(p);
            if (active(p,67) && e.getEntity().isOnFire() && s.lastBurn != now(p)) {
                s.lastBurn = now(p);
                if (++s.embers >= 3) {
                    s.embers=0;
                    e.setNewDamage(e.getNewDamage()*1.25f);
                    DMagic.ignite(p,e.getEntity());
                    p.serverLevel().sendParticles(ParticleTypes.FLAME,e.getEntity().getX(),e.getEntity().getY()+1,
                            e.getEntity().getZ(),8,0.3,0.3,0.3,0.02);
                }
            }
            if (active(p,75) && s.charge>=4 && e.getEntity().isInWaterOrRain()) {
                s.charge=0;
                e.setNewDamage(e.getNewDamage()*1.15f);
            }
            return;
        }
        if (e.getSource().getDirectEntity() instanceof AbstractArrow a && a.getWeaponItem()!=null) {
            ItemStack bow = a.getWeaponItem();
            if (Launchers.bow(bow) && a.isCritArrow() && active(p,42)) e.setNewDamage(e.getNewDamage()*1.12f);
            if (Launchers.crossbow(bow) && active(p,54)) e.setNewDamage(e.getNewDamage()*1.10f);
            return;
        }
        if (e.getSource().getDirectEntity() != p || !e.getSource().is(DamageTypes.PLAYER_ATTACK)) return;
        float extra = 0;
        if (active(p,9) && sword(p.getMainHandItem()) && now(p)-session(p).lastMelee>=60)
            extra += e.getNewDamage()*0.15f;
        if (active(p,17) && p.getMainHandItem().is(ItemTags.AXES)) extra += e.getNewDamage()*0.08f;
        if (active(p,30) && p.getHealth() < p.getMaxHealth()*0.5f) extra += e.getNewDamage()*0.12f;
        Session s = sessions.get(p);
        if (s != null && s.guard > 0 && s.guardUntil >= now(p) && active(p,26)) {
            extra += s.guard;
            s.guard = 0;
        }
        if (extra > 0) e.setNewDamage(e.getNewDamage()+extra);
    }
    static final Map<ServerPlayer,Session> sessions = new WeakHashMap<>();
    private record Debt(long until,float amount) {}
    static final class Session {
        final Map<UUID,Debt> debts = new HashMap<>();
        long guardUntil, lastWind = -1, echoAt, seedUntil, lookStart, glideStart;
        float guard, echoDamage;
        int wind;
        UUID seed;
        Vec3 echoPos, lookPos, garden, anchor;
        long gardenUntil, anchorUntil;
        long lastMelee=-60, lastBurn=-1, jumpTick, lastStep=-200;
        int embers, charge;
        Vec3 jumpPos, movePos, forestEntry;
    }
    static Session session(ServerPlayer p) { return sessions.computeIfAbsent(p,k -> new Session()); }
    static String legacy(int n) { return "mcc:legacy_" + (n < 10 ? "0" : "") + n; }
    static boolean worn(ServerPlayer p,int n) {
        String id = legacy(n);
        CompoundTag d = Mcc.data(p);
        return (id.equals(d.getString("legacy1")) || FG.equals(Mcc.origin(p)) && id.equals(d.getString("legacy2")))
                && d.getBoolean(key(id)) && permitted(p,id);
    }
    static void usage(ServerPlayer p,String id) {
        String hint = switch(id) {
            case "mcc:legacy_01" -> "空中潜行滑翔，俯视下落蓄力，落地时潜行震击。";
            case "mcc:legacy_02" -> "潜行凝视同一地点，牵引附近敌人。";
            case "mcc:legacy_03" -> "普通近战留火种，随后用斧命中同敌引燃。";
            case "mcc:legacy_04" -> "有效近战与格挡为飞轮蓄力，满后下一击在原处复刻。";
            case "mcc:legacy_05" -> "受击后五秒内以近战反击伤害来源，追回灰血。";
            case "mcc:legacy_06" -> "潜行持小麦种子右击草方块，消耗一粒催生临时花园。";
            case "mcc:legacy_07" -> "潜行持末影之眼右击地面短移，五秒内重复操作返回。";
            case "mcc:legacy_08" -> "潜行手持本人新制匠魂装备右击铁砧，更换大师工艺。";
            case "mcc:legacy_09" -> "遭击或受控积满意志，潜行举盾解控。";
            case "mcc:legacy_10" -> "领主副手持纸，潜行右击自放的领地木桶。请铁匠修理时主手持可用铁锭修复的受损装备，其余支援主手留空。";
            case "mcc:legacy_11" -> "床、木桶或箱子围绕营火，潜行空手右击营火休息。";
            case "mcc:legacy_12" -> "双手各持一瓶兼容药剂，潜行右击空炼药锅调和。";
            default -> "";
        };
        if (!hint.isEmpty()) Mcc.tell(p,hint);
    }
    static void receive(ServerPlayer p,int n) {
        String id=legacy(n);
        CompoundTag d=Mcc.data(p);
        if (d.getBoolean(key(id))) return;
        d.putBoolean(key(id),true);
        Mcc.tell(p,"取得传承「"+name(id)+"」");
        if (!permitted(p,id)) Mcc.tell(p,"命格限制，不能装备。");
        else if (d.getString("legacy1").isEmpty()) equip(p,id,1);
        Mcc.sync(p);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void kill(LivingDeathEvent e) {
        DStudy.kill(e);
        if (e.getEntity() instanceof ServerPlayer dead) {
            sessions.remove(dead);
            COMBO.remove(dead);
            Mcc.data(dead).remove("dLowVictory");
            return;
        }
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !eligible(p)) return;
        LivingEntity victim = e.getEntity();
        int n = switch(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString()) {
            case "minecraft:ender_dragon" -> 1;
            case "cataclysm:the_leviathan" -> 2;
            case "cataclysm:ignis" -> 3;
            case "cataclysm:the_harbinger" -> 4;
            case "minecraft:wither" -> 5;
            default -> 0;
        };
        if (n != 0) receive(p,n);
        if (!Mcc.casting() && victim instanceof Enemy && target(p,victim)
                && level(p,19) > 0 && p.getHealth() < p.getMaxHealth()*0.5f
                && (n != 0 || victim.getMaxHealth() >= 40) && permitted(p,gf(30))) {
            Mcc.data(p).putBoolean("dLowVictory",true);
        }
    }
    static void wind(ServerPlayer p) {
        Session s = session(p);
        if (s.lastWind == now(p) || s.echoPos != null || s.wind >= 4) return;
        s.lastWind = now(p);
        if (++s.wind == 4) Mcc.tell(p,"飞轮蓄满，下一次近战将在原处复刻。");
    }
    static void melee(ServerPlayer p,LivingEntity target,ItemStack weapon,float dealt) {
        if (weapon.isEmpty() && active(p,20))
            target.knockback(0.45,p.getX()-target.getX(),p.getZ()-target.getZ());
        if (!(target instanceof Enemy)) return;
        Session s = session(p);
        long t = now(p);
        if (worn(p,5)) {
            Debt owed = s.debts.get(target.getUUID());
            if (owed != null && owed.until >= t) {
                float amount = Math.min(Math.min(owed.amount,dealt),p.getMaxHealth()-p.getHealth());
                if (amount > 0) {
                    s.debts.remove(target.getUUID());
                    if (owed.amount > amount) s.debts.put(target.getUUID(),new Debt(owed.until,owed.amount-amount));
                    p.heal(amount);
                }
            }
        }
        if (worn(p,3)) {
            if (target.getUUID().equals(s.seed) && t <= s.seedUntil && weapon.is(ItemTags.AXES)) {
                s.seed = null;
                target.igniteForSeconds(4);
                for (Mob foe : enemies(p,target.position(),3)) if (foe != target && !foe.isOnFire()) foe.igniteForSeconds(2);
            } else {
                s.seed = target.getUUID();
                s.seedUntil = t+100;
            }
        }
        if (worn(p,4)) {
            if (s.wind == 4 && s.lastWind != t && s.echoPos == null) {
                s.wind = 0;
                s.echoPos = target.position();
                s.echoAt = t+10;
                s.echoDamage = Math.min(12,dealt*0.4f);
            } else wind(p);
        }
    }
    static List<Mob> enemies(ServerPlayer p,Vec3 center,double radius) {
        return p.serverLevel().getEntitiesOfClass(Mob.class,new AABB(center,center).inflate(radius),
                m -> m instanceof Enemy && !Mcc.protectedTarget(p,m) && target(p,m)
                && m.distanceToSqr(center) <= radius*radius && p.hasLineOfSight(m));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void land(LivingFallEvent e) {
        if (e.getEntity() instanceof ServerPlayer runner && eligible(runner) && active(runner,16))
            e.setDistance(Math.max(0,e.getDistance()-1));
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p) || !worn(p,1)
                || !p.isShiftKeyDown() || e.getDistance() < 4 || Mcc.casting()) return;
        float power = Math.min(8f, e.getDistance()*0.7f);
        e.setDamageMultiplier(e.getDamageMultiplier()*0.5f);
        if (now(p) < Mcc.data(p).getLong("dDiveNext")) return;
        Mcc.data(p).putLong("dDiveNext",now(p)+40);
        for (Mob mob : enemies(p,p.position(),3)) Mcc.hit(p,mob,power);
        p.serverLevel().sendParticles(ParticleTypes.CLOUD,p.getX(),p.getY()+0.2,p.getZ(),14,1,0.1,1,0.03);
    }
    static boolean safe(ServerPlayer p,Vec3 point) {
        var world = p.serverLevel();
        BlockPos feet = BlockPos.containing(point);
        BlockPos floor = feet.below();
        AABB box = p.getBoundingBox().move(point.subtract(p.position())).expandTowards(0,0.35,0);
        if (!world.isInWorldBounds(feet.above()) || !world.isInWorldBounds(floor)
                || !world.getWorldBorder().isWithinBounds(box) || !world.getChunkSource().hasChunk(feet.getX()>>4,feet.getZ()>>4)
                || !world.noCollision(p,box) || world.containsAnyLiquid(box)) return false;
        var base = world.getBlockState(floor);
        return base.isFaceSturdy(world,floor,Direction.UP) && !base.is(Blocks.MAGMA_BLOCK)
                && !base.is(Blocks.CACTUS) && world.getBlockState(feet).isAir() && world.getBlockState(feet.above()).isAir();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void use(PlayerInteractEvent.RightClickBlock e) {
        DStudy.use(e);
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p) || !p.isShiftKeyDown()
                || e.getHand()!=InteractionHand.MAIN_HAND || p.isPassenger() || !p.onGround()
                || e.getFace() != Direction.UP || e.isCanceled()) return;
        ItemStack stack = e.getItemStack();
        CompoundTag d = Mcc.data(p);
        long t = now(p);
        if (worn(p,6) && stack.is(Items.WHEAT_SEEDS) && p.level().getBlockState(e.getPos()).is(Blocks.GRASS_BLOCK)) {
            e.setCancellationResult(InteractionResult.SUCCESS);
            e.setCanceled(true);
            if (d.getLong("dGardenNext") > t) { Mcc.tell(p,"花园尚在恢复。"); return; }
            Session s = session(p);
            stack.shrink(1);
            s.garden = Vec3.atBottomCenterOf(e.getPos().above());
            s.gardenUntil = t+120;
            d.putLong("dGardenNext",t+400);
        } else if (worn(p,7) && stack.is(Items.ENDER_EYE)
                && !p.level().getBlockState(e.getPos()).is(Blocks.END_PORTAL_FRAME)) {
            e.setCancellationResult(InteractionResult.SUCCESS);
            e.setCanceled(true);
            Session s = session(p);
            boolean back = s.anchor != null && t <= s.anchorUntil;
            if (!back && d.getLong("dAnchorNext") > t) { Mcc.tell(p,"空间锚点尚在恢复。"); return; }
            Vec3 goal = back ? s.anchor : Vec3.atBottomCenterOf(e.getPos().above());
            var sight = p.pick(6,1f,false);
            if ((!back && (goal.distanceToSqr(p.position()) > 36 || goal.distanceToSqr(p.position()) < 1
                    || sight.getType()!=HitResult.Type.BLOCK || !sight.getLocation().closerThan(goal,0.8))) || !safe(p,goal)) {
                Mcc.tell(p,"落点不安全或超出范围。"); return;
            }
            if (back) s.anchor = null;
            else {
                if (!safe(p,p.position())) { Mcc.tell(p,"脚下无法设置安全锚点。"); return; }
                s.anchor = p.position();
                s.anchorUntil = t+100;
                d.putLong("dAnchorNext",t+300);
            }
            p.teleportTo(goal.x,goal.y,goal.z);
        }
    }
    static void garden(ServerPlayer p,Session s,long t) {
        if (s.garden == null || !worn(p,6)) return;
        if (t > s.gardenUntil || p.distanceToSqr(s.garden) > 32*32) { s.garden=null; return; }
        if (t%20!=0) return;
        Vec3 v = s.garden;
        p.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER,v.x,v.y+0.6,v.z,20,1.8,0.4,1.8,0.01);
        for (LivingEntity ally : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new AABB(v,v).inflate(4), a -> a.isAlive() && a.distanceToSqr(v)<=16)) {
            if (ally==p || p.isAlliedTo(ally) || ally instanceof OwnableEntity o && p.getUUID().equals(o.getOwnerUUID()))
                ally.heal(1);
            else if (ally instanceof Enemy && !Mcc.protectedTarget(p,ally))
                ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,24,0));
        }
    }
    static void gaze(ServerPlayer p,Session s,long t) {
        if (!worn(p,2) || !p.isShiftKeyDown() || Mcc.data(p).getLong("dVortexNext") > t) { s.lookPos=null; return; }
        HitResult hit = p.pick(12,1f,false);
        if (hit.getType() == HitResult.Type.MISS) { s.lookPos=null; return; }
        Vec3 pos = hit.getLocation();
        if (s.lookPos == null || !s.lookPos.closerThan(pos,1.25)) {
            s.lookPos = pos;
            s.lookStart = t;
        } else if (t-s.lookStart >= 40) {
            for (Mob m : enemies(p,pos,p.isUnderWater()?6:4)) {
                if (m.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 1) continue;
                Vec3 delta = pos.subtract(m.position()).normalize().scale(0.45);
                m.push(delta.x,0.08,delta.z);
            }
            p.serverLevel().sendParticles(ParticleTypes.SPLASH,pos.x,pos.y+0.5,pos.z,24,1,0.2,1,0.05);
            s.lookPos = null;
            Mcc.data(p).putLong("dVortexNext",t+120);
        }
    }
    static void pulse(ServerPlayer p,Session s,long t) {
        if (s.echoPos != null && t >= s.echoAt) {
            Vec3 strike = s.echoPos;
            s.echoPos = null;
            if (t <= s.echoAt+5 && worn(p,4) && p.distanceToSqr(strike) < 32*32) {
                p.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK,strike.x,strike.y+0.8,strike.z,1,0,0,0,0);
                for (Mob mob : enemies(p,strike,1.6)) Mcc.hit(p,mob,s.echoDamage);
            }
        }
        if (s.anchor != null && t > s.anchorUntil) s.anchor=null;
        s.debts.values().removeIf(debt -> debt.until < t);
        garden(p,s,t);
        gaze(p,s,t);
        if (p.onGround()) s.glideStart=0;
        else if (worn(p,1) && p.isShiftKeyDown() && p.getXRot()<45 && !p.isInWater() && !p.isFallFlying()
                && !p.isPassenger() && p.getDeltaMovement().y < -0.25) {
            if (s.glideStart == 0) s.glideStart=t;
            if (t-s.glideStart < 40) {
                Vec3 dir = p.getLookAngle();
                p.setDeltaMovement(dir.x*0.36,-0.20,dir.z*0.36);
                p.hurtMarked=true;
            }
        }
    }
    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { sessions.remove(p); COMBO.remove(p); DStudy.clear(p); }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { sessions.remove(p); COMBO.remove(p); DStudy.clear(p); }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p)) { DCrafts.place(p,e); DLegacy.place(p,e); }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launch(EntityJoinLevelEvent e) {
        if (!e.loadedFromDisk() && e.getEntity() instanceof io.redspace.ironsspellbooks.entity.spells.magic_missile.MagicMissileProjectile bolt
                && bolt.getOwner() instanceof ServerPlayer owner && eligible(owner)
                && TJ.equals(Mcc.origin(owner)) && bolt.getPersistentData().getBoolean("mccSoulBolt") && bolt.getPierceLevel()>0)
            DCrafts.soulArrow(owner,bolt);
        if (!e.loadedFromDisk() && e.getEntity() instanceof AbstractArrow a &&
                a.getOwner() instanceof ServerPlayer p && eligible(p) && !Mcc.casting()) {
            DSpirits.launch(p,a); DCrafts.launch(p,a);
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void brewed(PlayerBrewedPotionEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p)) return;
        var bottles=DCrafts.shop(p).bottles;
        int count=bottles.size();
        DCrafts.brew(p,e.getStack());
        // Only a matched, observed before/after bottle is removed by DCrafts.brew.
        if (bottles.size()<count && e.getStack().getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS,
                net.minecraft.world.item.alchemy.PotionContents.EMPTY).hasEffects()) Training.brewed(p);
    }
    @SubscribeEvent
    public static void drank(LivingEntityUseItemEvent.Finish e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p)) DCrafts.drank(p,e.getItem());
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void item(PlayerInteractEvent.RightClickItem e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p)) DSpirits.release(p,e);
    }
    @SubscribeEvent public static void cranking(LivingEntityUseItemEvent.Tick e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && Launchers.crossbow(e.getItem())
                && active(p,55) && now(p)-DCrafts.shop(p).lastShot<=80 && e.getDuration()>1 && p.tickCount%4==0)
            e.setDuration(e.getDuration()-1);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void medicine(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p) || e.isCanceled()
                || !(e.getTarget() instanceof LivingEntity ally)) return;
        float before=ally.getHealth();
        long effects=Training.ailments(ally);
        DSpirits.medicine(p,e);
        if (e.isCanceled() && (ally.getHealth()>before || Training.ailments(ally)<effects))
            Training.treated(p);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void toss(ItemTossEvent e) {
        if (e.getPlayer() instanceof ServerPlayer p && eligible(p)) DSpirits.toss(p,e.getEntity());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void blink(EntityTeleportEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) &&
                (e instanceof EntityTeleportEvent.EnderPearl || e instanceof io.redspace.ironsspellbooks.api.events.SpellTeleportEvent))
            DSpirits.blink(p,e);
    }
    @SubscribeEvent public static void spellHeal(SpellHealEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && !Mcc.casting()) DSpirits.heal(p,e);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void knocked(LivingKnockBackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && eligible(p) && e.getStrength()>0) DLegacy.controlled(p);
    }
    @SubscribeEvent
    public static void jump(LivingEvent.LivingJumpEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p) || !p.isSprinting()
                || !permitted(p,gf(15)) || p.isInWater() || p.isPassenger()) return;
        Session s = session(p);
        s.jumpPos = p.position();
        s.jumpTick = now(p);
    }
    static void movement(ServerPlayer p,Session s,long t) {
        if (s.jumpPos != null && t>s.jumpTick && (p.onGround() || t-s.jumpTick > 30 || p.isInWater() || p.isPassenger())) {
            Vec3 start = s.jumpPos;
            s.jumpPos=null;
            double distance = p.position().subtract(start).horizontalDistance();
            if (p.onGround() && !p.isPassenger() && !p.isInWater() && t-s.jumpTick<=30
                    && distance>=1 && distance<=10 && p.getY()-start.y>=0.5) {
                Training.climb(p);
                if (t-s.lastStep<=80) {
                    if (level(p,15)>=2) learn(p,16);
                    else if (level(p,15)>0) applied(p,15);
                    else learn(p,15);
                }
                s.lastStep=t;
            }
        }
        if (p.tickCount%5==0 && active(p,75)) {
            if (s.movePos!=null && p.onGround() && !p.isPassenger() && p.distanceToSqr(s.movePos)>=0.25
                    && p.distanceToSqr(s.movePos)<16) s.charge=Math.min(4,s.charge+1);
            s.movePos=p.position();
        }
    }
    // Transient, stable per-source identifiers. Re-reading the same loadout cannot stack a modifier.
    static void modifier(ServerPlayer p, Holder<Attribute> attr, String suffix, double value,
                                 AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("mcc","practice/" + suffix);
        AttributeModifier prior = inst.getModifier(id);
        if (value == 0) {
            if (prior != null) inst.removeModifier(id);
        } else if (prior == null || prior.amount() != value || prior.operation() != op)
            inst.addOrUpdateTransientModifier(new AttributeModifier(id,value,op));
    }
    static void refresh(ServerPlayer p) {
        Combo c = COMBO.get(p);
        if (c != null && (!(active(p,0) || active(p,1)) || now(p)-c.tick > 40 || !sword(p.getMainHandItem()))) {
            COMBO.remove(p);
            c = null;
        }
        var scale = AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        modifier(p,Attributes.ATTACK_SPEED,"gf_00",c != null && active(p,0)
                ? Math.min(3,c.hits) * (level(p,0) >= 2 ? 0.05 : 0.04) : 0,scale);
        modifier(p,Attributes.ATTACK_SPEED,"gf_01",c != null && active(p,1) ? c.hits * 0.05 : 0,scale);
        modifier(p,Attributes.MAX_HEALTH,"gf_19",active(p,19) ? (level(p,19) >= 2 ? 3 : 2) : 0,
                AttributeModifier.Operation.ADD_VALUE);
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        modifier(p,Attributes.BLOCK_BREAK_SPEED,"gf_53",active(p,53) && tool(p.getMainHandItem())
                ? (level(p,53) >= 2 ? 0.15 : 0.10) : 0,scale);
        modifier(p,Attributes.BLOCK_BREAK_SPEED,"gf_17",active(p,17) && p.getMainHandItem().is(ItemTags.AXES) ? 0.15 : 0,scale);
        boolean stride = active(p,15);
        modifier(p,Attributes.MOVEMENT_SPEED,"gf_15",stride && p.isSprinting()
                ? (level(p,15)>=2 ? 0.06 : 0.04) : 0,scale);
        modifier(p,Attributes.JUMP_STRENGTH,"gf_16",active(p,16) && p.isSprinting() ? 0.06 : 0,scale);
        modifier(p,AttributeRegistry.MANA_REGEN,"gf_58",active(p,58) ? (level(p,58) >= 2 ? 0.12 : 0.08) : 0,scale);
    }
    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !eligible(p)) return;
        DStudy.tick(p);
        long t = now(p);
        Session s = sessions.get(p);
        if ((s != null && s.jumpPos!=null) || (p.tickCount%5==0 && active(p,75))) movement(p,session(p),t);
        Training.tick(p);
        if ((s != null && s.echoPos != null && t >= s.echoAt)
                || (p.tickCount % 5 == 0 && (!Mcc.data(p).getString("legacy1").isEmpty()
                    || FG.equals(Mcc.origin(p)) && !Mcc.data(p).getString("legacy2").isEmpty())))
            pulse(p,session(p),t);
        if (p.tickCount % 5 == 0) refresh(p);
        if (p.tickCount % 20 != 0) return;
        CompoundTag d = Mcc.data(p);
        if (d.getInt("gf_58")>0 && d.getInt("gf_67")==0 && p.level().dimension().equals(Level.NETHER)) {
            if (!d.getBoolean("dFortress") && TrialSites.fortress(p,p.blockPosition())) d.putBoolean("dFortress",true);
            if (d.getBoolean("dFortress") && p.getInventory().contains(new ItemStack(Items.BLAZE_ROD))) learn(p,67);
        }
        if (d.getBoolean("dLowVictory") && p.getHealth() >= p.getMaxHealth()*0.5f) {
            d.remove("dLowVictory");
            learn(p,30);
        }
        if (!d.getBoolean("legacy_06") && p.level().dimension().location().toString().equals("twilightforest:twilight_forest")
                && p.onGround() && !p.isPassenger()) {
            Session state = session(p);
            if (state.forestEntry == null) state.forestEntry = p.position();
            else if (p.distanceToSqr(state.forestEntry) >= 32*32) receive(p,6);
        }
        if (!d.getBoolean("legacy_07") && p.level().dimension().equals(Level.END)
                && p.serverLevel().structureManager().getStructureWithPieceAt(p.blockPosition(),
                holder -> holder.is(BuiltinStructures.END_CITY)).isValid()) receive(p,7);
    }
}
