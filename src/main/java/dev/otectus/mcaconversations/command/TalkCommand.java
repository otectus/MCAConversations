package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.InstalledVersions;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.TownsteadStoryPolicy;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.conversation.ContentGeneration;
import dev.otectus.mcaconversations.conversation.TalkOpening;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.OptionalInt;

/**
 * {@code /conversations talk}: why Talk does or does not open, from the server's side. Operator
 * diagnostics in literal English like the other admin subtrees. Prints states and counts, never what
 * anybody said.
 */
final class TalkCommand {

    /** The questions a working conversation passes through, MCA's own and ours. */
    private static final String[] QUESTIONS = {"root", "main", "greet", "conversations"};

    private TalkCommand() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("talk")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("inspect")
                        .then(Commands.argument("villager", EntityArgument.entity())
                                .executes(ctx -> inspect(ctx.getSource(),
                                        EntityArgument.getEntity(ctx, "villager")))));
    }

    private static int status(CommandSourceStack source) {
        send(source, "Talk: " + InstalledVersions.describe());
        send(source, "  MCA binding: root=" + McaHandles.resolution().root()
                + " status=" + McaHandles.resolution().status()
                + " open=" + McaHandles.supportsDialogueInit()
                + " pendingQuestions=" + McaHandles.tracksPendingQuestions()
                + " missing=" + McaHandles.resolution().unresolvedRequired());
        StringBuilder questions = new StringBuilder("  dialogue data: generation=" + ContentGeneration.current());
        for (String question : QUESTIONS) {
            questions.append(' ').append(question).append('=').append("root".equals(question) ? McaHandles.hasValidOpening() : McaHandles.hasQuestion(question));
        }
        send(source, questions.toString());
        send(source, "  config: hubEntryMode=" + McaConversationsConfig.hubEntryMode()
                + " keepDialogueGuiOpen=" + McaConversationsConfig.keepDialogueGuiOpen());
        send(source, "  requests since start: " + TalkOpening.summary());
        return Command.SINGLE_SUCCESS;
    }

    private static int inspect(CommandSourceStack source, Entity villager) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        OptionalInt fatigue = McaCompat.interactionFatigue(villager, player);
        send(source, "Talk with " + villager.getType().toShortString()
                + ": mcaVillager=" + McaCompat.isMcaVillager(villager)
                + " alive=" + villager.isAlive()
                + " age=" + McaCompat.ageGroup(villager).id());
        send(source, "  willing=" + MobCompatBridge.mayDialogue(villager, player)
                + " conversationsMayLead=" + TownsteadStoryPolicy.genericAllowed(villager, player)
                + " talkingToYou=" + McaCompat.isInteractingWith(villager).filter(player.getUUID()::equals).isPresent()
                + " fatigue=" + (fatigue.isPresent() ? String.valueOf(fatigue.getAsInt()) : "unread"));
        return Command.SINGLE_SUCCESS;
    }

    private static void send(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
    }
}
