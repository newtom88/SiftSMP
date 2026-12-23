package fr.runehollow.smp.economy;

import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class AuctionMenu {

    private static final int PER_PAGE = 45;
    private final EconomyModule module;

    public AuctionMenu(EconomyModule module) {
        this.module = module;
    }

    public void open(Player player, int page) {
        module.attempt(player, () -> {
            long now = System.currentTimeMillis();
            int pages = Math.max(1, (int) ((module.store().countListings(now) + PER_PAGE - 1) / PER_PAGE));
            int current = Math.clamp(page, 0, pages - 1);
            Menu menu = new Menu(54, "Hôtel de vente (" + (current + 1) + "/" + pages + ")");
            int slot = 0;
            for (EconomyStore.Listing sale : module.store().listings(now, PER_PAGE, current * PER_PAGE)) {
                menu.set(slot++, display(sale.item(), "Prix : " + module.format(sale.price()),
                        "Vendeur : " + sale.sellerName(), left(sale, now)), p -> confirm(p, sale, current));
            }
            if (current > 0) menu.set(45, Menu.icon(Material.ARROW, "Page précédente"), p -> open(p, current - 1));
            menu.set(48, Menu.icon(Material.CHEST, "Mes ventes",
                    "En cours : " + module.store().listingsOf(player.getUniqueId()).size()), this::mine);
            menu.set(49, Menu.icon(Material.GOLD_INGOT, "Ton argent",
                    module.format(module.store().balance(player.getUniqueId())),
                    "Vendre l'objet en main : /hdv vendre [prix]"));
            menu.set(50, Menu.icon(Material.ENDER_CHEST, "À récupérer",
                    "Objets : " + module.store().mail(player.getUniqueId()).size()), this::mail);
            if (current < pages - 1) menu.set(53, Menu.icon(Material.ARROW, "Page suivante"), p -> open(p, current + 1));
            menu.open(player);
        });
    }

    private void confirm(Player player, EconomyStore.Listing sale, int page) {
        if (sale.seller().equals(player.getUniqueId())) {
            mine(player);
            return;
        }
        Menu menu = new Menu(27, "Confirmer l'achat ?");
        menu.set(11, Menu.icon(Material.LIME_WOOL, "Acheter", module.format(sale.price())), p -> {
            buy(p, sale);
            open(p, page);
        });
        menu.set(13, display(sale.item(), "Prix : " + module.format(sale.price()), "Vendeur : " + sale.sellerName()));
        menu.set(15, Menu.icon(Material.RED_WOOL, "Retour"), p -> open(p, page));
        menu.open(player);
    }

    private void buy(Player player, EconomyStore.Listing sale) {
        // Acheter cher à un ami serait une façon de lui confier son argent.
        if (module.fighting(player)) return;
        if (player.getInventory().firstEmpty() == -1) {
            player.sendMessage(module.messages().get("inventaire-plein"));
            return;
        }
        // Décodé avant de payer : un objet illisible ne doit rien coûter.
        ItemStack item = decode(sale.item());
        if (item == null) {
            player.sendMessage(module.messages().get("erreur"));
            return;
        }
        int tax = module.plugin().getConfig().getInt("hotel-de-vente.taxe");
        module.attempt(player, () -> {
            switch (module.store().buy(sale.id(), player.getUniqueId(), System.currentTimeMillis(), tax)) {
                case GONE, OWN -> player.sendMessage(module.messages().get("hdv-parti"));
                case TOO_POOR -> player.sendMessage(module.messages().get("pas-assez",
                        "montant", module.format(sale.price())));
                case DONE -> {
                    Component name = item.effectiveName();
                    int amount = item.getAmount();
                    module.give(player, item);
                    player.saveData();
                    player.sendMessage(module.messages().get("hdv-achat", "nombre", amount,
                            "objet", name, "montant", module.format(sale.price())));
                    Player seller = module.plugin().getServer().getPlayer(sale.seller());
                    if (seller != null) {
                        seller.sendMessage(module.messages().get("hdv-vendu", "joueur", player.getName(),
                                "nombre", amount, "objet", name,
                                "montant", module.format(sale.price() - Money.tax(sale.price(), tax))));
                    }
                }
            }
        });
    }

    private void mine(Player player) {
        module.attempt(player, () -> {
            long now = System.currentTimeMillis();
            Menu menu = new Menu(54, "Mes ventes");
            int slot = 0;
            for (EconomyStore.Listing sale : module.store().listingsOf(player.getUniqueId())) {
                if (slot == PER_PAGE) break;
                menu.set(slot++, display(sale.item(), "Prix : " + module.format(sale.price()), left(sale, now),
                        "Clique pour retirer de la vente"), p -> module.attempt(p, () -> {
                    if (!module.store().withdraw(sale.id(), p.getUniqueId())) {
                        p.sendMessage(module.messages().get("hdv-parti"));
                    }
                    mail(p);
                }));
            }
            menu.set(49, Menu.icon(Material.BARRIER, "Retour"), p -> open(p, 0));
            menu.open(player);
        });
    }

    private void mail(Player player) {
        module.attempt(player, () -> {
            Menu menu = new Menu(54, "À récupérer");
            int slot = 0;
            for (EconomyStore.Mail mail : module.store().mail(player.getUniqueId())) {
                if (slot == PER_PAGE) break;
                menu.set(slot++, display(mail.item(), "Clique pour récupérer"), p -> take(p, mail));
            }
            menu.set(49, Menu.icon(Material.BARRIER, "Retour"), p -> open(p, 0));
            menu.open(player);
        });
    }

    private void take(Player player, EconomyStore.Mail mail) {
        ItemStack item = decode(mail.item());
        if (item == null) {
            player.sendMessage(module.messages().get("erreur"));
            return;
        }
        if (player.getInventory().firstEmpty() == -1) {
            player.sendMessage(module.messages().get("inventaire-plein"));
            return;
        }
        module.attempt(player, () -> {
            Optional<byte[]> taken = module.store().takeMail(mail.id(), player.getUniqueId());
            if (taken.isPresent()) {
                module.give(player, item);
                player.saveData();
            }
            mail(player);
        });
    }

    /** Met en vente toute la pile tenue en main. */
    public void sellHand(Player player, long price) {
        if (module.blockedCreative(player) || module.fighting(player)) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.isEmpty()) {
            player.sendMessage(module.messages().get("hdv-main-vide"));
            return;
        }
        var config = module.plugin().getConfig();
        int max = Math.clamp(config.getInt("hotel-de-vente.annonces-max"), 1, PER_PAGE);
        long expires = System.currentTimeMillis() + Math.max(1, config.getLong("hotel-de-vente.duree")) * 3_600_000L;
        module.attempt(player, () -> {
            if (!module.store().publish(player.getUniqueId(), player.getName(), item.serializeAsBytes(), price, expires, max)) {
                player.sendMessage(module.messages().get("hdv-limite", "max", max));
                return;
            }
            Component name = item.effectiveName();
            int amount = item.getAmount();
            player.getInventory().setItemInMainHand(null);
            // Sauvegarde immédiate : un crash ne doit pas rendre l'objet déjà en vente.
            player.saveData();
            module.sold(player, "HDV", 1);
            player.sendMessage(module.messages().get("hdv-publie", "nombre", amount,
                    "objet", name, "montant", module.format(price)));
        });
    }

    private static String left(EconomyStore.Listing sale, long now) {
        long minutes = Math.max(0, (sale.expiresAt() - now) / 60_000);
        return "Expire dans " + (minutes >= 60 ? minutes / 60 + " h" : minutes + " min");
    }

    private ItemStack decode(byte[] bytes) {
        try {
            return ItemStack.deserializeBytes(bytes);
        } catch (RuntimeException e) {
            module.plugin().getLogger().warning("Objet illisible dans l'hôtel de vente : " + e.getMessage());
            return null;
        }
    }

    /** Copie pour l'affichage : l'original n'est jamais modifié. */
    private ItemStack display(byte[] bytes, String... extra) {
        ItemStack item = decode(bytes);
        if (item == null) return Menu.icon(Material.BARRIER, "Objet illisible");
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        List<Component> lore = new ArrayList<>();
        if (meta.lore() != null) lore.addAll(meta.lore());
        lore.addAll(Menu.lines(extra));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }
}
