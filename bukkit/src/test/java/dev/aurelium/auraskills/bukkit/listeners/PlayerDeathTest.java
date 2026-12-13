package dev.aurelium.auraskills.bukkit.listeners;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerDeathTest {

    @Test
    void roundsDownTheLossOfEarnedLevels() {
        assertEquals(2, PlayerDeath.levelsLost(11, 1, 25));
        assertEquals(0, PlayerDeath.levelsLost(4, 1, 25));
        assertEquals(0, PlayerDeath.levelsLost(11, 1, 0));
        assertEquals(0, PlayerDeath.levelsLost(1, 5, 25));
    }
}
