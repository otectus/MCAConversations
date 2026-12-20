package dev.otectus.mcaconversations.compat.mobcompat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure query parser and matcher for the {@code conversations_mobcompat} MCA dialogue condition.
 *
 * <p>Accepted JSON shapes:
 * <ul>
 *   <li>{@code true} / {@code false} — matches whether the speaker is any active MobCompat character</li>
 *   <li>{@code "dwarf"} — matches {@code species}</li>
 *   <li>{@code { "present"?: bool, "species"?: str|[str], "subrole"?: str|[str],
 *       "standing"?: str|[str], "hostile_role"?: bool, "native_trader"?: bool,
 *       "aquatic"?: bool, "subterranean"?: bool, "surrender_stage"?: str|[str],
 *       "surrender_cause"?: str|[str], "ever_surrendered"?: bool, "redeemed"?: bool,
 *       "min_betrayals"?: int, "max_betrayals"?: int, "triggering_player_only"?: bool,
 *       "not"?: bool }}</li>
 * </ul>
 */
public record MobCompatQuery(
        Optional<Boolean> present,
        Set<String> species,
        Set<String> subRoles,
        Set<String> standings,
        Optional<Boolean> hostileRole,
        Optional<Boolean> nativeTrader,
        Optional<Boolean> aquatic,
        Optional<Boolean> subterranean,
        Set<String> surrenderStages,
        Set<String> surrenderCauses,
        Optional<Boolean> everSurrendered,
        Optional<Boolean> redeemed,
        Optional<Integer> minBetrayals,
        Optional<Integer> maxBetrayals,
        Optional<Boolean> triggeringPlayerOnly,
        boolean negate,
        Set<String> adapters,
        Set<String> lifecycles,
        Set<String> factionAlignments,
        Optional<Boolean> civilian,
        Optional<Boolean> questGiver) {

    /** Backwards-compatible 16-argument constructor. */
    public MobCompatQuery(
            Optional<Boolean> present,
            Set<String> species,
            Set<String> subRoles,
            Set<String> standings,
            Optional<Boolean> hostileRole,
            Optional<Boolean> nativeTrader,
            Optional<Boolean> aquatic,
            Optional<Boolean> subterranean,
            Set<String> surrenderStages,
            Set<String> surrenderCauses,
            Optional<Boolean> everSurrendered,
            Optional<Boolean> redeemed,
            Optional<Integer> minBetrayals,
            Optional<Integer> maxBetrayals,
            Optional<Boolean> triggeringPlayerOnly,
            boolean negate) {
        this(present, species, subRoles, standings, hostileRole, nativeTrader, aquatic, subterranean,
                surrenderStages, surrenderCauses, everSurrendered, redeemed, minBetrayals, maxBetrayals,
                triggeringPlayerOnly, negate, Set.of(), Set.of(), Set.of(), Optional.empty(), Optional.empty());
    }

    /** Backwards-compatible 9-argument constructor without surrender/redemption filters. */
    public MobCompatQuery(
            Optional<Boolean> present,
            Set<String> species,
            Set<String> subRoles,
            Set<String> standings,
            Optional<Boolean> hostileRole,
            Optional<Boolean> nativeTrader,
            Optional<Boolean> aquatic,
            Optional<Boolean> subterranean,
            boolean negate) {
        this(present, species, subRoles, standings, hostileRole, nativeTrader, aquatic, subterranean,
                Set.of(), Set.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), negate);
    }

    public static MobCompatQuery fromJson(JsonElement json) {
        if (json == null || json.isJsonNull()) {
            throw new IllegalArgumentException("conversations_mobcompat cannot be null");
        }
        if (json.isJsonPrimitive()) {
            var prim = json.getAsJsonPrimitive();
            if (prim.isBoolean()) {
                return new MobCompatQuery(Optional.of(prim.getAsBoolean()),
                        Set.of(), Set.of(), Set.of(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
            }
            if (prim.isString()) {
                String sp = norm(prim.getAsString());
                if (MobCompatSpecies.byId(sp).isEmpty()) {
                    throw new IllegalArgumentException("unknown MobCompat species: " + sp);
                }
                return new MobCompatQuery(Optional.of(true), Set.of(sp), Set.of(), Set.of(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
            }
            throw new IllegalArgumentException("conversations_mobcompat primitive must be boolean or species string");
        }
        if (!json.isJsonObject()) {
            throw new IllegalArgumentException("conversations_mobcompat must be boolean, string, or object");
        }
        JsonObject obj = json.getAsJsonObject();
        Optional<Boolean> present = optionalBool(obj, "present");
        Set<String> species = readStrings(obj, "species");
        for (String sp : species) {
            if (MobCompatSpecies.byId(sp).isEmpty()) {
                throw new IllegalArgumentException("unknown MobCompat species: " + sp);
            }
        }
        Set<String> subRoles = readStrings(obj, "subrole");
        for (String sr : subRoles) {
            if (MobCompatSubRole.byId(sr).isEmpty()) {
                throw new IllegalArgumentException("unknown MobCompat subrole: " + sr);
            }
        }
        Set<String> standings = readStrings(obj, "standing");
        Optional<Boolean> hostileRole = optionalBool(obj, "hostile_role");
        Optional<Boolean> nativeTrader = optionalBool(obj, "native_trader");
        Optional<Boolean> aquatic = optionalBool(obj, "aquatic");
        Optional<Boolean> subterranean = optionalBool(obj, "subterranean");
        Set<String> surrenderStages = readStrings(obj, "surrender_stage");
        Set<String> surrenderCauses = readStrings(obj, "surrender_cause");
        Optional<Boolean> everSurrendered = optionalBool(obj, "ever_surrendered");
        Optional<Boolean> redeemed = optionalBool(obj, "redeemed");
        Optional<Integer> minBetrayals = optionalInt(obj, "min_betrayals");
        Optional<Integer> maxBetrayals = optionalInt(obj, "max_betrayals");
        Optional<Boolean> triggeringPlayerOnly = optionalBool(obj, "triggering_player_only");
        boolean negate = optionalBool(obj, "not").orElse(false);
        Set<String> adapters = readStrings(obj, "adapter");
        Set<String> lifecycles = readStrings(obj, "lifecycle");
        Set<String> factionAlignments = readStrings(obj, "faction_alignment");
        Optional<Boolean> civilian = optionalBool(obj, "civilian");
        Optional<Boolean> questGiver = optionalBool(obj, "quest_giver");

        if (present.isEmpty() && species.isEmpty() && subRoles.isEmpty() && standings.isEmpty()
                && hostileRole.isEmpty() && nativeTrader.isEmpty() && aquatic.isEmpty() && subterranean.isEmpty()
                && surrenderStages.isEmpty() && surrenderCauses.isEmpty()
                && everSurrendered.isEmpty() && redeemed.isEmpty()
                && minBetrayals.isEmpty() && maxBetrayals.isEmpty()
                && triggeringPlayerOnly.isEmpty()
                && adapters.isEmpty() && lifecycles.isEmpty() && factionAlignments.isEmpty()
                && civilian.isEmpty() && questGiver.isEmpty()) {
            present = Optional.of(true);
        }
        return new MobCompatQuery(present, species, subRoles, standings,
                hostileRole, nativeTrader, aquatic, subterranean,
                surrenderStages, surrenderCauses, everSurrendered, redeemed,
                minBetrayals, maxBetrayals, triggeringPlayerOnly, negate,
                adapters, lifecycles, factionAlignments, civilian, questGiver);
    }

    /** Evaluates this query purely against an optional {@link MobCompatProfile}. */
    public boolean matches(Optional<MobCompatProfile> profileOpt) {
        return matches(profileOpt, Optional.empty());
    }

    /** Evaluates this query purely against an optional {@link MobCompatProfile} and acting player UUID. */
    public boolean matches(Optional<MobCompatProfile> profileOpt, Optional<UUID> playerId) {
        boolean base = matchesPositive(profileOpt, playerId == null ? Optional.empty() : playerId);
        return negate ? !base : base;
    }

    private boolean matchesPositive(Optional<MobCompatProfile> profileOpt, Optional<UUID> playerId) {
        boolean isPresent = profileOpt.isPresent();
        if (present.isPresent() && present.get() != isPresent) {
            return false;
        }
        boolean needsProfile = !species.isEmpty() || !subRoles.isEmpty() || !standings.isEmpty()
                || hostileRole.isPresent() || nativeTrader.isPresent()
                || aquatic.isPresent() || subterranean.isPresent()
                || !surrenderStages.isEmpty() || !surrenderCauses.isEmpty()
                || everSurrendered.isPresent() || redeemed.isPresent()
                || minBetrayals.isPresent() || maxBetrayals.isPresent()
                || triggeringPlayerOnly.isPresent()
                || !adapters.isEmpty() || !lifecycles.isEmpty() || !factionAlignments.isEmpty()
                || civilian.isPresent() || questGiver.isPresent();
        if (needsProfile) {
            if (!isPresent) {
                return false;
            }
            MobCompatProfile p = profileOpt.get();
            if (!species.isEmpty() && !species.contains(p.species().id())) {
                return false;
            }
            if (!subRoles.isEmpty() && !subRoles.contains(p.subRole().id())) {
                return false;
            }
            if (!standings.isEmpty() && !standings.contains(norm(p.standing()))) {
                return false;
            }
            if (hostileRole.isPresent() && hostileRole.get() != p.hostileRole()) {
                return false;
            }
            if (nativeTrader.isPresent() && nativeTrader.get() != p.nativeTrader()) {
                return false;
            }
            if (aquatic.isPresent() && aquatic.get() != p.isAquatic()) {
                return false;
            }
            if (subterranean.isPresent() && subterranean.get() != p.isSubterranean()) {
                return false;
            }
            if (!surrenderStages.isEmpty() && !surrenderStages.contains(norm(p.surrenderStage()))) {
                return false;
            }
            if (!surrenderCauses.isEmpty()) {
                String currentCause = norm(p.surrenderCause());
                String initialCause = norm(p.initialSurrenderCause());
                if (!surrenderCauses.contains(currentCause) && !surrenderCauses.contains(initialCause)) {
                    return false;
                }
            }
            if (everSurrendered.isPresent() && everSurrendered.get() != p.hasSurrenderHistory()) {
                return false;
            }
            if (redeemed.isPresent() && redeemed.get() != p.isRedeemedResident()) {
                return false;
            }
            if (minBetrayals.isPresent() && p.betrayalCount() < minBetrayals.get()) {
                return false;
            }
            if (maxBetrayals.isPresent() && p.betrayalCount() > maxBetrayals.get()) {
                return false;
            }
            if (triggeringPlayerOnly.isPresent()) {
                boolean isTrigger = playerId.map(p::triggeredBy).orElse(false);
                if (triggeringPlayerOnly.get() != isTrigger) {
                    return false;
                }
            }
            if (!adapters.isEmpty()) {
                String actual = norm(p.adapter());
                int colon = actual.indexOf(':');
                String shortActual = colon >= 0 ? actual.substring(colon + 1) : actual;
                if (!adapters.contains(actual) && !adapters.contains(shortActual)) {
                    return false;
                }
            }
            if (!lifecycles.isEmpty() && !lifecycles.contains(norm(p.lifecycle()))) {
                return false;
            }
            if (!factionAlignments.isEmpty() && !factionAlignments.contains(norm(p.factionAlignment()))) {
                return false;
            }
            if (civilian.isPresent() && civilian.get() != p.civilian()) {
                return false;
            }
            if (questGiver.isPresent() && questGiver.get() != p.questGiver()) {
                return false;
            }
        }
        return true;
    }

    private static Optional<Integer> optionalInt(JsonObject obj, String field) {
        if (!obj.has(field)) {
            return Optional.empty();
        }
        JsonElement el = obj.get(field);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("conversations_mobcompat." + field + " must be an integer");
        }
        return Optional.of(el.getAsInt());
    }

    private static Optional<Boolean> optionalBool(JsonObject obj, String field) {
        if (!obj.has(field)) {
            return Optional.empty();
        }
        JsonElement el = obj.get(field);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("conversations_mobcompat." + field + " must be a boolean");
        }
        return Optional.of(el.getAsBoolean());
    }

    private static Set<String> readStrings(JsonObject obj, String field) {
        if (!obj.has(field)) {
            return Set.of();
        }
        JsonElement el = obj.get(field);
        Set<String> out = new LinkedHashSet<>();
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String s = norm(el.getAsString());
            if (!s.isEmpty()) {
                out.add(s);
            }
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) {
                if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("conversations_mobcompat." + field + " items must be strings");
                }
                String s = norm(item.getAsString());
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        } else {
            throw new IllegalArgumentException("conversations_mobcompat." + field + " must be a string or array");
        }
        return Set.copyOf(out);
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
