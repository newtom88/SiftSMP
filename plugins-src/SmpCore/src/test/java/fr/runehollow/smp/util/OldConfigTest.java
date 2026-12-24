package fr.runehollow.smp.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

/** Un serveur garde son ancien config.yml après une mise à jour : tout doit marcher quand même. */
public class OldConfigTest {

    private static YamlConfiguration config(String content) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(content);
        config.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(
                OldConfigTest.class.getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)));
        return config;
    }

    @Test public void missingSectionsUseDefaults() throws Exception {
        YamlConfiguration old = config("hardcore:\n  vie-de-base: 20\nmessages:\n  erreur: 'x'\n");
        assertEquals(List.of("overworld", "nether", "end", "sift"), List.copyOf(Keys.of(old, "rtp.dimensions")));
        assertEquals("nether", old.getString("rtp.dimensions.nether.monde"));
        assertEquals(3000, old.getInt("rtp.dimensions.nether.rayon"));
        assertEquals(5, old.getInt("rtp.dimensions.overworld.attente"));
        assertEquals(5, old.getInt("teleportation.homes-max"));
        // Section rtp de la version précédente, sans les nouvelles conditions.
        YamlConfiguration previous = config("rtp:\n  dimensions:\n    end: { monde: end, rayon: 3000 }\n");
        assertTrue(previous.getBoolean("rtp.dimensions.end.dragon"));
        assertTrue(previous.getBoolean("rtp.dimensions.end.visite"));
        assertFalse(old.getBoolean("rtp.dimensions.overworld.visite"));
        assertFalse(old.getBoolean("rtp.dimensions.nether.dragon"));
        assertTrue(old.isConfigurationSection("cours.raretes.epique"));
        assertEquals(250, old.getInt("cours.raretes.epique.max"));
        assertEquals(5, old.getInt("hotel-de-vente.taxe"));
        assertNotNull(old.getString("messages.home-cree"));
        assertEquals(1000, old.getInt("villageois.echanges-avant-pause"));
        assertEquals(List.of(6, 11, 17), old.getIntegerList("metiers.enchantements.niveau-metier"));
        assertEquals(180, old.getInt("races.recharge.ender"));
        assertEquals(2.0, old.getDouble("races.degats-eau"), 0);
        assertFalse(old.getBoolean("races.degats-au-terrain"));
        assertEquals("x", old.getString("messages.erreur"));
    }

    @Test public void serverChoicesWin() throws Exception {
        YamlConfiguration own = config("rtp:\n  dimensions:\n    overworld: { rayon: 100 }\n");
        assertEquals(Set.of("overworld"), Keys.of(own, "rtp.dimensions"));
        assertEquals(100, own.getInt("rtp.dimensions.overworld.rayon"));
    }

    @Test public void newSettingsAreAddedWithoutTouchingTheOthers() throws Exception {
        YamlConfiguration fresh = config("");
        fresh = (YamlConfiguration) fresh.getDefaults();
        YamlConfiguration own = new YamlConfiguration();
        own.loadFromString("carte: { overworld: 10000, nether: 3000 }\n# Mon commentaire\ncombat:\n  duree: 42\nspawners:\n  boutique: { COW: 1 }\ngrades:\n  moderateur: { droits: [smp.staff.topluck] }\n");
        assertFalse(ConfigFile.merge(own, fresh).isEmpty());
        assertEquals(42, own.getInt("combat.duree"));
        assertEquals("l'ancienne taille d'origine suit", 200_000, own.getInt("carte.overworld"));
        assertEquals("un choix de l'admin reste", 3000, own.getInt("carte.nether"));
        assertEquals(10, own.getInt("clans.perte-mort"));
        assertEquals("un choix retiré ne revient pas", Set.of("COW"), own.getConfigurationSection("spawners.boutique").getKeys(false));
        assertEquals(List.of("smp.staff.topluck", "smp.staff.suivi"), own.getStringList("grades.moderateur.droits"));
        YamlConfiguration again = new YamlConfiguration();
        again.loadFromString(own.saveToString());
        assertTrue(own.saveToString().contains("# Mon commentaire"));
        assertTrue(own.saveToString().contains("Part de la banque perdue"));
        assertEquals("rien à refaire au démarrage suivant", List.of(), ConfigFile.merge(again, fresh));
        assertEquals(fresh.getString("messages.clan-aide"), again.getString("messages.clan-aide"));
    }
}
