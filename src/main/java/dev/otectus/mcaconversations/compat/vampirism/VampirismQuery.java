package dev.otectus.mcaconversations.compat.vampirism;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Pure query parser and matcher for the {@code conversations_vampirism} dialogue condition.
 *
 * <p>Evaluated strictly against {@link VampirismSnapshot}'s public, non-leaking facts.
 */
public record VampirismQuery(
        Optional<Boolean> loaded,
        Set<String> speakerFactions,
        Set<String> speakerKinds,
        Set<String> viewerPublicFactions,
        Set<String> villageFactions,
        Optional<Boolean> villageContested,
        Optional<Integer> viewerMinRank,
        Optional<Boolean> sameFaction,
        Optional<Boolean> opposingFaction,
        boolean negate) {

    public static VampirismQuery fromJson(JsonElement json) {
        if (json == null || json.isJsonNull()) {
            throw new IllegalArgumentException("conversations_vampirism cannot be null");
        }
        if (json.isJsonPrimitive()) {
            var prim = json.getAsJsonPrimitive();
            if (prim.isBoolean()) {
                return new VampirismQuery(
                        Optional.of(prim.getAsBoolean()),
                        Set.of(), Set.of(), Set.of(), Set.of(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
            }
            if (prim.isString()) {
                String faction = norm(prim.getAsString());
                return new VampirismQuery(
                        Optional.of(true),
                        Set.of(faction), Set.of(), Set.of(), Set.of(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
            }
            throw new IllegalArgumentException("conversations_vampirism primitive must be boolean or faction string");
        }
        if (!json.isJsonObject()) {
            throw new IllegalArgumentException("conversations_vampirism must be boolean, string, or object");
        }
        JsonObject obj = json.getAsJsonObject();
        Optional<Boolean> loaded = optionalBool(obj, "loaded");
        Set<String> speakerFactions = readStrings(obj, "speaker_faction");
        Set<String> speakerKinds = readStrings(obj, "speaker_kind");
        Set<String> viewerPublicFactions = readStrings(obj, "viewer_public_faction");
        Set<String> villageFactions = readStrings(obj, "village_faction");
        Optional<Boolean> villageContested = optionalBool(obj, "village_contested");
        Optional<Integer> viewerMinRank = optionalInt(obj, "viewer_min_rank");
        Optional<Boolean> sameFaction = optionalBool(obj, "same_faction");
        Optional<Boolean> opposingFaction = optionalBool(obj, "opposing_faction");
        boolean negate = optionalBool(obj, "not").orElse(false);

        if (loaded.isEmpty()
                && speakerFactions.isEmpty()
                && speakerKinds.isEmpty()
                && viewerPublicFactions.isEmpty()
                && villageFactions.isEmpty()
                && villageContested.isEmpty()
                && viewerMinRank.isEmpty()
                && sameFaction.isEmpty()
                && opposingFaction.isEmpty()) {
            loaded = Optional.of(true);
        }

        return new VampirismQuery(
                loaded,
                speakerFactions,
                speakerKinds,
                viewerPublicFactions,
                villageFactions,
                villageContested,
                viewerMinRank,
                sameFaction,
                opposingFaction,
                negate);
    }

    public boolean matches(VampirismSnapshot snapshot) {
        VampirismSnapshot s = snapshot == null ? VampirismSnapshot.ABSENT : snapshot;
        boolean ok = true;
        if (loaded.isPresent()) {
            ok &= (s.loaded() == loaded.get());
        }
        if (!s.loaded() && (loaded.isEmpty() || Boolean.TRUE.equals(loaded.get()))) {
            ok = false;
        }
        if (ok && !speakerFactions.isEmpty()) {
            ok &= speakerFactions.contains(norm(s.speakerPublicFaction()));
        }
        if (ok && !speakerKinds.isEmpty()) {
            ok &= speakerKinds.contains(norm(s.speakerEntityKind()));
        }
        if (ok && !viewerPublicFactions.isEmpty()) {
            ok &= viewerPublicFactions.contains(norm(s.viewerPublicFaction()));
        }
        if (ok && !villageFactions.isEmpty()) {
            ok &= villageFactions.contains(norm(s.villageControllingFaction()));
        }
        if (ok && villageContested.isPresent()) {
            ok &= (s.villageContested() == villageContested.get());
        }
        if (ok && viewerMinRank.isPresent()) {
            ok &= s.viewerRank() >= viewerMinRank.get();
        }
        if (ok && sameFaction.isPresent()) {
            ok &= (s.samePublicFaction() == sameFaction.get());
        }
        if (ok && opposingFaction.isPresent()) {
            ok &= (s.opposingPublicFaction() == opposingFaction.get());
        }
        return negate ? !ok : ok;
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static Optional<Boolean> optionalBool(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return Optional.empty();
        }
        var el = obj.get(key);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("conversations_vampirism." + key + " must be a boolean");
        }
        return Optional.of(el.getAsBoolean());
    }

    private static Optional<Integer> optionalInt(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return Optional.empty();
        }
        var el = obj.get(key);
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("conversations_vampirism." + key + " must be an integer");
        }
        return Optional.of(el.getAsInt());
    }

    private static Set<String> readStrings(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return Set.of();
        }
        JsonElement el = obj.get(key);
        Set<String> out = new LinkedHashSet<>();
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String s = norm(el.getAsString());
            if (!s.isEmpty()) {
                out.add(s);
            }
            return Set.copyOf(out);
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            for (JsonElement item : arr) {
                if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("conversations_vampirism." + key + " items must be strings");
                }
                String s = norm(item.getAsString());
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
            return Set.copyOf(out);
        }
        throw new IllegalArgumentException("conversations_vampirism." + key + " must be a string or array");
    }
}
