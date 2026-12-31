package dev.aurelium.auraskills.bukkit.ui;

import dev.aurelium.slate.text.TextFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pre-parsed Adventure {@link Component} template for boss bar messages.
 *
 * <p>Compiling the MiniMessage/legacy template once per message format avoids repeated
 * {@link TextFormatter#toComponent(String)} and MiniMessage parsing allocations on every
 * XP gain event, while falling back to full parsing for templates whose formatting depends
 * on the substituted text (such as gradients, rainbows, PlaceholderAPI placeholders, or
 * placeholders inside tag arguments).
 */
final class BossBarTemplate {

    enum Placeholder {
        SKILL("{skill}", true),
        LEVEL("{level}", true),
        CURRENT_XP("{current_xp}", true),
        LEVEL_XP("{level_xp}", false),
        PERCENT("{percent}", false),
        XP_GAINED("{xp_gained}", true),
        INCOME("{income}", true);

        static final Placeholder[] VALUES = values();

        private final String token;
        private final boolean allowedWhenMaxed;
        private final int bit;

        Placeholder(String token, boolean allowedWhenMaxed) {
            this.token = token;
            this.allowedWhenMaxed = allowedWhenMaxed;
            this.bit = 1 << ordinal();
        }

        String token() {
            return token;
        }

        boolean isActive(boolean maxed) {
            return !maxed || allowedWhenMaxed;
        }

        int bit() {
            return bit;
        }
    }

    private final String raw;
    private final boolean fallback;
    private final boolean hasPapiSyntax;
    private final int usedPlaceholderMask;
    @Nullable
    private final CompiledNode root;

    private BossBarTemplate(String raw, boolean fallback, boolean hasPapiSyntax, int usedPlaceholderMask, @Nullable CompiledNode root) {
        this.raw = raw;
        this.fallback = fallback;
        this.hasPapiSyntax = hasPapiSyntax;
        this.usedPlaceholderMask = usedPlaceholderMask;
        this.root = root;
    }

    static BossBarTemplate compile(String raw, boolean maxed, TextFormatter formatter) {
        boolean hasPapiSyntax = countChar(raw, '%') >= 2;
        int[] expectedCounts = new int[Placeholder.VALUES.length];
        int usedMask = 0;
        boolean unsafeContext = false;

        int index = 0;
        while (index < raw.length()) {
            int brace = raw.indexOf('{', index);
            if (brace == -1) {
                break;
            }
            Placeholder matched = matchPlaceholder(raw, brace, maxed);
            if (matched != null) {
                expectedCounts[matched.ordinal()]++;
                usedMask |= matched.bit();
                int end = brace + matched.token().length();
                if (hasUnsafeContext(raw, brace, end)) {
                    unsafeContext = true;
                    break;
                }
                index = end;
            } else {
                index = brace + 1;
            }
        }

        if (unsafeContext || (usedMask != 0 && containsDynamicPerCharTag(raw))) {
            return new BossBarTemplate(raw, true, hasPapiSyntax, usedMask, null);
        }

        Component parsed = formatter.toComponent(raw);
        int[] actualCounts = new int[Placeholder.VALUES.length];
        CompiledNode compiledRoot = compileNode(parsed, maxed, actualCounts);

        if (!Arrays.equals(expectedCounts, actualCounts)) {
            return new BossBarTemplate(raw, true, hasPapiSyntax, usedMask, null);
        }

        return new BossBarTemplate(raw, false, hasPapiSyntax, usedMask, compiledRoot);
    }

    String raw() {
        return raw;
    }

    boolean isFallback() {
        return fallback;
    }

    boolean hasPapiSyntax() {
        return hasPapiSyntax;
    }

    boolean isDynamic() {
        return root != null && root.isDynamic();
    }

    boolean uses(Placeholder placeholder) {
        return (usedPlaceholderMask & placeholder.bit()) != 0;
    }

    Component render(String[] values) {
        if (root == null) {
            throw new IllegalStateException("Cannot render fallback template directly");
        }
        return root.render(values);
    }

    static boolean containsSpecialChars(String value, boolean rejectPercent) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '<' || c == '&' || c == '§' || c == '{' || c == '\\' || (rejectPercent && c == '%')) {
                return true;
            }
        }
        return false;
    }

    private static int countChar(String s, char target) {
        int count = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == target) {
                count++;
            }
        }
        return count;
    }

    @Nullable
    private static Placeholder matchPlaceholder(String s, int offset, boolean maxed) {
        for (Placeholder placeholder : Placeholder.VALUES) {
            if (placeholder.isActive(maxed) && s.startsWith(placeholder.token(), offset)) {
                return placeholder;
            }
        }
        return null;
    }

    private static boolean hasUnsafeContext(String raw, int start, int end) {
        if (start > 0) {
            char prev = raw.charAt(start - 1);
            if (prev == '&' || prev == '§' || prev == '\\') {
                return true;
            }
        }
        return isInsideAngleBrackets(raw, start, end);
    }

    private static boolean isInsideAngleBrackets(String raw, int start, int end) {
        int open = -1;
        for (int i = start - 1; i >= 0; i--) {
            char c = raw.charAt(i);
            if (c == '>') {
                return false;
            }
            if (c == '<') {
                open = i;
                break;
            }
        }
        if (open == -1) {
            return false;
        }
        for (int i = end; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '>') {
                return true;
            }
            if (c == '<') {
                return false;
            }
        }
        return false;
    }

    private static boolean containsDynamicPerCharTag(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        return lower.contains("<gradient") || lower.contains("<rainbow") || lower.contains("<pride");
    }

    private static CompiledNode compileNode(Component component, boolean maxed, int[] actualCounts) {
        List<Component> children = component.children();
        CompiledNode[] compiledChildren = new CompiledNode[children.size()];
        boolean hasDynamicChild = false;
        for (int i = 0; i < children.size(); i++) {
            CompiledNode child = compileNode(children.get(i), maxed, actualCounts);
            compiledChildren[i] = child;
            if (child.isDynamic()) {
                hasDynamicChild = true;
            }
        }

        if (component instanceof TextComponent textComponent) {
            String content = textComponent.content();
            Segment[] segments = splitContent(content, maxed, actualCounts);
            if (segments == null && !hasDynamicChild) {
                return new StaticNode(component);
            }
            if (segments != null && !hasDynamicChild) {
                return new DynamicTextLeafNode(textComponent, segments, literalLength(segments));
            }
            if (segments != null) {
                return new DynamicTextAndChildrenNode(textComponent.style(), segments, literalLength(segments), compiledChildren);
            }
        }

        if (!hasDynamicChild) {
            return new StaticNode(component);
        }
        return new DynamicChildrenNode(component, compiledChildren);
    }

    @Nullable
    private static Segment[] splitContent(String content, boolean maxed, int[] actualCounts) {
        int brace = content.indexOf('{');
        if (brace == -1) {
            return null;
        }
        List<Segment> segments = null;
        int literalStart = 0;
        int index = brace;
        while (index < content.length()) {
            int nextBrace = content.indexOf('{', index);
            if (nextBrace == -1) {
                break;
            }
            Placeholder matched = matchPlaceholder(content, nextBrace, maxed);
            if (matched != null) {
                if (segments == null) {
                    segments = new ArrayList<>(4);
                }
                if (nextBrace > literalStart) {
                    segments.add(new Segment(content.substring(literalStart, nextBrace), null));
                }
                segments.add(new Segment(null, matched));
                actualCounts[matched.ordinal()]++;
                literalStart = nextBrace + matched.token().length();
                index = literalStart;
            } else {
                index = nextBrace + 1;
            }
        }
        if (segments == null) {
            return null;
        }
        if (literalStart < content.length()) {
            segments.add(new Segment(content.substring(literalStart), null));
        }
        return segments.toArray(new Segment[0]);
    }

    private static int literalLength(Segment[] segments) {
        int len = 0;
        for (Segment segment : segments) {
            if (segment.literal != null) {
                len += segment.literal.length();
            }
        }
        return len;
    }

    private static String renderSegments(Segment[] segments, int literalLength, String[] values) {
        if (segments.length == 1 && segments[0].placeholder != null) {
            return values[segments[0].placeholder.ordinal()];
        }
        StringBuilder sb = new StringBuilder(literalLength + 16);
        for (Segment segment : segments) {
            if (segment.literal != null) {
                sb.append(segment.literal);
            } else if (segment.placeholder != null) {
                sb.append(values[segment.placeholder.ordinal()]);
            }
        }
        return sb.toString();
    }

    private static List<Component> renderChildren(CompiledNode[] children, String[] values) {
        if (children.length == 1) {
            return List.of(children[0].render(values));
        }
        Component[] rendered = new Component[children.length];
        for (int i = 0; i < children.length; i++) {
            rendered[i] = children[i].render(values);
        }
        return Arrays.asList(rendered);
    }

    private record Segment(@Nullable String literal, @Nullable Placeholder placeholder) {
    }

    private interface CompiledNode {
        boolean isDynamic();

        Component render(String[] values);
    }

    private record StaticNode(Component component) implements CompiledNode {
        @Override
        public boolean isDynamic() {
            return false;
        }

        @Override
        public Component render(String[] values) {
            return component;
        }
    }

    private record DynamicTextLeafNode(TextComponent base, Segment[] segments, int literalLength) implements CompiledNode {
        @Override
        public boolean isDynamic() {
            return true;
        }

        @Override
        public Component render(String[] values) {
            return base.content(renderSegments(segments, literalLength, values));
        }
    }

    private record DynamicChildrenNode(Component base, CompiledNode[] children) implements CompiledNode {
        @Override
        public boolean isDynamic() {
            return true;
        }

        @Override
        public Component render(String[] values) {
            return base.children(renderChildren(children, values));
        }
    }

    private record DynamicTextAndChildrenNode(Style style, Segment[] segments, int literalLength, CompiledNode[] children) implements CompiledNode {
        @Override
        public boolean isDynamic() {
            return true;
        }

        @Override
        public Component render(String[] values) {
            String content = renderSegments(segments, literalLength, values);
            return Component.text(content, style).children(renderChildren(children, values));
        }
    }

}
