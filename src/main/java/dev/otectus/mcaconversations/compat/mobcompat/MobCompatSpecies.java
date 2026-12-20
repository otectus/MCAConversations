package dev.otectus.mcaconversations.compat.mobcompat;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Coarse species / faction archetypes covered by {@code MCA: Mob Compatibility}.
 *
 * <p>Each species owns a canonical identifier used by {@code conversations_mobcompat} conditions,
 * {@code mobcompat_species} catalog gates, {@code mobcompat.<field>} context snapshots,
 * species-voiced chat phrases, mannerism framing, and 2.0.0 cultural backgrounds.
 */
public enum MobCompatSpecies {

    ILLAGER("illager", true, false, false),
    WITCH("witch", true, false, false),
    RIBBIT("ribbit", false, true, false),
    DWARF("dwarf", false, false, true),
    GOBLIN("goblin", false, false, true),
    KOBOLD("kobold", false, false, true),
    SEA_DWELLER("sea_dweller", false, true, false),
    WANDERING_TRADER("wandering_trader", false, false, false),
    ARCANE_WIZARD("arcane_wizard", false, false, false),
    VILLAGE_GUARD("village_guard", false, false, false),
    RECRUIT("recruit", false, false, false),
    WORKER("worker", false, false, false),
    FANTASY_FACTION("fantasy_faction", false, false, false),
    MILLAGER("millager", false, false, false);

    private static final Map<String, MobCompatSpecies> BY_ID = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(MobCompatSpecies::id, Function.identity()));

    private final String id;
    private final boolean defaultHostile;
    private final boolean aquatic;
    private final boolean subterranean;

    MobCompatSpecies(String id, boolean defaultHostile, boolean aquatic, boolean subterranean) {
        this.id = id;
        this.defaultHostile = defaultHostile;
        this.aquatic = aquatic;
        this.subterranean = subterranean;
    }

    /** Canonical lowercase token used across conditions, lang keys, and context fields. */
    public String id() {
        return id;
    }

    /** Whether entities of this species are innately hostile raiders/outlaws unless pacified. */
    public boolean defaultHostile() {
        return defaultHostile;
    }

    /** Whether this species naturally dwells in wet, marsh, river, or ocean environments. */
    public boolean aquatic() {
        return aquatic;
    }

    /** Whether this species naturally hails from caves, deep halls, warrens, or mountain holds. */
    public boolean subterranean() {
        return subterranean;
    }

    /** Cultural background id supplied to Social Identity v2 and 2.0.0 social dialogues. */
    public String cultureId() {
        return "mobcompat_" + id;
    }

    /** Lang key for the localized display name of this species. */
    public String speciesNameKey() {
        return "mcaconversations.mobcompat.species." + id;
    }

    /** Lang key for this species' traditional homeland or origin descriptor. */
    public String homelandKey() {
        return "mcaconversations.mobcompat.homeland." + id;
    }

    /** Resolves a canonical species token (case-insensitive, trimmed). */
    public static Optional<MobCompatSpecies> byId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(raw.trim().toLowerCase(Locale.ROOT)));
    }
}
