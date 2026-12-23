package fr.runehollow.smp.race;

import fr.runehollow.smp.util.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class RaceMenu {

    private final RaceModule module;

    public RaceMenu(RaceModule module) {
        this.module = module;
    }

    public void choose(Player player) {
        Menu menu = new Menu(27, "Choisis ta race");
        int slot = 10;
        for (Race race : Race.values()) {
            // 10, 11, 12 puis 14, 15, 16 : trois de chaque côté.
            menu.set(slot, icon(race, "Clique pour choisir"), p -> confirm(p, race));
            slot += slot == 12 ? 2 : 1;
        }
        menu.open(player);
    }

    private void confirm(Player player, Race race) {
        Menu menu = new Menu(27, "Devenir " + race.label() + " ?");
        menu.set(11, Menu.icon(Material.LIME_WOOL, "Confirmer", "Définitif jusqu'à ta mort !"), p -> {
            p.closeInventory();
            module.pick(p, race);
        });
        menu.set(13, icon(race));
        menu.set(15, Menu.icon(Material.RED_WOOL, "Retour"), this::choose);
        menu.open(player);
    }

    public void show(Player viewer, String owner, Race race) {
        if (viewer.getName().equals(owner)) {
            module.skills().open(viewer, icon(race));
            return;
        }
        Menu menu = new Menu(27, owner + " : " + race.label());
        menu.set(13, icon(race));
        menu.open(viewer);
    }

    private ItemStack icon(Race race, String... extra) {
        List<String> lore = new ArrayList<>();
        race.strengths().forEach(s -> lore.add("+ " + s));
        if (!race.power().isEmpty()) {
            lore.add("Clic droit avec une épée : " + race.power());
            lore.add("Recharge : " + module.plugin().getConfig().getInt("races.recharge." + race.key()) + " s");
        }
        race.weaknesses().forEach(w -> lore.add("- " + w));
        lore.addAll(List.of(extra));
        Material material = Material.matchMaterial(race.icon());
        return Menu.icon(material == null ? Material.PAPER : material, race.label(), lore.toArray(String[]::new));
    }
}
