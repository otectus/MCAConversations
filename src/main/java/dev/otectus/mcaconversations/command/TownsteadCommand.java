package dev.otectus.mcaconversations.command;

import dev.otectus.mcaconversations.compat.TownsteadStoryPolicy;
import dev.otectus.mcaconversations.compat.TownsteadCompat;
import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import dev.otectus.mcaconversations.compat.policy.PolicyStats;

import dev.otectus.mcaconversations.compat.TownsteadSettingsView;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.check.CheckContextFactory;
import dev.otectus.mcaconversations.check.CheckDefinition;
import dev.otectus.mcaconversations.check.CheckInputs;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadBridge;
import dev.otectus.mcaconversations.compat.TownsteadCalendarView;
import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadConditions;
import dev.otectus.mcaconversations.compat.TownsteadSnapshot;
import dev.otectus.mcaconversations.compat.TownsteadStatus;
import dev.otectus.mcaconversations.compat.TownsteadVillagerView;
import dev.otectus.mcaconversations.compat.mca.McaBinding;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.conversation.DialogueResourceIndex;
import dev.otectus.mcaconversations.conversation.ResourceOrigin;
import dev.otectus.mcaconversations.season.SeasonContext;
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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * {@code /conversations compat ...}: what this build bound, and what Townstead is telling it
 * (Townstead spec §20).
 *
 * <p>{@code status} and {@code namespace} are player-safe summaries anyone may run. {@code probe},
 * {@code snapshot} and {@code explain} are level 2, and the genetic detail under
 * {@code snapshot genes} (heritage fractions, carried variants, expressed alleles, whether fertility
 * is simulated) is level 3: none of it is ever spoken in ordinary play.
 *
 * <p>Everything here is read-only. {@code explain} evaluates conditions but selects nothing, fires no
 * reaction and records nothing.
 */
public final class TownsteadCommand {

    private static final double LOOK_RADIUS = 12.0;
    private static final int TAG_LIST_LIMIT = 24;

    private TownsteadCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("compat")
                .then(Commands.literal("namespace").executes(ctx -> namespace(ctx.getSource())))
                .then(Commands.literal("townstead")
                        .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                        .then(Commands.literal("topics")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> topics(ctx.getSource())))
                        .then(Commands.literal("probe")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> probe(ctx.getSource())))
                        .then(Commands.literal("snapshot")
                                .requires(source -> source.hasPermission(2))
                                .executes(ctx -> snapshot(ctx.getSource(), false))
                                .then(Commands.literal("genes")
                                        .requires(source -> source.hasPermission(3))
                                        .executes(ctx -> snapshot(ctx.getSource(), true))))
                        .then(Commands.literal("explain")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("question", StringArgumentType.string())
                                        .then(Commands.argument("answer", StringArgumentType.string())
                                                .executes(ctx -> explain(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "question"),
                                                        StringArgumentType.getString(ctx, "answer")))))))
                .then(HeartsteadCommand.subtree())
                .then(RomanticExpansionCommand.subtree())
                .then(SocialExpansionCommand.subtree());
    }

    // --- namespace -----------------------------------------------------------------------------

    private static int namespace(CommandSourceStack source) {
        say(source, "MCA binding: " + McaBinding.describe());
        TownsteadBridge bridge = Townstead.bridge();
        say(source, "Townstead: " + (bridge.isAvailable()
                ? bridge.detectedVersion() + ", compiled against MCA root " + bridge.variant().orElse("unknown")
                : "not bound"));
        var hsBridge = dev.otectus.mcaconversations.compat.Heartstead.bridge();
        say(source, "Heartstead (pueblovivo): " + (hsBridge.isAvailable()
                ? hsBridge.detectedVersion() + ", compiled against MCA root " + hsBridge.variant().orElse("unknown")
                : "not bound"));
        var romBridge = dev.otectus.mcaconversations.compat.RomanticExpansion.bridge();
        say(source, "Romantic Expansion (mcaromanticexpansion): " + (romBridge.isAvailable()
                ? romBridge.detectedVersion() + ", API " + romBridge.apiVersion().orElse("unknown")
                : romBridge.status().name().toLowerCase()));
        var seBridge = dev.otectus.mcaconversations.compat.SocialExpansion.bridge();
        say(source, "MCA Social Expansion (mcasocial): " + (seBridge.isAvailable()
                ? seBridge.detectedVersion() + " (" + seBridge.capabilities().size() + " capabilities)"
                : seBridge.status().name().toLowerCase()));
        return Command.SINGLE_SUCCESS;
    }

    // --- status --------------------------------------------------------------------------------

    private static int status(CommandSourceStack source) {
        TownsteadBridge bridge = Townstead.bridge();
        TownsteadStatus status = displayedStatus(bridge);
        say(source, "Townstead: " + status.name().toLowerCase()
                + (bridge.status() != TownsteadStatus.ABSENT ? " (" + bridge.detectedVersion() + ", " + generation(bridge)
                + ")" : "") + ", installation " + TownsteadCompat.installation().name().toLowerCase());
        bridge.degradedReason().ifPresent(reason -> say(source, "  degraded: " + reason));
        if (!bridge.isAvailable()) {
            say(source, "  Townstead conditions score 0, Townstead template values use their fallbacks, "
                    + "and no Townstead state is read.");
            return Command.SINGLE_SUCCESS;
        }
        // Bound means the method contract resolved. It does not mean every system is switched on in
        // this world, nor that any runtime scenario has been exercised.
        Set<TownsteadCapability> declared = bridge.declaredCapabilities();
        Set<TownsteadCapability> missing = declared.isEmpty() ? EnumSet.noneOf(TownsteadCapability.class)
                : EnumSet.copyOf(declared);
        missing.removeAll(bridge.capabilities());
        say(source, "  capabilities " + bridge.capabilities().size() + "/" + declared.size() + " declared by the "
                + bridge.adapter() + " adapter" + (missing.isEmpty() ? "" : "; missing " + keys(missing)));
        TownsteadSettingsView settings = Townstead.settings();
        say(source, "  switchboard " + switch (settings.source()) {
            case NONE -> "not published by this Townstead (every system reads as on)";
            case FAILED -> "unreadable (system-dependent content withheld; retrying)";
            case KNOWN -> settings.disabled().isEmpty() ? "all " + settings.systems().size() + " systems on"
                    : "off: " + new TreeSet<>(settings.disabled());
        } + (settings.source() == TownsteadSettingsView.Source.KNOWN
                ? "; NPC conversations " + onOff(settings.npcConversations()) : ""));
        say(source, "  reactions " + (bridge.reactionsPlayable() ? "playable"
                : "inert: Townstead has no reaction backend (install Emotecraft)"));
        if ("api-v1".equals(bridge.adapter())) {
            say(source, "  chronicles archive " + (bridge.archiveAvailable() ? "available" : "unavailable")
                    + ", imports " + onOff(Townstead.chronicleImportsEnabled())
                    + ", publications " + onOff(Townstead.chroniclePublicationsEnabled()));
            say(source, "  personas " + (TownsteadStoryPolicy.recognitionAvailable()
                    ? "recognised (exact-signature fallback; Personas stay on Townstead's own screen)"
                    : "cannot be recognised on this build: every villager stays on Townstead's own interaction"));
            say(source, "  ownership probes: name mask " + bound(bridge, TownsteadCapability.PERSONA_NAME_MASK)
                    + ", public mask " + bound(bridge, TownsteadCapability.PERSONA_PUBLIC_MASK)
                    + ", story " + bound(bridge, TownsteadCapability.STORY_CANDIDATE)
                    + ", scene " + bound(bridge, TownsteadCapability.STORY_SCENE)
                    + ", costume " + bound(bridge, TownsteadCapability.COSTUME_HOST));
            say(source, "  client: Townstead draws choice numbers at Conversations' preference when the client "
                    + "has its client API (see /conversations client diagnose)");
        }
        Entity near = nearestVillager(source);
        SeasonContext.Resolved season = SeasonContext.resolveSeason(near);
        say(source, "  calendar source " + Townstead.calendarSource().key() + ", season from "
                + season.source() + (near == null ? " (no villager nearby; world default)" : ""));
        say(source, "  toggles content " + onOff(Townstead.contentEnabled())
                + ", conditions " + onOff(Townstead.conditionsEnabled())
                + ", check fit " + onOff(Townstead.checkFitEnabled())
                + ", reactions " + onOff(Townstead.reactionsEnabled())
                + ", schedule " + onOff(Townstead.scheduleRespectEnabled())
                + ", typed-chat tracking " + onOff(Townstead.dialogueTrackingEnabled())
                + ", gift needs " + onOff(Townstead.giftNeedObservationEnabled())
                + ", gossip " + onOff(Townstead.gossipEnabled())
                + ", custom personalities " + onOff(Townstead.customPersonalityProfilesEnabled())
                + ", legacy holidays " + onOff(Townstead.legacyHolidayFallback()));
        Townstead.CacheStats cache = Townstead.cacheStats();
        say(source, "  snapshot cache " + cache.hits() + " hit(s), " + cache.misses() + " miss(es), "
                + cache.size() + " held; viewer " + cache.viewerEntries() + ", village " + cache.villageEntries()
                + ", generation " + cache.generation());
        TownsteadBridge.SubscriptionReport subscription = bridge.lastSubscription();
        say(source, "  events " + (cache.subscribed() ? "subscribed" : "not subscribed (polling)")
                + " (" + subscription.live() + " live, " + subscription.failed() + " failed"
                + (subscription.failedKinds().isEmpty() ? "" : " " + subscription.failedKinds()) + ")"
                + ", " + cache.signals() + " received, " + cache.pendingSignals() + " queued, "
                + cache.droppedSignals() + " dropped; Switchboard reconciled every 200 ticks");
        Set<TownsteadCapability> withdrawn = bridge.withdrawnCapabilities();
        if (!withdrawn.isEmpty()) {
            say(source, "  withdrawn at runtime " + keys(withdrawn));
        }
        TownsteadBridge.BindingHealth health = bridge.bindingHealth(cache.generation());
        say(source, "  binding health: " + health.effective().size() + "/" + health.declared().size()
                + " usable, " + health.unresolved().size() + " unresolved, " + health.withdrawn().size() + " withdrawn"
                + (health.failures().isEmpty() ? "" : "; failing sites " + health.failures().stream()
                        .map(f -> f.site() + " (" + f.causeClass() + " x" + f.count() + ", first tick " + f.firstTick() + ")")
                        .collect(java.util.stream.Collectors.joining(", "))));
        say(source, "  integration state " + dev.otectus.mcaconversations.compat.state.TownsteadIntegrationLedger.summary());
        Map<InteractionPolicy.Reason, Long> refusals = PolicyStats.refusalsByReason();
        say(source, "  generic refusals " + (refusals.isEmpty() ? "none" : refusals.entrySet().stream()
                .map(e -> e.getKey().key() + " " + e.getValue()).collect(java.util.stream.Collectors.joining(", "))));
        int[] dialogue = dev.otectus.mcaconversations.compat.TownsteadDialogueTracking.counts();
        say(source, "  dialogue ownership " + dialogue[0] + " chat-owned, " + dialogue[1]
                + " in Townstead's own screen");
        dev.otectus.mcaconversations.compat.TownsteadChronicles.Stats chronicles =
                dev.otectus.mcaconversations.compat.TownsteadChronicles.stats();
        say(source, "  chronicle reads " + chronicles.requests() + " (" + chronicles.inFlight() + " in flight, "
                + chronicles.cached() + " cached, " + chronicles.failures() + " failed, " + chronicles.rejectedLate()
                + " late and discarded); published " + chronicles.published() + ", duplicates suppressed "
                + chronicles.suppressedDuplicates());
        List<String> failures = bridge.failedReads();
        say(source, "  failed reads " + (failures.isEmpty() ? "none"
                : failures.size() + "; first " + sanitized(failures.get(0))));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * True (and one broad line said) when the target is not open to generic dialogue: a Persona, a
     * story actor, a costume, a form that cannot talk, an actor still loading, or one that cannot be
     * told apart. Nothing about the target, not even its name, is resolved before this.
     */
    private static boolean withheld(CommandSourceStack source, Entity villager, ServerPlayer player) {
        InteractionPolicy.Decision decision = InteractionPolicy.evaluate(player, villager,
                InteractionPolicy.Surface.INSPECT);
        if (decision.generic()) {
            return false;
        }
        say(source, "Target uses native interaction (or is not yet known). Generic topics and follow-ups withheld.");
        return true;
    }

    /** The target's name as this operator may read it, or a neutral label. */
    private static String label(ServerPlayer player, Entity villager) {
        return McaCompat.getVillagerName(villager)
                .flatMap(name -> AudienceNames.forViewer(player, name))
                .orElse("villager");
    }

    private static String bound(TownsteadBridge bridge, TownsteadCapability capability) {
        return bridge.has(capability) ? "bound" : "missing";
    }

    /** {@code site: ExceptionClass message} reduced to {@code site: ExceptionClass}. */
    static String sanitized(String failure) {
        int colon = failure.indexOf(": ");
        if (colon < 0) {
            return failure;
        }
        String rest = failure.substring(colon + 2);
        int space = rest.indexOf(' ');
        return failure.substring(0, colon + 2) + (space < 0 ? rest : rest.substring(0, space));
    }

    private static String generation(TownsteadBridge bridge) {
        return switch (bridge.adapter()) {
            case "api-v1" -> "API v" + bridge.apiVersion() + " revision " + bridge.apiRevision();
            case "legacy" -> "legacy facade, MCA root " + bridge.variant().orElse("unknown");
            default -> "adapter " + bridge.adapter();
        };
    }

    // --- topics --------------------------------------------------------------------------------

    /**
     * Why each "Life here" topic is or is not offered to the nearest villager right now, and which
     * Townstead facts are unknown for them: the operator's answer to "why is this topic missing?".
     */
    private static int topics(CommandSourceStack source) {
        ServerPlayer player = player(source);
        Entity villager = nearestVillager(source);
        if (player == null || villager == null) {
            return fail(source, "Stand near an MCA villager.");
        }
        // The policy runs before any name or fact is resolved: a protected, unknown or loading target
        // gets one deliberately broad line, so this diagnostic can never confirm a secret Persona.
        if (withheld(source, villager, player)) {
            return Command.SINGLE_SUCCESS;
        }
        say(source, "--- Life here for " + label(player, villager) + " (nearest villager) ---");
        TownsteadStoryPolicy.Decision policy = TownsteadStoryPolicy.decide(villager, player,
                InteractionPolicy.Surface.INSPECT);
        try (ContentOperation ignored = ContentOperation.open()) {
            for (var entry : dev.otectus.mcaconversations.conversation.ConversationCatalogLoader.active().topics()) {
                if (!entry.townstead()) {
                    continue;
                }
                String why;
                if (!Townstead.contentEnabled()) {
                    why = "Townstead content is off or Townstead is inactive";
                } else if (Townstead.settings().source() == dev.otectus.mcaconversations.compat.TownsteadSettingsView.Source.FAILED) {
                    why = "the Switchboard could not be read, so system-dependent topics are withheld";
                } else if (!dev.otectus.mcaconversations.conversation.TownsteadTopics.systemsOn(entry.id())) {
                    why = "a Townstead system it depends on is switched off in this world";
                } else if (!policy.allowsGeneric()) {
                    why = policy.reason();
                } else if (!dev.otectus.mcaconversations.conversation.TopicGate.allows(entry, villager, player)) {
                    why = "age, family or another gate refuses it for this pair";
                } else {
                    why = "offered";
                }
                say(source, "  " + entry.id() + ": " + why);
            }
        }
        TownsteadSnapshot snapshot = Townstead.snapshot(villager);
        var needs = snapshot.villager().needs();
        say(source, "  needs " + (needs.known() ? (needs.dynamic() ? "per-need readings" : "legacy readings")
                + ", temperature " + orNone(needs.temperatureState()) : "unknown (unreadable is never healthy)"));
        say(source, "  career " + (snapshot.career().known() ? snapshot.career().trainingState()
                + (snapshot.career().progressive() ? " tier " + snapshot.career().tier() + "/" + snapshot.career().maxTier() : "")
                : "unknown or not published"));
        say(source, "  work " + orNone(snapshot.work().orderState()) + ", hangout " + orNone(snapshot.hangout().state())
                + ", culture " + orNone(snapshot.village().knownCulture()));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * DISABLED is not a bridge state: a switched-off integration still binds (Persona recognition is a
     * safety read and stays on), but every content feature reads as off, which is what this reports.
     */
    private static TownsteadStatus displayedStatus(TownsteadBridge bridge) {
        if (bridge.status() != TownsteadStatus.ABSENT) {
            return Townstead.active() || !bridge.isAvailable() ? bridge.status() : TownsteadStatus.DISABLED;
        }
        boolean installed;
        try {
            installed = ModList.get().isLoaded("townstead");
        } catch (Throwable t) {
            installed = false;
        }
        if (!installed) {
            return TownsteadStatus.ABSENT;
        }
        boolean enabled;
        try {
            enabled = McaConversationsConfig.COMMON.townsteadEnabled.get();
        } catch (Throwable t) {
            enabled = true;
        }
        return enabled ? TownsteadStatus.INCOMPATIBLE : TownsteadStatus.DISABLED;
    }

    // --- probe ---------------------------------------------------------------------------------

    private static int probe(CommandSourceStack source) {
        TownsteadBridge bridge = Townstead.bridge();
        say(source, "Townstead probe: " + displayedStatus(bridge).name().toLowerCase()
                + ", version " + (bridge.detectedVersion().isEmpty() ? "-" : bridge.detectedVersion())
                + ", MCA root " + bridge.variant().orElse("-"));
        for (TownsteadCapability capability : TownsteadCapability.values()) {
            String state = capability.clientOnly() ? "client  "
                    : !bridge.declaredCapabilities().contains(capability) ? "n/a     "
                    : bridge.has(capability) ? "bound   " : "MISSING ";
            say(source, "  " + state + capability.key());
        }
        for (String member : bridge.unresolvedMembers()) {
            say(source, "  unresolved " + member);
        }
        say(source, "  reaction backends " + bridge.reactionBackendCount());
        for (String failure : bridge.failedReads()) {
            say(source, "  failed read " + sanitized(failure));
        }
        return Command.SINGLE_SUCCESS;
    }

    // --- snapshot ------------------------------------------------------------------------------

    private static int snapshot(CommandSourceStack source, boolean genes) {
        Entity villager = nearestVillager(source);
        if (villager == null) {
            return fail(source, "Stand near an MCA villager.");
        }
        if (!Townstead.active()) {
            return fail(source, "Townstead is not active; there is nothing to read.");
        }
        if (withheld(source, villager, player(source))) {
            return Command.SINGLE_SUCCESS;
        }
        TownsteadSnapshot snapshot = Townstead.snapshot(villager);
        TownsteadVillagerView v = snapshot.villager();
        say(source, "--- " + label(player(source), villager) + " (Townstead, nearest villager) ---");
        var needs = v.needs();
        say(source, "  needs    hunger " + needs.hunger() + "/100 " + needs.hungerBucket()
                + ", thirst " + (needs.thirstActive() ? needs.thirst() + "/20 " + needs.thirstBucket() : "not simulated")
                + ", fatigue " + needs.fatigue() + "/20 " + needs.fatigueBucket()
                + ", primary " + needs.primaryNeed() + (needs.inCrisis() ? ", IN CRISIS" : ""));
        var schedule = v.schedule();
        say(source, "  schedule " + schedule.currentActivity() + " (planned " + schedule.plannedActivity()
                + "), template " + orNone(schedule.currentTemplateId()) + ", hour " + schedule.currentDisplayHour());
        var life = v.life();
        say(source, "  life     root " + orNone(life.rootId()) + ", stage " + orNone(life.lifeStage())
                + ", apparent age " + life.apparentAgeYears() + " (" + life.ageDescription() + ")");
        var origin = snapshot.origin();
        say(source, "  origin   species " + orNone(origin.effectiveSpecies()) + ", ancestry "
                + orNone(origin.ancestry()) + ", lineage " + orNone(origin.lineage())
                + ", heritage " + v.dominantHeritage().orElse("mixed or unknown"));
        var profession = v.profession();
        say(source, "  work     " + orNone(profession.professionId()) + " level " + profession.level()
                + " xp " + profession.xp() + ", " + profession.skills().size() + " skill(s)"
                + (profession.skills().isEmpty() ? "" : " " + limit(new TreeSet<>(profession.skills()), 8)));
        var personality = v.personality();
        say(source, "  personality " + orNone(personality.id()) + (personality.custom()
                ? " (custom, based on " + orNone(personality.baseId()) + ")" : ""));
        var building = snapshot.building();
        say(source, "  building " + (building.present() ? building.type() + " (level " + building.level() + ")" : "none"));
        var spirit = snapshot.spirit();
        say(source, "  spirit   " + (spirit.isEmpty() ? "none" : "tier " + spirit.tier() + " "
                + orNone(spirit.classification()) + ", primary " + orNone(spirit.primaryId())
                + ", secondary " + orNone(spirit.secondaryId()) + ", total " + spirit.total()));
        TownsteadCalendarView calendar = snapshot.calendar();
        say(source, "  calendar " + (calendar.isEmpty() ? "none" : calendar.profileId() + " year " + calendar.year()
                + " month " + calendar.month() + " day " + calendar.day() + ", weekday " + calendar.dayOfWeek()
                + ", season " + orNone(calendar.season()) + ", festival " + SeasonContext.holidayBucket(villager)));
        List<String> tags = new ArrayList<>(new TreeSet<>(snapshot.tags()));
        say(source, "  tags     " + tags.size() + (tags.isEmpty() ? "" : " " + limit(tags, TAG_LIST_LIMIT)));
        if (genes) {
            say(source, "  heritage " + v.heritage());
            say(source, "  carried  " + v.carriedVariants());
            say(source, "  alleles  " + v.expressedAlleles());
            say(source, "  fertility simulated " + life.fertilityPresent());
        }
        return Command.SINGLE_SUCCESS;
    }

    // --- explain -------------------------------------------------------------------------------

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
        if (withheld(source, villager, player)) {
            return Command.SINGLE_SUCCESS;
        }
        TownsteadSnapshot snapshot = Townstead.snapshot(villager);
        List<String> tags = new ArrayList<>(new TreeSet<>(snapshot.tags()));
        say(source, "--- explain " + question + " / " + answer + " for "
                + label(player, villager) + " (nearest villager) ---");
        say(source, "  Townstead " + (Townstead.active() ? "active" : "inactive")
                + ", conditions " + onOff(Townstead.conditionsEnabled())
                + ", " + tags.size() + " context tag(s)" + (tags.isEmpty() ? "" : " " + limit(tags, TAG_LIST_LIMIT)));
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
            int townsteadChance = 0;
            if (result.has("conditions") && result.get("conditions").isJsonArray()) {
                for (JsonElement condition : result.getAsJsonArray("conditions")) {
                    if (!condition.isJsonObject()) {
                        continue;
                    }
                    JsonObject object = condition.getAsJsonObject();
                    int chance = object.has("chance") ? object.get("chance").getAsInt() : 0;
                    for (String type : TownsteadConditions.TYPES) {
                        if (!object.has(type)) {
                            continue;
                        }
                        String verdict;
                        try {
                            boolean holds = TownsteadConditions.test(TownsteadConditions.parse(type, object.get(type)),
                                    villager, player);
                            verdict = holds ? "holds" : "does not hold";
                            if (holds) {
                                townsteadChance += chance;
                            }
                        } catch (IllegalArgumentException malformed) {
                            verdict = "REFUSED: " + malformed.getMessage();
                        }
                        lines.add("      " + type + " " + object.get(type) + " (" + signed(chance) + ") " + verdict);
                    }
                    if (object.has("conversations_check") && object.get("conversations_check").isJsonObject()) {
                        lines.add("      " + describeCheck(object.getAsJsonObject("conversations_check"), villager, player));
                    }
                }
            }
            JsonObject actions = result.has("actions") && result.get("actions").isJsonObject()
                    ? result.getAsJsonObject("actions") : new JsonObject();
            if (actions.has("conversations_townstead_react")) {
                lines.add("      reaction " + actions.get("conversations_townstead_react") + ": " + reactionGate());
            }
            if (lines.isEmpty()) {
                say(source, "    result " + index + ": no Townstead terms");
                continue;
            }
            say(source, "    result " + index + ": Townstead terms add " + signed(townsteadChance));
            for (String line : lines) {
                say(source, line);
            }
        }
    }

    private static String describeCheck(JsonObject json, Entity villager, ServerPlayer player) {
        try {
            CheckDefinition check = CheckDefinition.fromJson(json);
            Optional<CheckInputs> inputs = CheckContextFactory.assemble(villager, player, check);
            if (inputs.isEmpty()) {
                return "check " + check.axis() + ": not assembled (dialogue checks or the vector are off)";
            }
            CheckInputs in = inputs.get();
            return "check " + check.axis() + " vs " + in.difficulty() + ": axis " + in.axisValue()
                    + ", hearts " + in.hearts() + ", personality " + signed(in.personalityFit())
                    + ", standing " + signed(in.publicStandingFit()) + ", mood " + signed(in.moodAdjust())
                    + ", townsteadFit " + signed(in.townsteadFit())
                    + (check.townsteadFit().isPresent() ? "" : " (no townstead_fit authored)");
        } catch (Throwable t) {
            return "check: REFUSED: " + t.getMessage();
        }
    }

    private static String reactionGate() {
        if (!Townstead.reactionsEnabled()) {
            return "gated: reactions are off or Townstead is inactive";
        }
        if (!Townstead.has(TownsteadCapability.FIRE_REACTION)) {
            return "gated: the reaction dispatcher did not bind";
        }
        if (Townstead.bridge().reactionBackendCount() == 0) {
            return "gated: Townstead has no reaction backend (install Emotecraft)";
        }
        return "queued on selection, fired once after the outcome settles, subject to Townstead's own gates";
    }

    // --- helpers -------------------------------------------------------------------------------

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

    private static String keys(Set<TownsteadCapability> capabilities) {
        return capabilities.stream().map(TownsteadCapability::key).toList().toString();
    }

    private static String limit(java.util.Collection<String> values, int max) {
        List<String> list = List.copyOf(values);
        return list.size() <= max ? list.toString()
                : list.subList(0, max) + " +" + (list.size() - max) + " more";
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }

    private static String signed(int value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    private static String orNone(String value) {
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
