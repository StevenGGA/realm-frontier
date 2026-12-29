package mcc.b;

import java.util.Collection;
import java.util.TreeMap;

import mcc.b.CharacterRules.Panel;

/** 5.3. Rebuild from the bare panel and current legal modifiers, never a previous result. */
public final class Tianyan {
    private Tianyan() {}

    private static final double PER_MANA = 0.02;
    private static final double RATIO = 0.5;
    private static final double MAX_ATTACK_SPEED = 1.20;
    private static final double MAX_MARTIAL_CDR = 0.25;
    private static final double MAX_CRIT = 0.75;

    /** External, passive additions only. key identifies one contribution across both magic systems. */
    public record Source(String key, double mana, double power, double regen, double castSpeed,
                         double spellCdr, double spellCrit) {
        public Source {
            if (key.isBlank()) throw new IllegalArgumentException("missing source identity");
            finite(mana, power, regen, castSpeed, spellCdr, spellCrit);
        }
    }

    /** Native additions after removing any previous conversion. */
    public record Physical(double health, double armor, double damage, double healing,
                           double attackSpeed, double martialCdr, double crit) {
        public static final Physical NONE = new Physical(0, 0, 0, 0, 0, 0, 0);
        public Physical { finite(health, armor, damage, healing, attackSpeed, martialCdr, crit); }
    }

    public record Result(double manaBefore, double maxMana, double convertedHealth, double maxHealth,
                         double armor, double physicalDamage, double healing, double attackSpeed,
                         double martialCdr, double crit) {}

    private static void finite(double... values) {
        for (double n : values) if (!Double.isFinite(n)) throw new IllegalArgumentException("nonfinite");
    }

    public static Result convert(Panel bare, Physical physical, Collection<Source> external) {
        // One base plus one rank contribution, exclusively from the bare panel. Ignore pool totals.
        double mana = bare.maxMana(), power = bare.spellPower(), regen = bare.manaRegen();
        double cast = 0, cdr = 0, crit = 0;
        var unique = new TreeMap<String, Source>();
        for (Source source : external) {
            Source old = unique.putIfAbsent(source.key, source);
            if (old != null && !old.equals(source)) {
                throw new IllegalArgumentException("conflicting source: " + source.key);
            }
        }
        for (Source source : unique.values()) {
            mana += source.mana;
            power += source.power;
            regen += source.regen;
            cast += source.castSpeed;
            cdr += source.spellCdr;
            crit += source.spellCrit;
        }
        finite(mana, power, regen, cast, cdr, crit);
        if (mana < 0) throw new IllegalArgumentException("negative mana capacity");
        double hp = mana * PER_MANA;
        return new Result(mana, 0, hp, bare.maxHealth() + physical.health + hp,
                physical.armor, bare.physicalDamage() + physical.damage + power * RATIO,
                physical.healing + regen * RATIO,
                Math.min(MAX_ATTACK_SPEED, physical.attackSpeed + cast * RATIO),
                Math.min(MAX_MARTIAL_CDR, physical.martialCdr + cdr * RATIO),
                Math.min(MAX_CRIT, physical.crit + crit * RATIO));
    }
}
