package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.client.attention.ClientAttentionState;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceState;
import dev.otectus.mcaconversations.client.dialogue.cinematic.crime.CrimeCinematicBridge;
import dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.AttentionSnapshotS2C;
import dev.otectus.mcaconversations.network.ChoiceClearS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicMenuModelTest {

    @AfterEach
    void cleanup() {
        ClientAttentionState.clear();
    }

    @Test
    void emptyOptionalCategoriesAreOmittedAndFreshAttentionGetsNewBadge() {
        UUID villagerId = UUID.randomUUID();
        ClientAttentionState.snapshot(new AttentionSnapshotS2C(
                1L, 1L,
                List.of(new AttentionEntry(villagerId, 42, 99L, "quest", 2,
                        "gui.mcaconversations.signal.quest", 1, 999999L, true))));

        ClientChoiceState.ClientChoiceOffer offer = new ClientChoiceState.ClientChoiceOffer(
                5L, villagerId, "conversations",
                List.of("attention", "joke", "rumors"),
                ConversationSession.Frontend.GUI, 0L);

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId,
                Component.literal("Mai"),
                "main",
                "conversations",
                List.of(),
                offer,
                null,
                Set.of(),
                "",
                "",
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null,
                false,
                true,
                null));

        assertNull(snap.breadcrumb());
        assertFalse(snap.hasBackInDialogue());
        List<String> categoryIds = snap.categories().stream().map(CinematicMenuModel.CategoryEntry::id).toList();
        assertTrue(categoryIds.contains(CinematicMenuModel.CAT_CONVERSATIONS));
        assertTrue(categoryIds.contains(CinematicMenuModel.CAT_RELATIONSHIPS));
        assertFalse(categoryIds.contains(CinematicMenuModel.CAT_WORK),
                "empty optional work category must be hidden");
        assertFalse(categoryIds.contains(CinematicMenuModel.CAT_QUESTS),
                "empty optional quests category must be hidden without MCA: Quests");

        assertTrue(snap.categories().stream()
                .filter(c -> c.id().equals(CinematicMenuModel.CAT_CONVERSATIONS))
                .findFirst().orElseThrow().hasNewBadge());

        List<CinematicMenuModel.OptionEntry> convOpts = snap.optionsFor(CinematicMenuModel.CAT_CONVERSATIONS);
        assertEquals(3, convOpts.size());
        assertEquals(CinematicMenuModel.OptionState.NEWLY_UNLOCKED, convOpts.get(0).state());
        assertEquals(1, convOpts.get(0).shortcutNumber());
        assertEquals(3, convOpts.get(2).shortcutNumber());
    }

    @Test
    void branchBackDetectionWorkActiveBadgeAndLapseActionBehaveCorrectly() {
        UUID villagerId = UUID.randomUUID();
        ClientChoiceState.ClientChoiceOffer branchOffer = new ClientChoiceState.ClientChoiceOffer(
                7L, villagerId, "conversations.cat.personal",
                List.of("dreams", "back"),
                ConversationSession.Frontend.GUI, 0L);

        List<McaClientScreenBridge.McaButtonSpec> mainBtns = List.of(
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.talk", true, false, true),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.work", true, false, false),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.trade", false, false, true));
        List<McaClientScreenBridge.McaButtonSpec> workBtns = List.of(
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.fishing", true, false, true),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.harvesting", true, false, true));

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId,
                Component.literal("Alden"),
                "main",
                "conversations.cat.personal",
                List.of(),
                branchOffer,
                null,
                Set.of(),
                "fish",
                "",
                mainBtns,
                List.of(),
                workBtns,
                List.of(),
                null,
                null,
                null,
                false,
                false,
                null));

        assertNotNull(snap.breadcrumb());
        assertTrue(snap.hasBackInDialogue());
        assertEquals(1, snap.backDialogueIndex());

        List<CinematicMenuModel.OptionEntry> actions = snap.optionsFor(CinematicMenuModel.CAT_ACTIONS);
        assertEquals(1, actions.size(), "talk/work wrapper buttons must not clutter Actions");
        assertEquals(CinematicMenuModel.OptionState.DISABLED, actions.get(0).state());

        List<CinematicMenuModel.OptionEntry> workOpts = snap.optionsFor(CinematicMenuModel.CAT_WORK);
        assertEquals(2, workOpts.size());
        assertEquals(CinematicMenuModel.OptionState.ACTIVE, workOpts.get(0).state());
        assertFalse(workOpts.get(0).enabled());
        assertEquals(CinematicMenuModel.OptionState.AVAILABLE, workOpts.get(1).state());

        ClientChoiceState.Lapse lapse = new ClientChoiceState.Lapse(
                9L, villagerId, ChoiceClearS2C.Reason.EXPIRED, true, ConversationSession.Frontend.GUI);
        CinematicMenuModel.Snapshot lapseSnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Alden"), "main", "", List.of(), null, lapse,
                Set.of(), "", "", List.of(), List.of(), List.of(), List.of(),
                null, null, null, false, false, null));
        List<CinematicMenuModel.OptionEntry> lapseOpts = lapseSnap.optionsFor(CinematicMenuModel.CAT_CONVERSATIONS);
        assertEquals(1, lapseOpts.size());
        assertEquals(CinematicMenuModel.ActionKind.LAPSE_RETURN, lapseOpts.get(0).actionKind());
    }

    @Test
    void stripLeadingSpeakerPrefixRemovesRedundantPrefixSafely() {
        Component speaker = Component.literal("Mai");
        FormattedText prefixed = Component.literal("Mai: How goes your day?");
        assertEquals("How goes your day?",
                CinematicDialogueGui.stripLeadingSpeakerPrefix(prefixed, speaker, false).getString());

        FormattedText silentLine = Component.literal("Mai: quiet thought");
        assertEquals("Mai: quiet thought",
                CinematicDialogueGui.stripLeadingSpeakerPrefix(silentLine, speaker, true).getString());

        FormattedText unrelatedColon = Component.literal("Noon: the bell already rang.");
        assertEquals("Noon: the bell already rang.",
                CinematicDialogueGui.stripLeadingSpeakerPrefix(unrelatedColon, speaker, false).getString());
    }

    @Test
    void liveQuestSnapshotPopulatesRowsBadgesTooltipsAndSuppressesDuplicateOpener() throws Exception {
        UUID villagerId = UUID.randomUUID();
        AtomicBoolean questClicked = new AtomicBoolean(false);
        EcosystemWidgetHarvester harvester = harvesterWith(Map.of(
                "gui.button.mcaquests.quests",
                new EcosystemWidgetHarvester.HarvestedWidget(
                        "gui.button.mcaquests.quests",
                        EcosystemWidgetHarvester.CAT_QUESTS,
                        Component.translatable("gui.button.mcaquests.quests"),
                        CinematicTextures.Icon.QUESTS,
                        true,
                        null)));

        QuestCinematicBridge.Row readyRow = new QuestCinematicBridge.Row(
                "quest_ready",
                ResourceLocation.tryBuild("mcaquests", "deliver_bread"),
                Component.literal("Warm Loaves for the Watch"),
                Optional.of(Component.literal("Village Larder")),
                Optional.of(Component.literal("Bring fresh loaves before dusk.")),
                List.of(Component.literal("Deliver 4 Bread (4/4)")),
                Optional.empty(),
                "easy",
                true,
                true,
                false,
                "READY",
                0,
                () -> questClicked.set(true));

        QuestCinematicBridge.Row activeRow = new QuestCinematicBridge.Row(
                "quest_active",
                ResourceLocation.tryBuild("mcaquests", "patrol_east"),
                Component.literal("East Gate Patrol"),
                Optional.empty(),
                Optional.of(Component.literal("Check the fence line.")),
                List.of(Component.literal("Inspect East Gate (0/1)")),
                Optional.empty(),
                "medium",
                true,
                false,
                true,
                "IN_PROGRESS",
                1,
                () -> {});

        QuestCinematicBridge.Snapshot readySnap = new QuestCinematicBridge.Snapshot(
                villagerId, 1L, QuestCinematicBridge.State.READY, List.of(readyRow, activeRow));

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Bram"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), null,
                harvester, null, null, false, false,
                readySnap, true, true, null, false, null));

        List<CinematicMenuModel.OptionEntry> questOpts = snap.optionsFor(CinematicMenuModel.CAT_QUESTS);
        assertEquals(2, questOpts.size(), "duplicate harvested Quests launcher must be suppressed when bridge provides live quests");
        assertEquals(CinematicMenuModel.OptionState.NEWLY_UNLOCKED, questOpts.get(0).state());
        assertEquals(CinematicMenuModel.BadgeKind.READY_GOLD, questOpts.get(0).badgeKind());
        assertEquals(1, questOpts.get(0).shortcutNumber());
        assertTrue(questOpts.get(0).enabled());
        assertTrue(questOpts.get(0).tooltipLines().stream().anyMatch(c -> c.getString().contains("Deliver 4 Bread")));
        questOpts.get(0).customAction().run();
        assertTrue(questClicked.get());

        assertEquals(CinematicMenuModel.OptionState.AVAILABLE, questOpts.get(1).state());
        assertEquals(CinematicMenuModel.BadgeKind.ACTIVE_GOLD, questOpts.get(1).badgeKind());
        assertEquals(2, questOpts.get(1).shortcutNumber());
        assertTrue(questOpts.get(1).enabled());

        CinematicMenuModel.Snapshot loadingSnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Bram"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false,
                new QuestCinematicBridge.Snapshot(villagerId, 2L, QuestCinematicBridge.State.LOADING, List.of()),
                true, false, null, false, null));
        List<CinematicMenuModel.OptionEntry> loadingOpts = loadingSnap.optionsFor(CinematicMenuModel.CAT_QUESTS);
        assertEquals(1, loadingOpts.size());
        assertTrue(loadingOpts.get(0).informational());

        CinematicMenuModel.Snapshot emptySnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Bram"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false,
                new QuestCinematicBridge.Snapshot(villagerId, 3L, QuestCinematicBridge.State.EMPTY, List.of()),
                true, false, null, false, null));
        List<CinematicMenuModel.OptionEntry> emptyOpts = emptySnap.optionsFor(CinematicMenuModel.CAT_QUESTS);
        assertEquals(1, emptyOpts.size());
        assertTrue(emptyOpts.get(0).informational());
    }

    @Test
    void liveCrimeSnapshotPopulatesLegalityBadgesCallbacksAndSuppressesDuplicateOpener() throws Exception {
        UUID villagerId = UUID.randomUUID();
        AtomicBoolean crimeClicked = new AtomicBoolean(false);
        EcosystemWidgetHarvester harvester = harvesterWith(Map.of(
                "gui.mcacrime.crime.button",
                new EcosystemWidgetHarvester.HarvestedWidget(
                        "gui.mcacrime.crime.button",
                        EcosystemWidgetHarvester.CAT_CRIME,
                        Component.translatable("gui.mcacrime.crime.button"),
                        CinematicTextures.Icon.CRIME,
                        true,
                        null)));

        CrimeCinematicBridge.Row lawfulRow = new CrimeCinematicBridge.Row(
                ResourceLocation.tryBuild("mcacrime", "report_crime"),
                Component.literal("Report Incident"),
                Optional.of(Component.literal("Notify village watch.")),
                "REPORT", "LAWFUL", "", 0x56C271, List.of(), false, true, Optional.empty(), 0,
                () -> crimeClicked.set(true));

        CrimeCinematicBridge.Row contextualRow = new CrimeCinematicBridge.Row(
                ResourceLocation.tryBuild("mcacrime", "frisk"),
                Component.literal("Frisk"),
                Optional.empty(),
                "INVESTIGATE", "CONTEXTUAL", "", 0xE0AA48, List.of("req.watch"), false, true, Optional.empty(), 1,
                () -> {});

        CrimeCinematicBridge.Row disabledCriminalRow = new CrimeCinematicBridge.Row(
                ResourceLocation.tryBuild("mcacrime", "mug"),
                Component.literal("Pickpocket"),
                Optional.empty(),
                "COERCE", "CRIMINAL", "", 0xE25D67, List.of("req.stealth"), true, false,
                Optional.of(Component.literal("Must crouch nearby")), 2,
                () -> {});

        CrimeCinematicBridge.Snapshot crimeSnap = new CrimeCinematicBridge.Snapshot(
                villagerId, 1L, CrimeCinematicBridge.State.READY,
                List.of(lawfulRow, contextualRow, disabledCriminalRow));

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Nolan"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), null,
                harvester, null, null, false, false,
                null, false, false, crimeSnap, true, null));

        List<CinematicMenuModel.OptionEntry> crimeOpts = snap.optionsFor(CinematicMenuModel.CAT_CRIME);
        assertEquals(3, crimeOpts.size(), "duplicate harvested Crime launcher must be suppressed when bridge provides live rows");
        assertEquals(CinematicMenuModel.BadgeKind.LAW_TEAL, crimeOpts.get(0).badgeKind());
        assertEquals(1, crimeOpts.get(0).shortcutNumber());
        crimeOpts.get(0).customAction().run();
        assertTrue(crimeClicked.get());

        assertEquals(CinematicMenuModel.BadgeKind.CONTEXT_AMBER, crimeOpts.get(1).badgeKind());
        assertEquals(2, crimeOpts.get(1).shortcutNumber());

        assertEquals(CinematicMenuModel.OptionState.DISABLED, crimeOpts.get(2).state());
        assertEquals(CinematicMenuModel.BadgeKind.CRIME_CRIMSON, crimeOpts.get(2).badgeKind());
        assertEquals(0, crimeOpts.get(2).shortcutNumber(), "disabled crime actions must not consume number shortcuts");
        assertEquals("Must crouch nearby", crimeOpts.get(2).disabledReason().getString());

        CinematicMenuModel.Snapshot loadingSnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Nolan"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false,
                null, false, false,
                new CrimeCinematicBridge.Snapshot(villagerId, 2L, CrimeCinematicBridge.State.LOADING, List.of()),
                true, null));
        assertTrue(loadingSnap.optionsFor(CinematicMenuModel.CAT_CRIME).get(0).informational());

        CinematicMenuModel.Snapshot emptySnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Nolan"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, false, false,
                null, false, false,
                new CrimeCinematicBridge.Snapshot(villagerId, 3L, CrimeCinematicBridge.State.EMPTY, List.of()),
                true, null));
        assertTrue(emptySnap.optionsFor(CinematicMenuModel.CAT_CRIME).get(0).informational());
    }

    @Test
    void professionsSubLayoutIncludesBackButtonAndProfessionOptions() {
        UUID villagerId = UUID.randomUUID();
        AtomicBoolean backCalled = new AtomicBoolean(false);
        List<McaClientScreenBridge.McaButtonSpec> profBtns = List.of(
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.backarrow", true, false, true),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.professions.guard", true, false, true),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.professions.archer", true, false, true));

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Kael"), "professions", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), profBtns, () -> backCalled.set(true),
                null, null, null, false, false, null, false, false, null, false, null));

        List<CinematicMenuModel.OptionEntry> actions = snap.optionsFor(CinematicMenuModel.CAT_ACTIONS);
        assertEquals(3, actions.size());
        assertEquals("professions:back", actions.get(0).id());
        assertEquals(CinematicMenuModel.ActionKind.CUSTOM_CALLBACK, actions.get(0).actionKind());
        actions.get(0).customAction().run();
        assertTrue(backCalled.get());
        assertEquals("gui.professions.guard", actions.get(1).mcaButtonId());
        assertEquals("gui.professions.archer", actions.get(2).mcaButtonId());
    }

    @Test
    void customSubLayoutIncludesBackButtonAndSubLayoutOptions() {
        UUID villagerId = UUID.randomUUID();
        AtomicBoolean backCalled = new AtomicBoolean(false);
        List<McaClientScreenBridge.McaButtonSpec> subBtns = List.of(
                new McaClientScreenBridge.McaButtonSpec(new Object(), "gui.button.backarrow", true, false, true),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "townstead.dialogue.persona", true, false, true),
                new McaClientScreenBridge.McaButtonSpec(new Object(), "townstead.dialogue.shift", true, false, true));

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                villagerId, Component.literal("Kael"), "townstead_more", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), subBtns, () -> backCalled.set(true),
                null, null, null, false, false, null, false, false, null, false, null));

        List<CinematicMenuModel.OptionEntry> actions = snap.optionsFor(CinematicMenuModel.CAT_ACTIONS);
        assertEquals(3, actions.size());
        assertEquals("townstead_more:back", actions.get(0).id());
        assertEquals(CinematicMenuModel.ActionKind.CUSTOM_CALLBACK, actions.get(0).actionKind());
        actions.get(0).customAction().run();
        assertTrue(backCalled.get());
        assertEquals("townstead.dialogue.persona", actions.get(1).mcaButtonId());
        assertEquals("townstead.dialogue.shift", actions.get(2).mcaButtonId());
    }

    @SuppressWarnings("unchecked")
    private static EcosystemWidgetHarvester harvesterWith(Map<String, EcosystemWidgetHarvester.HarvestedWidget> entries)
            throws Exception {
        EcosystemWidgetHarvester harvester = new EcosystemWidgetHarvester();
        Field f = EcosystemWidgetHarvester.class.getDeclaredField("snapshot");
        f.setAccessible(true);
        Map<String, EcosystemWidgetHarvester.HarvestedWidget> map =
                (Map<String, EcosystemWidgetHarvester.HarvestedWidget>) f.get(harvester);
        map.putAll(entries);
        return harvester;
    }

    /** MCA's chore names are stems; its buttons are gerunds. Every one of them has to line up. */
    @Test
    void everyChoreMarksItsOwnButtonAndNoOther() {
        java.util.Map<String, String> buttonByChore = java.util.Map.of(
                "harvest", "gui.button.harvesting",
                "chop", "gui.button.chopping",
                "hunt", "gui.button.hunting",
                "fish", "gui.button.fishing",
                "prospect", "gui.button.prospecting");
        buttonByChore.forEach((chore, own) -> buttonByChore.values().forEach(button ->
                assertEquals(own.equals(button), CinematicMenuModel.isChoreButtonFor(button, chore),
                        chore + " against " + button)));
        assertFalse(CinematicMenuModel.isChoreButtonFor("gui.button.stopworking", "none"));
        assertFalse(CinematicMenuModel.isChoreButtonFor("gui.button.harvesting", "none"));
        assertFalse(CinematicMenuModel.isChoreButtonFor("gui.button.harvesting", ""));
        assertFalse(CinematicMenuModel.isChoreButtonFor(null, "harvest"));
    }

    @Test
    void activeActivityScopesToHostShowsProgressAndStopAndResolvesAdapterTitle() {
        dev.otectus.mcaconversations.social.heartstead.HeartsteadActivityAdapters.register();
        UUID hostVillager = UUID.randomUUID();
        UUID otherVillager = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        var hud = new dev.otectus.mcaconversations.network.SocialActivityHudS2CPacket(
                sessionId,
                "mcaconversations:heartstead_dine_out",
                "active|" + hostVillager,
                1,
                3);

        CinematicMenuModel.Snapshot otherSnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                otherVillager, Component.literal("Bram"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), null, null, hud, false, false, null));
        assertTrue(otherSnap.optionsFor(CinematicMenuModel.CAT_ACTIVITIES).isEmpty(),
                "another villager's Cinematic menu must not list the active session's choices");

        CinematicMenuModel.Snapshot hostSnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                hostVillager, Component.literal("Ada"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), null, null, hud, false, false, null));
        List<CinematicMenuModel.OptionEntry> opts = hostSnap.optionsFor(CinematicMenuModel.CAT_ACTIVITIES);
        assertFalse(opts.isEmpty());
        CinematicMenuModel.OptionEntry current = opts.get(0);
        assertEquals("act:current", current.id());
        assertTrue(current.badgeText().endsWith(" 2/3"), "expected step progress in badge, got: " + current.badgeText());
        if (current.label().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
            assertEquals("activity.mcaconversations.heartstead.dine_out", tc.getKey());
        }
        assertTrue(opts.stream().anyMatch(o -> "act:stop:1".equals(o.id()) && hud.sessionId().equals(o.invitationId())),
                "active Cinematic activity must include a Stop option");

        // MobCompat proxy entity UUID + canonical body UUID matching for invitations and sessions
        UUID proxyId = UUID.randomUUID();
        UUID inviteId = UUID.randomUUID();
        var sync = new dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket(
                0, 0, 0, 0, 0, 0, 5L,
                List.of(),
                List.of(new dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket.InviteEntry(
                        inviteId, hostVillager, "dinner", "accepted", "Oakhold", 1L, 5L, false, "")),
                List.of());
        CinematicMenuModel.Snapshot proxySnap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                proxyId, hostVillager, Component.literal("Ada"), "main", "", List.of(), null, null, Set.of(),
                "", "", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null,
                null, sync, null, false, false, null, false, false, null, false, null,
                dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState.IDLE));
        assertTrue(proxySnap.optionsFor(CinematicMenuModel.CAT_ACTIVITIES).stream()
                .anyMatch(o -> ("act:invite:begin:" + inviteId).equals(o.id())),
                "MobCompat canonical speaker UUID must match accepted invitation issuer");
    }
}
