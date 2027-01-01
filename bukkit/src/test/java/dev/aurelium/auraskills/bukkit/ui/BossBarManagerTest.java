package dev.aurelium.auraskills.bukkit.ui;

import dev.aurelium.auraskills.api.skill.Skills;
import dev.aurelium.auraskills.bukkit.AuraSkills;
import dev.aurelium.auraskills.common.config.Option;
import dev.aurelium.auraskills.common.util.TestSession;
import dev.aurelium.slate.text.TextFormatter;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class BossBarManagerTest {

    private static ServerMock server;
    private static AuraSkills plugin;

    @BeforeAll
    static void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(AuraSkills.class, TestSession.create());
    }

    @AfterAll
    static void unload() {
        MockBukkit.unmock();
    }

    @Test
    void testIncrementAction() {
        BossBarManager bossBarManager = new BossBarManager(plugin);

        bossBarManager.loadOptions();

        PlayerMock player = server.addPlayer();

        assertEquals(-1, bossBarManager.getCurrentAction(player, Skills.FARMING));

        bossBarManager.incrementAction(player, Skills.FARMING);

        assertEquals(0, bossBarManager.getCurrentAction(player, Skills.FARMING));

        bossBarManager.incrementAction(player, Skills.FARMING);
        bossBarManager.incrementAction(player, Skills.FARMING);

        assertEquals(2, bossBarManager.getCurrentAction(player, Skills.FARMING));
    }

    @Test
    void testIncrementActionMultiMode() {
        AuraSkills plugin = MockBukkit.load(AuraSkills.class, new TestSession(Map.of(Option.BOSS_BAR_MODE, "multi")));

        BossBarManager bossBarManager = new BossBarManager(plugin);

        bossBarManager.loadOptions();

        PlayerMock player = server.addPlayer();

        assertEquals(-1, bossBarManager.getCurrentAction(player, Skills.FARMING));

        bossBarManager.incrementAction(player, Skills.FARMING);

        assertEquals(0, bossBarManager.getCurrentAction(player, Skills.FARMING));

        bossBarManager.incrementAction(player, Skills.FARMING);
        bossBarManager.incrementAction(player, Skills.FARMING);

        assertEquals(2, bossBarManager.getCurrentAction(player, Skills.FARMING));
    }

    @Test
    void testBossBarTemplateCachedAcrossRepeatedXpUpdates() {
        AtomicInteger deserializeCalls = new AtomicInteger();
        TextFormatter countingFormatter = new TextFormatter() {
            @Override
            public Component toComponent(String message) {
                deserializeCalls.incrementAndGet();
                return super.toComponent(message);
            }
        };
        TextFormatter referenceFormatter = new TextFormatter();

        BossBarManager bossBarManager = new BossBarManager(plugin, countingFormatter);
        bossBarManager.loadOptions();

        PlayerMock player = server.addPlayer();
        Locale locale = plugin.getLocale(player);

        // Simulate repeated block breaks updating the XP boss bar
        for (int i = 1; i <= 200; i++) {
            double currentXp = i * 2.5;
            double levelXp = 1000.0;
            double xpGained = 2.5;

            bossBarManager.sendBossBar(player, Skills.MINING, currentXp, levelXp, xpGained, 5, false, 0.0);

            Component actual = bossBarManager.getBossBarName(player, Skills.MINING, currentXp, (long) levelXp, xpGained, 5, false, 0.0, locale);
            String expectedPercent = bossBarManager.getPercentFormat().format(currentXp / (double) (long) levelXp * 100);
            String expectedRaw = "<gold>+2.5 " + Skills.MINING.getDisplayName(locale, false) + " XP <gray>(" + expectedPercent + "%)";
            assertEquals(referenceFormatter.toComponent(expectedRaw), actual);
        }

        // Only a single MiniMessage parse should have happened across all 200 updates
        assertEquals(1, deserializeCalls.get());

        // Income and maxed variants compile once each and stay cached
        bossBarManager.sendBossBar(player, Skills.MINING, 500.0, 1000.0, 2.5, 5, false, 1.5);
        bossBarManager.sendBossBar(player, Skills.MINING, 502.5, 1000.0, 2.5, 5, false, 1.5);
        assertEquals(2, deserializeCalls.get());

        bossBarManager.sendBossBar(player, Skills.MINING, 500.0, 1000.0, 2.5, 100, true, 0.0);
        bossBarManager.sendBossBar(player, Skills.MINING, 502.5, 1000.0, 2.5, 100, true, 0.0);
        assertEquals(3, deserializeCalls.get());

        // Reloading options invalidates the template cache and recompiles on next use
        bossBarManager.loadOptions();
        bossBarManager.sendBossBar(player, Skills.MINING, 10.0, 1000.0, 2.5, 5, false, 0.0);
        bossBarManager.sendBossBar(player, Skills.MINING, 12.5, 1000.0, 2.5, 5, false, 0.0);
        assertEquals(4, deserializeCalls.get());
    }

}
