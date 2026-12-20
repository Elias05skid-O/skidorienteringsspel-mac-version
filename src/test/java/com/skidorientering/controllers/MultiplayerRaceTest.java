package com.skidorientering.controllers;

import com.skidorientering.views.ControllerLobbyView;
import com.skidorientering.views.ControllerLobbyView.Player;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiplayerRaceTest {
    private static final List<Player> PLAYERS = List.of(
            new Player(1, 10, "Xbox", ControllerLobbyView.PLAYER_COLORS.get(0)),
            new Player(2, 11, "Xbox", ControllerLobbyView.PLAYER_COLORS.get(1)),
            new Player(3, 12, "Xbox", ControllerLobbyView.PLAYER_COLORS.get(2)));

    private static String text(String html) {
        return html.replaceAll("<[^>]+>", "").replace("&nbsp;", " ").replaceAll(" +", " ").trim();
    }

    @Test
    void beforeTheFirstControlNobodyIsThere() {
        String board = MultiplayerRaceTest.text(MultiplayerRace.leaderboard(PLAYERS,
                List.of(List.of(), List.of(), List.of()), List.of(30.0, 30.0, 30.0), 5));
        assertEquals("Mot kontroll 1 – ingen är framme än", board);
    }

    @Test
    void showsTheFirstAtTheLatestControlAndTheGapsBehind() {
        // Spelare 2 was first to control 2 at 1:40, Spelare 1 there at 1:52; Spelare 3 is still on the way.
        String board = text(MultiplayerRace.leaderboard(PLAYERS,
                List.of(List.of(50.0, 112.0), List.of(55.0, 100.0), List.of(60.0)), List.of(130.0, 130.0, 130.0),
                5));
        assertEquals("Kontroll 2 1. Spelare 2 1:40 2. Spelare 1 +0:12 3. Spelare 3 +0:30 …", board);
    }

    @Test
    void theNextControlTakesOverWhenSomeoneGetsThere() {
        // Spelare 1 was second to control 2 but first to control 3.
        String board = text(MultiplayerRace.leaderboard(PLAYERS,
                List.of(List.of(50.0, 112.0, 150.0), List.of(55.0, 100.0), List.of(60.0)),
                List.of(155.0, 155.0, 155.0), 5));
        assertTrue(board.startsWith("Kontroll 3 1. Spelare 1 2:30 2. Spelare 2 +0:05 … 3. Spelare 3 +0:05 …"),
                board);
    }

    @Test
    void theFinishIsCalledMål() {
        String board = text(MultiplayerRace.leaderboard(PLAYERS,
                List.of(List.of(10.0, 20.0, 30.0), List.of(10.0, 20.0), List.of(10.0)), List.of(40.0, 40.0, 40.0),
                2));
        assertTrue(board.startsWith("Mål 1. Spelare 1 0:30"), board);
    }

    @Test
    void sticksAndTriggersHaveADeadZone() {
        assertEquals(0, GamepadPlayer.axis(0.2));
        assertEquals(1, GamepadPlayer.axis(1));
        assertEquals(-1, GamepadPlayer.axis(-1));
        assertEquals(0, GamepadPlayer.trigger(0.03));
        assertEquals(1, GamepadPlayer.trigger(1));
        assertEquals(0.5, GamepadPlayer.trigger(0.525), 1e-9);
    }
}
