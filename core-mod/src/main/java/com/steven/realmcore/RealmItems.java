package com.steven.realmcore;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RealmItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(RealmCore.MOD_ID);
    public static final DeferredItem<FoundingCharterItem> FOUNDING_CHARTER =
            ITEMS.registerItem("founding_charter", FoundingCharterItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<ConstructionLedgerItem> CONSTRUCTION_LEDGER =
            ITEMS.registerItem("construction_ledger", ConstructionLedgerItem::new, new Item.Properties().stacksTo(1));
    private RealmItems() {}
}
