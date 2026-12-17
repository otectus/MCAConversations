package dev.otectus.mcaconversations.client.heartstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.heartstead.HeartsteadTextDecoder;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-reflection client character snapshot combining Heartstead's synced {@code Sheet},
 * {@code ClientState}, {@code MisionesClient}, and {@code RpgClient} state for CINEMATIC UI tabs.
 */
public final class HeartsteadClientInfoBridge {

    public record SkillSummary(String label, int level, int xp) {
    }

    public record HeartsteadCharacterSnapshot(
            boolean modPresent,
            String emotion,
            String face,
            String activeActivity,
            String thoughtItem,
            String lastMemory,
            List<String> likes,
            List<String> dislikes,
            List<String> relationships,
            List<SkillSummary> topSkills,
            @Nullable Integer questMark,
            boolean combatant,
            int rpgLevel,
            String rpgRole,
            String rpgOrder) {

        public static final HeartsteadCharacterSnapshot EMPTY = new HeartsteadCharacterSnapshot(
                false, "", "", "", "", "",
                List.of(), List.of(), List.of(), List.of(),
                null, false, 0, "", "");

        public boolean anyShown() {
            return modPresent && (!emotion.isEmpty()
                    || !activeActivity.isEmpty()
                    || !thoughtItem.isEmpty()
                    || !lastMemory.isEmpty()
                    || !likes.isEmpty()
                    || !topSkills.isEmpty()
                    || questMark != null
                    || combatant);
        }
    }

    private static volatile Object[] skillEnumValues;
    private static volatile Field skillLabelField;

    private HeartsteadClientInfoBridge() {
    }

    public static HeartsteadCharacterSnapshot snapshot(@Nullable Entity entity, boolean isMcaVillager) {
        if (!McaConversationsConfig.heartsteadEnabled() || !HeartsteadClientBridge.isLoaded()
                || entity == null || !isMcaVillager) {
            return HeartsteadCharacterSnapshot.EMPTY;
        }
        int entityId = entity.getId();
        long gameTime = Minecraft.getInstance().level != null
                ? Minecraft.getInstance().level.getGameTime() : 0L;

        HeartsteadClientBridge.ClientStateData state = HeartsteadClientBridge.clientState(entityId, gameTime);
        HeartsteadClientBridge.SheetData sheet = HeartsteadClientBridge.sheetInfo(entityId);

        String activity = "";
        String memory = "";
        List<String> likes = new ArrayList<>();
        List<String> dislikes = new ArrayList<>();
        List<String> relations = new ArrayList<>();

        for (String rawLine : sheet.lines()) {
            String decoded = HeartsteadClientBridge.decode(rawLine);
            if (decoded.isEmpty()) {
                continue;
            }
            String[] parts = decoded.split("\\|", 3);
            if (parts.length < 2) {
                continue;
            }
            String val = HeartsteadTextDecoder.decodePureJava(parts[1]);
            switch (parts[0]) {
                case "A" -> activity = val;
                case "M" -> memory = val;
                case "L" -> likes.add(val);
                case "H" -> dislikes.add(val);
                case "R" -> relations.add(val);
                default -> {
                }
            }
        }

        List<SkillSummary> skills = extractTopSkills(sheet.xp());
        Integer questMark = HeartsteadClientBridge.questMark(entityId);
        boolean combatant = HeartsteadClientBridge.isCombatant(entity);
        HeartsteadClientBridge.RpgMarkData mark = HeartsteadClientBridge.rpgMark(entity);
        int rpgLevel = mark != null ? mark.level() : 0;
        String rpgRole = mark != null ? mark.role() : "";
        String rpgOrder = mark != null ? mark.order() : "";

        return new HeartsteadCharacterSnapshot(
                true,
                state.emotion(),
                state.face(),
                activity,
                state.thoughtItem(),
                memory,
                List.copyOf(likes),
                List.copyOf(dislikes),
                List.copyOf(relations),
                List.copyOf(skills),
                questMark,
                combatant,
                rpgLevel,
                rpgRole,
                rpgOrder);
    }

    private static List<SkillSummary> extractTopSkills(int[] xp) {
        if (xp == null || xp.length == 0) {
            return List.of();
        }
        ensureSkillLabels();
        Object[] enums = skillEnumValues;
        List<SkillSummary> out = new ArrayList<>();
        int count = enums != null ? Math.min(enums.length, xp.length) : xp.length;
        for (int i = 0; i < count; i++) {
            int rawXp = xp[i];
            if (rawXp <= 0) {
                continue;
            }
            String label = skillLabel(i, enums);
            int level = Math.max(1, Math.min(10, 1 + rawXp / 100));
            out.add(new SkillSummary(label, level, rawXp));
        }
        out.sort(Comparator.comparingInt(SkillSummary::xp).reversed());
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    private static void ensureSkillLabels() {
        if (skillEnumValues != null) {
            return;
        }
        try {
            Class<?> cls = Class.forName("com.delirium.pueblovivo.social.Skills$Skill", false,
                    HeartsteadClientInfoBridge.class.getClassLoader());
            skillEnumValues = cls.getEnumConstants();
            skillLabelField = cls.getField("label");
        } catch (Throwable ignored) {
            skillEnumValues = new Object[0];
        }
    }

    private static String skillLabel(int idx, @Nullable Object[] enums) {
        if (enums != null && idx < enums.length) {
            try {
                if (skillLabelField != null && skillLabelField.get(enums[idx]) instanceof String s) {
                    return HeartsteadClientBridge.decode(s);
                }
            } catch (Throwable ignored) {
            }
            return enums[idx].toString();
        }
        return "Skill " + (idx + 1);
    }
}
