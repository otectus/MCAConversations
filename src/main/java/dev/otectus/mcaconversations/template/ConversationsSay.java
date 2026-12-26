package dev.otectus.mcaconversations.template;

import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Executes the {@code conversations_say} action: resolve vars, build args, deliver in-dialogue. */
public final class ConversationsSay {

    private ConversationsSay() {
    }

    public static void trigger(SayDirective directive, Entity villager, ServerPlayer player) {
        TemplateContext context = TemplateContextFactory.build(directive.vars(), villager, player);
        Object[] args = TemplateEngine.buildArgs(
                directive,
                context,
                resolveSlots(directive, villager, player),
                resolveContextVars(directive, villager, player));
        McaCompat.sayInDialogue(villager, player, directive.phrase(), args);
    }

    private static java.util.List<net.minecraft.network.chat.Component> resolveContextVars(
            SayDirective directive, Entity villager, ServerPlayer player) {
        if (directive.contextVars().isEmpty() || villager == null || player == null) {
            return java.util.List.of();
        }
        var snapshot = dev.otectus.mcaconversations.conversation.ConversationSessions.raw(player.getUUID())
                .filter(s -> villager.getUUID().equals(s.villagerId()))
                .flatMap(dev.otectus.mcaconversations.conversation.ConversationSession::snapshot)
                .orElseGet(() -> dev.otectus.mcaconversations.context.ContextSources.capture(
                        dev.otectus.mcaconversations.context.ContextRequest.of(
                                villager, player, dev.otectus.mcaconversations.context.ContextRequest.PURPOSE_TOPIC)));
        java.util.List<net.minecraft.network.chat.Component> out =
                new java.util.ArrayList<>(directive.contextVars().size());
        for (String keyId : directive.contextVars()) {
            net.minecraft.network.chat.Component resolved = dev.otectus.mcaconversations.context.ContextKey.byId(keyId)
                    .flatMap(key -> renderContextValue(snapshot.value(key), player))
                    .orElse(null);
            out.add(resolved);
        }
        return out;
    }

    private static java.util.Optional<net.minecraft.network.chat.Component> renderContextValue(
            java.util.Optional<?> valueOpt, ServerPlayer viewer) {
        if (valueOpt == null || valueOpt.isEmpty()) {
            return java.util.Optional.empty();
        }
        Object raw = valueOpt.get();
        if (raw instanceof java.util.Collection<?> col) {
            if (col.isEmpty()) {
                return java.util.Optional.empty();
            }
            java.util.List<String> parts = new java.util.ArrayList<>();
            for (Object item : col) {
                if (item != null) {
                    dev.otectus.mcaconversations.compat.policy.AudienceNames.forViewer(
                                    viewer, item.toString())
                            .filter(s -> !s.isBlank())
                            .ifPresent(parts::add);
                }
            }
            return parts.isEmpty()
                    ? java.util.Optional.empty()
                    : java.util.Optional.of(net.minecraft.network.chat.Component.literal(String.join(", ", parts)));
        }
        String text = raw.toString();
        if (text.startsWith("mcaconversations.") || text.startsWith("mcareputation.")
                || text.startsWith("mcaquests.") || text.startsWith("mcacrime.")
                || text.startsWith("townstead.")) {
            return java.util.Optional.of(net.minecraft.network.chat.Component.translatable(text));
        }
        return dev.otectus.mcaconversations.compat.policy.AudienceNames.forViewer(viewer, text)
                .filter(s -> !s.isBlank())
                .map(net.minecraft.network.chat.Component::literal);
    }

    private static java.util.List<net.minecraft.network.chat.Component> resolveSlots(
            SayDirective directive, Entity villager, ServerPlayer player) {
        if (directive.slots().isEmpty() || player == null) {
            return java.util.List.of();
        }
        java.util.List<net.minecraft.network.chat.Component> out = new java.util.ArrayList<>();
        var plan = dev.otectus.mcaconversations.conversation.ConversationSessions.raw(player.getUUID())
                .filter(s -> villager == null || villager.getUUID().equals(s.villagerId()))
                .flatMap(dev.otectus.mcaconversations.conversation.ConversationSession::plan);
        net.minecraft.server.level.ServerLevel level =
                villager != null && villager.level() instanceof net.minecraft.server.level.ServerLevel sl
                        ? sl : null;
        for (String slot : directive.slots()) {
            out.add(plan.flatMap(p -> p.slot(slot))
                    .map(value -> SlotRenderer.render(value, level, slot, player))
                    .orElseGet(() -> SlotRenderer.fallbackFor(slot)));
        }
        return out;
    }
}
