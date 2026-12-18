package dev.otectus.mcaconversations.compat.supernatural;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialoguePack;
import dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcDialogueService;
import dev.otectus.mcaconversations.compat.supernatural.native_dialogue.NativeNpcMemorySavedData;
import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;
import dev.otectus.mcaconversations.support.TestPaths;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeNpcDialogueServiceTest {

    private static NativeNpcDialoguePack loadPack(String name) throws Exception {
        String raw = Files.readString(TestPaths.of(
                "src/main/resources/data/mcaconversations/supernatural_dialogues/" + name + ".json"));
        return NativeNpcDialoguePack.fromJson(JsonParser.parseString(raw).getAsJsonObject());
    }

    @Test
    void enforcesSingleExecutionForgedChoicesCooldownBackAndMidSessionInvalidation() throws Exception {
        NativeNpcDialoguePack hunterPack = loadPack("hunter");
        NativeNpcMemorySavedData memStore = NativeNpcMemorySavedData.createStandalone();
        Map<UUID, NativeNpcDialogueService.ActiveSession> map = new ConcurrentHashMap<>();

        UUID player1 = UUID.randomUUID();
        UUID player2 = UUID.randomUUID();
        UUID npcId = UUID.randomUUID();
        UUID sid1 = UUID.randomUUID();
        UUID sid2 = UUID.randomUUID();

        var session1 = new NativeNpcDialogueService.ActiveSession(
                sid1, player1, npcId, 10, Level.OVERWORLD,
                "hunter", hunterPack.roleBadgeKey(), "Hunter",
                "root", 1, Set.of("patrol_report", "lodge_duties", "close_watch"), false, 100L);
        var session2 = new NativeNpcDialogueService.ActiveSession(
                sid2, player2, npcId, 10, Level.OVERWORLD,
                "hunter", hunterPack.roleBadgeKey(), "Hunter",
                "root", 1, Set.of("patrol_report", "lodge_duties", "close_watch"), false, 100L);
        map.put(player1, session1);
        map.put(player2, session2);

        var eligibleRes = new SupernaturalIdentityResolver.Resolution(
                SupernaturalIdentityResolver.Kind.NATIVE_VAMPIRISM_HUNTER,
                true, true, "eligible_hunter", null,
                new VampirismSnapshot(true, "hunter", "hunter", "basic_hunter",
                        false, true, false, false, false,
                        "none", "none", 0, 0, false, "none", "none", false),
                WerewolvesSnapshot.ABSENT);

        // Forged choice is rejected without mutating revision or memory
        var forged = NativeNpcDialogueService.applySelectionPure(
                map, map.get(player1), 1, "forged_exploit", hunterPack, eligibleRes, memStore, 120L);
        assertEquals(NativeNpcDialogueService.SelectStatus.REJECTED_FORGED_CHOICE, forged.status());
        assertEquals(1, map.get(player1).revision());

        // Valid selection advances revision and writes memory once
        var ok = NativeNpcDialogueService.applySelectionPure(
                map, map.get(player1), 1, "patrol_report", hunterPack, eligibleRes, memStore, 120L);
        assertEquals(NativeNpcDialogueService.SelectStatus.ACCEPTED_NEXT_NODE, ok.status());
        assertNotNull(ok.updatedSession());
        assertEquals(2, ok.updatedSession().revision());
        assertEquals("patrol_followup", ok.updatedSession().nodeId());
        assertTrue(ok.updatedSession().hasBack());
        assertEquals(1, memStore.peek(npcId, player1).interactions());

        // Replaying duplicate packet with stale revision=1 fails strictly (single execution)
        var duplicate = NativeNpcDialogueService.applySelectionPure(
                map, map.get(player1), 1, "patrol_report", hunterPack, eligibleRes, memStore, 125L);
        assertEquals(NativeNpcDialogueService.SelectStatus.REJECTED_STALE_REVISION, duplicate.status());
        assertEquals(1, memStore.peek(npcId, player1).interactions());

        // Player 2 remains isolated on revision=1 at root and unaffected by Player 1's cooldown
        assertEquals(1, map.get(player2).revision());
        assertNull(memStore.peek(npcId, player2));

        // Back returns to root cleanly at revision=3
        var back = NativeNpcDialogueService.applySelectionPure(
                map, map.get(player1), 2, NativeNpcDialogueService.BACK_CHOICE_ID,
                hunterPack, eligibleRes, memStore, 130L);
        assertEquals(NativeNpcDialogueService.SelectStatus.ACCEPTED_NEXT_NODE, back.status());
        assertEquals("root", back.updatedSession().nodeId());
        assertEquals(3, back.updatedSession().revision());

        // Cooldown prevents re-selecting patrol_report immediately after returning to root
        var cooldownHit = NativeNpcDialogueService.applySelectionPure(
                map, map.get(player1), 3, "patrol_report", hunterPack, eligibleRes, memStore, 200L);
        assertEquals(NativeNpcDialogueService.SelectStatus.REJECTED_ON_COOLDOWN, cooldownHit.status());
        assertEquals(1, memStore.peek(npcId, player1).interactions());

        // Mid-session transformation/hostility invalidates session immediately
        var hostileNow = new SupernaturalIdentityResolver.Resolution(
                SupernaturalIdentityResolver.Kind.HOSTILE_OR_INELIGIBLE,
                false, false, "werewolf_transformed_or_hostile", null,
                VampirismSnapshot.ABSENT, WerewolvesSnapshot.ABSENT);
        var invalid = NativeNpcDialogueService.applySelectionPure(
                map, map.get(player1), 3, "lodge_duties", hunterPack, hostileNow, memStore, 210L);
        assertEquals(NativeNpcDialogueService.SelectStatus.REJECTED_INELIGIBLE, invalid.status());
        assertNull(map.get(player1));
    }

    @Test
    void allShippedNativePacksParseCleanly() throws Exception {
        for (String name : new String[]{"hunter", "vampire", "werewolf_human"}) {
            NativeNpcDialoguePack pack = loadPack(name);
            assertEquals(name, pack.npcType());
            assertTrue(pack.nodes().containsKey("root"), name + " missing root node");
        }
    }
}
