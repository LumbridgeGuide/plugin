package com.lumbridgeguide.bingo.data;

import lombok.Data;

@Data
public class PluginClaimEvent {
    private String boardId;
    private String tileId;
    private String boardTitle;
    private String tileTitle;
    private String teamId;
    private String teamName;
}
