package dev.otectus.mcaconversations.client.dialogue.cinematic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicLabelResolverTest {

    @Test
    void resolveChoreMapsCookAndMcaChoresAndHumanizesUnknownValues() {
        Set<String> present = Set.of(
                "gui.mcaconversations.cinematic.info.career.cook",
                "gui.label.harvesting",
                "gui.label.chopping",
                "gui.label.hunting",
                "gui.label.fishing",
                "gui.label.prospecting"
        );

        assertTranslatableKey("gui.mcaconversations.cinematic.info.career.cook",
                CinematicLabelResolver.resolveChore("cooking", present::contains));
        assertTranslatableKey("gui.label.harvesting",
                CinematicLabelResolver.resolveChore("HARVEST", present::contains));
        assertTranslatableKey("gui.label.chopping",
                CinematicLabelResolver.resolveChore("chop", present::contains));
        assertTranslatableKey("gui.label.hunting",
                CinematicLabelResolver.resolveChore("hunt", present::contains));
        assertTranslatableKey("gui.label.fishing",
                CinematicLabelResolver.resolveChore("fish", present::contains));
        assertTranslatableKey("gui.label.prospecting",
                CinematicLabelResolver.resolveChore("prospect", present::contains));

        assertLiteralText("Cooking", CinematicLabelResolver.resolveChore("cooking", k -> false));
        assertLiteralText("", CinematicLabelResolver.resolveChore("none", present::contains));
    }

    @Test
    void resolveMoveStateMapsKnownKeysAndHumanizesFallbacks() {
        Set<String> present = Set.of("gui.button.move", "gui.button.stay", "gui.button.follow");

        assertTranslatableKey("gui.button.move",
                CinematicLabelResolver.resolveMoveState("move", present::contains));
        assertTranslatableKey("gui.button.stay",
                CinematicLabelResolver.resolveMoveState("STAY", present::contains));
        assertTranslatableKey("gui.button.follow",
                CinematicLabelResolver.resolveMoveState("follow", present::contains));
        assertLiteralText("Patrol Route",
                CinematicLabelResolver.resolveMoveState("patrol_route", present::contains));
    }

    @Test
    void resolveKeyOrHumanizeNeverLeaksDottedOrSnakeCaseIds() {
        Set<String> present = Set.of("townstead.farm.blocked.no_field_post");

        assertTranslatableKey("townstead.farm.blocked.no_field_post",
                CinematicLabelResolver.resolveKeyOrHumanize("townstead.farm.blocked.no_field_post", present::contains));

        assertLiteralText("No Rod",
                CinematicLabelResolver.resolveKeyOrHumanize("townstead.fisherman.blocked.no_rod", present::contains));
        assertLiteralText("No Worksite",
                CinematicLabelResolver.resolveKeyOrHumanize("no_worksite", present::contains));
        assertLiteralText("Well Regarded",
                CinematicLabelResolver.resolveKeyOrHumanize("well_regarded", present::contains));
        assertLiteralText("Local History",
                CinematicLabelResolver.resolveKeyOrHumanize("local_history", present::contains));
        assertLiteralText("Master Craft",
                CinematicLabelResolver.resolveKeyOrHumanize("master_craft", present::contains));
        assertLiteralText("Cooking",
                CinematicLabelResolver.resolveKeyOrHumanize("chore.cooking", present::contains));
        assertLiteralText("Master baker of the south ward",
                CinematicLabelResolver.resolveKeyOrHumanize("Master baker of the south ward", present::contains));
    }

    @Test
    void resolveComponentOrHumanizePreservesTranslatedAndHumanizesUntranslatedWithStyle() {
        Set<String> present = Set.of("gui.mcaconversations.cinematic.info.health");

        Component translated = Component.translatable("gui.mcaconversations.cinematic.info.health");
        assertTranslatableKey("gui.mcaconversations.cinematic.info.health",
                CinematicLabelResolver.resolveComponentOrHumanize(translated, present::contains));

        MutableComponent untranslated = Component.translatable("chore.cooking")
                .withStyle(ChatFormatting.GOLD)
                .append(Component.literal(" "))
                .append(Component.translatable("townstead.fisherman.blocked.no_rod"));
        Component fixed = CinematicLabelResolver.resolveComponentOrHumanize(untranslated, present::contains);
        assertEquals(ChatFormatting.GOLD.getColor(), fixed.getStyle().getColor().getValue());
        assertEquals(2, fixed.getSiblings().size());
        assertFalse(fixed.getContents() instanceof TranslatableContents);
        assertTrue(fixed.getString().contains("Cooking"));
        assertTrue(fixed.getString().contains("No Rod"));
    }

    @Test
    void resolveBreadcrumbTopicHandlesCategoriesScenesAndUnknownIds() {
        Set<String> present = Set.of("dialogue.conversations.chitchat");

        assertTranslatableKey("dialogue.conversations.chitchat",
                CinematicLabelResolver.resolveBreadcrumbTopic("conversations.cat.chitchat", present::contains));
        assertTranslatableKey("gui.mcaconversations.cinematic.breadcrumb_back",
                CinematicLabelResolver.resolveBreadcrumbTopic("conversations.scene.custom", present::contains));
        assertTranslatableKey("gui.mcaconversations.cinematic.breadcrumb_back",
                CinematicLabelResolver.resolveBreadcrumbTopic("conversations.arc.bond", present::contains));
        assertLiteralText("Illager Ways",
                CinematicLabelResolver.resolveBreadcrumbTopic("conversations.mobcompat.illager_ways", present::contains));
    }

    private static void assertTranslatableKey(String expectedKey, Component comp) {
        TranslatableContents tc = assertInstanceOf(TranslatableContents.class, comp.getContents());
        assertEquals(expectedKey, tc.getKey());
    }

    private static void assertLiteralText(String expectedText, Component comp) {
        assertFalse(comp.getContents() instanceof TranslatableContents);
        assertEquals(expectedText, comp.getString());
    }
}
