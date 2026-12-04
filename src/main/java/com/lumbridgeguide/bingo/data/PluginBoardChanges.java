package com.lumbridgeguide.bingo.data;

import lombok.Data;

import java.util.List;

@Data
public class PluginBoardChanges {
    private String id;
    private List<PluginTileData> tiles;
    private PluginTeamSummary teamSummary;
}
