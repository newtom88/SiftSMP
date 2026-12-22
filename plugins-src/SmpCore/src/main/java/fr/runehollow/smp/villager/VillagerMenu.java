package fr.runehollow.smp.villager;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.Role;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Options d'un villageois. */
public final class VillagerMenu {

    private static final List<Villager.Type> LOOKS = List.of(Villager.Type.PLAINS, Villager.Type.DESERT,
            Villager.Type.SAVANNA, Villager.Type.TAIGA, Villager.Type.SNOW, Villager.Type.SWAMP, Villager.Type.JUNGLE);

    private final VillagerModule module;
    private final VillagerItem item;

    public VillagerMenu(VillagerModule module, VillagerItem item) {
        this.module = module;
        this.item = item;
    }

    /** À vérifier à chaque clic : il a pu partir, mourir, être ramassé ou verrouillé entre-temps. */
    private boolean gone(Player player, Villager villager) {
        if (villager.isValid() && !villager.isTrading() && villager.getWorld().equals(player.getWorld())
                && villager.getLocation().distanceSquared(player.getLocation()) <= 100
                && module.allowed(player, villager)) return false;
        player.closeInventory();
        player.sendMessage(module.messages().get("villageois-parti"));
        return true;
    }

    public void open(Player player, Villager villager) {
        if (!player.isOnline() || gone(player, villager)) return;
        Menu menu = new Menu(27, VillagerItem.title(villager));
        menu.set(12, Menu.icon(Material.VILLAGER_SPAWN_EGG, "Ramasser", "Le range dans ton inventaire,", "avec son métier et ses offres"), p -> {
            if (gone(p, villager)) return;
            p.closeInventory();
            if (item.pickUp(p, villager)) p.sendMessage(module.messages().get("villageois-ramasse"));
        });
        menu.set(13, lockIcon(player, villager), p -> toggleLock(p, villager));
        menu.set(14, Menu.icon(Material.PAINTING, "Changer d'apparence", "Tenue d'un autre biome"), p -> {
            if (gone(p, villager)) return;
            villager.setVillagerType(LOOKS.get((LOOKS.indexOf(villager.getVillagerType()) + 1) % LOOKS.size()));
        });
        if (fresh(villager)) {
            menu.set(16, Menu.icon(Material.LECTERN, "Nouvelles offres", "Retire au sort ses offres",
                    "Prix : " + module.economy().format(price()), "Impossible après un premier échange"), p -> reroll(p, villager));
            // Ses offres du moment, pour savoir s'il faut retenter.
            int slot = 21;
            for (MerchantRecipe recipe : villager.getRecipes()) {
                if (slot < 27) menu.set(slot++, offer(recipe));
            }
        }
        menu.open(player);
    }

    // ─── Verrou ─────────────────────────────────────────────────────────

    private ItemStack lockIcon(Player player, Villager villager) {
        Clan owner = module.owner(villager);
        if (owner != null) {
            return Menu.icon(Material.IRON_DOOR, "Verrouillé : clan " + owner.name(),
                    "Protégé des étrangers et des monstres", "Officiers : clique pour déverrouiller");
        }
        return module.clanOf(player) == null ? Menu.icon(Material.OAK_DOOR, "Non verrouillé", "Il faut un clan pour le verrouiller")
                : Menu.icon(Material.OAK_DOOR, "Verrouiller pour ton clan", "Seuls les membres pourront échanger,", "le frapper ou le ramasser");
    }

    private void toggleLock(Player player, Villager villager) {
        if (gone(player, villager)) return;
        Clan clan = module.clanOf(player);
        if (clan == null) {
            player.sendMessage(module.messages().get("clan-aucun"));
            return;
        }
        boolean locked = module.owner(villager) != null;
        if (locked && !clan.member(player.getUniqueId()).orElseThrow().role().atLeast(Role.OFFICIER)) {
            player.sendMessage(module.messages().get("clan-grade"));
            return;
        }
        module.setOwner(villager, locked ? null : clan);
        player.sendMessage(module.messages().get(locked ? "villageois-ouvert" : "villageois-ferme", "clan", clan.name()));
        open(player, villager);
    }

    // ─── Nouvelles offres ───────────────────────────────────────────────

    private long price() {
        return Math.max(0, module.plugin().getConfig().getLong("villageois.prix-nouvelles-offres"));
    }

    /** Jamais utilisé : la même règle que casser et reposer son bloc de métier. */
    private static boolean fresh(Villager villager) {
        return villager.isAdult() && villager.getVillagerLevel() == 1 && villager.getVillagerExperience() == 0
                && !villager.getRecipes().isEmpty();
    }

    private void reroll(Player player, Villager villager) {
        if (gone(player, villager) || !fresh(villager)) return;
        module.attempts().run(player, () -> {
            if (!module.economy().store().change(player.getUniqueId(), -price(), "offres villageois")) {
                player.sendMessage(module.messages().get("pas-assez", "montant", module.economy().format(price())));
                return;
            }
            villager.resetOffers();
            open(player, villager);
        });
    }

    /** L'objet vendu, avec ses vrais enchantements, et son prix. */
    private static ItemStack offer(MerchantRecipe recipe) {
        ItemStack icon = recipe.getResult().clone();
        ItemMeta meta = icon.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        for (ItemStack cost : recipe.getIngredients()) {
            if (cost == null || cost.isEmpty()) continue;
            lore.add(Component.text("Coût : " + cost.getAmount() + " x ", NamedTextColor.GRAY)
                    .append(cost.effectiveName()).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        icon.setItemMeta(meta);
        return icon;
    }
}
