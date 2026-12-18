package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.supernatural.SupernaturalIdentityResolver;
import dev.otectus.mcaconversations.compat.vampirism.VampirismCompat;
import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@code /conversations compat vampirism|werewolves [status|explain]} diagnostics.
 *
 * <p>{@code status} is player-safe; {@code explain} requires permission level 2 and exposes only
 * non-private, public identity/faction resolution for the executing player.
 */
public final class SupernaturalCompatCommand {

    private static final double EXPLAIN_RADIUS = 12.0D;

    private SupernaturalCompatCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("compat")
                .then(Commands.literal("vampirism")
                        .executes(ctx -> statusVampirism(ctx.getSource()))
                        .then(Commands.literal("status").executes(ctx -> statusVampirism(ctx.getSource())))
                        .then(Commands.literal("explain")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> explain(ctx.getSource(), true))))
                .then(Commands.literal("werewolves")
                        .executes(ctx -> statusWerewolves(ctx.getSource()))
                        .then(Commands.literal("status").executes(ctx -> statusWerewolves(ctx.getSource())))
                        .then(Commands.literal("explain")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> explain(ctx.getSource(), false))));
    }

    private static int statusVampirism(CommandSourceStack source) {
        boolean loaded = VampirismCompat.isLoaded();
        String caps = VampirismCompat.capabilities().isEmpty()
                ? "none"
                : VampirismCompat.capabilities().stream().map(Enum::name).sorted().collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.compat.vampirism.status",
                String.valueOf(loaded),
                String.valueOf(McaConversationsConfig.vampirismEnabled()),
                String.valueOf(McaConversationsConfig.vampirismTopicsEnabled()),
                String.valueOf(McaConversationsConfig.vampirismNativeNpcDialogueEnabled()),
                caps), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int statusWerewolves(CommandSourceStack source) {
        boolean loaded = WerewolvesCompat.isLoaded();
        String caps = WerewolvesCompat.capabilities().isEmpty()
                ? "none"
                : WerewolvesCompat.capabilities().stream().map(Enum::name).sorted().collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.compat.werewolves.status",
                String.valueOf(loaded),
                String.valueOf(McaConversationsConfig.werewolvesEnabled()),
                String.valueOf(McaConversationsConfig.werewolvesTopicsEnabled()),
                String.valueOf(McaConversationsConfig.werewolvesNativeNpcDialogueEnabled()),
                caps), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int explain(CommandSourceStack source, boolean vampirismView) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.translatable("commands.mcaconversations.compat.player_only"));
            return 0;
        }
        Entity target = nearestEntity(player);
        if (target == null) {
            source.sendFailure(Component.translatable("commands.mcaconversations.compat.none_found"));
            return 0;
        }
        SupernaturalIdentityResolver.Resolution res = SupernaturalIdentityResolver.resolve(target, player);
        VampirismSnapshot vamp = res.vampirism();
        WerewolvesSnapshot were = res.werewolves();
        if (vampirismView) {
            source.sendSuccess(() -> Component.translatable(
                    "commands.mcaconversations.compat.vampirism.explain",
                    target.getDisplayName(),
                    res.kind().name(),
                    res.reason(),
                    String.valueOf(res.canOpenNativeDialogue()),
                    vamp.speakerPublicFaction(),
                    vamp.speakerEntityKind(),
                    String.valueOf(vamp.speakerHostileToViewer()),
                    vamp.viewerPublicFaction(),
                    String.valueOf(vamp.viewerDisguised()),
                    vamp.villageControllingFaction(),
                    String.valueOf(vamp.villageContested())), false);
        } else {
            source.sendSuccess(() -> Component.translatable(
                    "commands.mcaconversations.compat.werewolves.explain",
                    target.getDisplayName(),
                    res.kind().name(),
                    res.reason(),
                    String.valueOf(res.canOpenNativeDialogue()),
                    String.valueOf(were.speakerIsWerewolf()),
                    were.speakerForm(),
                    String.valueOf(were.speakerCanTalk()),
                    String.valueOf(were.viewerPublicWerewolf()),
                    were.viewerForm(),
                    String.valueOf(were.fullMoon())), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static Entity nearestEntity(ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(EXPLAIN_RADIUS);
        List<Entity> candidates = player.serverLevel().getEntities(player, box,
                e -> e.isAlive() && e != player && !(e instanceof ServerPlayer));
        return candidates.stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)))
                .orElse(null);
    }
}
