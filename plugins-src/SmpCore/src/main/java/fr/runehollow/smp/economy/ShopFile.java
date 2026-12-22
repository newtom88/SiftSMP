package fr.runehollow.smp.economy;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ajoute les nouveautés du plugin à un ancien shop.yml, en gardant les prix de l'admin. */
final class ShopFile {

    private ShopFile() {
    }

    static void update(JavaPlugin plugin) {
        Path file = plugin.getDataFolder().toPath().resolve("shop.yml");
        try (InputStream in = plugin.getResource("shop.yml")) {
            if (!Files.exists(file) || in == null) return;
            String fresh = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String old = Files.readString(file);
            if (version(old) >= version(fresh)) return;
            Files.copy(file, file.resolveSibling("shop.yml.ancien"), StandardCopyOption.REPLACE_EXISTING);
            Files.writeString(file, merge(old, fresh));
            plugin.getLogger().info("shop.yml mis à jour : nouveaux objets ajoutés, tes prix sont gardés. Copie : shop.yml.ancien");
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "shop.yml non mis à jour, l'ancien reste utilisé", e);
        }
    }

    private static YamlConfiguration read(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    private static int version(String text) {
        return read(text).getInt("version", 1);
    }

    /** Objet -> réglages, écrits sur une ligne comme dans le fichier. */
    private static Map<String, String> offers(String text) {
        Map<String, String> offers = new LinkedHashMap<>();
        ConfigurationSection root = read(text).getConfigurationSection("categories");
        if (root == null) return offers;
        for (String category : root.getKeys(false)) {
            ConfigurationSection items = root.getConfigurationSection(category + ".objets");
            if (items == null) continue;
            for (String key : items.getKeys(false)) {
                String rarity = items.getString(key + ".rarete");
                offers.put(key, "{ achat: " + items.getLong(key + ".achat") + ", vente: " + items.getLong(key + ".vente")
                        + (rarity == null ? "" : ", rarete: " + rarity) + " }");
            }
        }
        return offers;
    }

    /** Le nouveau texte, avec les prix de l'ancien. Les objets ajoutés par l'admin vont dans leur catégorie. */
    static String merge(String old, String fresh) {
        Map<String, String> known = offers(fresh);
        StringBuilder extra = new StringBuilder();
        String result = fresh;
        for (Map.Entry<String, String> offer : offers(old).entrySet()) {
            String now = known.get(offer.getKey());
            if (now == null) {
                extra.append("      ").append(offer.getKey()).append(": ").append(offer.getValue()).append('\n');
            } else if (!now.equals(offer.getValue())) {
                result = Pattern.compile("^( +" + Pattern.quote(offer.getKey()) + ": )\\{.*}$", Pattern.MULTILINE).matcher(result)
                        .replaceFirst("$1" + Matcher.quoteReplacement(offer.getValue()));
            }
        }
        if (extra.isEmpty()) return result;
        return result.stripTrailing() + "\n  Ajouts:\n    icone: NETHER_STAR\n    objets:\n" + extra;
    }
}
