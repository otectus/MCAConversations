package dev.otectus.mcaconversations.client.dialogue.cinematic;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Resolves Minecraft / MCA / Townstead / addon identifiers safely into localized {@link Component}s
 * and never exposes raw snake_case or dotted translation keys if a locale entry is absent.
 */
public final class CinematicLabelResolver {

    private static final List<String> STRIP_PREFIXES = List.of(
            "mcaconversations.relationship.prose.",
            "mcaconversations.standing.audience.",
            "mcaconversations.activity.recipe_note.",
            "mcaconversations.ambition.",
            "mcaconversations.tradition.",
            "realm.mcakingdoms.petition.refused.",
            "realm.mcakingdoms.petition.granted.",
            "realm.mcakingdoms.",
            "politics.mcakingdoms.",
            "interaction.mcakingdoms.",
            "civic.mcakingdoms.",
            "warfare.mcakingdoms.",
            "mcakingdoms.",
            "townstead.fisherman.blocked.",
            "townstead.producer.blocked.",
            "mcaconversations.invitation.",
            "townstead.farm.blocked.",
            "mcaconversations.activity.",
            "conversations.mobcompat.",
            "dialogue.conversations.",
            "townstead.temperature.",
            "gui.villager_editor.",
            "gui.interact.label.",
            "conversations.scene.",
            "conversations.topic.",
            "conversations.cat.",
            "conversations.arc.",
            "townstead.hunger.",
            "townstead.thirst.",
            "townstead.energy.",
            "mcaconversations.",
            "conversations.",
            "gui.button.",
            "gui.label.",
            "analysis.",
            "chore.",
            "gene."
    );

    private CinematicLabelResolver() {
    }

    /** Safe {@link I18n#exists(String)} check that never throws in headless unit tests. */
    public static boolean clientHasTranslation(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        try {
            return I18n.exists(key);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Safe {@link I18n#get(String, Object...)} lookup that never throws in headless unit tests. */
    public static String clientTranslate(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        try {
            return I18n.get(key);
        } catch (Throwable ignored) {
            return key;
        }
    }

    /**
     * Resolves any standalone or embedded translation keys in dynamic audience / journal strings
     * using client {@link I18n}, preventing raw keys from reaching players even across mixed mod versions.
     */
    public static String resolveAudienceText(@Nullable String raw) {
        return dev.otectus.mcaconversations.compat.AudienceTextSanitizer.sanitize(
                raw,
                CinematicLabelResolver::clientHasTranslation,
                CinematicLabelResolver::clientTranslate);
    }

    /** Converts a raw key, dotted identifier, or snake/camelCase token into Title Case text. */
    public static String humanizeIdentifier(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw.trim();
        int colon = s.indexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        String lower = s.toLowerCase(Locale.ROOT);
        for (String prefix : STRIP_PREFIXES) {
            if (lower.startsWith(prefix)) {
                s = s.substring(prefix.length());
                break;
            }
        }
        if (s.contains(".")) {
            String[] parts = s.split("\\.");
            String lastNonEmpty = "";
            for (int i = parts.length - 1; i >= 0; i--) {
                if (!parts[i].isBlank()) {
                    lastNonEmpty = parts[i];
                    break;
                }
            }
            s = lastNonEmpty;
        }
        StringBuilder separated = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '_' || ch == '-' || ch == '/') {
                separated.append(' ');
            } else {
                if (i > 0 && Character.isUpperCase(ch)) {
                    char prev = s.charAt(i - 1);
                    if (Character.isLowerCase(prev) || Character.isDigit(prev)) {
                        separated.append(' ');
                    }
                }
                separated.append(ch);
            }
        }
        String[] words = separated.toString().trim().split("\\s+");
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                out.append(word.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return out.toString();
    }

    public static Component resolveKeyOrHumanize(@Nullable String key) {
        return resolveKeyOrHumanize(key, CinematicLabelResolver::clientHasTranslation);
    }

    public static Component resolveKeyOrHumanize(@Nullable String key, Predicate<String> hasTranslation) {
        if (key == null || key.isBlank()) {
            return Component.empty();
        }
        String trimmed = key.trim();
        if (hasTranslation != null && hasTranslation.test(trimmed)) {
            return Component.translatable(trimmed);
        }
        if (trimmed.indexOf(' ') >= 0 || trimmed.indexOf('\t') >= 0) {
            return Component.literal(trimmed);
        }
        return Component.literal(humanizeIdentifier(trimmed));
    }

    public static Component resolveComponentOrHumanize(@Nullable Component comp) {
        return resolveComponentOrHumanize(comp, CinematicLabelResolver::clientHasTranslation);
    }

    public static Component resolveComponentOrHumanize(@Nullable Component comp, Predicate<String> hasTranslation) {
        if (comp == null) {
            return Component.empty();
        }
        if (comp.getContents() instanceof TranslatableContents tc
                && tc.getFallback() == null
                && tc.getArgs().length == 0
                && (hasTranslation == null || !hasTranslation.test(tc.getKey()))) {
            MutableComponent out = Component.literal(humanizeIdentifier(tc.getKey())).withStyle(comp.getStyle());
            for (Component sibling : comp.getSiblings()) {
                out.append(resolveComponentOrHumanize(sibling, hasTranslation));
            }
            return out;
        }
        if (!comp.getSiblings().isEmpty()) {
            boolean anyChanged = false;
            List<Component> mapped = new java.util.ArrayList<>(comp.getSiblings().size());
            for (Component sibling : comp.getSiblings()) {
                Component fixed = resolveComponentOrHumanize(sibling, hasTranslation);
                if (fixed != sibling) {
                    anyChanged = true;
                }
                mapped.add(fixed);
            }
            if (anyChanged) {
                MutableComponent out = MutableComponent.create(comp.getContents()).withStyle(comp.getStyle());
                for (Component s : mapped) {
                    out.append(s);
                }
                return out;
            }
        }
        return comp;
    }

    public static Component resolveChore(@Nullable String rawJob) {
        return resolveChore(rawJob, CinematicLabelResolver::clientHasTranslation);
    }

    public static Component resolveChore(@Nullable String rawJob, Predicate<String> hasTranslation) {
        if (rawJob == null) {
            return Component.empty();
        }
        String k = rawJob.trim().toLowerCase(Locale.ROOT);
        if (k.isEmpty() || "none".equals(k)) {
            return Component.empty();
        }
        String key = switch (k) {
            case "harvest", "harvesting" -> firstTranslated(hasTranslation, "gui.label.harvesting", "gui.button.harvesting");
            case "chop", "chopping" -> firstTranslated(hasTranslation, "gui.label.chopping", "gui.button.chopping");
            case "hunt", "hunting" -> firstTranslated(hasTranslation, "gui.label.hunting", "gui.button.hunting");
            case "fish", "fishing" -> firstTranslated(hasTranslation, "gui.label.fishing", "gui.button.fishing");
            case "prospect", "prospecting" -> firstTranslated(hasTranslation, "gui.label.prospecting", "gui.button.prospecting");
            case "cook", "cooking" -> firstTranslated(hasTranslation, "gui.mcaconversations.cinematic.info.career.cook", "gui.button.cooking");
            default -> firstTranslated(hasTranslation, "gui.label." + k, "gui.button." + k, k);
        };
        return key != null ? Component.translatable(key) : Component.literal(humanizeIdentifier(rawJob));
    }

    public static Component resolveMoveState(@Nullable String rawMove) {
        return resolveMoveState(rawMove, CinematicLabelResolver::clientHasTranslation);
    }

    public static Component resolveMoveState(@Nullable String rawMove, Predicate<String> hasTranslation) {
        if (rawMove == null) {
            return Component.empty();
        }
        String k = rawMove.trim().toLowerCase(Locale.ROOT);
        if (k.isEmpty()) {
            return Component.empty();
        }
        String key = switch (k) {
            case "move" -> firstTranslated(hasTranslation, "gui.button.move", "gui.label.move");
            case "stay" -> firstTranslated(hasTranslation, "gui.button.stay", "gui.label.staying");
            case "follow" -> firstTranslated(hasTranslation, "gui.button.follow", "gui.label.following");
            default -> firstTranslated(hasTranslation, "gui.button." + k, "gui.label." + k, k);
        };
        return key != null ? Component.translatable(key) : Component.literal(humanizeIdentifier(rawMove));
    }

    public static Component resolveBreadcrumbTopic(@Nullable String questionId) {
        return resolveBreadcrumbTopic(questionId, CinematicLabelResolver::clientHasTranslation);
    }

    public static Component resolveBreadcrumbTopic(@Nullable String questionId, Predicate<String> hasTranslation) {
        if (questionId == null || questionId.isBlank()) {
            return Component.empty();
        }
        if (questionId.startsWith("conversations.cat.")) {
            String suffix = questionId.substring("conversations.cat.".length());
            return resolveKeyOrHumanize("dialogue.conversations." + suffix, hasTranslation);
        }
        if (questionId.startsWith("conversations.scene.") || questionId.startsWith("conversations.arc.")) {
            return Component.translatable("gui.mcaconversations.cinematic.breadcrumb_back");
        }
        String key = firstTranslated(hasTranslation,
                "dialogue.main." + questionId,
                "dialogue.conversations." + questionId,
                "gui.button." + questionId,
                questionId);
        return key != null ? Component.translatable(key) : Component.literal(humanizeIdentifier(questionId));
    }

    @Nullable
    private static String firstTranslated(@Nullable Predicate<String> hasTranslation, String... candidates) {
        if (hasTranslation == null) {
            return null;
        }
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank() && hasTranslation.test(candidate)) {
                return candidate;
            }
        }
        return null;
    }
}
