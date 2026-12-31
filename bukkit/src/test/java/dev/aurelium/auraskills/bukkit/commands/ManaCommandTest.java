package dev.aurelium.auraskills.bukkit.commands;

import dev.aurelium.auraskills.bukkit.AuraSkills;
import dev.aurelium.auraskills.common.commands.ManaCommand;
import dev.aurelium.auraskills.common.util.TestSession;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class ManaCommandTest {

    private static ServerMock server;
    private static AuraSkills plugin;

    @BeforeAll
    static void setUp() throws ReflectiveOperationException {
        // Adventure caches audiences by plugin name, so drop any left behind by earlier test classes
        var instances = Class.forName("net.kyori.adventure.platform.bukkit.BukkitAudiencesImpl").getDeclaredField("INSTANCES");
        instances.setAccessible(true);
        ((Map<?, ?>) instances.get(null)).clear();

        server = MockBukkit.mock();
        plugin = MockBukkit.load(AuraSkills.class, TestSession.create());
    }

    @AfterAll
    static void unload() {
        MockBukkit.unmock();
    }

    @Test
    void testManaOfOtherPlayer() {
        PlayerMock sender = server.addPlayer("Sender");
        PlayerMock target = server.addPlayer("Target");
        var issuer = plugin.getCommandManager().getCommandIssuer(sender);
        // Users are loaded asynchronously on join, so add the sender right away
        plugin.getUserManager().addUser(plugin.getUser(sender));

        new ManaCommand(plugin).onMana(issuer, plugin.getUser(target));

        String message = sender.nextMessage();
        assertTrue(message != null && message.contains("Target"), "Got: " + message);
    }

}
