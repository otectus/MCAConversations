package dev.otectus.mcaconversations.conversation;

import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/**
 * The player and villager behind a synchronous MCA dialogue lookup.
 *
 * <p>MCA's {@code Dialogues.getQuestion(String)} receives only a question name, so it cannot tell
 * whose page it is building. The {@code "chat"} redirect into the Conversations hub must know: for a
 * villager Townstead owns, the hub would be filtered empty, and the redirect would already have
 * thrown away MCA's own Chat page. So every server path that can reach that lookup opens a scope
 * naming the real pair, and the redirect happens only inside one.
 *
 * <p>Scopes nest and are thread-confined. Each carries the server tick it was opened on, so a scope
 * left behind by an exception thrown through a mixin (which has no {@code finally}) is recognised as
 * stale on the next tick and ignored, never reused for another pair.
 */
public final class DialoguePairScope implements AutoCloseable {

    private record Pair(@Nullable ServerPlayer player, UUID villager, long tick, java.util.function.LongSupplier clock) {
    }

    private static final ThreadLocal<Deque<Pair>> STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private final boolean pushed;

    private DialoguePairScope(boolean pushed) {
        this.pushed = pushed;
    }

    /** Opens a scope for this pair. Close it in {@code finally} (try-with-resources). */
    public static DialoguePairScope open(@Nullable ServerPlayer player, @Nullable UUID villager) {
        if (player == null || villager == null || player.getServer() == null) {
            return new DialoguePairScope(false);
        }
        net.minecraft.server.MinecraftServer server = player.getServer();
        return openAt(player, villager, server::getTickCount);
    }

    /** Opens a scope stamped by {@code clock}; package-private so staleness is testable without a server. */
    static DialoguePairScope openAt(@Nullable ServerPlayer player, UUID villager, java.util.function.LongSupplier clock) {
        Deque<Pair> stack = STACK.get();
        long tick = clock.getAsLong();
        stack.removeIf(pair -> pair.clock().getAsLong() != pair.tick());
        stack.push(new Pair(player, villager, tick, clock));
        return new DialoguePairScope(true);
    }

    /** Opens a scope for a mixin HEAD whose RETURN calls {@link #closeCurrent()}. */
    public static void push(@Nullable ServerPlayer player, @Nullable UUID villager) {
        open(player, villager);
    }

    /** Closes the innermost scope (the mixin RETURN counterpart of {@link #push}). */
    public static void closeCurrent() {
        Deque<Pair> stack = STACK.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
    }

    /** The innermost live pair's player, or null outside a scope. */
    @Nullable
    public static ServerPlayer player() {
        Pair pair = current();
        return pair == null ? null : pair.player();
    }

    /** The innermost live pair's villager, or null outside a scope. */
    @Nullable
    public static UUID villager() {
        Pair pair = current();
        return pair == null ? null : pair.villager();
    }

    @Nullable
    private static Pair current() {
        Deque<Pair> stack = STACK.get();
        Pair pair = stack.peek();
        if (pair == null) {
            return null;
        }
        if (pair.clock().getAsLong() != pair.tick()) {
            stack.clear();
            return null;
        }
        return pair;
    }

    @Override
    public void close() {
        if (pushed) {
            closeCurrent();
        }
    }
}
