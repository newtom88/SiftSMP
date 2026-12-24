package fr.runehollow.smp.util;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/** Ajoute au config.yml du serveur les réglages apparus depuis, avec leurs explications. Les valeurs choisies par l'admin restent. */
public final class ConfigFile {

    /** Listes au choix de l'admin : une ligne qu'il a retirée ne doit pas revenir. */
    private static final List<String> CHOICES = List.of("rtp.dimensions", "spawners.boutique", "spawners.metiers", "grades", "accueil.guide");
    private static final String VERSION = "version-reglages";

    private ConfigFile() {
    }

    public static void update(JavaPlugin plugin) {
        Path file = plugin.getDataFolder().toPath().resolve("config.yml");
        try (var in = plugin.getResource("config.yml")) {
            if (in == null || !Files.exists(file)) return;
            YamlConfiguration own = new YamlConfiguration();
            // Illisible, il lèverait une erreur ici : on n'y touche alors surtout pas.
            own.loadFromString(Files.readString(file));
            List<String> added = merge(own, YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            if (added.isEmpty()) return;
            Files.copy(file, file.resolveSibling("config.yml.ancien"), StandardCopyOption.REPLACE_EXISTING);
            own.options().width(1000);
            Files.writeString(file, own.saveToString());
            plugin.reloadConfig();
            plugin.getLogger().info("config.yml : " + added.size() + " nouveaux réglages ajoutés, les tiens sont gardés. Copie : config.yml.ancien");
        } catch (IOException | InvalidConfigurationException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "config.yml non mis à jour, les réglages d'origine complètent les tiens", e);
        }
    }

    /** Retourne les chemins ajoutés. */
    static List<String> merge(YamlConfiguration own, YamlConfiguration fresh) {
        List<String> added = new ArrayList<>();
        List<String> chosen = CHOICES.stream().filter(own::isConfigurationSection).toList();
        // Droit apparu en 0.22 : un grade qui voit /topluck voit aussi /suivi.
        List<String> rights = own.getStringList("grades.moderateur.droits");
        if (own.getInt(VERSION, 1) < 2 && rights.contains("smp.staff.topluck") && !rights.contains("smp.staff.suivi")) {
            rights.add("smp.staff.suivi");
            own.set("grades.moderateur.droits", rights);
            added.add("grades.moderateur.droits");
        }
        // Carte agrandie en 0.25.2 : seulement là où l'ancienne taille d'origine est restée.
        if (own.getInt(VERSION, 1) < 3) {
            for (String world : List.of("carte.overworld", "carte.nether", "carte.end")) {
                if (own.getInt(world) != 10_000) continue;
                own.set(world, fresh.getInt(world));
                added.add(world);
            }
        }
        for (String path : fresh.getKeys(true)) {
            if (own.isSet(path) || removed(own, chosen, path) || !room(own, path)) continue;
            if (fresh.isConfigurationSection(path)) own.createSection(path);
            else {
                own.set(path, fresh.get(path));
                added.add(path);
            }
            own.setComments(path, fresh.getComments(path));
            own.setInlineComments(path, fresh.getInlineComments(path));
        }
        if (own.getInt(VERSION, 1) < fresh.getInt(VERSION, 1)) own.set(VERSION, fresh.getInt(VERSION));
        return added;
    }

    private static boolean removed(YamlConfiguration own, List<String> chosen, String path) {
        for (String list : chosen) {
            if (!path.startsWith(list + ".")) continue;
            String entry = path.substring(list.length() + 1).split("\\.")[0];
            if (!own.isSet(list + "." + entry)) return true;
        }
        return false;
    }

    /** false si une simple valeur de l'admin occupe la place d'une section. */
    private static boolean room(YamlConfiguration own, String path) {
        for (int dot = path.indexOf('.'); dot > 0; dot = path.indexOf('.', dot + 1)) {
            String parent = path.substring(0, dot);
            if (own.isSet(parent) && !own.isConfigurationSection(parent)) return false;
        }
        return true;
    }
}
