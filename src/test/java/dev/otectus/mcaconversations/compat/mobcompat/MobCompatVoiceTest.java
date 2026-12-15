package dev.otectus.mcaconversations.compat.mobcompat;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MobCompatVoiceTest {

    private static final MobCompatProfile GOBLIN_DRUNK = new MobCompatProfile(
            MobCompatSpecies.GOBLIN, MobCompatSubRole.GOBLIN_DRUNK,
            "mcamobcompat:goblins_tyranny", "goblins_tyranny:drunk_gobs",
            "friendly", "active", false, false, false);

    private static final MobCompatProfile DWARF_SMITH = new MobCompatProfile(
            MobCompatSpecies.DWARF, MobCompatSubRole.DWARF_BLACKSMITH,
            "mcamobcompat:dwarfs_tyranny", "dwarfs_tyranny:dwarf_blacksmith",
            "friendly", "active", false, false, false);

    @Test
    void subRoleOverrideWinsOverSpeciesWhichWinsOverBase() {
        Set<String> lang = Set.of(
                "dialogue.chatmode.mobcompat.role.goblin_drunk.hail.stranger",
                "dialogue.chatmode.mobcompat.goblin.hail.stranger",
                "dialogue.chatmode.mobcompat.goblin.clarify");

        assertEquals("chatmode.mobcompat.role.goblin_drunk.hail.stranger",
                MobCompatVoice.remapPhrase("chatmode.hail.stranger", GOBLIN_DRUNK, lang::contains));
        assertEquals("chatmode.mobcompat.goblin.clarify",
                MobCompatVoice.remapPhrase("chatmode.clarify", GOBLIN_DRUNK, lang::contains));
    }

    @Test
    void mapsFinerRelationshipBandsToSpeciesSiblingPools() {
        Set<String> lang = Set.of(
                "dialogue.chatmode.mobcompat.dwarf.hail.stranger",
                "dialogue.chatmode.mobcompat.dwarf.hail.acquaintance",
                "dialogue.chatmode.mobcompat.dwarf.hail.friend");

        assertEquals("chatmode.mobcompat.dwarf.hail.stranger",
                MobCompatVoice.remapPhrase("chatmode.hail.recognized", DWARF_SMITH, lang::contains));
        assertEquals("chatmode.mobcompat.dwarf.hail.stranger",
                MobCompatVoice.remapPhrase("chatmode.hail.respected_stranger", DWARF_SMITH, lang::contains));
        assertEquals("chatmode.mobcompat.dwarf.hail.friend",
                MobCompatVoice.remapPhrase("chatmode.hail.confidant", DWARF_SMITH, lang::contains));
        assertEquals("chatmode.mobcompat.dwarf.hail.acquaintance",
                MobCompatVoice.remapPhrase("chatmode.hail", DWARF_SMITH, lang::contains));
    }

    @Test
    void leavesBabbleToddlersFamilyAndUnauthoredKeysUntouched() {
        Set<String> lang = Set.of("dialogue.chatmode.mobcompat.dwarf.hail.stranger");

        assertEquals("chatmode.babble",
                MobCompatVoice.remapPhrase("chatmode.babble", DWARF_SMITH, lang::contains));
        assertEquals("chatmode.hail.stranger.toddler",
                MobCompatVoice.remapPhrase("chatmode.hail.stranger.toddler", DWARF_SMITH, lang::contains));
        assertEquals("chatmode.hail.family.spouse",
                MobCompatVoice.remapPhrase("chatmode.hail.family.spouse", DWARF_SMITH, lang::contains));
        assertEquals("conversations.day.good",
                MobCompatVoice.remapPhrase("conversations.day.good", DWARF_SMITH, lang::contains));
    }
}
