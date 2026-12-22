package fr.runehollow.smp.economy;

import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class ShopMenu {

    private static final int PER_PAGE = 45;
    private final EconomyModule module;

    public ShopMenu(EconomyModule module) {
        this.module = module;
    }

    public void open(Player player) {
        List<Shop.Category> categories = module.shop().categories();
        Menu menu = new Menu(27, "Boutique");
        for (int i = 0; i < Math.min(categories.size(), 27); i++) {
            Shop.Category category = categories.get(i);
            // Jusqu'à 7 catégories : centrées sur la ligne du milieu.
            int slot = categories.size() <= 7 ? 10 + i : i;
            menu.set(slot, Menu.icon(category.icon(), category.name(), category.offers().size() + " objets"),
                    p -> category(p, category, 0));
        }
        menu.open(player);
    }

    private void category(Player player, Shop.Category category, int page) {
        List<Shop.Offer> offers = category.offers();
        Menu menu = new Menu(54, "Boutique - " + category.name());
        int first = page * PER_PAGE;
        for (int i = first; i < Math.min(offers.size(), first + PER_PAGE); i++) {
            Shop.Offer offer = offers.get(i);
            menu.set(i - first, Menu.icon(offer.material(), null, prices(offer)), p -> offer(p, category, page, offer));
        }
        if (page > 0) menu.set(45, Menu.icon(Material.ARROW, "Page précédente"), p -> category(p, category, page - 1));
        menu.set(49, Menu.icon(Material.BARRIER, "Retour"), this::open);
        if (first + PER_PAGE < offers.size()) {
            menu.set(53, Menu.icon(Material.ARROW, "Page suivante"), p -> category(p, category, page + 1));
        }
        menu.open(player);
    }

    private String[] prices(Shop.Offer offer) {
        String buy = "Achat : " + (offer.buy() > 0 ? module.format(offer.buy()) : "indisponible");
        if (offer.sell() == 0) return new String[]{buy, "Vente : indisponible"};
        int rate = module.market().rate(offer);
        int gap = Math.round(rate / 10f) - 100;
        Rarity rarity = offer.rarity();
        return new String[]{buy,
                "Vente : " + module.formatUnit(offer.sell() * rate) + " (" + (gap > 0 ? "+" : "") + gap + " %)",
                "Entre " + module.formatUnit(offer.sell() * rarity.min()) + " et "
                        + module.formatUnit(offer.sell() * rarity.max()),
                "Rareté : " + rarity.name(),
                "Prochain cours dans " + Market.minutesLeft() + " min"};
    }

    private void offer(Player player, Shop.Category category, int page, Shop.Offer offer) {
        Menu menu = new Menu(27, "Acheter ou vendre");
        if (offer.buy() > 0) {
            int slot = 10;
            for (int amount : new int[]{1, 16, 64}) {
                menu.set(slot++, button(Material.LIME_WOOL, "Acheter " + amount, amount * offer.buy(), amount), p -> {
                    buy(p, offer, amount);
                    refresh(menu, p, offer);
                });
            }
        }
        menu.set(22, Menu.icon(Material.BARRIER, "Retour"), p -> category(p, category, page));
        refresh(menu, player, offer);
        menu.open(player);
    }

    private ItemStack button(Material material, String name, long total, int amount) {
        ItemStack item = Menu.icon(material, name, module.format(total));
        item.setAmount(amount);
        return item;
    }

    private void refresh(Menu menu, Player player, Shop.Offer offer) {
        int owned = count(player, offer.material());
        if (offer.sell() > 0) {
            int rate = module.market().rate(offer);
            menu.set(14, button(Material.RED_WOOL, "Vendre 1", Rarity.total(offer.sell(), rate, 1), 1),
                    p -> sell(menu, p, offer, 1, rate));
            menu.set(15, button(Material.RED_WOOL, "Vendre 64", Rarity.total(offer.sell(), rate, 64), 64),
                    p -> sell(menu, p, offer, 64, rate));
            menu.set(16, Menu.icon(Material.HOPPER, "Tout vendre (" + owned + ")",
                            module.format(Rarity.total(offer.sell(), rate, owned))),
                    p -> sell(menu, p, offer, Integer.MAX_VALUE, rate));
        }
        module.attempt(player, () -> {
            List<String> lore = new ArrayList<>(List.of(prices(offer)));
            lore.add("Tu en as : " + owned);
            lore.add("Ton argent : " + module.format(module.store().balance(player.getUniqueId())));
            menu.set(13, Menu.icon(offer.material(), null, lore.toArray(String[]::new)));
        });
    }

    private void buy(Player player, Shop.Offer offer, int amount) {
        ItemStack sample = new ItemStack(offer.material());
        if (room(player, sample) < amount) {
            player.sendMessage(module.messages().get("inventaire-plein"));
            return;
        }
        long price = amount * offer.buy();
        module.attempt(player, () -> {
            if (!module.store().change(player.getUniqueId(), -price, "shop achat " + amount + " " + offer.material())) {
                player.sendMessage(module.messages().get("pas-assez", "montant", module.format(price)));
                return;
            }
            for (int left = amount; left > 0; left -= sample.getMaxStackSize()) {
                module.give(player, new ItemStack(offer.material(), Math.min(left, sample.getMaxStackSize())));
            }
            player.sendMessage(module.messages().get("shop-achat", "nombre", amount,
                    "objet", name(offer.material()), "montant", module.format(price)));
        });
    }

    /** "shownRate" est le cours affiché sur le bouton : on ne vend jamais à un autre prix. */
    private void sell(Menu menu, Player player, Shop.Offer offer, int wanted, int shownRate) {
        if (module.blockedCreative(player)) return;
        if (module.market().rate(offer) != shownRate) {
            player.sendMessage(module.messages().get("shop-cours-change"));
            refresh(menu, player, offer);
            return;
        }
        int amount = Math.min(wanted, count(player, offer.material()));
        long price = Rarity.total(offer.sell(), shownRate, amount);
        if (amount == 0) {
            player.sendMessage(module.messages().get("shop-rien"));
        } else if (price == 0) {
            player.sendMessage(module.messages().get("shop-trop-peu"));
        } else {
            module.attempt(player, () -> {
                // On crédite d'abord : si la base échoue, le joueur garde ses objets.
                if (!module.store().sellToShop(player.getUniqueId(), offer.material().name(), amount, price)) {
                    throw new SQLException("Compte absent : " + player.getName());
                }
                remove(player, offer.material(), amount);
                module.sold(player, "BOUTIQUE", amount);
                player.sendMessage(module.messages().get("shop-vente", "nombre", amount,
                        "objet", name(offer.material()), "montant", module.format(price)));
            });
        }
        refresh(menu, player, offer);
    }

    private static Component name(Material material) {
        return Component.translatable(material.translationKey());
    }

    /** Seuls les objets neufs comptent : ni nom, ni enchantement, ni usure. */
    private static int count(Player player, Material material) {
        ItemStack sample = new ItemStack(material);
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.isSimilar(sample)) total += item.getAmount();
        }
        return total;
    }

    private static int room(Player player, ItemStack sample) {
        int free = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.isEmpty()) free += sample.getMaxStackSize();
            else if (item.isSimilar(sample)) free += Math.max(0, item.getMaxStackSize() - item.getAmount());
        }
        return free;
    }

    private static void remove(Player player, Material material, int amount) {
        ItemStack sample = new ItemStack(material);
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int slot = 0; slot < contents.length && amount > 0; slot++) {
            ItemStack item = contents[slot];
            if (item == null || !item.isSimilar(sample)) continue;
            int taken = Math.min(amount, item.getAmount());
            amount -= taken;
            item.setAmount(item.getAmount() - taken);
            contents[slot] = item.getAmount() == 0 ? null : item;
        }
        player.getInventory().setStorageContents(contents);
    }
}
