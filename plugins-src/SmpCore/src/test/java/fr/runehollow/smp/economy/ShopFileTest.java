package fr.runehollow.smp.economy;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class ShopFileTest {

    private static YamlConfiguration yaml(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    @Test public void keepsAdminPricesAndAddsNews() throws Exception {
        String fresh;
        try (var in = ShopFileTest.class.getResourceAsStream("/shop.yml")) {
            fresh = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String old = """
                categories:
                  Minerais:
                    icone: DIAMOND
                    objets:
                      DIAMOND: { achat: 9000, vente: 10, rarete: rare }
                      COAL: { achat: 40, vente: 8 }
                      ELYTRA: { achat: 99999, vente: 0 }
                """;
        YamlConfiguration merged = yaml(ShopFile.merge(old, fresh));
        assertEquals(2, merged.getInt("version"));
        assertEquals(9000, merged.getInt("categories.Minerais.objets.DIAMOND.achat"));
        assertEquals("rare", merged.getString("categories.Minerais.objets.DIAMOND.rarete"));
        assertEquals(40, merged.getInt("categories.Minerais.objets.COAL.achat"));
        assertEquals(99999, merged.getInt("categories.Ajouts.objets.ELYTRA.achat"));
        assertEquals(680, merged.getInt("categories.Redstone.objets.HOPPER.achat"));
        // Rien à garder : le fichier du plugin reste identique, commentaires compris.
        assertEquals(fresh, ShopFile.merge("categories: {}", fresh));
    }
}
