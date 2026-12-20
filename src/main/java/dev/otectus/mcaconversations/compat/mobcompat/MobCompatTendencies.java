package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.disposition.DispositionApply;
import dev.otectus.mcaconversations.disposition.DispositionAxis;
import net.minecraft.world.entity.Entity;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Species- and role-specific behavioral tendencies for {@code MCA: Mob Compatibility} characters:
 * approach greeting frequency, chat typing cadence, trust/respect/tension sensitivity, insult
 * reaction severity, mannerism probability, and gesture restraint.
 */
public final class MobCompatTendencies {

    public record Tendency(
            double greetFrequencyMultiplier,
            double replyDelayMultiplier,
            double trustGainMultiplier,
            double respectGainMultiplier,
            double tensionGainMultiplier,
            int insultTensionBonus,
            double mannerismProbability,
            boolean allowWarmWave,
            boolean solemnDefault,
            String preferredExpressionStyle) {

        public static final Tendency NEUTRAL = new Tendency(
                1.0D, 1.0D, 1.0D, 1.0D, 1.0D, 0, 0.0D, true, false, "neutral");

        public Tendency withGreetAndDelay(double greet, double delay) {
            return new Tendency(greet, delay, trustGainMultiplier, respectGainMultiplier,
                    tensionGainMultiplier, insultTensionBonus, mannerismProbability,
                    allowWarmWave, solemnDefault, preferredExpressionStyle);
        }
    }

    private static final Map<MobCompatSpecies, Tendency> BY_SPECIES = Map.ofEntries(
            Map.entry(MobCompatSpecies.ILLAGER, new Tendency(
                    0.0D, 0.85D, 0.65D, 1.20D, 1.35D, 5, 0.55D, false, true, "stern")),
            Map.entry(MobCompatSpecies.WITCH, new Tendency(
                    0.0D, 1.15D, 0.70D, 1.10D, 1.25D, 4, 0.60D, false, true, "cryptic")),
            Map.entry(MobCompatSpecies.RIBBIT, new Tendency(
                    1.35D, 0.85D, 1.15D, 1.00D, 0.85D, 1, 0.60D, true, false, "lively")),
            Map.entry(MobCompatSpecies.DWARF, new Tendency(
                    0.90D, 1.10D, 0.85D, 1.25D, 1.15D, 4, 0.55D, false, false, "sturdy")),
            Map.entry(MobCompatSpecies.GOBLIN, new Tendency(
                    1.25D, 0.75D, 0.80D, 0.95D, 1.10D, 2, 0.65D, true, false, "scrappy")),
            Map.entry(MobCompatSpecies.KOBOLD, new Tendency(
                    1.15D, 0.80D, 0.90D, 1.15D, 1.05D, 3, 0.60D, true, false, "nimble")),
            Map.entry(MobCompatSpecies.SEA_DWELLER, new Tendency(
                    0.85D, 1.20D, 0.90D, 1.15D, 0.95D, 2, 0.55D, false, true, "serene")),
            Map.entry(MobCompatSpecies.WANDERING_TRADER, new Tendency(
                    1.45D, 0.90D, 1.05D, 1.00D, 0.85D, 1, 0.50D, true, false, "mercantile")),
            Map.entry(MobCompatSpecies.ARCANE_WIZARD, new Tendency(
                    0.80D, 1.25D, 0.90D, 1.25D, 1.00D, 3, 0.50D, false, true, "scholarly")),
            Map.entry(MobCompatSpecies.VILLAGE_GUARD, new Tendency(
                    0.95D, 0.90D, 0.95D, 1.15D, 1.10D, 3, 0.40D, false, false, "martial")),
            Map.entry(MobCompatSpecies.RECRUIT, new Tendency(
                    0.90D, 0.90D, 0.95D, 1.20D, 1.10D, 3, 0.40D, false, false, "martial")),
            Map.entry(MobCompatSpecies.WORKER, new Tendency(
                    1.10D, 0.95D, 1.10D, 1.05D, 0.90D, 1, 0.40D, true, false, "practical")),
            Map.entry(MobCompatSpecies.FANTASY_FACTION, new Tendency(
                    0.95D, 0.95D, 0.90D, 1.25D, 1.15D, 3, 0.45D, false, false, "martial")),
            Map.entry(MobCompatSpecies.MILLAGER, new Tendency(
                    0.90D, 0.85D, 0.95D, 1.25D, 1.10D, 3, 0.45D, false, false, "disciplined")));

    private MobCompatTendencies() {
    }

    /** Pure tendency lookup for a resolved profile. */
    public static Tendency of(MobCompatProfile profile) {
        if (profile == null) {
            return Tendency.NEUTRAL;
        }
        Tendency base = BY_SPECIES.getOrDefault(profile.species(), Tendency.NEUTRAL);
        Tendency resolved = switch (profile.subRole()) {
            case RIBBIT_GUARD -> new Tendency(1.05D, 0.95D, 1.00D, 1.15D, 1.00D, 2, 0.50D,
                    false, false, "martial");
            case DWARF_INNKEEPER -> base.withGreetAndDelay(1.20D, 1.05D);
            case DWARF_KING -> new Tendency(0.75D, 1.20D, 0.75D, 1.35D, 1.25D, 5, 0.55D,
                    false, true, "regal");
            case GOBLIN_BARD -> base.withGreetAndDelay(1.40D, 0.70D);
            case GOBLIN_DRUNK -> base.withGreetAndDelay(1.40D, 0.75D);
            case RECRUIT_NOBLE -> base.withGreetAndDelay(0.85D, 1.10D);
            case WORKER_COOK -> base.withGreetAndDelay(1.25D, 0.95D);
            case FACTION_KNIGHT_LEADER, MILLAGER_COMMANDER ->
                    new Tendency(0.85D, 1.05D, 0.85D, 1.35D, 1.15D, 4, 0.45D, false, true, "commanding");
            case FACTION_HEALER, MILLAGER_DOCTOR ->
                    new Tendency(1.05D, 1.00D, 1.15D, 1.15D, 0.90D, 2, 0.50D, true, false, "measured");
            case FACTION_EVIL_KNIGHT, FACTION_BANDIT, FACTION_ORC, FACTION_OUTLAW_MAGE, FACTION_ILLAGER_MERCENARY ->
                    new Tendency(0.0D, 0.90D, 0.65D, 1.20D, 1.35D, 5, 0.55D, false, true, "stern");
            case MILLAGER_LANCER, MILLAGER_SCOUTER ->
                    base.withGreetAndDelay(0.95D, 0.80D);
            default -> base;
        };
        // Redeemed former outlaws (e.g., Illagers or Witches) begin cautious village greetings at a reserved pace.
        if (profile.isRedeemedResident() && resolved.greetFrequencyMultiplier() == 0.0D) {
            return resolved.withGreetAndDelay(0.55D, resolved.replyDelayMultiplier());
        }
        return resolved;
    }

    /** Live entity tendency lookup, returning {@link Tendency#NEUTRAL} when disabled or ordinary. */
    public static Tendency ofEntity(Entity villager) {
        if (villager == null || !McaConversationsConfig.mobCompatBehaviorEnabled()) {
            return Tendency.NEUTRAL;
        }
        return MobCompatResolver.profileOf(villager).map(MobCompatTendencies::of).orElse(Tendency.NEUTRAL);
    }

    public static double greetMultiplier(Entity villager) {
        return ofEntity(villager).greetFrequencyMultiplier();
    }

    public static int scaleReplyDelayTicks(Entity villager, int baseTicks) {
        double mult = ofEntity(villager).replyDelayMultiplier();
        if (mult == 1.0D) {
            return baseTicks;
        }
        return Math.max(4, (int) Math.round(baseTicks * mult));
    }

    public static int insultTensionBonus(Entity villager) {
        return ofEntity(villager).insultTensionBonus();
    }

    /** Scales incoming disposition deltas by species trust/respect/tension multipliers. */
    public static Map<DispositionAxis, Integer> scaleDispositionDeltas(Entity villager,
                                                                       Map<DispositionAxis, Integer> deltas) {
        if (deltas == null || deltas.isEmpty() || !McaConversationsConfig.mobCompatBehaviorEnabled()) {
            return deltas;
        }
        Optional<MobCompatProfile> profile = MobCompatResolver.profileOf(villager);
        if (profile.isEmpty()) {
            return deltas;
        }
        Tendency t = of(profile.get());
        EnumMap<DispositionAxis, Integer> out = new EnumMap<>(DispositionAxis.class);
        for (Map.Entry<DispositionAxis, Integer> entry : deltas.entrySet()) {
            DispositionAxis axis = entry.getKey();
            int raw = entry.getValue();
            if (raw == 0) {
                out.put(axis, 0);
                continue;
            }
            double mult = switch (axis) {
                case TRUST -> t.trustGainMultiplier();
                case RESPECT -> t.respectGainMultiplier();
                case TENSION -> t.tensionGainMultiplier();
                default -> 1.0D;
            };
            int scaled = (int) Math.round(raw * mult);
            if (scaled == 0) {
                scaled = raw > 0 ? 1 : -1;
            }
            scaled = Math.max(-DispositionApply.MAX_DELTA, Math.min(DispositionApply.MAX_DELTA, scaled));
            out.put(axis, scaled);
        }
        return out;
    }
}
