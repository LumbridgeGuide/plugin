package com.lumbridgeguide.bingo;

import com.lumbridgeguide.LumbridgeGuideConfig;
import com.lumbridgeguide.bingo.data.BoardEventType;
import com.lumbridgeguide.bingo.data.PluginBoardData;
import com.lumbridgeguide.bingo.data.PluginBoardEvent;
import com.lumbridgeguide.bingo.data.PluginClaimEvent;
import com.lumbridgeguide.bingo.data.PluginPollResponse;
import com.lumbridgeguide.bingo.data.PluginProofResult;
import com.lumbridgeguide.bingo.data.ProofStatus;
import com.lumbridgeguide.ui.Theme;
import lombok.RequiredArgsConstructor;
import net.runelite.api.ChatMessageType;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
public class BingoChatAnnouncer {

    private final ChatMessageManager chatMessageManager;
    private final LumbridgeGuideConfig config;

    public void announce(PluginPollResponse poll, boolean firstPoll, List<PluginBoardData> boards) {
        List<PluginProofResult> results = poll.getResults() == null ? new ArrayList<>() : new ArrayList<>(poll.getResults());
        if (!firstPoll && poll.getClaims() != null) {
            List<PluginClaimEvent> oldestFirst = new ArrayList<>(poll.getClaims());
            Collections.reverse(oldestFirst);
            for (PluginClaimEvent claim : oldestFirst) {
                if (!shouldAnnounce(claim, boards)) {
                    continue;
                }

                boolean myProof = results.removeIf(result -> earnedBy(result, claim));
                send(claim.getBoardTitle(), escape(claim.getTeamName()) + " claimed " + escape(claim.getTileTitle())
                        + (myProof ? ". Your proof was accepted!" : ""));
            }
        }

        results.forEach(result -> send(result.getBoardTitle(), resultText(result)));

        if (poll.getBoardEvents() != null) {
            poll.getBoardEvents().forEach(event -> send(event.getBoardTitle(), boardEventText(event)));
        }
    }

    private boolean shouldAnnounce(PluginClaimEvent claim, List<PluginBoardData> boards) {
        switch (config.claimMessages()) {
            case ALL_TEAMS:
                return true;
            case MY_TEAM:
                return boards.stream().anyMatch(board -> board.getId().equals(claim.getBoardId())
                        && board.getMyTeam() != null && claim.getTeamId() != null
                        && claim.getTeamId().equals(board.getMyTeam().getId()));
            default:
                return false;
        }
    }

    private static boolean earnedBy(PluginProofResult result, PluginClaimEvent claim) {
        return result.getStatus() != ProofStatus.REJECTED && !result.isReversed() && claim.getTileId() != null
                && claim.getTileId().equals(result.getTileId()) && claim.getBoardId().equals(result.getBoardId());
    }

    private static String resultText(PluginProofResult result) {
        String decision = result.getStatus() == ProofStatus.REJECTED ? "not accepted" : "accepted";
        String tile = escape(result.getTileTitle());
        return result.isReversed()
                ? "The decision on your proof for " + tile + " was reversed. It's now " + decision
                : "Your proof for " + tile + " was " + decision;
    }

    private static String boardEventText(PluginBoardEvent event) {
        return event.getType() == BoardEventType.ENDED ? "The board has ended" : "The board has started";
    }

    private void send(String boardTitle, String text) {
        String message = "[" + escape(boardTitle) + "] " + text;
        chatMessageManager.queue(QueuedMessage.builder()
                .type(ChatMessageType.CONSOLE)
                .runeLiteFormattedMessage(ColorUtil.wrapWithColorTag(message, Theme.accent()))
                .build());
    }

    private static String escape(String text) {
        return text == null ? "" : Text.escapeJagex(text);
    }
}
