package dev.otectus.mcaconversations.command;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadActions;
import dev.otectus.mcaconversations.compat.HeartsteadBridge;
import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadConditions;
import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.HeartsteadSettingsView;
import dev.otectus.mcaconversations.compat.HeartsteadSnapshot;
import dev.otectus.mcaconversations.compat.HeartsteadStatus;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.DialogueResourceIndex;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.conversation.TopicGate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fml.ModList;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * {@code /conversations compat heartstead ...}: live binding, ownership, simulation coordination,
 * snapshot inspection, and condition explanation for Heartstead ({@code pueblovivo}).
 */
public final class HeartsteadCommand {

    private static final double LOOK_RADIUS = 12.0;

    private HeartsteadCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("heartstead")
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("probe")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> probe(ctx.getSource())))
                .then(Commands.literal("snapshot")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> snapshot(ctx.getSource())))
                .then(Commands.literal("explain")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("question", StringArgumentType.string())
                                .then(Commands.argument("answer", StringArgumentType.string())
                                        .executes(ctx -> explain(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "question"),
                                                StringArgumentType.getString(ctx, "answer"))))));
    }

    private static int status(CommandSourceStack source) {
        HeartsteadBridge bridge = Heartstead.bridge();
        HeartsteadStatus status = displayedStatus(bridge);
        say(source, "Heartstead (pueblovivo): " + status.name().toLowerCase()
                + (bridge.status() != HeartsteadStatus.ABSENT
                ? " (v" + orDash(bridge.detectedVersion()) + ", adapter " + bridge.adapter()
                + ", MCA root " + bridge.variant().orElse("unknown") + ")"
                : ""));
        bridge.degradedReason().ifPresent(reason -> say(source, "  degraded: " + reason));
        if (!bridge.isAvailable()) {
            say(source, "  Heartstead conditions score 0, fallbacks active, zero Heartstead state mutated.");
            return Command.SINGLE_SUCCESS;
        }
        Set<HeartsteadCapability> declared = bridge.declaredCapabilities();
        Set<HeartsteadCapability> missing = declared.isEmpty()
                ? EnumSet.noneOf(HeartsteadCapability.class) : EnumSet.copyOf(declared);
        missing.removeAll(bridge.capabilities());
        say(source, "  capabilities " + bridge.capabilities().size() + "/" + declared.size()
                + (missing.isEmpty() ? "" : "; missing " + missing.stream().map(HeartsteadCapability::key).toList()));
        say(source, "  ownership dialogue=" + McaConversationsConfig.heartsteadInteractionOwnership().name().toLowerCase()
                + ", bubbles=" + McaConversationsConfig.heartsteadSpeechBubbleOwner().name().toLowerCase()
                + ", animation=" + McaConversationsConfig.heartsteadAnimationOwner().name().toLowerCase());
        say(source, "  providers townsteadActive=" + Townstead.active()
                + ", policy=" + McaConversationsConfig.heartsteadTownsteadPolicy().name().toLowerCase()
                + ", needsAuthority=" + Heartstead.needsAuthority().name().toLowerCase()
                + ", scheduleAuthority=" + Heartstead.scheduleAuthority().name().toLowerCase());
        HeartsteadSettingsView hs = Heartstead.settings();
        if (hs.known()) {
            say(source, "  heartstead config needs=" + onOff(hs.necesidades())
                    + ", life=" + onOff(hs.vidaPropia())
                    + ", quests=" + onOff(hs.misiones())
                    + ", businesses=" + onOff(hs.locales())
                    + ", pets=" + onOff(hs.mascotas())
                    + ", zoo=" + onOff(hs.zoologico())
                    + ", rpg=" + onOff(hs.rpg())
                    + ", townsteadDetected=" + hs.townsteadDetected());
        } else {
            say(source, "  heartstead config settings not published on this release");
        }
        Heartstead.CacheStats stats = Heartstead.cacheStats();
        say(source, "  stats hits=" + stats.hits() + ", misses=" + stats.misses()
                + ", cachedEntities=" + stats.entityEntries() + ", viewerEntries=" + stats.viewerEntries()
                + ", gen=" + stats.generation()
                + ", dedupChat=" + stats.deduplicatedChats() + ", dedupGift=" + stats.deduplicatedGifts()
                + ", memoriesIngested=" + stats.ingestedMemories() + ", gossip=" + stats.ingestedGossip()
                + ", actions=" + stats.appliedActions() + ", cooldownBlocks=" + stats.cooldownBlocks());
        List<String> failed = bridge.failedReads();
        say(source, "  failedReads " + (failed.isEmpty() ? "none" : failed.size() + "; first " + failed.get(0)));
        return Command.SINGLE_SUCCESS;
    }

    private static int probe(CommandSourceStack source) {
        HeartsteadBridge bridge = Heartstead.bridge();
        say(source, "Heartstead probe: " + displayedStatus(bridge).name().toLowerCase()
                + ", version " + orDash(bridge.detectedVersion())
                + ", MCA root " + bridge.variant().orElse("-"));
        for (HeartsteadCapability capability : HeartsteadCapability.values()) {
            String state = capability.clientOnly() ? "client  "
                    : !bridge.declaredCapabilities().contains(capability) ? "n/a     "
                    : bridge.has(capability) ? "bound   " : "MISSING ";
            say(source, "  " + state + capability.key());
        }
        for (String member : bridge.unresolvedMembers()) {
            say(source, "  unresolved " + member);
        }
        for (String failure : bridge.failedReads()) {
            say(source, "  failedRead " + failure);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int snapshot(CommandSourceStack source) {
        ServerPlayer viewer = player(source);
        Entity villager = nearestVillager(source);
        if (villager == null) {
            return fail(source, "Stand near an MCA villager.");
        }
        if (!Heartstead.active()) {
            return fail(source, "Heartstead is not active; there is nothing to read.");
        }
        HeartsteadSnapshot s = Heartstead.snapshot(villager, viewer);
        say(source, "--- " + McaCompat.getVillagerName(villager).orElse("villager") + " (Heartstead) ---");
        var n = s.needs();
        say(source, "  needs      hunger=" + Math.round(n.hunger()) + " (" + HeartsteadNeedsView.bandFor(n.hunger())
                + "), energy=" + Math.round(n.energy()) + " (" + HeartsteadNeedsView.bandFor(n.energy())
                + "), social=" + Math.round(n.social()) + ", fun=" + Math.round(n.fun())
                + ", comfort=" + Math.round(n.comfort()) + ", lowest=" + n.lowestNeed()
                + ", humor=" + n.humor() + ", emotion=" + n.emotion()
                + ", townsteadNeeds=" + n.townsteadNeedsActive());
        var sch = s.schedule();
        say(source, "  schedule   slot=" + sch.currentSlot() + " (planned=" + sch.plannedSlot()
                + "), hour=" + sch.currentHour() + ", activity=" + orDash(sch.activeActivityKey())
                + ", inActivity=" + sch.inActivity() + ", interruptible=" + sch.activityInterruptible()
                + ", townsteadSchedule=" + sch.townsteadScheduleActive());
        var id = s.identity();
        say(source, "  identity   food=" + orDash(id.favTaste1()) + ", hobby=" + orDash(id.favTaste2())
                + ", dislike=" + orDash(id.hateTaste()) + ", topSkill=" + orDash(id.topSkillId())
                + " (Lv " + id.topSkillLevel() + "), chronotype=" + id.chronotype());
        var soc = s.social();
        say(source, "  social     ties=" + soc.notableTies().size()
                + ", bestFriend=" + orDash(soc.bestFriendName())
                + ", rival=" + orDash(soc.rivalName())
                + ", memories=" + soc.memories().size() + ", fights=" + soc.totalFights());
        var biz = s.business();
        say(source, "  business   chef=" + biz.isChef() + " (" + orDash(biz.chefVenueName())
                + "), nearest=" + orDash(biz.nearestVenueName()) + " [" + orDash(biz.nearestVenueType())
                + "], count=" + biz.totalVenuesInDimension());
        var pet = s.petZoo();
        say(source, "  petsZoo    hasPet=" + pet.hasPet() + " (" + orDash(pet.petName())
                + "), zooPresent=" + pet.zooPresent() + ", enclosures=" + pet.zooPanels());
        var set = s.settlement();
        say(source, "  settlement rank=" + orDash(set.nationTierId()) + ", stars=" + set.nationStars()
                + ", homeLevel=" + set.homeLevel() + " (" + orDash(set.homeKind()) + ")");
        var q = s.quest();
        say(source, "  quest      state=" + q.state() + ", title=" + orDash(q.title())
                + " (" + q.progress() + "/" + q.targetCount() + ")");
        var r = s.rpg();
        say(source, "  rpg        combatant=" + r.isCombatant() + ", class=" + orDash(r.rpgClass())
                + ", level=" + r.level() + ", order=" + orDash(r.order()));
        return Command.SINGLE_SUCCESS;
    }

    private static int explain(CommandSourceStack source, String question, String answer) {
        try (ContentOperation ignored = ContentOperation.open()) {
            return explainPinned(source, question, answer);
        }
    }

    private static int explainPinned(CommandSourceStack source, String question, String answer) {
        ServerPlayer player = player(source);
        Entity villager = nearestVillager(source);
        if (player == null || villager == null) {
            return fail(source, "Stand near an MCA villager.");
        }
        DialogueResourceIndex.IndexedQuestion indexed = ContentOperation.bundle().dialogues().questions().get(question);
        if (indexed == null) {
            return fail(source, "No dialogue question '" + question + "' is loaded.");
        }
        say(source, "--- explain Heartstead " + question + " / " + answer + " for "
                + McaCompat.getVillagerName(villager).orElse("villager") + " ---");
        say(source, "  Heartstead " + (Heartstead.active() ? "active" : "inactive")
                + ", topicAllowed=" + TopicGate.allowsHeartsteadSubFeature(answer));
        boolean found = false;
        for (ResourceOrigin origin : indexed.sources()) {
            Optional<JsonObject> answerJson = readAnswer(source, origin, answer);
            if (answerJson.isEmpty()) {
                continue;
            }
            found = true;
            say(source, "  from " + origin.resource() + " (" + origin.pack() + ")");
            explainAnswer(source, answerJson.get(), villager, player);
        }
        if (!found) {
            return fail(source, "Question '" + question + "' has no answer '" + answer + "'.");
        }
        return Command.SINGLE_SUCCESS;
    }

    private static void explainAnswer(CommandSourceStack source, JsonObject answer, Entity villager, ServerPlayer player) {
        if (!answer.has("results") || !answer.get("results").isJsonArray()) {
            say(source, "    no results");
            return;
        }
        int index = 0;
        for (JsonElement element : answer.getAsJsonArray("results")) {
            index++;
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject result = element.getAsJsonObject();
            List<String> lines = new ArrayList<>();
            int hsChance = 0;
            if (result.has("conditions") && result.get("conditions").isJsonArray()) {
                for (JsonElement condition : result.getAsJsonArray("conditions")) {
                    if (!condition.isJsonObject()) {
                        continue;
                    }
                    JsonObject obj = condition.getAsJsonObject();
                    int chance = obj.has("chance") ? obj.get("chance").getAsInt() : 0;
                    for (String type : HeartsteadConditions.TYPES) {
                        if (!obj.has(type)) {
                            continue;
                        }
                        String verdict;
                        try {
                            boolean holds = HeartsteadConditions.test(
                                    HeartsteadConditions.parse(type, obj.get(type)), villager, player);
                            verdict = holds ? "holds" : "does not hold";
                            if (holds) {
                                hsChance += chance;
                            }
                        } catch (IllegalArgumentException malformed) {
                            verdict = "REFUSED: " + malformed.getMessage();
                        }
                        lines.add("      " + type + " " + obj.get(type) + " (" + signed(chance) + ") " + verdict);
                    }
                }
            }
            JsonObject actions = result.has("actions") && result.get("actions").isJsonObject()
                    ? result.getAsJsonObject("actions") : new JsonObject();
            for (String type : HeartsteadActions.TYPES) {
                if (actions.has(type)) {
                    lines.add("      action " + type + ": " + actions.get(type)
                            + (Heartstead.active() ? " (server-validated on click)" : " (inactive: no-op)"));
                }
            }
            if (lines.isEmpty()) {
                say(source, "    result " + index + ": no Heartstead terms");
            } else {
                say(source, "    result " + index + ": Heartstead terms add " + signed(hsChance));
                for (String line : lines) {
                    say(source, line);
                }
            }
        }
    }

    private static Optional<JsonObject> readAnswer(CommandSourceStack source, ResourceOrigin origin, String answer) {
        try {
            Optional<Resource> resource = source.getServer().getResourceManager().getResource(origin.resource());
            if (resource.isEmpty()) {
                return Optional.empty();
            }
            JsonElement root;
            try (BufferedReader reader = resource.get().openAsReader()) {
                root = JsonParser.parseReader(reader);
            }
            if (!root.isJsonObject() || !root.getAsJsonObject().has("answers")) {
                return Optional.empty();
            }
            for (JsonElement element : root.getAsJsonObject().getAsJsonArray("answers")) {
                if (element.isJsonObject() && element.getAsJsonObject().has("name")
                        && answer.equals(element.getAsJsonObject().get("name").getAsString())) {
                    return Optional.of(element.getAsJsonObject());
                }
            }
        } catch (Throwable t) {
            say(source, "  could not read " + origin.resource() + ": " + t.getClass().getSimpleName());
        }
        return Optional.empty();
    }

    private static HeartsteadStatus displayedStatus(HeartsteadBridge bridge) {
        if (bridge.status() != HeartsteadStatus.ABSENT) {
            return bridge.status();
        }
        boolean installed;
        try {
            installed = ModList.get().isLoaded("pueblovivo");
        } catch (Throwable t) {
            installed = false;
        }
        if (!installed) {
            return HeartsteadStatus.ABSENT;
        }
        return McaConversationsConfig.heartsteadEnabled()
                ? HeartsteadStatus.INCOMPATIBLE : HeartsteadStatus.DISABLED;
    }

    private static Entity nearestVillager(CommandSourceStack source) {
        ServerPlayer player = player(source);
        if (player == null) {
            return null;
        }
        AABB box = player.getBoundingBox().inflate(LOOK_RADIUS);
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : player.level().getEntities(player, box,
                e -> McaCompat.isMcaVillager(e) && !MobCompatPersons.isHostilePerson(e))) {
            double distance = entity.distanceToSqr(player);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entity;
            }
        }
        return best;
    }

    private static ServerPlayer player(CommandSourceStack source) {
        try {
            return source.getPlayerOrException();
        } catch (Exception e) {
            return null;
        }
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }

    private static String signed(int value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    private static String orDash(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static void say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }
}
