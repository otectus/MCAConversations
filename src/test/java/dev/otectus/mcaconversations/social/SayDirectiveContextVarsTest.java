package dev.otectus.mcaconversations.social;

import com.google.gson.JsonParser;
import dev.otectus.mcaconversations.template.SayDirective;
import dev.otectus.mcaconversations.template.SlotRenderer;
import dev.otectus.mcaconversations.template.TemplateContext;
import dev.otectus.mcaconversations.template.TemplateEngine;
import dev.otectus.mcaconversations.template.TemplateVariable;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SayDirectiveContextVarsTest {

    @Test
    void parsesOptionalContextVarsWithoutAffectingVarsOrSlotsOrdering() {
        SayDirective directive = SayDirective.fromJson(JsonParser.parseString("""
                {
                  "phrase": "conversations.social.emotion",
                  "vars": ["villager_name"],
                  "slots": ["topic_subject"],
                  "context_vars": ["emotion.dominant", "social_identity.cultural_background"]
                }
                """).getAsJsonObject());

        assertEquals(List.of(TemplateVariable.VILLAGER_NAME), directive.vars());
        assertEquals(List.of("topic_subject"), directive.slots());
        assertEquals(List.of("emotion.dominant", "social_identity.cultural_background"), directive.contextVars());

        TemplateContext ctx = new TemplateContext().with(TemplateVariable.VILLAGER_NAME, Component.literal("Alden"));
        Object[] args = TemplateEngine.buildArgs(
                directive,
                ctx,
                List.of(Component.literal("harvest")),
                java.util.Arrays.asList(Component.literal("pride"), null));

        assertEquals(4, args.length);
        assertEquals(Component.literal("Alden"), args[0]);
        assertEquals(Component.literal("harvest"), args[1]);
        assertEquals(Component.literal("pride"), args[2]);
        assertEquals(Component.translatable(SlotRenderer.FALLBACK_KEY), args[3]);
    }
}
