package dev.otectus.mcaconversations.identity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * One villager's stable personal anchors (spec §6.1).
 *
 * <p>Identifiers, never prose. Everything here is a token from {@link IdentityCatalog}; the locale
 * files turn tokens into sentences, so the save file contains no English and a translation change
 * cannot rewrite anybody's personality.
 *
 * <p><b>What makes this stable.</b> The record is generated once from a seed derived from the world
 * seed and the villager's UUID, then persisted. Rebalancing weights later, renaming a token, changing
 * the catalog, restarting the server, moving the villager, renaming them, or a different player
 * talking to them all leave it untouched. Only an explicit life event may change it, and only through
 * the narrow methods below — which is the difference between an identity and a daily roll
 * (spec §6.4).
 *
 * @param schemaVersion    the generation schema this profile was produced by; migrations key off it
 * @param profileSeed      the seed actually used, kept so generation is reproducible and auditable
 * @param interests        up to two; optional topic availability and questions asked back
 * @param values           up to two; scene weighting and how disagreements resolve
 * @param comfort          one; positive small talk and recovery beats
 * @param aversion         one; boundaries and low-stakes conflict
 * @param workStyle        one; which profession subjects recur and what help is welcome
 * @param socialStyle      one; initiative and named-person weighting
 * @param disclosureStyle  one; route shape, not an adjective
 * @param originMotif      one; life and history scenes
 * @param formativeEvent   at most one active motif, written only by an observed life event
 * @param formerProfession the trade held before this one, when a change was actually observed
 * @param lastLifeChangeDay the day the last explicit transition was applied
 */
public record VillagerIdentityRecord(int schemaVersion,
                                     long profileSeed,
                                     Set<String> interests,
                                     Set<String> values,
                                     String comfort,
                                     String aversion,
                                     String workStyle,
                                     String socialStyle,
                                     String disclosureStyle,
                                     String originMotif,
                                     Optional<String> formativeEvent,
                                     Optional<String> formerProfession,
                                     long lastLifeChangeDay,
                                     Set<String> hobbies,
                                     Optional<String> culturalBackground,
                                     Optional<String> religiousInterest,
                                     Map<String, Integer> institutionalAttitudes,
                                     Set<String> familiarLocations,
                                     Map<String, Float> personalityOverrides) {

    /** Backward-compatible 13-arg schema-v1 signature delegating to canonical 2.0.0 constructor. */
    public VillagerIdentityRecord(int schemaVersion,
                                  long profileSeed,
                                  Set<String> interests,
                                  Set<String> values,
                                  String comfort,
                                  String aversion,
                                  String workStyle,
                                  String socialStyle,
                                  String disclosureStyle,
                                  String originMotif,
                                  Optional<String> formativeEvent,
                                  Optional<String> formerProfession,
                                  long lastLifeChangeDay) {
        this(schemaVersion, profileSeed, interests, values, comfort, aversion, workStyle,
                socialStyle, disclosureStyle, originMotif, formativeEvent, formerProfession,
                lastLifeChangeDay, Set.of(), Optional.empty(), Optional.empty(), Map.of(),
                Set.of(), Map.of());
    }

    /**
     * Bumped when the <em>meaning</em> of a field changes, never merely because the catalog grew.
     */
    public static final int SCHEMA_VERSION = 2;

    public static final int MAX_FAMILIAR_LOCATIONS = 16;

    private static final String KEY_VERSION = "v";
    private static final String KEY_SEED = "seed";
    private static final String KEY_INTERESTS = "interests";
    private static final String KEY_VALUES = "values";
    private static final String KEY_COMFORT = "comfort";
    private static final String KEY_AVERSION = "aversion";
    private static final String KEY_WORK_STYLE = "work";
    private static final String KEY_SOCIAL_STYLE = "social";
    private static final String KEY_DISCLOSURE_STYLE = "disclosure";
    private static final String KEY_ORIGIN = "origin";
    private static final String KEY_FORMATIVE = "formative";
    private static final String KEY_FORMER_PROFESSION = "former_profession";
    private static final String KEY_LIFE_CHANGE_DAY = "life_change_day";
    private static final String KEY_HOBBIES = "hobbies";
    private static final String KEY_CULTURAL_BG = "cultural_background";
    private static final String KEY_RELIGIOUS_INTEREST = "religious_interest";
    private static final String KEY_INSTITUTIONAL = "institutional_attitudes";
    private static final String KEY_FAMILIAR_LOCATIONS = "familiar_locations";
    private static final String KEY_PERSONALITY_OVERRIDES = "personality_overrides";

    public VillagerIdentityRecord {
        interests = capped(interests, IdentityFamily.INTEREST.cap());
        values = capped(values, IdentityFamily.VALUE.cap());
        comfort = normalize(comfort);
        aversion = normalize(aversion);
        workStyle = normalize(workStyle);
        socialStyle = normalize(socialStyle);
        disclosureStyle = normalize(disclosureStyle);
        originMotif = normalize(originMotif);
        formativeEvent = formativeEvent == null ? Optional.empty()
                : formativeEvent.map(VillagerIdentityRecord::normalize).filter(s -> !s.isEmpty());
        formerProfession = formerProfession == null ? Optional.empty()
                : formerProfession.map(VillagerIdentityRecord::normalize).filter(s -> !s.isEmpty());
        hobbies = capped(hobbies, IdentityFamily.HOBBY.cap());
        culturalBackground = culturalBackground == null ? Optional.empty()
                : culturalBackground.map(VillagerIdentityRecord::normalize).filter(s -> !s.isEmpty());
        religiousInterest = religiousInterest == null ? Optional.empty()
                : religiousInterest.map(VillagerIdentityRecord::normalize).filter(s -> !s.isEmpty());
        institutionalAttitudes = normalizeAttitudes(institutionalAttitudes);
        familiarLocations = capped(familiarLocations, MAX_FAMILIAR_LOCATIONS);
        personalityOverrides = normalizeOverrides(personalityOverrides);
    }

    /**
     * True when every single-token family is filled.
     *
     * <p>A partial profile is legal — a baby has no work style, and a catalog missing a family cannot
     * produce one — and reads as "no preference" everywhere rather than as an empty string that some
     * condition might match by accident.
     */
    public boolean isComplete() {
        return !comfort.isEmpty() && !aversion.isEmpty() && !workStyle.isEmpty()
                && !socialStyle.isEmpty() && !disclosureStyle.isEmpty() && !originMotif.isEmpty()
                && interests.size() == IdentityFamily.INTEREST.cap()
                && values.size() == IdentityFamily.VALUE.cap();
    }

    /** True when this villager holds {@code token} in {@code family}. */
    public boolean has(IdentityFamily family, String token) {
        if (family == null || token == null) {
            return false;
        }
        String needle = normalize(token);
        return switch (family) {
            case INTEREST -> interests.contains(needle);
            case VALUE -> values.contains(needle);
            case COMFORT -> comfort.equals(needle);
            case AVERSION -> aversion.equals(needle);
            case WORK_STYLE -> workStyle.equals(needle);
            case SOCIAL_STYLE -> socialStyle.equals(needle);
            case DISCLOSURE_STYLE -> disclosureStyle.equals(needle);
            case ORIGIN_MOTIF -> originMotif.equals(needle);
            case HOBBY -> hobbies.contains(needle);
        };
    }

    /** Every token this villager holds, as {@code family:id}, in family order. Used by the trace. */
    public Set<String> qualifiedTokens() {
        Set<String> out = new LinkedHashSet<>();
        interests.forEach(id -> out.add(IdentityFamily.INTEREST.key() + ":" + id));
        values.forEach(id -> out.add(IdentityFamily.VALUE.key() + ":" + id));
        addIfPresent(out, IdentityFamily.COMFORT, comfort);
        addIfPresent(out, IdentityFamily.AVERSION, aversion);
        addIfPresent(out, IdentityFamily.WORK_STYLE, workStyle);
        addIfPresent(out, IdentityFamily.SOCIAL_STYLE, socialStyle);
        addIfPresent(out, IdentityFamily.DISCLOSURE_STYLE, disclosureStyle);
        addIfPresent(out, IdentityFamily.ORIGIN_MOTIF, originMotif);
        hobbies.forEach(id -> out.add(IdentityFamily.HOBBY.key() + ":" + id));
        formativeEvent.ifPresent(id -> out.add("formative:" + id));
        return Set.copyOf(out);
    }

    // --- Explicit life transitions (spec §6.4) --------------------------------------------------

    /**
     * Records a profession change.
     */
    public VillagerIdentityRecord withProfessionChange(String previousProfessionId, long day) {
        String previous = normalize(previousProfessionId);
        if (previous.isEmpty() || formerProfession.map(previous::equals).orElse(false)) {
            return this;
        }
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif, formativeEvent,
                Optional.of(previous), day, hobbies, culturalBackground, religiousInterest,
                institutionalAttitudes, familiarLocations, personalityOverrides);
    }

    /**
     * Sets the one active formative-event motif.
     */
    public VillagerIdentityRecord withFormativeEvent(String motif, long day) {
        String normalized = normalize(motif);
        if (normalized.isEmpty() || formativeEvent.map(normalized::equals).orElse(false)) {
            return this;
        }
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif,
                Optional.of(normalized), formerProfession, day, hobbies, culturalBackground,
                religiousInterest, institutionalAttitudes, familiarLocations, personalityOverrides);
    }

    public VillagerIdentityRecord withCulturalBackground(String culture) {
        String normalized = normalize(culture);
        Optional<String> next = normalized.isEmpty() ? Optional.empty() : Optional.of(normalized);
        if (next.equals(culturalBackground)) {
            return this;
        }
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif, formativeEvent,
                formerProfession, lastLifeChangeDay, hobbies, next, religiousInterest,
                institutionalAttitudes, familiarLocations, personalityOverrides);
    }

    public VillagerIdentityRecord withReligiousInterest(String religion) {
        String normalized = normalize(religion);
        Optional<String> next = normalized.isEmpty() ? Optional.empty() : Optional.of(normalized);
        if (next.equals(religiousInterest)) {
            return this;
        }
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif, formativeEvent,
                formerProfession, lastLifeChangeDay, hobbies, culturalBackground, next,
                institutionalAttitudes, familiarLocations, personalityOverrides);
    }

    public VillagerIdentityRecord withInstitutionalAttitude(String institutionKey, int score) {
        String norm = normalize(institutionKey);
        if (norm.isEmpty()) {
            return this;
        }
        int clamped = Math.max(-100, Math.min(100, score));
        if (Integer.valueOf(clamped).equals(institutionalAttitudes.get(norm))) {
            return this;
        }
        Map<String, Integer> next = new TreeMap<>(institutionalAttitudes);
        next.put(norm, clamped);
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif, formativeEvent,
                formerProfession, lastLifeChangeDay, hobbies, culturalBackground, religiousInterest,
                next, familiarLocations, personalityOverrides);
    }

    public VillagerIdentityRecord withFamiliarLocation(String locationKey) {
        String norm = normalize(locationKey);
        if (norm.isEmpty() || familiarLocations.contains(norm)) {
            return this;
        }
        Set<String> next = new LinkedHashSet<>(familiarLocations);
        while (next.size() >= MAX_FAMILIAR_LOCATIONS) {
            var it = next.iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
        next.add(norm);
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif, formativeEvent,
                formerProfession, lastLifeChangeDay, hobbies, culturalBackground, religiousInterest,
                institutionalAttitudes, next, personalityOverrides);
    }

    public VillagerIdentityRecord withPersonalityOverride(String dimensionKey, float delta) {
        String norm = normalize(dimensionKey);
        if (norm.isEmpty()) {
            return this;
        }
        float clamped = Math.max(-1.0F, Math.min(1.0F, delta));
        if (Float.valueOf(clamped).equals(personalityOverrides.get(norm))) {
            return this;
        }
        Map<String, Float> next = new TreeMap<>(personalityOverrides);
        next.put(norm, clamped);
        return new VillagerIdentityRecord(schemaVersion, profileSeed, interests, values, comfort,
                aversion, workStyle, socialStyle, disclosureStyle, originMotif, formativeEvent,
                formerProfession, lastLifeChangeDay, hobbies, culturalBackground, religiousInterest,
                institutionalAttitudes, familiarLocations, next);
    }

    /** Rewrites token ids through the catalog's alias table, leaving the profile otherwise identical. */
    public VillagerIdentityRecord withAliasesResolved(IdentityCatalog catalog) {
        if (catalog == null || catalog.aliases().isEmpty()) {
            return this;
        }
        Set<String> newInterests = new LinkedHashSet<>();
        interests.forEach(id -> newInterests.add(catalog.resolveAlias(id)));
        Set<String> newValues = new LinkedHashSet<>();
        values.forEach(id -> newValues.add(catalog.resolveAlias(id)));
        Set<String> newHobbies = new LinkedHashSet<>();
        hobbies.forEach(id -> newHobbies.add(catalog.resolveAlias(id)));
        return new VillagerIdentityRecord(schemaVersion, profileSeed, newInterests, newValues,
                catalog.resolveAlias(comfort), catalog.resolveAlias(aversion),
                catalog.resolveAlias(workStyle), catalog.resolveAlias(socialStyle),
                catalog.resolveAlias(disclosureStyle), catalog.resolveAlias(originMotif),
                formativeEvent.map(catalog::resolveAlias), formerProfession, lastLifeChangeDay,
                newHobbies, culturalBackground, religiousInterest, institutionalAttitudes,
                familiarLocations, personalityOverrides);
    }

    // --- Persistence -----------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt(KEY_VERSION, schemaVersion);
        tag.putLong(KEY_SEED, profileSeed);
        tag.put(KEY_INTERESTS, stringList(interests));
        tag.put(KEY_VALUES, stringList(values));
        putIfPresent(tag, KEY_COMFORT, comfort);
        putIfPresent(tag, KEY_AVERSION, aversion);
        putIfPresent(tag, KEY_WORK_STYLE, workStyle);
        putIfPresent(tag, KEY_SOCIAL_STYLE, socialStyle);
        putIfPresent(tag, KEY_DISCLOSURE_STYLE, disclosureStyle);
        putIfPresent(tag, KEY_ORIGIN, originMotif);
        formativeEvent.ifPresent(value -> tag.putString(KEY_FORMATIVE, value));
        formerProfession.ifPresent(value -> tag.putString(KEY_FORMER_PROFESSION, value));
        if (lastLifeChangeDay != 0L) {
            tag.putLong(KEY_LIFE_CHANGE_DAY, lastLifeChangeDay);
        }
        tag.put(KEY_HOBBIES, stringList(hobbies));
        culturalBackground.ifPresent(value -> tag.putString(KEY_CULTURAL_BG, value));
        religiousInterest.ifPresent(value -> tag.putString(KEY_RELIGIOUS_INTEREST, value));
        if (!institutionalAttitudes.isEmpty()) {
            CompoundTag att = new CompoundTag();
            new TreeMap<>(institutionalAttitudes).forEach(att::putInt);
            tag.put(KEY_INSTITUTIONAL, att);
        }
        if (!familiarLocations.isEmpty()) {
            tag.put(KEY_FAMILIAR_LOCATIONS, stringList(familiarLocations));
        }
        if (!personalityOverrides.isEmpty()) {
            CompoundTag ov = new CompoundTag();
            new TreeMap<>(personalityOverrides).forEach(ov::putFloat);
            tag.put(KEY_PERSONALITY_OVERRIDES, ov);
        }
        return tag;
    }

    /**
     * Reads a profile back. Tolerant on v1 saves and unknown fields.
     */
    public static VillagerIdentityRecord load(CompoundTag tag) {
        if (tag == null) {
            return null;
        }
        Map<String, Integer> attitudes = new TreeMap<>();
        if (tag.contains(KEY_INSTITUTIONAL, Tag.TAG_COMPOUND)) {
            CompoundTag att = tag.getCompound(KEY_INSTITUTIONAL);
            for (String key : att.getAllKeys()) {
                attitudes.put(normalize(key), att.getInt(key));
            }
        }
        Map<String, Float> overrides = new TreeMap<>();
        if (tag.contains(KEY_PERSONALITY_OVERRIDES, Tag.TAG_COMPOUND)) {
            CompoundTag ov = tag.getCompound(KEY_PERSONALITY_OVERRIDES);
            for (String key : ov.getAllKeys()) {
                overrides.put(normalize(key), ov.getFloat(key));
            }
        }
        return new VillagerIdentityRecord(
                tag.contains(KEY_VERSION) ? tag.getInt(KEY_VERSION) : SCHEMA_VERSION,
                tag.getLong(KEY_SEED),
                readStrings(tag, KEY_INTERESTS),
                readStrings(tag, KEY_VALUES),
                tag.getString(KEY_COMFORT),
                tag.getString(KEY_AVERSION),
                tag.getString(KEY_WORK_STYLE),
                tag.getString(KEY_SOCIAL_STYLE),
                tag.getString(KEY_DISCLOSURE_STYLE),
                tag.getString(KEY_ORIGIN),
                tag.contains(KEY_FORMATIVE) ? Optional.of(tag.getString(KEY_FORMATIVE)) : Optional.empty(),
                tag.contains(KEY_FORMER_PROFESSION)
                        ? Optional.of(tag.getString(KEY_FORMER_PROFESSION)) : Optional.empty(),
                tag.getLong(KEY_LIFE_CHANGE_DAY),
                readStrings(tag, KEY_HOBBIES),
                tag.contains(KEY_CULTURAL_BG) ? Optional.of(tag.getString(KEY_CULTURAL_BG)) : Optional.empty(),
                tag.contains(KEY_RELIGIOUS_INTEREST)
                        ? Optional.of(tag.getString(KEY_RELIGIOUS_INTEREST)) : Optional.empty(),
                attitudes,
                readStrings(tag, KEY_FAMILIAR_LOCATIONS),
                overrides);
    }

    private static void addIfPresent(Set<String> out, IdentityFamily family, String token) {
        if (!token.isEmpty()) {
            out.add(family.key() + ":" + token);
        }
    }

    private static void putIfPresent(CompoundTag tag, String key, String value) {
        if (value != null && !value.isEmpty()) {
            tag.putString(key, value);
        }
    }

    private static ListTag stringList(Set<String> values) {
        ListTag list = new ListTag();
        // TreeSet order: a set that serialises in a different order every save produces a different
        // NBT blob for identical data, which turns every world save into a spurious region rewrite.
        for (String value : new TreeSet<>(values)) {
            list.add(StringTag.valueOf(value));
        }
        return list;
    }

    private static Set<String> readStrings(CompoundTag tag, String key) {
        Set<String> out = new LinkedHashSet<>();
        if (tag == null || !tag.contains(key, Tag.TAG_LIST)) {
            return out;
        }
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            String value = normalize(list.getString(i));
            if (!value.isEmpty()) {
                out.add(value);
            }
        }
        return out;
    }

    private static Set<String> capped(Set<String> values, int cap) {
        if (values == null) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String value : values) {
            if (out.size() >= cap) {
                break;
            }
            String normalized = normalize(value);
            if (!normalized.isEmpty()) {
                out.add(normalized);
            }
        }
        return Set.copyOf(out);
    }

    private static Map<String, Integer> normalizeAttitudes(Map<String, Integer> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> out = new TreeMap<>();
        raw.forEach((k, v) -> {
            String norm = normalize(k);
            if (!norm.isEmpty() && v != null) {
                out.put(norm, Math.max(-100, Math.min(100, v)));
            }
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(out));
    }

    private static Map<String, Float> normalizeOverrides(Map<String, Float> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Float> out = new TreeMap<>();
        raw.forEach((k, v) -> {
            String norm = normalize(k);
            if (!norm.isEmpty() && v != null && Float.isFinite(v)) {
                out.put(norm, Math.max(-1.0F, Math.min(1.0F, v)));
            }
        });
        return Collections.unmodifiableMap(new LinkedHashMap<>(out));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
