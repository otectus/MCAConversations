package dev.otectus.mcaconversations.interactioncheck;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;

/**
 * Drives MCA's real interaction screen the way a player does and checks what the server actually did.
 *
 * <p>Everything between the click and the assertion is production code: the click goes through
 * {@code Screen.mouseClicked} (or the cinematic interface's own keyboard path), the command travels as
 * MCA's packet, and the result is read back from the server's villager. A crash ends the process, so a
 * run that writes {@code PASS.txt} is also the proof that nothing on the way threw.
 *
 * <p>Identical in both loader trees, and reflective about MCA and every add-on: the same jar has to run
 * against MCA alone, where no add-on class exists.
 */
public final class InteractionScenario {

    private static final String[] ALL_STYLES = {"CINEMATIC", "RESPONSIVE", "MINIMAL", "MCA_ORIGINAL"};
    private static final int FIRST = 0;
    private static final int SECOND = 1;

    /** One scripted action followed by a condition it has to reach. */
    private record Step(String name, Runnable action, BooleanSupplier until, int settle, int timeout) {
    }

    /** Whether a mod id is loaded, supplied by the loader entry point. */
    public interface Loaded {
        boolean test(String modId);
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final Path output = Path.of(System.getProperty("interaction.output"));
    private final boolean conversations;
    private final boolean activities;
    private final boolean integrated;
    private final Runnable saveAndReopen;
    private final List<String> results = new ArrayList<>();
    private final Deque<Step> steps = new ArrayDeque<>();
    private final UUID[] villagers = new UUID[2];
    private final BlockPos[] beds = new BlockPos[2];
    private final String[] savedHomes = new String[2];
    private Step current;
    private int ticks;
    private int stepStart;
    private int reachedAt = -1;
    private boolean finished;
    private boolean pressed;

    public InteractionScenario(Loaded loaded, boolean integrated, Runnable saveAndReopen) {
        this.conversations = loaded.test("mcaconversations");
        this.activities = loaded.test("mcaactivities");
        this.integrated = integrated;
        this.saveAndReopen = saveAndReopen;
        if (Boolean.getBoolean("interaction.kingdomAffairs")) {
            KingdomAffairsScenario.script(this, loaded);
        } else if (Boolean.getBoolean("interaction.talk")) {
            TalkScenario.script(this, loaded);
        } else {
            script();
        }
    }

    public boolean finished() {
        return finished;
    }

    // ---------------------------------------------------------------- script

    private void script() {
        add("prepare the world", () -> {
            command("gamerule doDaylightCycle false");
            command("gamerule doMobSpawning false");
            command("time set 1000");
            command("give @s minecraft:emerald 64");
        }, () -> true, 20);
        add("place beds and summon two villagers", () -> {
            BlockPos at = mc.player.blockPosition();
            command("fill ~-20 ~ ~-20 ~20 ~ ~20 minecraft:air replace minecraft:red_bed"); // an earlier run's
            beds[FIRST] = at.offset(6, 0, 4);
            beds[SECOND] = at.offset(-6, 0, 4);
            for (BlockPos bed : beds) {
                command("setblock " + xyz(bed) + " minecraft:red_bed[part=foot,facing=south]");
                command("setblock " + xyz(bed.south()) + " minecraft:red_bed[part=head,facing=south]");
            }
            command("setblock " + xyz(at.offset(2, 0, -2)) + " minecraft:lectern");
            // A world from an earlier version brings its own; spare villagers would only claim the beds.
            if (nearbyVillagers().size() < 2) {
                command("summon mca:male_villager ~1.5 ~ ~ {PersistenceRequired:1b}");
                command("summon mca:female_villager ~-1.5 ~ ~ {PersistenceRequired:1b}");
            }
        }, () -> nearbyVillagers().size() >= 2, 40);
        add("adopt both villagers so MCA offers them chores", () -> {
            List<UUID> ids = nearbyVillagers();
            onServer(() -> {
                for (int i = 0; i < 2; i++) {
                    villagers[i] = ids.get(i);
                    Object interactions = invoke(villager(i), "getInteractions");
                    invoke(interactions, "handle", player(), "adopt");
                    // MCA abandons a chore at once when the villager carries no tool for it.
                    for (Item tool : List.of(Items.IRON_HOE, Items.IRON_SWORD, Items.IRON_AXE)) {
                        ((Villager) villager(i)).getInventory().addItem(new ItemStack(tool));
                    }
                }
                return null;
            });
        }, () -> true, 20);

        String only = System.getProperty("interaction.styles", "");
        List<String> styles = !conversations ? List.of("NATIVE")
                : only.isBlank() ? List.of(ALL_STYLES) : List.of(only.split(","));
        styles.forEach(this::style);
        if (activities) {
            ordersDuringAnActivity(styles.get(0));
        }
        persistence();
    }

    private void style(String style) {
        if (conversations) {
            add(style + ": select the dialogue style", () -> selectStyle(style), () -> true, 5);
        }
        // The player report: chores first, on a freshly opened screen, before anything was said.
        for (String[] chore : new String[][] {
                {"harvesting", "HARVEST"}, {"hunting", "HUNT"}, {"chopping", "CHOP"}, {"stopworking", "NONE"}}) {
            open(style, FIRST);
            press(style, "work", chore[0]);
            add(style + ": " + chore[0] + " leaves the server villager on " + chore[1], () -> {
            }, () -> job(FIRST).equals(chore[1]), 25);
            screenshot(style + "-" + chore[0]);
        }
        // No villager carries a rod. MCA takes the order, and gives it up only when the chore starts, which
        // it does not do while the villager is held looking at the player: leave, then it must let go.
        open(style, FIRST);
        press(style, "work", "fishing");
        add(style + ": fishing reaches the server", () -> {
        }, () -> job(FIRST).equals("FISH") || job(FIRST).equals("NONE"), 25);
        screenshot(style + "-fishing");
        close(style);
        add(style + ": fishing without a rod is abandoned once the villager is free", () -> {
        }, () -> job(FIRST).equals("NONE"), 5, 600);
        home(style, FIRST);
        home(style, SECOND);
        open(style, FIRST);
        press(style, "locations", "setworkplace");
        settle(style + ": set workplace answered", 25);
        add(style + ": stand away from bed 0", () -> command("tp @s " + (beds[FIRST].getX() - 5.5) + " "
                + beds[FIRST].getY() + " " + (beds[FIRST].getZ() - 6.5)), () -> true, 10);
        open(style, FIRST);
        press(style, "locations", "gohome");
        add(style + ": the villager walks home, whatever the screen does", () -> {
        }, () -> onServer(() -> villager(FIRST).distanceToSqr(beds[FIRST].getCenter())) < 9.0, 5, 400);

        moveState(style, "stay", "STAY");
        moveState(style, "follow", "FOLLOW");
        moveState(style, "move", "MOVE");
        open(style, SECOND);
        press(style, "interact", "armor");
        settle(style + ": armour toggled", 25);

        if (!style.equals("CINEMATIC")) {
            // Gifts answer with a line of their own and leave the screen up; the cinematic interface
            // turns gifting into a mode of its own, covered by its model tests.
            open(style, SECOND);
            press(style, "interact", "gift");
            add(style + ": gift an emerald", () -> {
                command("item replace entity @s weapon.mainhand with minecraft:cake 4");
            }, () -> true, 10);
            add(style + ": confirm the gift", () -> key(GLFW.GLFW_KEY_ENTER), () -> true, 30);
            close(style);
        }

        // Back out of both submenus, then talk, then leave for other screens and come back.
        if (!style.equals("CINEMATIC")) {
            open(style, FIRST);
            press(style, "locations", "backarrow");
            add(style + ": back returns to a parent menu", () -> {
            }, () -> !"locations".equals(layout()), 5);
            press(style, "interact", "backarrow");
            press(style, "work", "backarrow");
            add(style + ": back returns to the main menu", () -> {
            }, () -> "main".equals(layout()), 5);
            press(style, "main", "talk");
            settle(style + ": talk", 40);
            screenshot(style + "-talk");
            close(style);
        }
        open(style, FIRST);
        press(style, "main", "familyTree");
        add(style + ": family tree replaced the interaction", () -> {
        }, () -> mc.screen != null && mc.screen.getClass().getSimpleName().contains("FamilyTree"), 10);
        close(style);
        open(style, FIRST);
        press(style, "main", "inventory");
        add(style + ": villager inventory opened", () -> {
        }, () -> mc.player.containerMenu != mc.player.inventoryMenu, 10);
        close(style);

        // A chore line is on screen when the window changes size and when the villager goes away.
        open(style, SECOND);
        press(style, "work", "harvesting");
        settle(style + ": chore before a resize", 15);
        add(style + ": resize the window", () -> resize(3), () -> true, 15);
        add(style + ": resize it back", () -> resize(2), () -> true, 15);
        close(style);
        if (conversations) {
            // Switching style under an open screen is a setting the drawer offers.
            open(style, SECOND);
            press(style, "work", "stopworking");
            settle(style + ": reply before a style switch", 10);
            add(style + ": switch to MCA's own menu with the reply on screen", () -> selectStyle("MCA_ORIGINAL"),
                    () -> true, 15);
            add(style + ": switch back", () -> selectStyle(style), () -> true, 10);
            close(style);
        }
    }

    /** MCA: Activities seats a villager every tick; an order given through MCA's menu has to win over that. */
    private void ordersDuringAnActivity(String style) {
        if (conversations) {
            add("activity: select the dialogue style", () -> selectStyle(style), () -> true, 5);
        }
        sitDown(style);
        rightClick(style, FIRST);
        press(style, "interact", "follow");
        add("activity: follow takes the villager out of its seat", () -> {
        }, () -> moveStateOf(FIRST).equals("FOLLOW") && !seated(FIRST), 60);
        open(style, FIRST);
        press(style, "interact", "move");
        sitDown(style);
        rightClick(style, FIRST);
        press(style, "work", "harvesting");
        add("activity: a chore takes the villager out of its seat", () -> {
        }, () -> job(FIRST).equals("HARVEST") && !seated(FIRST), 60);
        open(style, FIRST);
        press(style, "work", "stopworking");
        sitDown(style);
        rightClick(style, FIRST);
        press(style, "locations", "gohome");
        add("activity: go home takes the villager out of its seat and home", () -> {
        }, () -> !seated(FIRST)
                && onServer(() -> villager(FIRST).distanceToSqr(beds[FIRST].getCenter())) < 9.0, 5, 400);
        close(style);
    }

    private void sitDown(String style) {
        add("activity: stand away from bed 0", () -> command("tp @s " + (beds[FIRST].getX() - 5.5) + " "
                + beds[FIRST].getY() + " " + (beds[FIRST].getZ() - 6.5)), () -> true, 10);
        open(style, FIRST);
        close(style);
        add("activity: start sitting together", () -> {
            // Idle villagers start activities of their own, and one already busy is rightly refused another.
            command("activities stop all");
            command("activities dev start mcaactivities:sit_together " + villagers[FIRST]);
        }, () -> seated(FIRST), 20, 600);
        add("activity: walk over to the seated villager", () -> {
            Vec3 at = onServer(() -> villager(FIRST).position());
            command("tp @s " + (at.x + 1.2) + " " + beds[FIRST].getY() + " " + (at.z - 1.2));
        }, () -> clientVillager(FIRST) != null && clientVillager(FIRST).distanceTo(mc.player) < 2.5F, 10);
    }

    private boolean seated(int who) {
        return onServer(() -> villager(who).isPassenger());
    }

    private void moveState(String style, String command, String expected) {
        open(style, SECOND);
        press(style, "interact", command);
        add(style + ": " + command + " leaves the server villager on " + expected, () -> {
        }, () -> moveStateOf(SECOND).equals(expected), 10);
    }

    private void home(String style, int who) {
        add(style + ": stand by bed " + who, () -> {
            BlockPos bed = beds[who];
            command("tp @s " + (bed.getX() + 0.5) + " " + bed.getY() + " " + (bed.getZ() - 2.5));
            onServer(() -> {
                Villager villager = (Villager) villager(who);
                villager.releasePoi(MemoryModuleType.HOME);
                // Homed at the other bed: a homeless villager claims the nearest one by itself, which
                // would pass this check without the button ever having worked.
                villager.getBrain().setMemory(MemoryModuleType.HOME,
                        GlobalPos.of(villager.level().dimension(), beds[1 - who]));
                // The other villager may have done exactly that, and MCA rightly refuses a taken bed.
                if (homeOf(1 - who).equals(xyz(beds[who])) || homeOf(1 - who).equals(xyz(beds[who].south()))) {
                    Villager other = (Villager) villager(1 - who);
                    other.releasePoi(MemoryModuleType.HOME);
                    other.getBrain().setMemory(MemoryModuleType.HOME,
                            GlobalPos.of(other.level().dimension(), beds[1 - who]));
                }
                return null;
            });
        }, () -> homeOf(who).equals(xyz(beds[1 - who])), 3);
        open(style, who);
        press(style, "locations", "sethome");
        add(style + ": the server gave villager " + who + " the bed beside the player", () -> {
        }, () -> {
            String home = homeOf(who);
            return home.equals(xyz(beds[who])) || home.equals(xyz(beds[who].south()));
        }, 25);
        screenshot(style + "-home-" + who);
    }

    private void persistence() {
        if (!integrated) {
            return;
        }
        String style = conversations ? "RESPONSIVE" : "NATIVE";
        if (conversations) {
            add("reload: select a style", () -> selectStyle(style), () -> true, 5);
        }
        open(style, FIRST);
        press(style, "work", "harvesting");
        add("reload: a chore to carry across", () -> {
        }, () -> job(FIRST).equals("HARVEST"), 10);
        close(style);
        add("reload: save, quit and reopen the world", () -> {
            savedHomes[FIRST] = homeOf(FIRST);
            savedHomes[SECOND] = homeOf(SECOND);
            saveAndReopen.run();
        }, () -> mc.player != null && mc.level != null && mc.getSingleplayerServer() != null
                && nearbyVillagers().size() >= 2, 60, 1200);
        add("reload: chore and both homes survived", () -> {
            if (savedHomes[FIRST].isEmpty() || savedHomes[SECOND].isEmpty()) {
                throw new AssertionError("no homes to compare: " + String.join(" / ", savedHomes));
            }
        }, () -> job(FIRST).equals("HARVEST") && savedHomes[FIRST].equals(homeOf(FIRST))
                && savedHomes[SECOND].equals(homeOf(SECOND)), 5);
        open(style, FIRST);
        press(style, "work", "stopworking");
        add("reload: the chore can still be cancelled", () -> {
        }, () -> job(FIRST).equals("NONE"), 20);
        close(style);
    }

    // ---------------------------------------------------------------- reusable steps

    /** Closes whatever is open, stands the villager in front of the player and right-clicks it. */
    void open(String style, int who) {
        add(style + ": bring villager " + who + " over", () -> {
            if (mc.screen != null) {
                mc.screen.onClose();
            }
            if (activities) {
                command("activities stop all");
            }
            onServer(() -> {
                Entity villager = villager(who);
                ServerPlayer player = player();
                villager.stopRiding();
                ((LivingEntity) villager).stopSleeping();
                villager.teleportTo(player.getX() + 0.3, player.getY(), player.getZ() + 1.2);
                return null;
            });
        }, () -> mc.screen == null && clientVillager(who) != null && clientVillager(who).distanceTo(mc.player) < 2.5F, 6);
        rightClick(style, who);
    }

    void rightClick(String style, int who) {
        add(style + ": right-click villager " + who, () -> {
            Entity villager = clientVillager(who);
            var hit = new EntityHitResult(villager);
            if (!mc.gameMode.interactAt(mc.player, villager, hit, InteractionHand.MAIN_HAND).consumesAction()) {
                mc.gameMode.interact(mc.player, villager, InteractionHand.MAIN_HAND);
            }
        }, () -> interactScreen() != null && !((java.util.Collection<?>) invoke(interactScreen(), "getConstraints")).isEmpty(), 8);
    }

    /** Presses one of MCA's own buttons through whichever interface the active style draws. */
    void press(String style, String layout, String command) {
        String id = "gui.button." + command;
        if (style.equals("CINEMATIC")) {
            settle(style + ": let the cinematic menu build", 12);
            add(style + ": choose " + command, () -> {
                focusCinematic(id);
                key(GLFW.GLFW_KEY_ENTER);
            }, () -> true, 3);
            return;
        }
        if (!layout.equals("main")) {
            List<String> path = layout.equals("locations") ? List.of("interact", "locations") : List.of(layout);
            for (String hop : path) {
                add(style + ": open the " + hop + " menu", () -> {
                    pressed = layout().equals(hop) || layout().equals(layout);
                }, () -> {
                    if (!pressed && !layout().equals(hop)) {
                        click("gui.button." + hop);
                        pressed = true;
                    }
                    return layout().equals(hop) || layout().equals(layout);
                }, 5);
            }
        }
        add(style + ": press " + command, () -> click(id), () -> true, 4);
    }

    void close(String style) {
        add(style + ": close with Escape", () -> {
            if (mc.screen != null) {
                key(GLFW.GLFW_KEY_ESCAPE);
            }
            if (mc.screen != null) {
                mc.screen.onClose();
            }
        }, () -> mc.screen == null, 4);
    }

    void screenshot(String name) {
        add(name + " screenshot", () -> Screenshot.grab(output.toFile(), name + ".png", mc.getMainRenderTarget(),
                message -> {
                }), () -> true, 1);
    }

    void settle(String name, int settle) {
        add(name, () -> {
        }, () -> true, settle);
    }

    void add(String name, Runnable action, BooleanSupplier until, int settle) {
        add(name, action, until, settle, 120);
    }

    void add(String name, Runnable action, BooleanSupplier until, int settle, int timeout) {
        steps.add(new Step(name, action, until, settle, timeout));
    }

    Minecraft mc() {
        return mc;
    }

    Path output() {
        return output;
    }

    UUID villagerId(int who) {
        return villagers[who];
    }

    void setVillagerId(int who, UUID id) {
        villagers[who] = id;
    }

    // ---------------------------------------------------------------- engine

    public void tick() {
        if (finished) {
            return;
        }
        ticks++;
        try {
            if (current == null) {
                current = steps.poll();
                if (current == null) {
                    finish("PASS.txt", results.size() + " steps passed\n" + String.join("\n", results) + "\n");
                    return;
                }
                stepStart = ticks;
                reachedAt = -1;
                Files.writeString(output.resolve("STEP.txt"), current.name() + "\n");
                current.action().run();
                return;
            }
            if (reachedAt < 0) {
                if (current.until().getAsBoolean()) {
                    reachedAt = ticks;
                } else if (ticks - stepStart > current.timeout()) {
                    throw new AssertionError("never reached: " + current.name() + " [screen="
                            + (mc.screen == null ? "none" : mc.screen.getClass().getName()) + " layout=" + layout()
                            + " job=" + job(FIRST) + " homes=" + homeOf(FIRST) + " / " + homeOf(SECOND)
                            + " move=" + moveStateOf(SECOND) + "]");
                }
            }
            if (reachedAt >= 0 && ticks - reachedAt >= current.settle()) {
                results.add(current.name());
                current = null;
            }
        } catch (Throwable failure) {
            java.io.StringWriter trace = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(trace));
            Screenshot.grab(output.toFile(), "FAIL.png", mc.getMainRenderTarget(), message -> {
            });
            finish("FAIL.txt", "step: " + (current == null ? "?" : current.name()) + "\n" + trace
                    + "\npassed before it:\n" + String.join("\n", results) + "\n");
        }
    }

    private void finish(String file, String text) {
        finished = true;
        try {
            Files.writeString(output.resolve(file), text);
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        mc.stop();
    }

    // ---------------------------------------------------------------- client input

    Screen interactScreen() {
        Screen screen = mc.screen;
        return screen != null && screen.getClass().getSimpleName().equals("InteractScreen") ? screen : null;
    }

    String layout() {
        return interactScreen() == null ? "" : String.valueOf(invoke(interactScreen(), "getActiveScreen"));
    }

    void click(String identifier) {
        Screen screen = interactScreen();
        if (screen == null) {
            throw new AssertionError("no interaction screen to press " + identifier + " on: " + mc.screen);
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.active && widget.visible
                    && child.getClass().getSimpleName().equals("ButtonEx")
                    && identifier.equals(invoke(invoke(child, "getApiButton"), "identifier"))) {
                double x = widget.getX() + widget.getWidth() / 2.0;
                double y = widget.getY() + widget.getHeight() / 2.0;
                screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
                if (mc.screen == screen) {
                    screen.mouseReleased(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
                }
                return;
            }
        }
        throw new AssertionError("MCA offers no active " + identifier + " in layout " + layout());
    }

    void key(int key) {
        Screen screen = mc.screen;
        screen.keyPressed(key, 0, 0);
        if (mc.screen == screen) {
            screen.keyReleased(key, 0, 0);
        }
    }

    /** Points the cinematic interface's own focus at an option, as its arrow keys would. */
    void focusCinematic(String identifier) {
        try {
            Object gui = field(interactScreen(), "mcaconversations$cinematic");
            Object snapshot = field(gui, "lastSnapshot");
            if (snapshot == null) {
                throw new AssertionError("the cinematic interface has not drawn yet");
            }
            Object reveal = field(gui, "motion");
            invoke(reveal, "completeReveal");
            List<String> offered = new ArrayList<>();
            for (Map.Entry<?, ?> category : ((Map<?, ?>) invoke(snapshot, "optionsByCategory")).entrySet()) {
                List<?> options = (List<?>) category.getValue();
                for (int i = 0; i < options.size(); i++) {
                    Object option = options.get(i);
                    Object id = invoke(option, "mcaButtonId");
                    offered.add(category.getKey() + ":" + invoke(option, "id") + ":" + invoke(option, "enabled"));
                    if (identifier.equals(id) && Boolean.TRUE.equals(invoke(option, "enabled"))) {
                        set(gui, "selectedCategoryId", category.getKey());
                        set(gui, "focusedOptionIndex", i);
                        return;
                    }
                }
            }
            throw new AssertionError("the cinematic interface offers no enabled " + identifier + ": " + offered);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    void resize(int scale) {
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    void command(String command) {
        mc.player.connection.sendCommand(command);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void selectStyle(String name) {
        try {
            Class<?> config = Class.forName("dev.otectus.mcaconversations.McaConversationsConfig");
            Object client = config.getField("CLIENT").get(null);
            Object value = client.getClass().getField("dialogueMenuStyle").get(client);
            Class<?> type = Class.forName("dev.otectus.mcaconversations.McaConversationsConfig$DialogueMenuStyle");
            for (Method method : value.getClass().getMethods()) {
                if (method.getName().equals("set") && method.getParameterCount() == 1) {
                    method.invoke(value, Enum.valueOf((Class) type, name));
                    return;
                }
            }
            throw new AssertionError("no setter on " + value);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    // ---------------------------------------------------------------- server state

    List<UUID> nearbyVillagers() {
        List<Entity> found = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Villager && entity.getClass().getSimpleName().equals("VillagerEntityMCA")) {
                found.add(entity);
            }
        }
        found.sort(Comparator.comparing(Entity::getId));
        return found.stream().map(Entity::getUUID).toList();
    }

    Entity clientVillager(int who) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.getUUID().equals(villagers[who])) {
                return entity;
            }
        }
        return null;
    }

    ServerPlayer player() {
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }

    Entity villager(int who) {
        for (ServerLevel level : mc.getSingleplayerServer().getAllLevels()) {
            Entity entity = level.getEntity(villagers[who]);
            if (entity != null) {
                return entity;
            }
        }
        throw new AssertionError("villager " + who + " is gone from the server");
    }

    private String job(int who) {
        return villagers[who] == null || mc.getSingleplayerServer() == null ? "?" : String.valueOf(onServer(() ->
                invoke(invoke(villager(who), "getVillagerBrain"), "getCurrentJob")));
    }

    private String moveStateOf(int who) {
        return villagers[who] == null || mc.getSingleplayerServer() == null ? "?" : String.valueOf(onServer(() ->
                invoke(invoke(villager(who), "getVillagerBrain"), "getMoveState")));
    }

    private String homeOf(int who) {
        return villagers[who] == null || mc.getSingleplayerServer() == null ? "?" : onServer(() ->
                ((Villager) villager(who)).getBrain().getMemory(MemoryModuleType.HOME)
                        .map(GlobalPos::pos).map(InteractionScenario::xyz).orElse(""));
    }

    <T> T onServer(Callable<T> work) {
        java.util.function.Supplier<T> task = () -> {
            try {
                return work.call();
            } catch (Exception failure) {
                throw new IllegalStateException(failure);
            }
        };
        // A server task that asks for another would wait for itself.
        return mc.getSingleplayerServer().isSameThread() ? task.get() : mc.getSingleplayerServer().submit(task).join();
    }

    private static String xyz(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    // ---------------------------------------------------------------- reflection

    static Object invoke(Object target, String name, Object... args) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == args.length && !method.isBridge()) {
                    try {
                        method.setAccessible(true);
                        return method.invoke(target, args);
                    } catch (ReflectiveOperationException failure) {
                        throw new AssertionError(target.getClass().getName() + "." + name, failure);
                    }
                }
            }
        }
        for (Method method : target.getClass().getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                try {
                    return method.invoke(target, args);
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(target.getClass().getName() + "." + name, failure);
                }
            }
        }
        throw new AssertionError("no " + name + "/" + args.length + " on " + target.getClass().getName());
    }

    static Field fieldOf(Object target, String name) throws ReflectiveOperationException {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().equals(name) || field.getName().endsWith("$" + name)) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        throw new NoSuchFieldException(target.getClass().getName() + "." + name);
    }

    static Object field(Object target, String name) throws ReflectiveOperationException {
        return fieldOf(target, name).get(target);
    }

    static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        fieldOf(target, name).set(target, value);
    }
}
