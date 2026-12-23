package dev.otectus.mcaconversations.client.journal;

import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression guard for J01 (NeoForge 1.21.1): {@code Screen.render()} invokes
 * {@code renderBackground()} internally, which applies the 1.21.1 screen blur pass. Calling
 * {@code super.render()} AFTER drawing custom journal chrome without guarding
 * {@code renderBackground()} blurs the entire journal surface and makes text unreadable.
 */
class SocialJournalScreenRenderOrderTest {

    @Test
    void renderDrawsBackgroundOnceBeforePanelAndSuppressesSecondBlurInSuperRender() throws Exception {
        Path source = TestPaths.of(
                "src/main/java/dev/otectus/mcaconversations/client/journal/SocialJournalScreen.java");
        String code = Files.readString(source, StandardCharsets.UTF_8);

        int renderIdx = code.indexOf("public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)");
        int superBgIdx = code.indexOf("super.renderBackground(graphics, mouseX, mouseY, partialTick);", renderIdx);
        int panelFillIdx = code.indexOf("PANEL_CHARCOAL", renderIdx);
        int flagSetIdx = code.indexOf("renderingBackgroundHandled = true;", renderIdx);
        int superRenderIdx = code.indexOf("super.render(graphics, mouseX, mouseY, partialTick);", renderIdx);
        int overrideBgIdx = code.indexOf("public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)");

        assertTrue(renderIdx > 0, "SocialJournalScreen.render must exist");
        assertTrue(superBgIdx > renderIdx && superBgIdx < panelFillIdx,
                "super.renderBackground must run before drawing PANEL_CHARCOAL");
        assertTrue(flagSetIdx > panelFillIdx && flagSetIdx < superRenderIdx,
                "renderingBackgroundHandled must be set before trailing super.render()");
        assertTrue(overrideBgIdx > 0, "SocialJournalScreen must override renderBackground");
        assertTrue(code.indexOf("if (renderingBackgroundHandled)", overrideBgIdx) > overrideBgIdx,
                "renderBackground override must short-circuit when renderingBackgroundHandled is true");
    }
}
