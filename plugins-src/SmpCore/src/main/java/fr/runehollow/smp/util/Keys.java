package fr.runehollow.smp.util;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Set;

public final class Keys {

    private Keys() {
    }

    /**
     * Clés d'une section, ou celles du config.yml du jar si le serveur ne l'a pas encore.
     * Bukkit retourne sinon une section vide quand elle n'existe que dans les valeurs par défaut.
     */
    public static Set<String> of(Configuration config, String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section != null && !section.getKeys(false).isEmpty()) return section.getKeys(false);
        Configuration defaults = config.getDefaults();
        ConfigurationSection fallback = defaults == null ? null : defaults.getConfigurationSection(path);
        return fallback == null ? Set.of() : fallback.getKeys(false);
    }
}
