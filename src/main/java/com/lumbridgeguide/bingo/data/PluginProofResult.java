package com.lumbridgeguide.bingo.data;

import lombok.Data;

@Data
public class PluginProofResult {
    private long id;
    private String boardId;
    private String tileId;
    private String boardTitle;
    private String tileTitle;
    private ProofStatus status;
    private boolean reversed;
}
