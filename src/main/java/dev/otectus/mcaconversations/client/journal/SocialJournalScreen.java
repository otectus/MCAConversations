package dev.otectus.mcaconversations.client.journal;

import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Optional;

/**
 * Restrained player social journal presenting only disclosed relationships, open invitations,
 * and correspondence. Displays prose relationship descriptions instead of numeric meters or hidden
 * personality stats.
 */
public final class SocialJournalScreen extends Screen {

    private static final int TAB_PEOPLE = 0;
    private static final int TAB_INVITES = 1;
    private static final int TAB_LETTERS = 2;

    private int activeTab;
    private int selectedIndex;

    public SocialJournalScreen(int initialTab) {
        super(Component.translatable("mcaconversations.journal.title"));
        this.activeTab = Math.max(0, Math.min(2, initialTab));
        this.selectedIndex = 0;
    }

    @Override
    protected void init() {
        clearWidgets();
        int panelWidth = Math.min(380, this.width - 24);
        int left = (this.width - panelWidth) / 2;
        int top = Math.max(20, (this.height - 220) / 2);

        int tabW = (panelWidth - 16) / 3;
        addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.tab.people"),
                        b -> switchTab(TAB_PEOPLE))
                .bounds(left + 4, top + 24, tabW, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.tab.invitations"),
                        b -> switchTab(TAB_INVITES))
                .bounds(left + 8 + tabW, top + 24, tabW, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.tab.letters"),
                        b -> switchTab(TAB_LETTERS))
                .bounds(left + 12 + tabW * 2, top + 24, tabW, 20).build());

        addRenderableWidget(Button.builder(Component.literal("<"), b -> moveSelection(-1))
                .bounds(left + 8, top + 190, 24, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> moveSelection(1))
                .bounds(left + 36, top + 190, 24, 20).build());

        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        if (sync != null && activeTab == TAB_INVITES && !sync.invitations().isEmpty()) {
            SocialJournalSyncS2CPacket.InviteEntry inv = sync.invitations()
                    .get(Math.min(selectedIndex, sync.invitations().size() - 1));
            if ("pending".equals(inv.stateKey()) || "postponed".equals(inv.stateKey())) {
                addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.action.accept"),
                                b -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                        SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                                        Optional.of(inv.invitationId()), "")))
                        .bounds(left + 72, top + 190, 68, 20).build());
                addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.action.postpone"),
                                b -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                        SocialJournalActionC2SPacket.Action.INVITATION_POSTPONE,
                                        Optional.of(inv.invitationId()), "")))
                        .bounds(left + 144, top + 190, 74, 20).build());
                addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.action.decline"),
                                b -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                        SocialJournalActionC2SPacket.Action.INVITATION_DECLINE,
                                        Optional.of(inv.invitationId()), "")))
                        .bounds(left + 222, top + 190, 68, 20).build());
            }
        } else if (sync != null && activeTab == TAB_LETTERS && !sync.letters().isEmpty()) {
            SocialJournalSyncS2CPacket.LetterEntry letter = sync.letters()
                    .get(Math.min(selectedIndex, sync.letters().size() - 1));
            if (!letter.read()) {
                ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                        SocialJournalActionC2SPacket.Action.LETTER_MARK_READ,
                        Optional.of(letter.letterId()), ""));
            }
            if (letter.replyKey().isBlank()) {
                addRenderableWidget(Button.builder(Component.translatable("mcaconversations.journal.action.reply"),
                                b -> ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                                        SocialJournalActionC2SPacket.Action.LETTER_REPLY,
                                        Optional.of(letter.letterId()), "warm_thanks")))
                        .bounds(left + 72, top + 190, 112, 20).build());
            }
        }

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + panelWidth - 64, top + 190, 56, 20).build());
    }

    public void refreshFromSync() {
        init();
    }

    private void switchTab(int tab) {
        this.activeTab = tab;
        this.selectedIndex = 0;
        init();
    }

    private void moveSelection(int delta) {
        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        if (sync == null) {
            return;
        }
        int count = switch (activeTab) {
            case TAB_PEOPLE -> sync.notes().size();
            case TAB_INVITES -> sync.invitations().size();
            default -> sync.letters().size();
        };
        if (count > 0) {
            selectedIndex = Math.floorMod(selectedIndex + delta, count);
            init();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            moveSelection(-1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            moveSelection(1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_1) {
            switchTab(TAB_PEOPLE);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_2) {
            switchTab(TAB_INVITES);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_3) {
            switchTab(TAB_LETTERS);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        int panelWidth = Math.min(380, this.width - 24);
        int left = (this.width - panelWidth) / 2;
        int top = Math.max(20, (this.height - 220) / 2);

        graphics.fill(left, top, left + panelWidth, top + 218, 0xCC1E1A16);
        graphics.renderOutline(left, top, panelWidth, 218, 0xFFD2B48C);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int panelWidth = Math.min(380, this.width - 24);
        int left = (this.width - panelWidth) / 2;
        int top = Math.max(20, (this.height - 220) / 2);

        graphics.drawCenteredString(this.font, this.title, left + panelWidth / 2, top + 8, 0xFFF5E6C8);

        SocialJournalSyncS2CPacket sync = ClientSocialSink.latestSync().orElse(null);
        int bodyY = top + 52;
        if (sync == null) {
            graphics.drawString(this.font, Component.translatable("mcaconversations.journal.empty"), left + 12, bodyY, 0xFFB8ACA0);
        } else if (activeTab == TAB_PEOPLE) {
            renderPeopleTab(graphics, sync, left + 12, bodyY, panelWidth - 24);
        } else if (activeTab == TAB_INVITES) {
            renderInvitesTab(graphics, sync, left + 12, bodyY, panelWidth - 24);
        } else {
            renderLettersTab(graphics, sync, left + 12, bodyY, panelWidth - 24);
        }
    }

    private void renderPeopleTab(GuiGraphics g, SocialJournalSyncS2CPacket sync, int x, int y, int width) {
        if (sync.notes().isEmpty()) {
            g.drawString(this.font, Component.translatable("mcaconversations.journal.no_people"), x, y, 0xFFB8ACA0);
            return;
        }
        SocialJournalSyncS2CPacket.NoteEntry n = sync.notes().get(Math.min(selectedIndex, sync.notes().size() - 1));
        String deceasedSuffix = n.deceased() ? " [In Memory]" : "";
        g.drawString(this.font, n.displayName() + deceasedSuffix + " (" + (selectedIndex + 1) + "/" + sync.notes().size() + ")",
                x, y, 0xFFFFE4A8);
        g.drawString(this.font, Component.translatable("mcaconversations.relationship.prose." + n.relationshipLabelKey())
                        .append(" · ").append(n.profession()),
                x, y + 14, 0xFFD9CFC2);
        int lineY = y + 28;
        if (!n.settlementName().isBlank()) {
            g.drawString(this.font, Component.translatable("mcaconversations.journal.settlement", n.settlementName()), x, lineY, 0xFFAAB4BD);
            lineY += 13;
        }
        if (!n.disclosedAmbition().isBlank()) {
            g.drawString(this.font, Component.translatable("mcaconversations.journal.ambition", n.disclosedAmbition()), x, lineY, 0xFFC5D5A8);
            lineY += 13;
        }
        if (!n.interests().isEmpty()) {
            g.drawString(this.font, Component.translatable("mcaconversations.journal.interests", String.join(", ", n.interests())), x, lineY, 0xFFD2C7B8);
            lineY += 13;
        }
        drawWrappedList(g, Component.translatable("mcaconversations.journal.memories"), n.memoryKeys(), x, lineY, width);
    }

    private void renderInvitesTab(GuiGraphics g, SocialJournalSyncS2CPacket sync, int x, int y, int width) {
        if (sync.invitations().isEmpty()) {
            g.drawString(this.font, Component.translatable("mcaconversations.journal.no_invitations"), x, y, 0xFFB8ACA0);
            return;
        }
        SocialJournalSyncS2CPacket.InviteEntry inv = sync.invitations().get(Math.min(selectedIndex, sync.invitations().size() - 1));
        g.drawString(this.font, Component.translatable("mcaconversations.invitation." + inv.kindKey())
                        .append(" (" + (selectedIndex + 1) + "/" + sync.invitations().size() + ")"),
                x, y, 0xFFFFE4A8);
        g.drawString(this.font, Component.translatable("mcaconversations.journal.invite_state", inv.stateKey(), Long.toString(inv.expiryDay())),
                x, y + 16, 0xFFD9CFC2);
        if (!inv.settlementName().isBlank()) {
            g.drawString(this.font, inv.settlementName(), x, y + 30, 0xFFAAB4BD);
        }
    }

    private void renderLettersTab(GuiGraphics g, SocialJournalSyncS2CPacket sync, int x, int y, int width) {
        if (sync.letters().isEmpty()) {
            g.drawString(this.font, Component.translatable("mcaconversations.journal.no_letters"), x, y, 0xFFB8ACA0);
            return;
        }
        SocialJournalSyncS2CPacket.LetterEntry l = sync.letters().get(Math.min(selectedIndex, sync.letters().size() - 1));
        g.drawString(this.font, l.senderName() + " (" + (selectedIndex + 1) + "/" + sync.letters().size() + ")",
                x, y, 0xFFFFE4A8);
        g.drawString(this.font, Component.translatable(l.subjectKey()), x, y + 15, 0xFFD9CFC2);
        g.drawWordWrap(this.font, Component.translatable(l.bodyKey()), x, y + 31, width, 0xFFE6DDD2);
    }

    private void drawWrappedList(GuiGraphics g, Component prefix, List<String> keys, int x, int y, int width) {
        if (keys == null || keys.isEmpty()) {
            return;
        }
        String joined = String.join(", ", keys.subList(0, Math.min(3, keys.size())));
        g.drawWordWrap(this.font, prefix.copy().append(": ").append(joined), x, y, width, 0xFFB9C6CE);
    }
}
