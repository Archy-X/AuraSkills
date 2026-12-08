package dev.aurelium.auraskills.bukkit.listeners;

import dev.aurelium.auraskills.api.skill.Skill;
import dev.aurelium.auraskills.bukkit.AuraSkills;
import dev.aurelium.auraskills.common.config.Option;
import dev.aurelium.auraskills.common.user.User;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

public class PlayerDeath implements Listener {

    private final AuraSkills plugin;

    public PlayerDeath(AuraSkills plugin) {
        this.plugin = plugin;
    }

    static int levelsLost(int level, int startLevel, int percent) {
        return (int) (Math.max(0L, (long) level - startLevel) * percent / 100);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (plugin.configBoolean(Option.ON_DEATH_RESET_SKILLS) || plugin.configBoolean(Option.ON_DEATH_RESET_XP)) {
            Player player = event.getEntity();
            User user = plugin.getUser(player);
            boolean resetSkills = plugin.configBoolean(Option.ON_DEATH_RESET_SKILLS);
            int percent = Math.max(0, Math.min(100, plugin.configInt(Option.ON_DEATH_SKILL_LOSS_PERCENT)));
            for (Skill skill : plugin.getSkillRegistry().getValues()) {
                if (resetSkills) {
                    if (percent == 100) {
                        user.resetSkill(skill);
                    } else {
                        int level = user.getSkillLevel(skill);
                        int loss = levelsLost(level, plugin.config().getStartLevel(), percent);
                        if (loss > 0) {
                            user.resetSkill(skill, level - loss);
                        }
                    }
                } else if (plugin.configBoolean(Option.ON_DEATH_RESET_XP)) {
                    double ratio = plugin.configDouble(Option.ON_DEATH_RESET_XP_RATIO);
                    if (ratio > 0 && ratio < 1) {
                        user.setSkillXp(skill, user.getSkillXp(skill) * ratio);
                    } else {
                        user.setSkillXp(skill, 0);
                    }
                }
            }
            plugin.getModifierManager().applyModifiers(player, true);
        }
    }

}
