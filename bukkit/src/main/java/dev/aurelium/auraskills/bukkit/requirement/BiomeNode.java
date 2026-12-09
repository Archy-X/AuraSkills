package dev.aurelium.auraskills.bukkit.requirement;

import dev.aurelium.auraskills.bukkit.AuraSkills;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;

public class BiomeNode extends RequirementNode {

    private final String biome;

    public BiomeNode(AuraSkills plugin, String biome, String message) {
        super(plugin, message);
        this.biome = biome;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean check(Player player) {
        try {
            NamespacedKey biomeKey = player.getLocation().getBlock().getBiome().getKey();

            return biomeKey.getKey().equalsIgnoreCase(biome) || biomeKey.toString().equalsIgnoreCase(biome);
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

}
