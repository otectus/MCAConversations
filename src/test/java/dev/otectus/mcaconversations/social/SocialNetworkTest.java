package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialNetworkTest {

    @Test
    void sparseGraphEnforcesHardDegreeCapsAndCleansUpDeadEndpoints() {
        SocialNetworkSavedData net = SocialNetworkSavedData.load(new CompoundTag());
        UUID center = UUID.randomUUID();
        List<UUID> others = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            UUID peer = UUID.randomUUID();
            others.add(peer);
            net.recordInteraction(center, peer, i == 0 ? "friend" : "neighbor",
                    0.05F + (i * 0.01F), 0.1F, 0.1F, 0.0F, 0.0F, 1L);
        }

        assertEquals(SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD, net.degreeOf(center));
        assertTrue(net.relationsOf(center).size() <= SocialBudgets.MAX_NPC_NETWORK_EDGES_HARD);

        net.markStaleDormant(100L, 30L);
        assertTrue(net.relationsOf(center).stream().allMatch(e -> e.dormant()));

        SocialNetworkSavedData reloaded = SocialNetworkSavedData.load(net.save(new CompoundTag()));
        assertEquals(net.totalEdgeCount(), reloaded.totalEdgeCount());

        reloaded.removeVillager(center);
        assertEquals(0, reloaded.totalEdgeCount());
        assertEquals(0, reloaded.degreeOf(others.get(39)));
    }
}
