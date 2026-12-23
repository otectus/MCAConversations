package dev.otectus.mcaconversations.chat;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies natural EN and PT-BR/PT-PT chat intent classification and confirmation safety rules
 * (bare "yes"/"sim" never commits; only exact standalone option numbers match).
 */
class DynamicAudienceChatTest {

    @Test
    void classifiesNaturalEnglishAndPortugueseGovernanceUtterances() {
        assertEquals(Optional.of("mcakingdoms:politics"),
                DynamicAudienceChatRouter.classifyIntent("Who can I put in charge?"));
        assertEquals(Optional.of("mcakingdoms:politics"),
                DynamicAudienceChatRouter.classifyIntent("Could you replace our envoy?"));
        assertEquals(Optional.of("mcakingdoms:treasury"),
                DynamicAudienceChatRouter.classifyIntent("Can I pay this off?"));
        assertEquals(Optional.of("mcakingdoms:diplomacy"),
                DynamicAudienceChatRouter.classifyIntent("Why are they angry with us?"));
        assertEquals(Optional.of("mcakingdoms:local_affairs"),
                DynamicAudienceChatRouter.classifyIntent("How did my request go?"));
        assertEquals(Optional.of("mcakingdoms:justice"),
                DynamicAudienceChatRouter.classifyIntent("Can I pay bail for my warrant?"));
        assertEquals(Optional.of("mcakingdoms:defence"),
                DynamicAudienceChatRouter.classifyIntent("How do I enlist in the garrison?"));
        assertEquals(Optional.of("mcakingdoms:espionage"),
                DynamicAudienceChatRouter.classifyIntent("Can I scout the town or check intel whispers?"));
        assertEquals(Optional.of("mcakingdoms:espionage"),
                DynamicAudienceChatRouter.classifyIntent("Any frontier reconnaissance routes open?"));

        // Portuguese (PT-BR / PT-PT)
        assertEquals(Optional.of("mcakingdoms:politics"),
                DynamicAudienceChatRouter.classifyIntent("Quem posso colocar no cargo?"));
        assertEquals(Optional.of("mcakingdoms:politics"),
                DynamicAudienceChatRouter.classifyIntent("Pode substituir nosso enviado?"));
        assertEquals(Optional.of("mcakingdoms:treasury"),
                DynamicAudienceChatRouter.classifyIntent("Posso pagar isso agora?"));
        assertEquals(Optional.of("mcakingdoms:diplomacy"),
                DynamicAudienceChatRouter.classifyIntent("Por que eles estão zangados conosco?"));
        assertEquals(Optional.of("mcakingdoms:local_affairs"),
                DynamicAudienceChatRouter.classifyIntent("Como ficou meu pedido?"));
        assertEquals(Optional.of("mcakingdoms:espionage"),
                DynamicAudienceChatRouter.classifyIntent("Como anda a espionagem e os batedores na fronteira?"));
    }

    @Test
    void bareAffirmationsAreNeverTreatedAsIntentsOrExplicitNumbers() {
        for (String bare : new String[]{"yes", "Yes!", "ok", "sim", "Sim.", "claro", "confirm", "confirmo"}) {
            String norm = DynamicAudienceChatRouter.normalize(bare);
            assertTrue(DynamicAudienceChatRouter.isBareAffirmation(norm), "Expected bare affirmation: " + bare);
            assertTrue(DynamicAudienceChatRouter.classifyIntent(bare).isEmpty());
            assertTrue(DynamicAudienceChatRouter.parseExplicitNumber(bare, 5).isEmpty());
        }
    }

    @Test
    void explicitNumberParserAcceptsOnlyStandaloneInRangeDigits() {
        assertEquals(OptionalInt.of(1), DynamicAudienceChatRouter.parseExplicitNumber("1", 4));
        assertEquals(OptionalInt.of(4), DynamicAudienceChatRouter.parseExplicitNumber(" 4 ", 4));
        assertTrue(DynamicAudienceChatRouter.parseExplicitNumber("0", 4).isEmpty());
        assertTrue(DynamicAudienceChatRouter.parseExplicitNumber("5", 4).isEmpty());
        assertTrue(DynamicAudienceChatRouter.parseExplicitNumber("yes 1", 4).isEmpty());
        assertTrue(DynamicAudienceChatRouter.parseExplicitNumber("12", 8).isEmpty());
    }

    @Test
    void numberWithInputParsesSearchArgumentsStrictlyForBoundedInputOptions() {
        var parsed = DynamicAudienceChatRouter.parseNumberWithInput("3 Rowan", 5);
        assertTrue(parsed.isPresent());
        assertEquals(3, parsed.get().getKey());
        assertEquals("Rowan", parsed.get().getValue());
        assertTrue(DynamicAudienceChatRouter.parseNumberWithInput("yes Rowan", 5).isEmpty());
        assertTrue(DynamicAudienceChatRouter.parseNumberWithInput("9 Rowan", 5).isEmpty());
        assertTrue(DynamicAudienceChatRouter.parseNumberWithInput("3   ", 5).isEmpty());
    }
}
