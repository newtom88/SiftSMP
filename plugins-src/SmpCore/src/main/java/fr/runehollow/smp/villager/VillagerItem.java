package fr.runehollow.smp.villager;

import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/** Un villageois rangé dans un objet : métier, niveau, offres et réputation sont conservés. */
public final class VillagerItem {

    private static final List<String> RANKS = List.of("Novice", "Apprenti", "Compagnon", "Expert", "Maître");

    private final VillagerModule module;
    private final NamespacedKey data;
    private final NamespacedKey unique;

    public VillagerItem(VillagerModule module) {
        this.module = module;
        this.data = new NamespacedKey(module.plugin(), "villageois");
        this.unique = new NamespacedKey(module.plugin(), "villageois_id");
    }

    static String profession(Villager villager) {
        return switch (villager.getProfession().key().value()) {
            case "armorer" -> "Armurier";
            case "butcher" -> "Boucher";
            case "cartographer" -> "Cartographe";
            case "cleric" -> "Clerc";
            case "farmer" -> "Fermier";
            case "fisherman" -> "Pêcheur";
            case "fletcher" -> "Fléchier";
            case "leatherworker" -> "Tanneur";
            case "librarian" -> "Bibliothécaire";
            case "mason" -> "Maçon";
            case "nitwit" -> "Simplet";
            case "shepherd" -> "Berger";
            case "toolsmith" -> "Fabricant d'outils";
            case "weaponsmith" -> "Fabricant d'armes";
            default -> "Sans emploi";
        };
    }

    static String title(Villager villager) {
        if (!villager.isAdult()) return "Bébé villageois";
        String profession = profession(villager);
        boolean worker = !villager.getRecipes().isEmpty();
        return worker ? profession + " " + RANKS.get(Math.clamp(villager.getVillagerLevel(), 1, 5) - 1).toLowerCase() : profession;
    }

    public boolean is(ItemStack item) {
        return item != null && item.getType() == Material.VILLAGER_SPAWN_EGG && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(data, PersistentDataType.STRING);
    }

    /** Range le villageois dans l'inventaire. false si c'est impossible ; il reste alors sur place. */
    public boolean pickUp(Player player, Villager villager) {
        if (player.getInventory().firstEmpty() == -1) {
            player.sendMessage(module.messages().get("inventaire-plein"));
            return false;
        }
        // L'objet peut être vendu ou donné : le verrou ne le suit pas.
        module.setOwner(villager, null);
        villager.leaveVehicle();
        EntitySnapshot snapshot = villager.createSnapshot();
        if (snapshot == null) return false;
        ItemStack item = Menu.icon(Material.VILLAGER_SPAWN_EGG, title(villager));
        ItemMeta meta = item.getItemMeta();
        meta.lore(lore(villager));
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(data, PersistentDataType.STRING, snapshot.getAsString());
        meta.getPersistentDataContainer().set(unique, PersistentDataType.STRING, UUID.randomUUID().toString());
        item.setItemMeta(meta);

        villager.remove();
        player.getInventory().addItem(item);
        player.saveData();
        return true;
    }

    private static List<Component> lore(Villager villager) {
        List<Component> lore = new ArrayList<>();
        List<MerchantRecipe> recipes = villager.getRecipes();
        for (MerchantRecipe recipe : recipes.subList(0, Math.min(6, recipes.size()))) {
            lore.add(Component.text("- " + recipe.getResult().getAmount() + " x ", NamedTextColor.GRAY)
                    .append(recipe.getResult().effectiveName()).decoration(TextDecoration.ITALIC, false));
        }
        if (recipes.size() > 6) lore.add(Menu.line("et " + (recipes.size() - 6) + " autres offres", NamedTextColor.GRAY));
        lore.add(Menu.line("Clic droit sur un bloc pour le poser", NamedTextColor.GREEN));
        return lore;
    }

    /** Repose le villageois. null si l'objet est illisible : il est alors laissé au joueur. */
    public Villager place(ItemStack item, Location at) {
        String text = item.getItemMeta().getPersistentDataContainer().get(data, PersistentDataType.STRING);
        try {
            Entity entity = module.plugin().getServer().getEntityFactory().createEntitySnapshot(text).createEntity(at);
            if (entity instanceof Villager villager) return villager;
            entity.remove();
        } catch (RuntimeException e) {
            module.plugin().getLogger().log(Level.WARNING, "Villageois illisible", e);
        }
        return null;
    }
}
