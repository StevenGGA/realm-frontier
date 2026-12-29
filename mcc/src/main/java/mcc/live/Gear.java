package mcc.live;

import com.google.gson.JsonParser;
import io.redspace.ironsspellbooks.api.events.SpellSummonEvent;
import io.redspace.ironsspellbooks.entity.spells.summoned_weapons.SummonedWeaponEntity;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import mcc.c.GearRules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import static io.redspace.ironsspellbooks.api.registry.AttributeRegistry.SPELL_POWER;

public final class Gear {
    private Gear() {}
    private static final String ULT = "mcc:ult_06";
    private static final String BOOK = "swordIds";
    private static final Map<String,String> SWORDS = readSwords();
    private static final Map<ServerPlayer,List<UUID>> pending = new WeakHashMap<>();
    private record Strike(int tick, int target, double charge, double critical) {}
    private static final Map<ServerPlayer,Strike> strikes = new WeakHashMap<>();
    private static final Map<ServerPlayer,BladeTraits.Chain> chains = new WeakHashMap<>();
    private record Contact(int tick, int target, ItemStack hand, BladeTraits trait,
                           java.lang.ref.WeakReference<DamageSource> source) {}
    private static final Map<ServerPlayer,Contact> contacts = new WeakHashMap<>();
    private record Wear(ItemStack sword, int before) {}
    private static final Map<ServerPlayer,Wear> wear = new WeakHashMap<>();
    private static final ResourceLocation GOLD_FOCUS = ResourceLocation.parse("mcc:golden_sword_spell_power");

    // A native, main-hand-only modifier. The attribute ledger and ArtBuild both read it
    // from SPELL_POWER. Do not add a second gold bonus in ArtGear.
    @SubscribeEvent
    public static void gold(ItemAttributeModifierEvent event) {
        if (event.getItemStack().is(Items.GOLDEN_SWORD))
            event.addModifier(SPELL_POWER, new AttributeModifier(GOLD_FOCUS, BladeTraits.SPELL,
                    AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
    }

    private static Map<String,String> readSwords() {
        var rows = new LinkedHashMap<String,String>();
        try (var in = Objects.requireNonNull(Gear.class.getResourceAsStream("/mccdata/swords.json"),
                "Missing /mccdata/swords.json");
             var reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (var element : JsonParser.parseReader(reader).getAsJsonArray()) {
                var row = element.getAsJsonObject();
                String id = row.get("id").getAsString();
                if (rows.putIfAbsent(id, row.get("name").getAsString()) != null)
                    throw new IllegalStateException("Duplicate sword " + id);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("MCC sword catalog", ex);
        }
        if (rows.size() != 28) throw new IllegalStateException("MCC requires 28 sword types");
        return Collections.unmodifiableMap(rows);
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static int count(CompoundTag ids) {
        return (int) SWORDS.keySet().stream().filter(ids::getBoolean).count();
    }

    public static boolean isSword(ItemStack stack) {
        return !stack.isEmpty() && SWORDS.containsKey(id(stack));
    }

    @SubscribeEvent
    public static void swordTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (event.getEntity() == null || !event.getEntity().level().isClientSide() || !isSword(stack)) return;
        String label = stack.getItem() instanceof IModifiable && !ToolStack.isInitialized(stack)
                ? "按成品部件计算修为" : String.format(Locale.ROOT, "建议修为 %.1f", threshold(stack));
        event.getToolTip().add(Component.literal("§6剑谱 §8· §7" + label + "  持剑右键书架登记"));
        String tip = BladeTraits.of(id(stack)).tip();
        if (!tip.isEmpty()) event.getToolTip().add(Component.literal("§b" + tip));
    }

    private static String hint(ServerPlayer p, int n) {
        if (Mcc.data(p).getBoolean("ult_06")) return "万剑归宗已领悟";
        if ("mcc:origin_01".equals(Mcc.origin(p))) return "天厌可藏剑，无法发动御物魔法";
        return n < 3 ? "持不同的剑右键书架，还差 " + (3 - n) + " 种"
                : "下一步 · 成功施放铁魔法「召唤利剑」";
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerSword(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().isAlive() || event.getEntity().isSpectator() || event.getEntity() instanceof FakePlayer
                || event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE
                || !event.getLevel().getBlockState(event.getPos()).is(Blocks.BOOKSHELF)
                || event.getItemStack().isEmpty()) return;
        String sword = id(event.getItemStack());
        if (!SWORDS.containsKey(sword)) return;
        // Consume the same click on both sides so the sword's use action and the offhand
        // don't also fire. Only the server touches the collection.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (!Mcc.ready(p)) {
            Mcc.tell(p, "请先选定出身与命格，再来登记剑谱。");
            return;
        }
        CompoundTag data = Mcc.data(p), ids = data.getCompound(BOOK);
        boolean added = !ids.getBoolean(sword);
        ids.putBoolean(sword, true);
        int n = count(ids);
        if (added || data.getInt("swords") != n) {
            data.put(BOOK, ids);
            data.putInt("swords", n);
            Mcc.sync(p);
        }
        Mcc.tell(p, (added ? "§a剑谱新录 · " : "§7已登记 · ") + SWORDS.get(sword)
                + " §f" + n + "/28  " + hint(p, n));
    }

    private static boolean eligible(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !(p instanceof FakePlayer) && Mcc.ready(p)
                && !Mcc.origin(p).equals("mcc:origin_01") && !Mcc.data(p).getBoolean("ult_06")
                && count(Mcc.data(p).getCompound(BOOK)) >= 3;
    }

    // SpellSummonEvent precedes addFreshEntity in Iron's 3.16.5. Never award on cast intent.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void swordSummon(SpellSummonEvent<?> event) {
        if (!(event.getCaster() instanceof ServerPlayer p) || Mcc.casting()
                || !"irons_spellbooks:summon_swords".equals(event.getSpellId().toString())
                || !(event.getCreature() instanceof SummonedWeaponEntity weapon) || !eligible(p)) return;
        pending.computeIfAbsent(p, unused -> new ArrayList<>(3)).add(weapon.getUUID());
    }

    @SubscribeEvent
    public static void confirmSummon(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        settleWear(p);
        contacts.remove(p);
        var candidates = pending.remove(p);
        if (candidates == null || !eligible(p)) return;
        for (UUID uuid : candidates) {
            if (p.serverLevel().getEntity(uuid) instanceof SummonedWeaponEntity weapon
                    && weapon.isAlive() && weapon.getSummoner() == p) {
                Mcc.unlock(p, ULT);
                return;
            }
        }
    }

    // Provisional T values for the first live pass. No item or enchantment is rewritten.
    public static double threshold(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.getItem() instanceof IModifiable && ToolStack.isInitialized(stack))
            return tinkers(stack).threshold();
        int mapped = switch (id(stack)) {
            case "ae2:certus_quartz_sword", "ae2:nether_quartz_sword",
                 "minecolonies:chiefsword", "twilightforest:ironwood_sword" -> 10;
            case "ae2:fluix_sword", "ars_nouveau:enchanters_sword", "twilightforest:steeleaf_sword",
                 "irons_spellbooks:amethyst_rapier", "cataclysm:black_steel_sword" -> 20;
            case "twilightforest:knightmetal_sword", "twilightforest:ice_sword",
                 "irons_spellbooks:keeper_flamberge", "irons_spellbooks:boreal_blade",
                 "irons_spellbooks:magehunter", "irons_spellbooks:spellbreaker",
                 "irons_spellbooks:twilight_gale" -> 35;
            case "twilightforest:fiery_sword", "twilightforest:giant_sword",
                 "irons_spellbooks:legionnaire_flamberge" -> 50;
            case "twilightforest:glass_sword" -> 65;
            case "cataclysm:the_incinerator" -> 80;
            default -> 0;
        };
        if (mapped > 0) return mapped;
        if (stack.getItem() instanceof TieredItem item) {
            if (item.getTier() == Tiers.NETHERITE) return 50;
            if (item.getTier() == Tiers.DIAMOND) return 20;
            if (item.getTier() == Tiers.IRON || item.getTier() == Tiers.GOLD) return 10;
        }
        return 0;
    }

    private static Tempering tinkers(ItemStack stack) {
        var tool = ToolStack.copyFrom(stack);
        int[] tiers = tool.getMaterials().getList().stream().mapToInt(part -> part.get().getTier()).toArray();
        var upgrades = tool.getUpgrades().getModifiers().stream().map(mod -> mod.getId().toString()).toList();
        return Tempering.read(id(stack), tiers, upgrades);
    }

    private static void describeParts(ServerPlayer p, ItemStack stack) {
        var tool = ToolStack.copyFrom(stack);
        var parts = ToolPartsHook.parts(tool.getDefinition());
        var text = Component.literal("§6◆ §r部件  ");
        int index = 0;
        for (var material : tool.getMaterials()) {
            if (index > 0) text.append(" · ");
            text.append(Component.translatable("material." + material.getId().toString().replace(':', '.')));
            if (index < parts.size()) text.append(parts.get(index).asItem().getDescription());
            index++;
        }
        if (index > 0) p.sendSystemMessage(text);
        var upgrades = Component.literal("§6◆ §r改造  ");
        int installed = 0;
        for (var entry : tool.getUpgrades()) {
            if (installed++ > 0) upgrades.append(" · ");
            upgrades.append(entry.getDisplayName());
        }
        if (installed > 0) p.sendSystemMessage(upgrades);
    }

    // Use the vanilla attack base plus this hand's own weapon modifiers. Other slots,
    // potion effects and target-dependent enchantment damage stay in the native hit.
    static double raw(ServerPlayer p) {
        double base = p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
        double[] mods = {0, 0, 1};
        p.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (!attribute.equals(Attributes.ATTACK_DAMAGE)) return;
            switch (modifier.operation()) {
                case ADD_VALUE -> mods[0] += modifier.amount();
                case ADD_MULTIPLIED_BASE -> mods[1] += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> mods[2] *= 1 + modifier.amount();
            }
        });
        return Math.max(0, (base + mods[0]) * (1 + mods[1]) * mods[2]);
    }

    // For consumers such as physical ultimates: F once, without normal-hit rank growth.
    public static double effectiveAttack(ServerPlayer p) {
        return raw(p) * GearRules.factor(Mcc.rank(p), threshold(p.getMainHandItem()));
    }
    static double sheetAttack(ServerPlayer p){
        return GearRules.attack(raw(p),Mcc.rank(p),threshold(p.getMainHandItem()));
    }

    /** Shown by the character sheet and /mcc gear. No write or roll during preview. */
    public static String detail(ServerPlayer p) {
        ItemStack hand = p.getMainHandItem();
        String key = id(hand);
        var parts = hand.getItem() instanceof IModifiable && ToolStack.isInitialized(hand) ? tinkers(hand) : null;
        double rank = Mcc.rank(p), t = parts == null ? threshold(hand) : parts.threshold();
        double baseAttack = raw(p);
        StringJoiner lines = new StringJoiner("\n");
        lines.add(String.format(Locale.ROOT, "主手基础 %.2f · 建议修为 %.1f · 发挥 %.2f%%",
                baseAttack, t, 100 * GearRules.factor(rank, t)));
        if (parts != null) lines.add(parts.explanation());
        boolean soul = "mcc:origin_10".equals(Mcc.origin(p));
        if (soul) {
            String path = BuiltInRegistries.ITEM.getKey(hand.getItem()).getPath();
            boolean hammer = path.contains("hammer") || hand.is(Items.MACE);
            boolean dagger = path.contains("dagger");
            double base = hand.isEmpty() ? 3 : hammer ? 6 : dagger ? 4 : 5;
            int mana = hand.isEmpty() ? 5 : hammer ? 16 : dagger ? 6 : 9;
            lines.add(String.format(Locale.ROOT, "天眷左击改为术击 %.2f · 消耗 %d 法力，不触发物理剑技",
                    base * Math.clamp(p.getAttributeValue(SPELL_POWER), .1, 3), mana));
        } else {
            double other = p.getAttributeValue(Attributes.ATTACK_DAMAGE) - baseAttack;
            String outside = Math.abs(other) < 1e-6 ? "" :
                    String.format(Locale.ROOT, " · 另有攻击属性 %+.2f（未计入）", other);
            lines.add(String.format(Locale.ROOT, "满蓄近战 %.2f%s", GearRules.attack(baseAttack, rank, t), outside));
        }
        BladeTraits trait = BladeTraits.of(key);
        if (trait != BladeTraits.PLAIN && (!soul || trait == BladeTraits.GOLD)) lines.add(trait.tip());
        String special = ArtGear.detail(p, hand);
        if (!special.isEmpty()) lines.add(special);
        var affix=RelicRules.DATA.items().get(key);
        if(affix!=null) lines.add(affix.name()+"（"+RelicRules.DATA.slots().get(affix.slot())+"） "+affix.text());
        else if (special.isEmpty() && trait == BladeTraits.PLAIN) lines.add("基础成长 · 沿用原物属性与附魔");
        return lines.toString();
    }

    private static BladeTraits.Chain chain(ServerPlayer p, BladeTraits kind) {
        var c = chains.get(p);
        return c != null && c.valid(kind, p.tickCount) ? c : null;
    }

    @SubscribeEvent
    public static void handChanged(LivingEquipmentChangeEvent event) {
        if (event.getSlot() == EquipmentSlot.MAINHAND && event.getEntity() instanceof ServerPlayer p
                && event.getFrom().getItem() != event.getTo().getItem()) chains.remove(p);
    }

    // SwordItem charges durability after LivingDamageEvent.Post. Restore at most the
    // single paid point on the identical, still-held stack. Never repair old damage.
    private static void settleWear(ServerPlayer p) {
        Wear w = wear.remove(p);
        if (w != null && BladeTraits.savedWear((p.getMainHandItem() == w.sword || p.getOffhandItem() == w.sword)
                && !w.sword.isEmpty() && w.sword.is(Items.IRON_SWORD), w.before, w.sword.getDamageValue())) {
            w.sword.setDamageValue(w.before);
            p.displayClientMessage(Component.literal("§a可靠 · 节省 1 点耐久"), true);
        }
    }

    @SubscribeEvent
    public static void confirmedHit(LivingDamageEvent.Post event) {
        if (Mcc.casting() || !(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        Contact hit = contacts.get(p);
        if (hit == null || hit.tick != p.tickCount || hit.target != event.getEntity().getId()
                || hit.source.get() != event.getSource()) return;
        contacts.remove(p);
        if (event.getNewDamage() <= 0 || hit.hand != p.getMainHandItem()) return;
        BladeTraits trait = hit.trait;
        var previous = chain(p, trait);
        var next = trait.confirmed(previous, hit.target, p.tickCount);
        if (next != null) chains.put(p, next);
        if (previous != null && trait == BladeTraits.NETHERITE && previous.target() != hit.target)
            p.displayClientMessage(Component.literal("§6余烬 · 转火增伤 " + previous.count()*8 + "%"), true);
        if (previous != null && trait == BladeTraits.DIAMOND && previous.target() == hit.target)
            p.displayClientMessage(Component.literal("§b洞悉 · 连击增伤 " + previous.count()*8 + "%"), true);
        if (trait == BladeTraits.IRON && !p.isCreative() && p.getRandom().nextDouble() < BladeTraits.SAVE)
            wear.put(p, new Wear(hit.hand, hit.hand.getDamageValue()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beginAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || Mcc.casting() || !Mcc.ready(p)
                || p instanceof FakePlayer || p.isSpectator() || p.isAutoSpinAttack()) return;
        settleWear(p);
        contacts.remove(p);
        double charge = p.getAttackStrengthScale(0.5F);
        strikes.put(p, new Strike(p.tickCount, event.getTarget().getId(), .2 + .8 * charge * charge, 1));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void critical(CriticalHitEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || Mcc.casting() || !event.isCriticalHit()) return;
        Strike s = strikes.get(p);
        if (s != null && s.tick == p.tickCount && s.target == event.getTarget().getId())
            strikes.put(p, new Strike(s.tick, s.target, s.charge, event.getDamageMultiplier()));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void melee(LivingIncomingDamageEvent event) {
        var source = event.getSource();
        if (Mcc.casting() || !source.is(DamageTypes.PLAYER_ATTACK) || !source.isDirect()
                || !(source.getEntity() instanceof ServerPlayer p) || !Mcc.ready(p)
                || event.getAmount() <= 0) return;
        Strike s = strikes.get(p);
        if (s == null || s.tick != p.tickCount || s.target != event.getEntity().getId()) return;
        strikes.remove(p); // Only the primary hit. No second application on sweeps or relayed damage.
        double baseAttack = raw(p);
        double reference = GearRules.attack(baseAttack, Mcc.rank(p), threshold(p.getMainHandItem()));
        double delta = reference - baseAttack;
        var target = event.getEntity();
        ItemStack hand = p.getMainHandItem();
        BladeTraits trait = BladeTraits.of(id(hand));
        if (s.charge >= 1 && trait != BladeTraits.PLAIN && trait != BladeTraits.GOLD
                && Arts.hostile(p, target) && !"mcc:origin_10".equals(Mcc.origin(p))) {
            int victim = target.getId();
            delta += reference * trait.extra(chain(p, trait), victim,
                    target.getHealth() / Math.max(1d, target.getMaxHealth()), target.getArmorValue(),
                    target.isInWaterOrRain(), target.isOnFire());
            if (trait == BladeTraits.IRON || trait == BladeTraits.DIAMOND || trait == BladeTraits.NETHERITE)
                contacts.put(p, new Contact(p.tickCount, victim, hand, trait, new java.lang.ref.WeakReference<>(source)));
        }
        double result = event.getAmount() + delta * s.charge * s.critical;
        if (Double.isFinite(result)) event.setAmount((float) Math.max(0, result));
    }

    public static void status(ServerPlayer p) {
        ItemStack stack = p.getMainHandItem();
        String durability = stack.isDamageableItem()
                ? "  耐久 " + (stack.getMaxDamage() - stack.getDamageValue()) + "/" + stack.getMaxDamage() : "";
        p.sendSystemMessage(Component.literal("§6◆ §b")
                .append(stack.isEmpty() ? Component.literal("空手") : stack.getHoverName())
                .append(String.format(Locale.ROOT, " §f· 修为 %.2f%s", Mcc.rank(p), durability)));
        Mcc.tell(p, detail(p));
        if (stack.getItem() instanceof IModifiable && ToolStack.isInitialized(stack)) describeParts(p, stack);
        var ids = Mcc.data(p).getCompound(BOOK);
        var recorded = SWORDS.keySet().stream().filter(ids::getBoolean).map(SWORDS::get).toList();
        int n = recorded.size();
        Mcc.tell(p, "剑谱 " + n + "/28 · " + hint(p,n));
        if (n > 0) Mcc.tell(p, "§7已藏  " + String.join("、", recorded));
        if (n < SWORDS.size()) {
            var next = SWORDS.keySet().stream().filter(key -> !ids.getBoolean(key))
                    .limit(3).map(SWORDS::get).toList();
            Mcc.tell(p, "§7可登记  " + String.join("、", next) + "  ·  持剑右键普通书架，保留实物");
        }
    }
}
