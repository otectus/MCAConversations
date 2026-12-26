package dev.otectus.mcaconversations.interactioncheck;

import net.minecraft.client.gui.screens.Screen;
import dev.otectus.mcaconversations.social.activity.SharedActivityService;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Opening a conversation, end to end: Talk, the hub, a topic, villagers who decline to talk, late answers,
 * reloads and forged answers. Every assertion is about what the player can see or what the server did.
 *
 * <p>Activated with {@code -Dinteraction.talk=true}; {@code -Dinteraction.talkStyles=true} besides it runs the
 * other presentation modes and the settings that change how Talk opens instead. On a server
 * ({@code run_client.py --connect}) two operators run the multiplayer part side by side. {@code -Dinteraction.captureOnly=true} records the same
 * observations without asserting them, for measuring a release that is known to fail. Results go to
 * {@code TALK_REPORT.txt}. Identical in both loader trees.
 */
final class TalkScenario {

    private static final String STYLE = "CINEMATIC";
    /** Past the client's own response timeout (40 ticks), so a missed answer has become visible. */
    private static final int PAST_TIMEOUT = 60;

    private final InteractionScenario s;
    private final boolean assertive = !Boolean.getBoolean("interaction.captureOnly");
    private final List<String> report = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private String before = "";
    private int fatigueBefore;

    private TalkScenario(InteractionScenario s) {
        this.s = s;
    }

    static void script(InteractionScenario s, InteractionScenario.Loaded loaded) {
        new TalkScenario(s).run(loaded);
    }

    private void run(InteractionScenario.Loaded loaded) {
        if (s.mc().getSingleplayerServer() == null) {
            multiplayer();
            writeReport();
            return;
        }
        s.add("prepare the world", () -> {
            s.command("gamerule doDaylightCycle false");
            s.command("gamerule doMobSpawning false");
            s.command("time set 5000");
            // No NBT: a summon with NBT skips MCA's own spawn setup and leaves the villager without an age.
            s.command("summon mca:male_villager ~1.5 ~ ~");
            s.command("summon mca:female_villager ~-1.5 ~ ~");
        }, () -> s.nearbyVillagers().size() >= 2, 40);
        s.add("remember both villagers", () -> {
            List<UUID> ids = s.nearbyVillagers();
            s.setVillagerId(0, ids.get(0));
            s.setVillagerId(1, ids.get(1));
            InteractionScenario.selectStyle(STYLE);
            note("townstead=" + loaded.test("townstead") + " pendingQuestionApi=" + pendingApi());
        }, () -> true, 5);

        if (Boolean.getBoolean("interaction.socialOnly")) {
            romanceChecks();
            socialChecks();
            writeReport();
            return;
        }
        if (Boolean.getBoolean("interaction.talkStyles")) {
            styles();
            writeReport();
            return;
        }
        rootWeights();
        for (int i = 1; i <= 3; i++) {
            fatigue(0);
            openTalk("ordinary open " + i);
            expectChoices("ordinary open " + i);
            s.close(STYLE);
        }

        check("requests are counted where MCA sends them, not where its button is pressed", TalkScenario::sendObserved);
        fatigue(0);
        openTalk("hub");
        expectChoices("hub: main menu");
        pastGreeting("hub");
        choose("conversations");
        s.add("hub: the Conversations hub is offered", () -> {
        }, () -> settled() && (!assertive || "conversations".equals(question())), 15, 160);
        observe("hub");
        check("hub: Conversations leads to the hub", () -> "conversations".equals(question()));
        checkPending("hub");
        s.screenshot("talk-hub");
        for (int hop = 1; hop <= 3; hop++) {
            chooseAny("topic hop " + hop);
        }
        s.screenshot("talk-topic");
        s.close(STYLE);

        fatigue(0);
        openTalk("native replies");
        expectChoices("native replies: main menu");
        pastGreeting("native replies");
        nativeReply("chat");
        nativeReply("chat");
        nativeReply("joke");
        chooseAny("native reply joke, told");
        s.close(STYLE);

        // MCA answers a tired villager's root with a spoken refusal and no question at all. The value is far
        // beyond real play so that the refusal outweighs every greeting on every roll.
        fatigue(1_000_000);
        openTalk("tired villager");
        s.settle("tired villager: wait past the timeout", PAST_TIMEOUT);
        observe("tired villager");
        s.screenshot("talk-tired");
        check("tired villager: a spoken refusal is not a failed request", () -> !rows().contains("talk_retry"));
        check("tired villager: the refusal is on screen", () -> !phrase().isEmpty());
        check("tired villager: the menu offers to talk again", () -> rows().contains("talk_again"));
        check("tired villager: the villager is recorded as having spoken", () -> "SPOKEN".equals(talkState()));
        pressTalkRow("tired villager: ask again");
        s.settle("tired villager: wait past the second timeout", PAST_TIMEOUT);
        observe("tired villager, asked again");
        check("tired villager: asking again is still not a failed request", () -> !rows().contains("talk_retry"));
        fatigue(0);
        pressTalkRow("rested villager: ask again on the same screen");
        s.settle("rested villager: wait for the menu", PAST_TIMEOUT);
        expectChoices("rested villager");
        s.close(STYLE);

        // A stalled server answers after the client has given up; the answer still belongs to this screen.
        fatigue(0);
        s.add("late answer: open on a server about to stall", () -> {
        }, () -> true, 1);
        s.open(STYLE, 0);
        s.add("late answer: stall the server", () -> s.mc().getSingleplayerServer().execute(() -> {
            try {
                Thread.sleep(4000L);
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            }
        }), () -> true, 130);
        observe("late answer");
        expectChoices("late answer");
        check("late answer: the attempt is recorded as answered", () -> "ACTIVE".equals(talkState()));
        s.close(STYLE);

        serverFaults();
        missingButton();
        if (loaded.test("mcamobcompat")) {
            refusedCharacter();
        }

        s.add("reload: /reload", () -> s.command("reload"), () -> true, 120);
        fatigue(0);
        openTalk("after /reload");
        expectChoices("after /reload");
        pastGreeting("after /reload");
        choose("conversations");
        s.settle("after /reload: hub", 40);
        observe("after /reload");
        check("after /reload: the hub is still there", () -> "conversations".equals(question()));

        forged();
        s.close(STYLE);
        if (Boolean.getBoolean("interaction.social")) socialChecks();
        writeReport();
    }

    /** Disposable world with MCA's player gender check disabled to isolate age and family. */
    private void romanceChecks() {
        String topic = "social20_romantic_courtship";
        var server = s.mc().getSingleplayerServer();
        check("courtship: valid adult and actual romantic delta", () -> s.onServer(() -> {
            var player = s.player();
            var host = (net.minecraft.world.entity.AgeableMob) s.villager(1);
            host.setNoAi(true);
            host.moveTo(player.getX() + 1, player.getY(), player.getZ());
            host.setAge(0);
            var pair = RelationshipSavedData.get(server).getOrCreate(host.getUUID(), player.getUUID());
            pair.set(RelationshipDimension.TRUST, 0.8F);
            pair.set(RelationshipDimension.FAMILIARITY, 0.8F);
            note("adult=" + McaCompat.ageGroup(host) + " eligible=" + McaCompat.isRomanceEligible(host, player));
            if (!SocialDialogueRunner.tryOpen(host, player, java.util.Optional.of(topic))) {
                note("courtship refused at " + player.distanceTo(host) + " age=" + McaCompat.ageGroup(host)
                        + " eligible=" + McaCompat.isRomanceEligible(host, player) + " reason="
                        + SocialDialogueCatalog.active().rejectionReason(SocialDialogueCatalog.active().topic(topic).orElseThrow(),
                        SocialDialogueRunner.buildContext(server, host, player)));
                return false;
            }
            var offer = SocialDialogueRunner.peekSession(player.getUUID()).orElseThrow();
            SocialDialogueRunner.handleSelect(player, offer.sessionId(), offer.revision(), "sincere_affection", false);
            float interest = pair.get(RelationshipDimension.ROMANTIC_INTEREST);
            SocialDialogueRunner.handleSelect(player, offer.sessionId(), offer.revision(), "sincere_affection", false);
            SocialDialogueRunner.close(player);
            return interest > 0 && pair.get(RelationshipDimension.ROMANTIC_INTEREST) == interest;
        }));
        s.settle("close romantic dialogue", 12);
        var beforeReload = new SocialDialogueRunner.ActiveSession[1];
        check("open social dialogue before reload", () -> s.onServer(() -> {
            if (!SocialDialogueRunner.tryOpen(s.villager(1), s.player(), java.util.Optional.of(topic))) return false;
            beforeReload[0] = SocialDialogueRunner.peekSession(s.player().getUUID()).orElseThrow();
            return true;
        }));
        s.settle("display social choices", 15);
        check("choices are visible", () -> s.mc().screen != null);
        s.add("reload with open social dialogue", () -> s.command("reload"), () -> true, 140);
        check("reload closes the screen and rejects the previous offer", () -> s.mc().screen == null && s.onServer(() -> {
            var old = beforeReload[0];
            if (old == null || SocialDialogueRunner.peekSession(s.player().getUUID()).isPresent()) return false;
            SocialDialogueRunner.handleSelect(s.player(), old.sessionId(), old.revision(), "sincere_affection", false);
            return SocialDialogueRunner.peekSession(s.player().getUUID()).isEmpty();
        }));
        check("courtship: becoming underage revokes an open offer", () -> s.onServer(() -> {
            var host = (net.minecraft.world.entity.AgeableMob) s.villager(1);
            var player = s.player();
            if (!SocialDialogueRunner.tryOpen(host, player, java.util.Optional.of(topic))) {
                note("courtship refused at " + player.distanceTo(host) + " age=" + McaCompat.ageGroup(host)
                        + " eligible=" + McaCompat.isRomanceEligible(host, player) + " reason="
                        + SocialDialogueCatalog.active().rejectionReason(SocialDialogueCatalog.active().topic(topic).orElseThrow(),
                        SocialDialogueRunner.buildContext(server, host, player)));
                return false;
            }
            var offer = SocialDialogueRunner.peekSession(player.getUUID()).orElseThrow();
            host.setAge(-20000);
            note("age after edit=" + McaCompat.ageGroup(host) + " raw=" + host.getAge()
                    + " eligible=" + McaCompat.isRomanceEligible(host, player));
            SocialDialogueRunner.handleSelect(player, offer.sessionId(), offer.revision(), "sincere_affection", false);
            note("after edit session=" + SocialDialogueRunner.peekSession(player.getUUID()).isPresent()
                    + " canOffer=" + SocialDialogueRunner.isTopicAvailableForPair(topic, host, player));
            boolean rejected = !McaCompat.isRomanceEligible(host, player)
                    && SocialDialogueRunner.peekSession(player.getUUID()).isEmpty()
                    && !SocialDialogueRunner.isTopicAvailableForPair(topic, host, player);
            host.setAge(0);
            return rejected;
        }));
        s.settle("clear underage dialogue", 12);
        check("courtship: MCA family tree blocks the response and reopening", () -> s.onServer(() -> {
            var host = s.villager(1);
            var player = s.player();
            if (!SocialDialogueRunner.tryOpen(host, player, java.util.Optional.of(topic))) {
                note("courtship refused at " + player.distanceTo(host) + " age=" + McaCompat.ageGroup(host)
                        + " eligible=" + McaCompat.isRomanceEligible(host, player) + " reason="
                        + SocialDialogueCatalog.active().rejectionReason(SocialDialogueCatalog.active().topic(topic).orElseThrow(),
                        SocialDialogueRunner.buildContext(server, host, player)));
                return false;
            }
            var offer = SocialDialogueRunner.peekSession(player.getUUID()).orElseThrow();
            var relatives = InteractionScenario.invoke(host, "getRelationships");
            Object child = relatives.getClass().getMethod("getFamilyEntry").invoke(relatives);
            Class<?> save = Class.forName(child.getClass().getPackageName() + ".PlayerSaveData");
            Object data = save.getMethod("get", net.minecraft.server.level.ServerPlayer.class).invoke(null, player);
            Object parent = save.getMethod("getFamilyEntry").invoke(data);
            InteractionScenario.invoke(child, "setFather", parent);
            SocialDialogueRunner.handleSelect(player, offer.sessionId(), offer.revision(), "sincere_affection", false);
            return McaCompat.isProhibitedFamilyRelation(host, player) && !McaCompat.isRomanceEligible(host, player)
                    && SocialDialogueRunner.peekSession(player.getUUID()).isEmpty()
                    && !SocialDialogueRunner.tryOpen(host, player, java.util.Optional.of(topic));
        }));
        s.settle("clear family dialogue", 12);
    }

    private void socialChecks() {
        var server = s.mc().getSingleplayerServer();
        UUID[] sessions = new UUID[2];
        s.add("social: move next to the host", () -> s.command("execute at " + s.villagerId(0) + " run tp @s ~ ~ ~-1.2"),
                () -> true, 15);
        check("social: all bundled topics loaded", () -> s.onServer(() -> SocialDialogueCatalog.active().size() == 57));
        check("social: chess starts", () -> s.onServer(() -> {
            var player = server.getPlayerList().getPlayers().get(0);
            var host = player.serverLevel().getEntity(s.villagerId(0));
            note("age=" + McaCompat.ageGroup(host) + " eligible=" + McaCompat.isRomanceEligible(host, player));
            var session = SocialActivityOrchestrator.startSession(player.serverLevel(),
                    net.minecraft.resources.ResourceLocation.tryBuild("mcaconversations", "chess"),
                    host.getUUID(), java.util.Set.of(player.getUUID()), java.util.Optional.empty());
            session.ifPresent(v -> sessions[0] = v.sessionId());
            return session.isPresent();
        }));
        for (int i = 0; i < 2; i++) {
            int step = i;
            s.settle("chess cadence", 14);
            check("chess: advance exactly once " + step, () -> s.onServer(() -> {
                var player = server.getPlayerList().getPlayers().get(0);
                return SharedActivityService.choose(player, sessions[0], step, "bold_gambit")
                        && !SharedActivityService.cancel(player, sessions[0], step);
            }));
        }
        s.settle("chess cadence", 14);
        check("chess: resign on last turn without reward", () -> s.onServer(() -> {
            var player = server.getPlayerList().getPlayers().get(0);
            return SharedActivityService.choose(player, sessions[0], 2, "resign")
                    && !SharedActivityService.choose(player, sessions[0], 2, "resign")
                    && RelationshipSavedData.get(server).peek(s.villagerId(0), player.getUUID())
                    .map(r -> r.playHabits().isEmpty()).orElse(true);
        }));
        check("dice: reject stale stop and unknown move", () -> s.onServer(() -> {
            var player = server.getPlayerList().getPlayers().get(0);
            var session = SocialActivityOrchestrator.startSession(player.serverLevel(),
                    net.minecraft.resources.ResourceLocation.tryBuild("mcaconversations", "dice"),
                    s.villagerId(0), java.util.Set.of(player.getUUID()), java.util.Optional.empty());
            session.ifPresent(v -> sessions[1] = v.sessionId());
            return session.isPresent() && !SharedActivityService.cancel(player, sessions[0], 0)
                    && !SharedActivityService.choose(player, sessions[1], 0, "bogus")
                    && SharedActivityService.choose(player, sessions[1], 0, "cautious_opening");
        }));
        s.settle("dice cadence", 14);
        check("dice: reject replay, reward final move once", () -> s.onServer(() -> {
            var player = server.getPlayerList().getPlayers().get(0);
            return !SharedActivityService.choose(player, sessions[1], 0, "cautious_opening")
                    && SharedActivityService.choose(player, sessions[1], 1, "cautious_opening")
                    && !SharedActivityService.choose(player, sessions[1], 1, "cautious_opening")
                    && RelationshipSavedData.get(server).peek(s.villagerId(0), player.getUUID())
                    .map(r -> r.playHabits().size() == 1).orElse(false);
        }));
    }

    /**
     * Two players on one dedicated server, each with a villager of their own and then both with the same one.
     * The server's state is out of reach here, so everything is judged by what each player's screen shows.
     */
    private void multiplayer() {
        boolean first = !Boolean.getBoolean("interaction.second");
        // Twelve blocks apart, so that neither player's villager is the other's nearest.
        String own = first ? "0.5 ~ 0.5" : "12.5 ~ 0.5";
        s.add("stand apart and call a villager", () -> {
            InteractionScenario.selectStyle(STYLE);
            s.command("gamerule doMobSpawning false");
            s.command("tp @s " + own);
            // Pin the two fixtures at their respective positions, including across the restart.
            String type = "mca:" + (first ? "male" : "female") + "_villager";
            String existing = "@e[type=" + type + ",tag=qa_talk,limit=1]";
            s.command("execute positioned " + own + " unless entity " + existing + " run summon " + type);
            s.command("execute positioned " + own + " run data merge entity @e[type=" + type
                    + ",sort=nearest,limit=1] {NoAI:1b,Tags:[\"qa_talk\"]}");
        }, () -> nearest() != null && s.nearbyVillagers().size() >= 2, 60, 600);
        s.add("remember the nearest villager", () -> s.setVillagerId(0, nearest()), () -> true, 5);

        for (int i = 1; i <= 3; i++) {
            approach("own villager " + i);
            observe("own villager " + i);
            expectChoices("own villager " + i);
            s.close(STYLE);
        }
        approach("own villager, hub");
        pastGreeting("own villager, hub");
        choose("conversations");
        s.add("own villager: the Conversations hub is offered", () -> {
        }, () -> "conversations".equals(question()), 15, 160);
        for (int hop = 1; hop <= 3; hop++) {
            chooseAny("own villager, topic hop " + hop);
        }
        s.close(STYLE);

        remoteFatigue(1_000_000);
        approach("own villager, tired");
        s.settle("own villager, tired: wait past the timeout", PAST_TIMEOUT);
        observe("own villager, tired");
        check("own villager, tired: the refusal is on screen", () -> !phrase().isEmpty());
        check("own villager, tired: it is not a failed request", () -> !rows().contains("talk_retry")
                && rows().contains("talk_again"));
        remoteFatigue(0);
        pressTalkRow("own villager, rested: ask again");
        s.settle("own villager, rested: wait for the menu", PAST_TIMEOUT);
        observe("own villager, rested");
        expectChoices("own villager, rested");
        s.close(STYLE);

        s.add("meet at the first player's villager", () -> {
            s.command("tp @s 0.5 ~ 0.5");
            s.command("tag @s add met");
        }, () -> s.mc().level.players().stream().filter(p -> p.distanceToSqr(0.5, p.getY(), 0.5) < 9).count() >= 2,
                40, 6000);
        s.add("both take the same villager", () -> s.setVillagerId(0, nearest()), () -> true, 2);
        approach("shared villager");
        // A handoff closes the predecessor's GUI and shows a short action-bar explanation.
        for (int i = 0; i < 6; i++) {
            s.add("shared villager: watch for the handoff message " + i, this::observeHandoff, () -> true, PAST_TIMEOUT / 6);
        }
        observe("shared villager");
        check("shared villager: choices or an explanation, never a silent retry", () -> handoff || !question().isEmpty()
                || !phrase().isEmpty() && !rows().contains("talk_retry"));
        s.screenshot("talk-shared");
        s.close(STYLE);
        s.settle("let the other player finish", 200);
    }

    private boolean handoff;

    private void observeHandoff() {
        if (handoff) return;
        String expected = net.minecraft.network.chat.Component.translatable("gui.mcaconversations.responses.taken_over").getString();
        for (var field : net.minecraft.client.gui.Gui.class.getDeclaredFields()) {
            if (!net.minecraft.network.chat.Component.class.isAssignableFrom(field.getType())) continue;
            try {
                field.setAccessible(true);
                Object line = field.get(s.mc().gui);
                if (line instanceof net.minecraft.network.chat.Component component && expected.equals(component.getString())) {
                    handoff = true;
                    note("Observed handoff: " + expected);
                    return;
                }
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
        }
    }

    private UUID nearest() {
        return s.nearbyVillagers().stream().min(java.util.Comparator.comparingDouble(id -> {
            for (var entity : s.mc().level.entitiesForRendering()) {
                if (entity.getUUID().equals(id)) {
                    return entity.distanceToSqr(s.mc().player);
                }
            }
            return Double.MAX_VALUE;
        })).orElse(null);
    }

    /** Walks up to the villager and right-clicks it, on a server where the villager cannot be moved directly. */
    private void approach(String name) {
        s.add(name + ": walk up to the villager", () -> {
            if (s.mc().screen != null) {
                s.mc().screen.onClose();
            }
            s.command("execute at " + s.villagerId(0) + " run tp @s ~ ~ ~-1.2");
        }, () -> s.mc().screen == null && s.clientVillager(0) != null
                && s.clientVillager(0).distanceTo(s.mc().player) < 2.5F, 6);
        s.rightClick(STYLE, 0);
        s.add(name + ": wait for an answer", () -> {
        }, () -> settled() || ticksOut(), 10, 160);
    }

    /** MCA keeps the fatigue in the villager's saved data, which an operator may edit. */
    private void remoteFatigue(int value) {
        s.add("set the villager's interaction fatigue to " + value, () -> s.command("data modify entity "
                + s.villagerId(0) + " Memories.\"" + s.mc().player.getUUID() + "\".interactionFatigue set value "
                + value), () -> true, 15);
    }

    /** Every presentation other than Cinematic with its defaults: each must answer, and none may get stuck. */
    private void styles() {
        for (String style : List.of("RESPONSIVE", "MINIMAL", "MCA_ORIGINAL")) {
            s.add(style + ": select it", () -> InteractionScenario.selectStyle(style), () -> true, 2);
            fatigue(0);
            s.open(style, 0);
            pressTalkButton(style + ": talk");
            expectPlainChoices(style + ": talk");
            s.screenshot("talk-style-" + style.toLowerCase(java.util.Locale.ROOT));
            s.close(style);

            fatigue(1_000_000);
            s.open(style, 0);
            pressTalkButton(style + ": tired villager");
            check(style + ": tired villager: the refusal is on screen", () -> !phrase().isEmpty());
            check(style + ": tired villager: MCA's menu is back, with Talk", this::talkButtonOffered);
            s.screenshot("talk-style-" + style.toLowerCase(java.util.Locale.ROOT) + "-tired");
            fatigue(0);
            pressTalkButton(style + ": rested villager, same screen");
            expectPlainChoices(style + ": rested villager, same screen");
            s.close(style);

            Object[] kept = new Object[1];
            s.add(style + ": take the opening question away", () -> s.onServer(() -> {
                kept[0] = questions().remove("root");
                return kept[0];
            }), () -> true, 1);
            s.open(style, 0);
            pressTalkButton(style + ": missing dialogue data");
            check(style + ": missing dialogue data: the reason is on screen",
                    () -> says("gui.mcaconversations.talk.no_content"));
            check(style + ": missing dialogue data: MCA's menu is back, with Talk", this::talkButtonOffered);
            s.close(style);
            s.add(style + ": put the opening question back", () -> s.onServer(() -> {
                questions().put("root", kept[0]);
                return true;
            }), () -> true, 1);
        }

        s.add("CINEMATIC without automatic opening", () -> {
            InteractionScenario.selectStyle(STYLE);
            config("CLIENT", "cinematicAutoOpenDialogue", false);
        }, () -> true, 2);
        fatigue(0);
        s.open(STYLE, 0);
        s.settle("no automatic opening: wait", PAST_TIMEOUT);
        observe("no automatic opening");
        check("no automatic opening: nothing was sent", () -> "0".equals(inits()));
        check("no automatic opening: the menu offers to start", () -> rows().contains("talk_start")
                && !rows().contains("talk_retry"));
        pressTalkRow("no automatic opening: start the conversation");
        s.settle("no automatic opening: wait for the menu", PAST_TIMEOUT);
        observe("no automatic opening, started");
        expectChoices("no automatic opening, started");
        check("no automatic opening: one request was sent", () -> "1".equals(inits()));
        s.close(STYLE);

        s.add("MCA closes its own window", () -> {
            config("CLIENT", "cinematicAutoOpenDialogue", true);
            config("COMMON", "keepDialogueGuiOpen", false);
        }, () -> true, 2);
        fatigue(0);
        openTalk("window not kept open");
        expectChoices("window not kept open");
        s.close(STYLE);
        fatigue(1_000_000);
        s.open(STYLE, 0);
        s.settle("window not kept open, tired villager: wait", PAST_TIMEOUT);
        observe("window not kept open, tired villager");
        check("window not kept open, tired villager: closed, or explained",
                () -> s.interactScreen() == null || !phrase().isEmpty() && !rows().contains("talk_retry"));
        s.add("restore the settings", () -> {
            config("COMMON", "keepDialogueGuiOpen", true);
            if (s.mc().screen != null) {
                s.mc().screen.onClose();
            }
        }, () -> true, 5);
    }

    private void pressTalkButton(String name) {
        s.add(name + ": press MCA's Talk button", () -> s.click("gui.button.talk"), () -> true, PAST_TIMEOUT);
        s.add("observe " + name, () -> note(name + ": question=" + question() + " state=" + talkState() + " inits="
                + inits() + " layout=" + s.layout() + " spoken=\"" + phrase() + "\""), () -> true, 1);
    }

    private void expectPlainChoices(String name) {
        check(name + ": real choices", () -> !question().isEmpty() && !answers().isEmpty());
        checkPending(name);
    }

    private boolean talkButtonOffered() {
        for (var child : s.interactScreen().children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.active
                    && widget.visible && child.getClass().getSimpleName().equals("ButtonEx")
                    && "gui.button.talk".equals(InteractionScenario.invoke(
                            InteractionScenario.invoke(child, "getApiButton"), "identifier"))) {
                return true;
            }
        }
        return false;
    }

    /** Sets one of the mod's own settings for this session, on whichever loader's config class it is. */
    private static void config(String side, String name, boolean value) {
        try {
            Object spec = Class.forName("dev.otectus.mcaconversations.McaConversationsConfig").getField(side).get(null);
            InteractionScenario.invoke(spec.getClass().getField(name).get(spec), "set", value);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private void writeReport() {
        s.add("write the report", () -> {
            try {
                Files.writeString(s.output().resolve("TALK_REPORT.txt"), String.join("\n", report) + "\n"
                        + "FAILED CHECKS: " + failures.size() + "\n" + String.join("\n", failures) + "\n");
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
            if (assertive && !failures.isEmpty()) {
                throw new AssertionError(failures.size() + " check(s) failed: " + failures);
            }
        }, () -> true, 2);
    }

    /** The roll that opens every conversation: greetings for other species must not outweigh MCA's own. */
    private void rootWeights() {
        s.add("record the root greeting weights", () -> {
            Map<String, Integer> weights = s.onServer(() -> {
                Map<String, Integer> found = new java.util.TreeMap<>();
                Object answer = ((List<?>) InteractionScenario.invoke(question("root"), "getAnswers")).get(0);
                int index = 0;
                for (Object result : (List<?>) InteractionScenario.invoke(answer, "getResults")) {
                    int weight = ((Number) InteractionScenario.invoke(InteractionScenario.invoke(result, "getChances",
                            s.villager(0), s.player()), "getTotal")).intValue();
                    if (weight > 0) {
                        found.put(String.format("%02d", index), weight);
                    }
                    index++;
                }
                return found;
            });
            note("root weights above zero, by result index (MCA's own are 00-10): " + weights);
            injectedWeight = weights.entrySet().stream().filter(e -> Integer.parseInt(e.getKey()) > 10)
                    .mapToInt(Map.Entry::getValue).sum();
        }, () -> true, 1);
        check("root: an ordinary villager gets only MCA's own greetings", () -> injectedWeight == 0);
    }

    private int injectedWeight;

    /** Requests MCA cannot answer have to be explained once, on screen, and work again once repaired. */
    private void serverFaults() {
        Object[] kept = new Object[1];
        s.add("missing dialogue data: take the opening question away", () -> s.onServer(() -> {
            Map<String, Object> questions = questions();
            kept[0] = questions.remove("root");
            return kept[0];
        }), () -> true, 1);
        explained("missing dialogue data", "gui.mcaconversations.talk.no_content");
        s.add("missing dialogue data: put it back", () -> s.onServer(() -> {
            questions().put("root", kept[0]);
            return true;
        }), () -> true, 1);
        fatigue(0);
        pressTalkRow("missing dialogue data: ask again on the same screen");
        s.settle("missing dialogue data: wait for the menu", PAST_TIMEOUT);
        observe("missing dialogue data, repaired");
        expectChoices("missing dialogue data, repaired");
        s.close(STYLE);

        s.add("empty opening: remove answers", () -> s.onServer(() -> {
            List<?> answers = (List<?>) InteractionScenario.invoke(question("root"), "getAnswers");
            kept[0] = new ArrayList<>(answers);
            answers.clear();
            return true;
        }), () -> true, 1);
        explained("empty opening", "gui.mcaconversations.talk.no_content");
        s.close(STYLE);
        s.add("empty opening: restore answers", () -> s.onServer(() ->
                ((List<Object>) InteractionScenario.invoke(question("root"), "getAnswers"))
                        .addAll((List<?>) kept[0])), () -> true, 1);

        s.add("failing dialogue data: leave the opening question without results", () -> s.onServer(() -> {
            List<Object> results = rootResults();
            kept[0] = new ArrayList<>(results);
            results.clear();
            return true;
        }), () -> true, 1);
        explained("failing dialogue data", "gui.mcaconversations.talk.no_content");
        s.close(STYLE);
        s.add("failing dialogue data: put the results back", () -> s.onServer(() ->
                rootResults().addAll((List<?>) kept[0])), () -> true, 1);
        fatigue(0);
        openTalk("failing dialogue data, repaired");
        expectChoices("failing dialogue data, repaired");
        s.close(STYLE);
    }

    private void explained(String name, String key) {
        fatigue(0);
        openTalk(name);
        s.settle(name + ": wait past the timeout", PAST_TIMEOUT);
        observe(name);
        s.screenshot("talk-" + name.replace(' ', '-'));
        check(name + ": the reason is on screen", () -> says(key));
        check(name + ": it is not presented as a timeout", () -> !rows().contains("talk_retry"));
        check(name + ": no choices are invented", () -> question().isEmpty());
        check(name + ": one request was sent", () -> "1".equals(inits()));
    }

    /** A resource pack that replaces MCA's menu can leave Talk out, or a slow one can add it late. */
    private void missingButton() {
        Object[] kept = new Object[1];
        fatigue(0);
        s.add("no Talk button: remove it from MCA's menu", () -> kept[0] = withoutTalkButton(), () -> true, 1);
        s.open(STYLE, 0);
        s.settle("no Talk button: wait past the button timeout", 100);
        observe("no Talk button");
        s.screenshot("talk-no-button");
        check("no Talk button: the menu says so", () -> rows().contains("talk_no_button"));
        check("no Talk button: nothing was sent", () -> "0".equals(inits()));
        check("no Talk button: it is not presented as a timeout", () -> !rows().contains("talk_no_answer"));
        s.add("no Talk button: put it back", () -> {
            mainMenu().put("main", kept[0]);
            rebuildScreen();
        }, () -> true, 5);
        pressTalkRow("no Talk button: ask again");
        s.settle("no Talk button: wait for the menu", PAST_TIMEOUT);
        observe("no Talk button, repaired");
        expectChoices("no Talk button, repaired");
        s.close(STYLE);

        fatigue(0);
        s.add("late Talk button: remove it from MCA's menu", () -> kept[0] = withoutTalkButton(), () -> true, 1);
        s.open(STYLE, 0);
        s.settle("late Talk button: open for a while without it", 25);
        s.add("late Talk button: it appears", () -> {
            mainMenu().put("main", kept[0]);
            rebuildScreen();
        }, () -> true, PAST_TIMEOUT);
        observe("late Talk button");
        expectChoices("late Talk button");
        check("late Talk button: one request was sent", () -> "1".equals(inits()));
        s.close(STYLE);
    }

    private static void rebuildScreen(Screen screen, net.minecraft.client.Minecraft mc) {
        screen.resize(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    private void rebuildScreen() {
        rebuildScreen(s.interactScreen(), s.mc());
    }

    /** Stands in for a hostile or busy character: the answer comes from here instead of from the other mod. */
    public static boolean refuseEveryone(net.minecraft.world.entity.Entity entity,
                                         net.minecraft.world.entity.player.Player player) {
        return false;
    }

    private void refusedCharacter() {
        Object[] kept = new Object[1];
        s.add("refused character: another mod says no", () -> {
            try {
                java.lang.reflect.Field field = maySocialize();
                kept[0] = field.get(null);
                Method refusal = TalkScenario.class.getMethod("refuseEveryone",
                        net.minecraft.world.entity.Entity.class, net.minecraft.world.entity.player.Player.class);
                refusal.setAccessible(true); // this class is not public
                field.set(null, refusal);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }, () -> true, 1);
        explained("refused character", "gui.mcaconversations.talk.refused");
        s.add("refused character: the other mod allows it again", () -> {
            try {
                maySocialize().set(null, kept[0]);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }, () -> true, 1);
        pressTalkRow("refused character: ask again");
        s.settle("refused character: wait for the menu", PAST_TIMEOUT);
        observe("refused character, allowed again");
        expectChoices("refused character, allowed again");
        s.close(STYLE);
    }

    private static java.lang.reflect.Field maySocialize() throws ReflectiveOperationException {
        java.lang.reflect.Field field = Class.forName(
                "dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge").getDeclaredField("maySocializeMethod");
        field.setAccessible(true);
        return field;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> questions() {
        try {
            return (Map<String, Object>) InteractionScenario.field(mca("resources.Dialogues"), "questions");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> rootResults() {
        Object answer = ((List<?>) InteractionScenario.invoke(question("root"), "getAnswers")).get(0);
        return (List<Object>) InteractionScenario.invoke(answer, "getResults");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mainMenu() {
        try {
            return (Map<String, Object>) InteractionScenario.field(mca("client.gui.MCAScreens"), "buttons");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    /** Takes Talk out of MCA's main layout and returns the layout as it was. */
    private static Object withoutTalkButton() {
        Object[] all = (Object[]) mainMenu().get("main");
        Object[] left = java.util.Arrays.stream(all)
                .filter(button -> !"gui.button.talk".equals(InteractionScenario.invoke(button, "identifier")))
                .toArray(size -> (Object[]) java.lang.reflect.Array.newInstance(all.getClass().getComponentType(), size));
        if (left.length != all.length - 1) {
            throw new AssertionError("MCA's main menu has no single Talk button");
        }
        mainMenu().put("main", left);
        return all;
    }

    /** True when the line on screen is the given message, whichever name it was given. */
    private boolean says(String key) {
        String[] parts = net.minecraft.client.resources.language.I18n.get(key, "\u0001").split("\u0001");
        for (String part : parts) {
            if (!phrase().contains(part)) {
                return false;
            }
        }
        return !phrase().isEmpty();
    }

    private static Object question(String id) {
        return InteractionScenario.invoke(mca("resources.Dialogues"), "getQuestion", id);
    }

    /** One of MCA's singletons, under whichever package root this MCA uses. */
    private static Object mca(String name) {
        for (String root : List.of("net.conczin.mca", "forge.net.conczin.mca", "forge.net.mca", "net.mca")) {
            try {
                return Class.forName(root + "." + name).getMethod("getInstance").invoke(null);
            } catch (ClassNotFoundException next) {
                // another MCA package root
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }
        throw new AssertionError("MCA's " + name + " was not found");
    }

    /** A villager who asked nothing must not act on an answer, and nobody may answer a question twice. */
    private void forged() {
        s.add("forged answer: to a villager who asked nothing", () -> {
            setFatigue(1, 0);
            sendAnswer(s.villagerId(1), "greet", "short");
        }, () -> true, 20);
        check("forged answer: the other villager did not react", () -> !pendingApi() || fatigueOf(1) == 0);
        s.add("forged answer: a question this villager did not ask", () -> {
            setFatigue(0, 0);
            sendAnswer(s.villagerId(0), "greet", "short");
            sendAnswer(s.villagerId(0), "greet", "short");
        }, () -> true, 20);
        check("forged answer: the villager did not react", () -> !pendingApi() || fatigueOf(0) == 0);
    }

    // ---------------------------------------------------------------- steps

    private void openTalk(String name) {
        s.open(STYLE, 0);
        s.add(name + ": wait for an answer", () -> {
        }, () -> settled() || ticksOut(), 10, 160);
        observe(name);
    }

    private int waited;

    private boolean ticksOut() {
        if (++waited > PAST_TIMEOUT) {
            waited = 0;
            return true;
        }
        return false;
    }

    private void expectChoices(String name) {
        check(name + ": real choices, no Retry", () -> !question().isEmpty() && !rows().contains("talk_retry")
                && !rows().contains("start_talk") && !rows().contains("talk_loading"));
        checkPending(name);
    }

    /** MCA 7.8.6 accepts an answer only to the question it has on record; ours must be that question. */
    private void checkPending(String name) {
        check(name + ": MCA is waiting for the question on screen", () -> !pendingApi() || question().isEmpty()
                || pending(question()));
    }

    /** MCA may open with a greeting or a question of its own, and offer its main menu only after a reply. */
    private void pastGreeting(String name) {
        for (int turn = 1; turn <= 3; turn++) {
            s.settle(name + ": let the opening settle", 15);
            s.add(name + ": reply to MCA's opening, turn " + turn, () -> {
                before = question();
                if (!before.equals("main") && !answers().isEmpty()) {
                    s.focusCinematic(answers().get(0));
                    s.key(GLFW.GLFW_KEY_ENTER);
                }
            }, () -> question().equals("main") || !question().equals(before) && !question().isEmpty(), 5, 160);
        }
        check(name + ": MCA's main menu follows its opening", () -> "main".equals(question()));
        checkPending(name + ": after the opening");
    }

    private void nativeReply(String answer) {
        s.add("native reply: remember the state before " + answer, () -> {
            before = question() + phrase();
            fatigueBefore = fatigueOf(0);
        }, () -> true, 1);
        choose(answer);
        s.settle("native reply: " + answer + " answered", 50);
        observe("native reply " + answer);
        check("native reply " + answer + ": the server acted on it",
                () -> !before.equals(question() + phrase()) || fatigueOf(0) != fatigueBefore);
        check("native reply " + answer + ": choices again afterwards", () -> !question().isEmpty()
                && !rows().contains("talk_retry"));
        checkPending("native reply " + answer);
    }

    private void choose(String answer) {
        s.settle("let the menu settle before " + answer, 12);
        s.add("choose " + answer, () -> {
            try {
                s.focusCinematic(answer);
                s.key(GLFW.GLFW_KEY_ENTER);
            } catch (AssertionError missing) {
                failures.add("choose " + answer + ": " + missing.getMessage());
            }
        }, () -> true, 3);
    }

    private void chooseAny(String name) {
        s.settle(name + ": let the page settle", 15);
        s.add(name + ": choose the first real reply", () -> {
            before = question() + phrase();
            for (String id : answers()) {
                if (!id.equals("back") && !id.isEmpty()) {
                    note(name + ": " + question() + " -> " + id);
                    s.focusCinematic(id);
                    s.key(GLFW.GLFW_KEY_ENTER);
                    return;
                }
            }
            failures.add(name + ": no reply offered on " + question());
        }, () -> true, 50);
        observe(name);
        check(name + ": the conversation moved on", () -> !before.equals(question() + phrase()));
        checkPending(name);
    }

    private void pressTalkRow(String name) {
        s.add(name, () -> {
            Map.Entry<Object, Integer> row = row("start_talk");
            if (row == null) {
                failures.add(name + ": no row to talk again; rows=" + rows());
                return;
            }
            try {
                Object gui = gui();
                InteractionScenario.invoke(InteractionScenario.field(gui, "motion"), "completeReveal");
                InteractionScenario.set(gui, "selectedCategoryId", row.getKey());
                InteractionScenario.set(gui, "focusedOptionIndex", row.getValue());
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
            s.key(GLFW.GLFW_KEY_ENTER);
        }, () -> true, 5);
    }

    private void fatigue(int value) {
        s.add("set the villager's interaction fatigue to " + value, () -> setFatigue(0, value), () -> true, 1);
    }

    private void observe(String name) {
        s.add("observe " + name, () -> note(name + ": question=" + question() + " state=" + talkState() + " inits="
                + inits() + " rows=" + rows() + " fatigue=" + fatigueOf(0) + " spoken=\"" + phrase() + "\""), () -> true, 1);
    }

    private void check(String name, java.util.function.BooleanSupplier holds) {
        s.add("check " + name, () -> {
            boolean ok = holds.getAsBoolean();
            note((ok ? "  ok   " : "  FAIL ") + name);
            if (!ok) {
                failures.add(name + " [question=" + question() + " state=" + talkState() + " rows=" + rows() + "]");
            }
        }, () -> true, 1);
    }

    private void note(String line) {
        report.add(line);
    }

    // ---------------------------------------------------------------- what the player sees

    private boolean settled() {
        return !question().isEmpty();
    }

    private String question() {
        Screen screen = s.interactScreen();
        if (screen == null) {
            return "";
        }
        try {
            return InteractionScenario.field(screen, "dialogQuestionId") instanceof String id ? id : "";
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private String phrase() {
        try {
            Screen screen = s.interactScreen();
            Object spoken = screen == null ? null : InteractionScenario.field(screen, "mcaconversations$questionComponent");
            return spoken instanceof net.minecraft.network.chat.FormattedText text ? text.getString() : "";
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private Object gui() throws ReflectiveOperationException {
        return InteractionScenario.field(s.interactScreen(), "mcaconversations$cinematic");
    }

    private Map.Entry<Object, Integer> row(String id) {
        try {
            Object snapshot = s.interactScreen() == null ? null : InteractionScenario.field(gui(), "lastSnapshot");
            if (snapshot != null) {
                for (Map.Entry<?, ?> category : ((Map<?, ?>) InteractionScenario.invoke(snapshot, "optionsByCategory"))
                        .entrySet()) {
                    List<?> options = (List<?>) category.getValue();
                    for (int i = 0; i < options.size(); i++) {
                        if (id.equals(InteractionScenario.invoke(options.get(i), "id"))) {
                            return Map.entry(category.getKey(), i);
                        }
                    }
                }
            }
            return null;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    /** The talk rows and labels on screen; "talk_retry" stands for the Retry label itself. */
    private List<String> rows() {
        List<String> out = new ArrayList<>();
        try {
            Object snapshot = s.interactScreen() == null ? null : InteractionScenario.field(gui(), "lastSnapshot");
            if (snapshot == null) {
                return out;
            }
            for (Object options : ((Map<?, ?>) InteractionScenario.invoke(snapshot, "optionsByCategory")).values()) {
                for (Object option : (List<?>) options) {
                    String id = String.valueOf(InteractionScenario.invoke(option, "id"));
                    if (id.startsWith("talk_") || id.equals("start_talk")) {
                        out.add(id);
                        Object label = InteractionScenario.invoke(option, "label");
                        if (label instanceof net.minecraft.network.chat.Component text && text.getContents()
                                instanceof net.minecraft.network.chat.contents.TranslatableContents key) {
                            out.add(key.getKey().substring(key.getKey().lastIndexOf('.') + 1));
                        }
                    }
                }
            }
            return out;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private List<String> answers() {
        try {
            Object raw = InteractionScenario.field(s.interactScreen(), "dialogAnswers");
            List<String> out = new ArrayList<>();
            if (raw instanceof List<?> list) {
                list.forEach(id -> out.add(String.valueOf(id)));
            }
            return out;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Object host() {
        try {
            return Class.forName("dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator")
                    .getMethod("activeHost").invoke(null);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static String talkState() {
        Object host = host();
        return host == null ? "none" : String.valueOf(InteractionScenario.invoke(host, "talkState"));
    }

    private static boolean sendObserved() {
        try {
            return (boolean) Class.forName("dev.otectus.mcaconversations.conversation.TalkInitDispatch")
                    .getMethod("observed").invoke(null);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static String inits() {
        Object host = host();
        return host == null ? "-" : String.valueOf(InteractionScenario.invoke(host, "initSentCount"));
    }

    private void sendAnswer(UUID villager, String question, String answer) {
        try {
            Class.forName("dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge")
                    .getMethod("sendMcaDialogueAnswer", Screen.class, UUID.class, String.class, String.class)
                    .invoke(null, s.interactScreen(), villager, question, answer);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    // ---------------------------------------------------------------- what the server holds

    private Object memories(int who) {
        return InteractionScenario.invoke(InteractionScenario.invoke(s.villager(who), "getVillagerBrain"),
                "getMemoriesForPlayer", s.player());
    }

    private void setFatigue(int who, int value) {
        s.onServer(() -> InteractionScenario.invoke(memories(who), "setInteractionFatigue", value));
    }

    private int fatigueOf(int who) {
        if (s.mc().getSingleplayerServer() == null) {
            return -1;
        }
        return s.onServer(() -> (Integer) InteractionScenario.invoke(memories(who), "getInteractionFatigue"));
    }

    private boolean pendingApi() {
        if (s.mc().getSingleplayerServer() == null) {
            return false; // unknown from here
        }
        return s.onServer(() -> {
            for (Method method : InteractionScenario.invoke(s.villager(0), "getInteractions").getClass().getMethods()) {
                if (method.getName().equals("isQuestionPending")) {
                    return true;
                }
            }
            return false;
        });
    }

    private boolean pending(String question) {
        return s.onServer(() -> (Boolean) InteractionScenario.invoke(
                InteractionScenario.invoke(s.villager(0), "getInteractions"), "isQuestionPending", s.player(), question));
    }
}
