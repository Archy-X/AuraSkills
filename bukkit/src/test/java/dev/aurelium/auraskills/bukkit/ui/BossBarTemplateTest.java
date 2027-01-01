package dev.aurelium.auraskills.bukkit.ui;

import dev.aurelium.auraskills.bukkit.ui.BossBarTemplate.Placeholder;
import dev.aurelium.auraskills.common.util.text.TextUtil;
import dev.aurelium.slate.text.TextFormatter;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BossBarTemplateTest {

    private static final TextFormatter FORMATTER = new TextFormatter();

    private static String[] sampleValues() {
        String[] values = new String[Placeholder.VALUES.length];
        values[Placeholder.SKILL.ordinal()] = "Mining";
        values[Placeholder.LEVEL.ordinal()] = "12";
        values[Placeholder.CURRENT_XP.ordinal()] = "425.5";
        values[Placeholder.LEVEL_XP.ordinal()] = "1.2K";
        values[Placeholder.PERCENT.ordinal()] = "35.46";
        values[Placeholder.XP_GAINED.ordinal()] = "+3.5";
        values[Placeholder.INCOME.ordinal()] = "1.25";
        return values;
    }

    private static String replaceLegacy(String raw, String[] values, boolean maxed) {
        if (!maxed) {
            return TextUtil.replace(raw,
                    "{skill}", values[Placeholder.SKILL.ordinal()],
                    "{level}", values[Placeholder.LEVEL.ordinal()],
                    "{current_xp}", values[Placeholder.CURRENT_XP.ordinal()],
                    "{level_xp}", values[Placeholder.LEVEL_XP.ordinal()],
                    "{percent}", values[Placeholder.PERCENT.ordinal()],
                    "{xp_gained}", values[Placeholder.XP_GAINED.ordinal()],
                    "{income}", values[Placeholder.INCOME.ordinal()]);
        } else {
            return TextUtil.replace(raw,
                    "{skill}", values[Placeholder.SKILL.ordinal()],
                    "{level}", values[Placeholder.LEVEL.ordinal()],
                    "{current_xp}", values[Placeholder.CURRENT_XP.ordinal()],
                    "{xp_gained}", values[Placeholder.XP_GAINED.ordinal()],
                    "{income}", values[Placeholder.INCOME.ordinal()]);
        }
    }

    @Test
    void testDefaultTemplatesMatchFullDeserialization() {
        String[] templates = {
                "<gold>{xp_gained} {skill} XP <gray>({percent}%)",
                "<gold>{xp_gained} {skill} XP <gray>(MAXED)",
                "<gold>{xp_gained} {skill} XP <gray>({percent}%) <green>(+${income})",
                "<gold>{xp_gained} {skill} XP <gray>(MAXED) <green>(+${income})"
        };
        boolean[] maxedFlags = {false, true, false, true};
        String[] values = sampleValues();

        for (int i = 0; i < templates.length; i++) {
            String raw = templates[i];
            boolean maxed = maxedFlags[i];

            BossBarTemplate compiled = BossBarTemplate.compile(raw, maxed, FORMATTER);
            assertFalse(compiled.isFallback(), "Expected compiled fast path for: " + raw);
            assertFalse(compiled.hasPapiSyntax(), "Default template should not trigger PAPI syntax: " + raw);

            Component actual = compiled.render(values);
            Component expected = FORMATTER.toComponent(replaceLegacy(raw, values, maxed));
            assertEquals(expected, actual, "Mismatch for template: " + raw);
        }
    }

    @Test
    void testLegacyHexNestedAndRepeatedPlaceholders() {
        String[] templates = {
                "&6{xp_gained} &b{skill} Lv.{level} &7({current_xp}/{level_xp})",
                "§a{xp_gained} §f{skill} §7({percent}%)",
                "<#ffaa00><bold>{xp_gained}</bold> <italic>{skill}</italic></#ffaa00> <gray>{current_xp}/{level_xp}",
                "<gold>{skill} - {skill} ({xp_gained})",
                "\\<gold>{xp_gained} {skill}",
                "<gold>{xp_gained} < {level_xp} <gray>({percent}%)",
                "<gold>{xp_gained}"
        };
        String[] values = sampleValues();

        for (String raw : templates) {
            BossBarTemplate compiled = BossBarTemplate.compile(raw, false, FORMATTER);
            assertFalse(compiled.isFallback(), "Expected compiled fast path for: " + raw);

            Component actual = compiled.render(values);
            Component expected = FORMATTER.toComponent(replaceLegacy(raw, values, false));
            assertEquals(expected, actual, "Mismatch for template: " + raw);
        }
    }

    @Test
    void testMaxedTemplateLeavesLevelXpAndPercentLiteral() {
        String raw = "<gold>{xp_gained} {skill} <gray>{level_xp} ({percent}%)";
        String[] values = sampleValues();

        BossBarTemplate compiled = BossBarTemplate.compile(raw, true, FORMATTER);
        assertFalse(compiled.isFallback());
        assertFalse(compiled.uses(Placeholder.LEVEL_XP));
        assertFalse(compiled.uses(Placeholder.PERCENT));
        assertTrue(compiled.uses(Placeholder.XP_GAINED));
        assertTrue(compiled.uses(Placeholder.SKILL));

        Component actual = compiled.render(values);
        Component expected = FORMATTER.toComponent(replaceLegacy(raw, values, true));
        assertEquals(expected, actual);
    }

    @Test
    void testUsedPlaceholderBitmaskSkipsUnusedPlaceholders() {
        BossBarTemplate compiled = BossBarTemplate.compile("<gold>{xp_gained} {skill} XP <gray>({percent}%)", false, FORMATTER);
        assertTrue(compiled.uses(Placeholder.XP_GAINED));
        assertTrue(compiled.uses(Placeholder.SKILL));
        assertTrue(compiled.uses(Placeholder.PERCENT));
        assertFalse(compiled.uses(Placeholder.LEVEL));
        assertFalse(compiled.uses(Placeholder.CURRENT_XP));
        assertFalse(compiled.uses(Placeholder.LEVEL_XP));
        assertFalse(compiled.uses(Placeholder.INCOME));
    }

    @Test
    void testStaticTemplateReusesSameComponentInstance() {
        BossBarTemplate compiled = BossBarTemplate.compile("<gold><bold>Max Level!", true, FORMATTER);
        assertFalse(compiled.isFallback());
        assertFalse(compiled.isDynamic());

        Component first = compiled.render(new String[0]);
        Component second = compiled.render(new String[0]);
        assertSame(first, second);
        assertEquals(FORMATTER.toComponent("<gold><bold>Max Level!"), first);

        // Static gradient with no placeholders is also cached as a single Component instance
        BossBarTemplate staticGradient = BossBarTemplate.compile("<gradient:red:blue>Max Level!</gradient>", true, FORMATTER);
        assertFalse(staticGradient.isFallback());
        assertFalse(staticGradient.isDynamic());
        Component gradFirst = staticGradient.render(new String[0]);
        Component gradSecond = staticGradient.render(new String[0]);
        assertSame(gradFirst, gradSecond);
        assertEquals(FORMATTER.toString(FORMATTER.toComponent("<gradient:red:blue>Max Level!</gradient>")), FORMATTER.toString(gradFirst));
    }

    @Test
    void testRepeatedRendersInvokeMiniMessageOnlyOnce() {
        AtomicInteger parseCount = new AtomicInteger();
        TextFormatter countingFormatter = new TextFormatter() {
            @Override
            public Component toComponent(String message) {
                parseCount.incrementAndGet();
                return super.toComponent(message);
            }
        };

        String raw = "<gold>{xp_gained} {skill} XP <gray>({percent}%)";
        BossBarTemplate compiled = BossBarTemplate.compile(raw, false, countingFormatter);
        assertEquals(1, parseCount.get());

        String[] values = sampleValues();
        for (int i = 0; i < 1000; i++) {
            values[Placeholder.PERCENT.ordinal()] = String.format("%.2f", i * 0.1);
            values[Placeholder.XP_GAINED.ordinal()] = "+" + i;
            Component rendered = compiled.render(values);
            if (i % 250 == 0) {
                assertEquals(FORMATTER.toComponent(replaceLegacy(raw, values, false)), rendered);
            }
        }
        assertEquals(1, parseCount.get(), "Compiled template must not re-invoke MiniMessage deserialization");
    }

    @Test
    void testDynamicPerCharTagsAndTagArgumentsFallBack() {
        String[] fallbackTemplates = {
                "<gradient:red:blue>{xp_gained} {skill} ({percent}%)</gradient>",
                "<rainbow>{xp_gained} {skill}</rainbow>",
                "<pride>{xp_gained} {skill}</pride>",
                "<hover:show_text:'Level {level}'>{skill}</hover>",
                "<hover:show_text:'<red>{level}</red>'>{level}</hover>",
                "<{skill}> {xp_gained}",
                "<color:{skill}>{xp_gained}</color>",
                "&{level} {skill}",
                "§{level} {skill}",
                "\\{skill}"
        };

        for (String raw : fallbackTemplates) {
            BossBarTemplate compiled = BossBarTemplate.compile(raw, false, FORMATTER);
            assertTrue(compiled.isFallback(), "Expected fallback for template: " + raw);
        }
    }

    @Test
    void testPlaceholderApiDetectionAndSpecialChars() {
        BossBarTemplate defaultXp = BossBarTemplate.compile("<gold>{xp_gained} {skill} XP <gray>({percent}%)", false, FORMATTER);
        assertFalse(defaultXp.hasPapiSyntax());

        BossBarTemplate withPapi = BossBarTemplate.compile("<gold>{xp_gained} %player_name% <gray>({percent}%)", false, FORMATTER);
        assertTrue(withPapi.hasPapiSyntax());

        assertFalse(BossBarTemplate.containsSpecialChars("Mining", true));
        assertFalse(BossBarTemplate.containsSpecialChars("+12.5", true));
        assertTrue(BossBarTemplate.containsSpecialChars("<aqua>Mining", false));
        assertTrue(BossBarTemplate.containsSpecialChars("&bMining", false));
        assertTrue(BossBarTemplate.containsSpecialChars("§bMining", false));
        assertTrue(BossBarTemplate.containsSpecialChars("{level}", false));
        assertTrue(BossBarTemplate.containsSpecialChars("Foo\\", false));
        assertFalse(BossBarTemplate.containsSpecialChars("50%", false));
        assertTrue(BossBarTemplate.containsSpecialChars("50%", true));
    }

}
