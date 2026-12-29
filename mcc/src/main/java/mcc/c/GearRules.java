package mcc.c;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Offline rules for MCC §6.1, §6.3 and the weapon boundary in §8.1. */
public final class GearRules {
    private GearRules() {}

    /** R is the player's combined rank. F applies to the combat contribution only. */
    public static double factor(double rank, double threshold) {
        return Math.max(0.60, 1.0 - 0.01 * Math.max(0.0, threshold - rank));
    }

    /** Fully charged ordinary hit, before other sources and target mitigation. */
    public static double attack(double raw, double rank, double threshold) {
        return (raw * factor(rank, threshold) + 0.04 * rank) * (1.0 + 0.003 * rank);
    }

    // Recompute from the current parts. Only advanced abilities, keyed by registry ID,
    // enter the last term. A repeated limb still occupies its own physical slot.
    static double threshold(double shape, double[] main, double[] auxiliary,
                            Map<String, Double> advancedAbilities) {
        double primary = Arrays.stream(main).average().orElse(0);
        double secondary = 0.5 * Arrays.stream(auxiliary).max().orElse(0);
        double ability = advancedAbilities.values().stream().mapToDouble(Double::doubleValue)
                .max().orElse(0);
        return Math.max(Math.max(shape, primary), Math.max(secondary, ability));
    }

    // One player's registration events. Name, damage, enchantments and parts are not keys.
    static Set<String> swordKinds(Set<String> whitelist, Collection<String> registrations) {
        var kinds = new HashSet<>(registrations);
        kinds.retainAll(whitelist);
        return Set.copyOf(kinds);
    }

    enum Cost { NONE, NATIVE_DURABILITY, SHATTER }

    // Only a confirmed weapon-damage read incurs a cost. An appearance alone is free.
    static Cost weaponCost(String id, boolean released, boolean readsWeaponDamage) {
        if (!released || !readsWeaponDamage) return Cost.NONE;
        return "twilightforest:glass_sword".equals(id) ? Cost.SHATTER : Cost.NATIVE_DURABILITY;
    }
}
