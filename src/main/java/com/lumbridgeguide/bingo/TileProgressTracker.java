package com.lumbridgeguide.bingo;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.lumbridgeguide.LumbridgeGuideConfig;
import com.lumbridgeguide.bingo.data.PluginBoardData;
import com.lumbridgeguide.bingo.data.PluginTileData;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.events.ActorDeath;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.StatChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

@Singleton
public class TileProgressTracker {

    public static final String BASELINE_KEY_PREFIX = "tileProgressBaseline.";
    private static final int HIT_WINDOW_TICKS = 5;
    private static final Type BASELINE_TYPE = new TypeToken<Map<String, Long>>() { }.getType();

    private final Client client;
    private final LumbridgeGuideConfig config;
    private final BoardDataService boardDataService;
    private final TileProgressCounter counter;

    private final Map<NPC, Integer> hitNpcs = new HashMap<>();
    private volatile boolean seedingAfterLogin = true;

    @Inject
    public TileProgressTracker(Client client, ConfigManager configManager, LumbridgeGuideConfig config,
                               BoardDataService boardDataService, Gson gson) {
        this.client = client;
        this.config = config;
        this.boardDataService = boardDataService;
        this.counter = new TileProgressCounter(new BaselineStore() {
            @Override
            public Map<String, Long> load(String boardId) {
                String json = configManager.getRSProfileConfiguration(LumbridgeGuideConfig.CONFIG_GROUP,
                        BASELINE_KEY_PREFIX + boardId);
                Map<String, Long> stored = json == null ? null : gson.fromJson(json, BASELINE_TYPE);
                return stored == null ? new HashMap<>() : new HashMap<>(stored);
            }

            @Override
            public void save(String boardId, Map<String, Long> baselines) {
                configManager.setRSProfileConfiguration(LumbridgeGuideConfig.CONFIG_GROUP,
                        BASELINE_KEY_PREFIX + boardId, gson.toJson(baselines));
            }
        });
    }

    public void setOnTargetReached(BiConsumer<Map.Entry<PluginBoardData, PluginTileData>, Detection> listener) {
        counter.setOnTargetReached(listener);
    }

    public void setOnProgress(Runnable listener) {
        counter.setOnProgress(listener);
    }

    public long progressFor(String boardId, String tileId) {
        return counter.progressFor(boardId, tileId);
    }

    public Optional<XpReading> xpReading(PluginBoardData board, PluginTileData tile) {
        return tile.skill().map(skill -> {
            long total = client.getSkillExperience(skill);
            return new XpReading(skill, counter.xpGained(board.getId(), tile.getId(), total), total);
        });
    }

    public void rearm(String tileId) {
        counter.rearm(tileId);
    }

    public boolean isTracking() {
        return config.trackTileProgress();
    }

    @Subscribe
    public void onStatChanged(StatChanged event) {
        if (config.trackTileProgress()) {
            counter.xpSeen(boardDataService.getRunningBoards(), event.getSkill(), event.getXp(), !seedingAfterLogin);
        }
    }

    @Subscribe
    public void onChatMessage(ChatMessage event) {
        if ((event.getType() != ChatMessageType.GAMEMESSAGE && event.getType() != ChatMessageType.SPAM)
                || !config.trackTileProgress()) {
            return;
        }
        KillCount.parse(event.getMessage())
                .ifPresent(killCount -> counter.killCountSeen(boardDataService.getRunningBoards(), killCount));
    }

    @Subscribe
    public void onHitsplatApplied(HitsplatApplied event) {
        if (!(event.getActor() instanceof NPC) || !event.getHitsplat().isMine() || !config.trackTileProgress()) {
            return;
        }

        NPC npc = (NPC) event.getActor();
        if (boardDataService.getRunningBoards().stream().flatMap(board -> board.tiles().stream())
                .anyMatch(tile -> tile.countsKillsOf(npc.getName(), npc.getId()))) {
            hitNpcs.put(npc, client.getTickCount());
        }
    }

    @Subscribe
    public void onActorDeath(ActorDeath event) {
        Integer hitTick = event.getActor() instanceof NPC ? hitNpcs.remove(event.getActor()) : null;
        if (hitTick != null && client.getTickCount() - hitTick <= HIT_WINDOW_TICKS) {
            NPC npc = (NPC) event.getActor();
            counter.npcKilled(boardDataService.getRunningBoards(), npc.getName(), npc.getId());
        }
    }

    @Subscribe
    public void onNpcDespawned(NpcDespawned event) {
        hitNpcs.remove(event.getNpc());
    }

    @Subscribe
    public void onGameTick(GameTick tick) {
        seedingAfterLogin = false;
        hitNpcs.values().removeIf(hitTick -> client.getTickCount() - hitTick > HIT_WINDOW_TICKS);
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event) {
        if (event.getGameState() == GameState.LOGIN_SCREEN) {
            counter.clearSession();
            hitNpcs.clear();
            seedingAfterLogin = true;
        }
    }
}
