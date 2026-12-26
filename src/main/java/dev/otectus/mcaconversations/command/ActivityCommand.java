package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.otectus.mcaconversations.social.activity.SharedActivityService;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.stream.Stream;

/**
 * {@code /conversations activity}: what the clickable lines of a shared activity run. Open to every
 * player; each command acts only on the player who runs it.
 */
public final class ActivityCommand {

    private ActivityCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("activity")
                .then(Commands.literal("begin")
                        .executes(ctx -> started(SharedActivityService.beginNearest(player(ctx.getSource()))))
                        .then(Commands.argument("invitation", UuidArgument.uuid())
                                .executes(ctx -> started(SharedActivityService.begin(
                                        player(ctx.getSource()), UuidArgument.getUuid(ctx, "invitation"))))))
                .then(Commands.literal("choose")
                        .then(Commands.argument("session", UuidArgument.uuid())
                                .then(Commands.argument("step", IntegerArgumentType.integer(0))
                                        .then(Commands.argument("choice", StringArgumentType.word())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                        choices(ctx.getSource().getPlayer()), builder))
                                                .executes(ctx -> choose(ctx.getSource(), UuidArgument.getUuid(ctx, "session"),
                                                        IntegerArgumentType.getInteger(ctx, "step"),
                                                        StringArgumentType.getString(ctx, "choice")))))))
                .then(Commands.literal("cancel")
                        .then(Commands.argument("session", UuidArgument.uuid())
                                .then(Commands.argument("step", IntegerArgumentType.integer(0))
                                        .executes(ctx -> cancel(ctx.getSource(), UuidArgument.getUuid(ctx, "session"),
                                                IntegerArgumentType.getInteger(ctx, "step"))))))
                .then(Commands.literal("play")
                        .then(play(SharedActivityService.CHESS))
                        .then(play(SharedActivityService.DICE)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> play(String game) {
        return Commands.literal(game).executes(ctx ->
                started(SharedActivityService.playNearest(player(ctx.getSource()), game)));
    }

    private static Stream<String> choices(ServerPlayer player) {
        return player == null ? Stream.empty()
                : SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID()).stream()
                        .flatMap(s -> SocialActivityOrchestrator.availableMicroChoices(s.activityId()).stream())
                        .map(choice -> choice.choiceId());
    }

    private static int choose(CommandSourceStack source, UUID session, int step, String choice) throws CommandSyntaxException {
        ServerPlayer player = player(source);
        if (SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID()).isEmpty()) {
            source.sendFailure(Component.translatable("mcaconversations.activity.none"));
            return 0;
        }
        if (!SharedActivityService.choose(player, session, step, choice)) {
            source.sendFailure(Component.translatable("mcaconversations.activity.choice.refused"));
            return 0;
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int cancel(CommandSourceStack source, UUID session, int step) throws CommandSyntaxException {
        if (!SharedActivityService.cancel(player(source), session, step)) {
            source.sendFailure(Component.translatable("mcaconversations.activity.none"));
            return 0;
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int started(SharedActivityService.Outcome outcome) {
        return outcome == SharedActivityService.Outcome.STARTED ? Command.SINGLE_SUCCESS : 0;
    }

    private static ServerPlayer player(CommandSourceStack source) throws CommandSyntaxException {
        return source.getPlayerOrException();
    }
}
