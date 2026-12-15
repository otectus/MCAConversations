package dev.otectus.mcaconversations.social.network;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Staggered, chunk-safe autonomous NPC-to-NPC social pulse. Processes a small batch around loaded
 * players at fixed tick cadence without ever forcing chunk loads or simulating MCA marriage/childbirth.
 */
public final class NpcSocialPulse {

    public static final int PULSE_INTERVAL_TICKS = 200;
    private static final ResourceLocation SOURCE_NETWORK = ResourceLocation.tryBuild("mcaconversations", "network");

    private NpcSocialPulse() {
    }

    public static void tick(MinecraftServer server, long tickCount, long gameTime) {
        if (server == null || tickCount % PULSE_INTERVAL_TICKS != 0L) {
            return;
        }
        SocialBudgets.recordPulseBatch();
        long today = SocialClockGovernor.businessDay(server);
        SocialNetworkSavedData network = SocialNetworkSavedData.get(server);

        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            return;
        }
        ServerPlayer samplePlayer = players.get((int) (Math.floorMod(tickCount / PULSE_INTERVAL_TICKS, players.size())));
        ServerLevel level = samplePlayer.serverLevel();
        OptionalInt nearVillage = McaCompat.findNearestVillageId(level, samplePlayer.blockPosition(), 64);
        if (nearVillage.isEmpty()) {
            return;
        }
        int villageId = nearVillage.getAsInt();
        List<Entity> loadedResidents = McaCompat.loadedVillageResidents(level, villageId);
        if (loadedResidents.size() < 2) {
            return;
        }
        int budget = SocialBudgets.SOCIAL_PULSE_NPCS_PER_BATCH;
        List<Entity> eligible = new ArrayList<>();
        for (Entity e : loadedResidents) {
            if (e.isAlive() && !McaCompat.isBaby(e) && !McaCompat.isPanicking(e)) {
                eligible.add(e);
            }
            if (eligible.size() >= budget) {
                break;
            }
        }
        if (eligible.size() < 2) {
            return;
        }
        int startIdx = (int) Math.floorMod(tickCount, eligible.size());
        Entity first = eligible.get(startIdx);
        Entity second = eligible.get((startIdx + 1) % eligible.size());
        if (first.getUUID().equals(second.getUUID())) {
            return;
        }
        String profA = McaCompat.getProfessionId(first).orElse("");
        String profB = McaCompat.getProfessionId(second).orElse("");
        String role = !profA.isEmpty() && profA.equals(profB) && !profA.endsWith("none")
                ? "colleague" : "neighbor";

        boolean wasKnown = network.peek(first.getUUID(), second.getUUID()).isPresent();
        // Respect soft cap: only initiate brand-new edges when both residents remain below soft cap 12
        if (!wasKnown && (network.degreeOf(first.getUUID()) >= SocialBudgets.MAX_NPC_NETWORK_EDGES_SOFT
                || network.degreeOf(second.getUUID()) >= SocialBudgets.MAX_NPC_NETWORK_EDGES_SOFT)) {
            return;
        }

        NpcRelationEdge edge = network.recordInteraction(
                first.getUUID(), second.getUUID(), role,
                0.08F, 0.04F, 0.04F, 0.0F, 0.02F, today);
        if (edge != null && !wasKnown) {
            SocialEventBus.emit(
                    SocialEventType.INDIVIDUALS_INTRODUCED,
                    SOURCE_NETWORK,
                    Optional.of(first.getUUID()),
                    Optional.of(second.getUUID()),
                    Set.of(first.getUUID(), second.getUUID()),
                    Optional.of(villageId),
                    today,
                    gameTime,
                    SocialEventVisibility.LOCAL_SETTLEMENT,
                    Map.of("role", role));
        }
    }
}
