package mcc.live;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.item.SpellBook;
import mcc.b.CharacterRules;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackStorage;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Server thread only. The receipt belongs to the same player save as the ordinary inventory. */
public final class Kits {
    private Kits() {}
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ISSUED = "kitIssued", BAG_ID = "kitBagId", PENDING = "kitPending";
    private record Start(String id, String name, List<JsonObject> items) {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) issue(p);
    }

    @SubscribeEvent
    public static void retry(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.tickCount % 40 != 0) return;
        CompoundTag data = Mcc.data(p);
        if (data.getBoolean(PENDING) && !data.getBoolean(ISSUED) && p.getInventory().getFreeSlot() >= 0) {
            issue(p);
        }
    }

    public static void issue(ServerPlayer p) {
        var server = p.serverLevel().getServer();
        if (!server.isSameThread()) {
            server.execute(() -> issue(p));
            return;
        }
        if (p.isRemoved() || !Mcc.ready(p)) return;
        CompoundTag data = Mcc.data(p);
        if (data.getBoolean(ISSUED)) return;
        String start = data.getString("start");
        if (!CharacterRules.STARTS.contains(start)) return;
        var inventory = p.getInventory();
        // If a callback failed between slot insertion and the final receipt, reconcile by the
        // official storage UUID. An unresolved handoff never authorizes a second physical bag.
        if (data.hasUUID(BAG_ID)) {
            UUID id = data.getUUID(BAG_ID);
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (id.equals(inventory.getItem(i).get(ModCoreDataComponents.STORAGE_UUID.get()))) {
                    receipt(p, data);
                    return;
                }
            }
            data.remove(PENDING);
            Mcc.tell(p, "澄港行囊发放记录待核对，已暂停重复领取。");
            return;
        }
        int slot = inventory.getFreeSlot();
        if (slot < 0 || !p.isAlive()) {
            if (slot < 0) Mcc.tell(p, "请腾出一格普通物品栏，澄港行囊会自动送达。");
            data.putBoolean(PENDING, true);
            return;
        }
        // A preparation failure can be retried on login, without generating orphan bags every tick.
        data.remove(PENDING);
        ItemStack bag = ItemStack.EMPTY;
        try {
            var origin = CharacterRules.Origin.fromId(Mcc.origin(p));
            Start kit = lookup(start);
            bag = item(CharacterRules.BAG_ITEM, 1);
            pack(p, kit, bag);
            UUID id = Objects.requireNonNull(bag.get(ModCoreDataComponents.STORAGE_UUID.get()));
            if (!inventory.getItem(slot).isEmpty()) {
                data.putBoolean(PENDING, true);
                return;
            }
            data.putUUID(BAG_ID, id);
            inventory.setItem(slot, bag);
            if (!id.equals(inventory.getItem(slot).get(ModCoreDataComponents.STORAGE_UUID.get()))) {
                throw new IllegalStateException("Backpack slot write could not be confirmed");
            }
            receipt(p, data);
            LOG.info("[MCC] kit delivered start={} bag={} slots={} upgrades={} stacks={} playerSlot={}",
                    start, id, CharacterRules.BAG_SLOTS, CharacterRules.BAG_UPGRADES, kit.items.size(), slot);
            Mcc.tell(p, "已收到「澄港行囊」与" + kit.name + "起装。按 B 打开行囊。");
            if (origin.warnBeforeConfirm(start)) {
                Mcc.tell(p, "天厌无法施放日志中的魔法飞弹，日志仍可携带与交易。");
            }
        } catch (RuntimeException ex) {
            LOG.error("MCC starter delivery failed for {} ({})", p.getUUID(), start, ex);
            if (!data.getBoolean(ISSUED)) Mcc.tell(p, "澄港行囊发放未确认，请重登核对。");
        } finally {
            // Only discard private, newly allocated storage before any handoff was attempted.
            if (!bag.isEmpty() && !data.hasUUID(BAG_ID)) {
                UUID unpublished = bag.get(ModCoreDataComponents.STORAGE_UUID.get());
                if (unpublished != null) BackpackStorage.get(p.serverLevel()).removeBackpackContents(unpublished);
            }
        }
    }

    private static void receipt(ServerPlayer p, CompoundTag data) {
        data.putBoolean(ISSUED, true);
        data.remove(PENDING);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        if (p.containerMenu != p.inventoryMenu) p.containerMenu.broadcastChanges();
        Mcc.sync(p);
    }

    private static Start lookup(String id) {
        var stream = Objects.requireNonNull(Kits.class.getResourceAsStream("/mccdata/starts.json"),
                "Missing /mccdata/starts.json");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            for (var row : JsonParser.parseReader(reader).getAsJsonArray()) {
                JsonObject s = row.getAsJsonObject();
                if (!id.equals(s.get("id").getAsString())) continue;
                List<JsonObject> items = new ArrayList<>();
                for (var e : s.getAsJsonArray("items")) items.add(e.getAsJsonObject());
                if (!items.isEmpty()) return new Start(id, s.get("name").getAsString(), items);
            }
            throw new IllegalArgumentException("Unknown or empty start " + id);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ItemStack item(String id, int count) {
        var type = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id))
                .orElseThrow(() -> new IllegalStateException("Missing starter item " + id));
        var stack = new ItemStack(type, count);
        if (stack.isEmpty() || count > stack.getMaxStackSize()) throw new IllegalArgumentException(id);
        return stack;
    }

    private static ItemStack equip(ServerPlayer p, JsonObject e) {
        ItemStack stack = item(e.get("item").getAsString(), e.get("count").getAsInt());
        if (e.has("customName")) stack.set(DataComponents.CUSTOM_NAME, Component.literal(e.get("customName").getAsString()));
        if (e.has("lore")) stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(e.get("lore").getAsString()))));
        if (e.has("dye")) {
            DyeColor dye = DyeColor.valueOf(e.get("dye").getAsString().toUpperCase(Locale.ROOT));
            int rgb = dye.getTextureDiffuseColor() & 0xffffff;
            stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, true));
        }
        if (e.has("enchantments")) {
            var registry = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            for (var pair : e.getAsJsonObject("enchantments").entrySet()) {
                var key = ResourceKey.create(Registries.ENCHANTMENT, ResourceLocation.parse(pair.getKey()));
                var enchant = registry.getHolderOrThrow(key);
                int level = pair.getValue().getAsInt();
                stack.enchant(enchant, level);
                var applied = stack.get(DataComponents.ENCHANTMENTS);
                if (applied == null || applied.getLevel(enchant) != level) {
                    throw new IllegalStateException("Could not apply " + pair.getKey());
                }
            }
        }
        if (e.has("preloadedSpell")) {
            var s = e.getAsJsonObject("preloadedSpell");
            String id = s.get("id").getAsString();
            int level = s.get("level").getAsInt();
            ((SpellBook) stack.getItem()).initializeSpellContainer(stack);
            var spells = ISpellContainer.get(stack).mutableCopy();
            var spell = SpellRegistry.getSpell(ResourceLocation.parse(id));
            if (spell != SpellRegistry.MAGIC_MISSILE_SPELL.get() || level != 1
                    || !spells.addSpell(spell, level, false)) throw new IllegalStateException(id);
            ISpellContainer.set(stack, spells.toImmutable());
            var loaded = ISpellContainer.get(stack).getSpellAtIndex(0);
            if (loaded.getSpell() != spell || loaded.getLevel() != 1) throw new IllegalStateException(id);
        }
        return stack;
    }

    private static void pack(ServerPlayer p, Start kit, ItemStack bag) {
        // Resolve all equipment and spell components before allocating external backpack storage.
        List<ItemStack> items = kit.items.stream().map(e -> equip(p, e)).toList();
        var storage = BackpackStorage.get(p.serverLevel());
        if (BackpackStorage.get() != storage) throw new IllegalStateException("Wrong backpack storage side");
        bag.set(DataComponents.CUSTOM_NAME, Component.literal("澄港行囊"));
        var wrapper = BackpackWrapper.fromStack(bag);
        wrapper.setSlotNumbers(CharacterRules.BAG_SLOTS, CharacterRules.BAG_UPGRADES);
        var inv = wrapper.getInventoryHandler();
        if (inv.getSlots() != CharacterRules.BAG_SLOTS
                || wrapper.getUpgradeHandler().getSlots() != CharacterRules.BAG_UPGRADES) {
            throw new IllegalStateException("Wrong backpack capacity");
        }
        for (int i = 0; i < items.size(); ++i) {
            ItemStack expected = items.get(i);
            if (!inv.getStackInSlot(i).isEmpty() || !inv.insertItemOnlyToSlot(i, expected.copy(), false).isEmpty()
                    || !ItemStack.matches(expected, inv.getStackInSlot(i))) {
                throw new IllegalStateException("Could not preload slot " + i + " of " + kit.id);
            }
        }
        inv.saveInventory();
        wrapper.markBackpackContentsChanged();
        UUID id = wrapper.getContentsUuid().orElseThrow();
        var saved = storage.getBackpackContents(id).orElseThrow().getCompound("inventory");
        if (saved.getInt("Size") != CharacterRules.BAG_SLOTS
                || saved.getList("Items", Tag.TAG_COMPOUND).size() != items.size()) {
            throw new IllegalStateException("Backpack contents missing from server storage");
        }
    }
}
