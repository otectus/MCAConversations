package dev.otectus.mcaconversations.compat.werewolves;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Pure query parser and matcher for the {@code conversations_werewolves} dialogue condition.
 */
public record WerewolvesQuery(
        Optional<Boolean> loaded,
        Optional<Boolean> speakerWerewolf,
        Optional<Boolean> speakerHumanForm,
        Optional<Boolean> speakerTransformed,
        Set<String> speakerForms,
        Optional<Boolean> viewerTransformed,
        Optional<Boolean> viewerPublicWerewolf,
        Optional<Boolean> fullMoon,
        boolean negate) {

    public static WerewolvesQuery fromJson(JsonElement json) {
        if (json == null || json.isJsonNull()) {
            throw new IllegalArgumentException("conversations_werewolves cannot be null");
        }
        if (json.isJsonPrimitive()) {
            var prim = json.getAsJsonPrimitive();
            if (prim.isBoolean()) {
                return new WerewolvesQuery(
                        Optional.of(prim.getAsBoolean()),
                        Optional.empty(), Optional.empty(), Optional.empty(), Set.of(),
                        Optional.empty(), Optional.empty(), Optional.empty(), false);
            }
            if (prim.isString()) {
                return new WerewolvesQuery(
                        Optional.of(true),
                        Optional.empty(), Optional.empty(), Optional.empty(), Set.of(norm(prim.getAsString())),
                        Optional.empty(), Optional.empty(), Optional.empty(), false);
            }
            throw new IllegalArgumentException("conversations_werewolves primitive must be boolean or form string");
        }
        if (!json.isJsonObject()) {
            throw new IllegalArgumentException("conversations_werewolves must be boolean, string, or object");
        }
        JsonObject obj = json.getAsJsonObject();
        Optional<Boolean> loaded = optionalBool(obj, "loaded");
        Optional<Boolean> speakerWerewolf = optionalBool(obj, "speaker_werewolf");
        Optional<Boolean> speakerHumanForm = optionalBool(obj, "speaker_human_form");
        Optional<Boolean> speakerTransformed = optionalBool(obj, "speaker_transformed");
        Set<String> speakerForms = readStrings(obj, "speaker_form");
        Optional<Boolean> viewerTransformed = optionalBool(obj, "viewer_transformed");
        Optional<Boolean> viewerPublicWerewolf = optionalBool(obj, "viewer_public_werewolf");
        Optional<Boolean> fullMoon = optionalBool(obj, "full_moon");
        boolean negate = optionalBool(obj, "not").orElse(false);

        if (loaded.isEmpty()
                && speakerWerewolf.isEmpty()
                && speakerHumanForm.isEmpty()
                && speakerTransformed.isEmpty()
                && speakerForms.isEmpty()
                && viewerTransformed.isEmpty()
                && viewerPublicWerewolf.isEmpty()
                && fullMoon.isEmpty()) {
            loaded = Optional.of(true);
        }

        return new WerewolvesQuery(
                loaded,
                speakerWerewolf,
                speakerHumanForm,
                speakerTransformed,
                speakerForms,
                viewerTransformed,
                viewerPublicWerewolf,
                fullMoon,
                negate);
    }

    public boolean matches(WerewolvesSnapshot snapshot) {
        WerewolvesSnapshot s = snapshot == null ? WerewolvesSnapshot.ABSENT : snapshot;
        boolean ok = true;
        if (loaded.isPresent()) {
            ok &= (s.loaded() == loaded.get());
        }
        if (!s.loaded() && (loaded.isEmpty() || Boolean.TRUE.equals(loaded.get()))) {
            ok = false;
        }
        if (ok && speakerWerewolf.isPresent()) {
            ok &= (s.speakerIsWerewolf() == speakerWerewolf.get());
        }
        if (ok && speakerHumanForm.isPresent()) {
            ok &= (s.speakerHumanLike() == speakerHumanForm.get());
        }
        if (ok && speakerTransformed.isPresent()) {
            ok &= (s.speakerTransformed() == speakerTransformed.get());
        }
        if (ok && !speakerForms.isEmpty()) {
            ok &= speakerForms.contains(norm(s.speakerForm()));
        }
        if (ok && viewerTransformed.isPresent()) {
            ok &= (s.viewerTransformed() == viewerTransformed.get());
        }
        if (ok && viewerPublicWerewolf.isPresent()) {
            ok &= (s.viewerPublicWerewolf() == viewerPublicWerewolf.get());
        }
        if (ok && fullMoon.isPresent()) {
            ok &= (s.fullMoon() == fullMoon.get());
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
            throw new IllegalArgumentException("conversations_werewolves." + key + " must be a boolean");
        }
        return Optional.of(el.getAsBoolean());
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
                    throw new IllegalArgumentException("conversations_werewolves." + key + " items must be strings");
                }
                String s = norm(item.getAsString());
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
            return Set.copyOf(out);
        }
        throw new IllegalArgumentException("conversations_werewolves." + key + " must be a string or array");
    }
}
