package fr.runehollow.smp.economy;

import fr.runehollow.smp.util.Bag;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ShopMenu {

    private static final int PER_PAGE = 45;
    private final EconomyModule module;

    public ShopMenu(EconomyModule module) {
        this.module = module;
    }

    public void open(Player player) {
        module.attempt(player, () -> {
            List<Shop.Category> categories = module.shop().categories();
            Menu menu = new Menu(54, "Boutique");
            menu.set(4, wallet(player));
            for (int i = 0; i < Math.min(categories.size(), 21); i++) {
                Shop.Category category = categories.get(i);
                // Trois lignes de sept, à l'intérieur du cadre.
                menu.set(10 + i % 7 + i / 7 * 9, Menu.icon(category.icon(), category.name(),
                        category.offers().size() + " objets", "Clique pour ouvrir"), p -> category(p, category, 0));
            }
            menu.set(49, Menu.icon(Material.HOPPER, "Vendre mon inventaire", "Tout ce que la boutique rachète", "Clique pour voir le détail"),
                    this::inventory);
            menu.open(player);
        });
    }

    private ItemStack wallet(Player player) throws SQLException {
        List<String> lore = new ArrayList<>(List.of("Ton argent : " + module.format(module.store().balance(player.getUniqueId()))));
        if (cap() > 0) lore.add("Vente possible cette heure : " + module.format(left(player)));
        lore.add("Prochain cours : dans " + Market.minutesLeft() + " min");
        return Menu.icon(Material.GOLD_INGOT, "Portefeuille", lore.toArray(String[]::new));
    }

    private void category(Player player, Shop.Category category, int page) {
        module.attempt(player, () -> {
            List<Shop.Offer> offers = category.offers();
            int pages = Math.max(1, (offers.size() + PER_PAGE - 1) / PER_PAGE);
            Menu menu = new Menu(54, category.name() + (pages > 1 ? " (" + (page + 1) + "/" + pages + ")" : ""));
            int first = page * PER_PAGE;
            for (int i = first; i < Math.min(offers.size(), first + PER_PAGE); i++) {
                Shop.Offer offer = offers.get(i);
                List<String> lore = new ArrayList<>(List.of(prices(offer)));
                lore.add("Clique pour acheter" + (offer.sell() > 0 ? " ou vendre" : ""));
                menu.set(i - first, Menu.icon(offer.material(), null, lore.toArray(String[]::new)), p -> offer(p, category, page, offer));
            }
            if (page > 0) menu.set(48, Menu.icon(Material.ARROW, "Page précédente"), p -> category(p, category, page - 1));
            menu.set(47, wallet(player));
            menu.set(49, Menu.icon(Material.BARRIER, "Retour"), this::open);
            if (page < pages - 1) menu.set(50, Menu.icon(Material.ARROW, "Page suivante"), p -> category(p, category, page + 1));
            menu.open(player);
        });
    }

    private String[] prices(Shop.Offer offer) {
        String buy = "Achat : " + (offer.buy() > 0 ? module.format(offer.buy()) : "indisponible");
        if (offer.sell() == 0) return new String[]{buy};
        int rate = module.market().rate(offer);
        int gap = Math.round(rate / 10f) - 100;
        Rarity rarity = offer.rarity();
        return new String[]{buy,
                "Vente : " + module.formatUnit(offer.sell() * rate) + (gap == 0 ? "" : gap > 0 ? " ▲ +" + gap + " %" : " ▼ " + gap + " %"),
                "Limites du cours : " + module.formatUnit(offer.sell() * rarity.min()) + " à "
                        + module.formatUnit(offer.sell() * rarity.max()),
                "Rareté : " + rarity.name()};
    }

    private void offer(Player player, Shop.Category category, int page, Shop.Offer offer) {
        Menu menu = new Menu(45, offer.sell() > 0 && offer.buy() > 0 ? "Acheter ou vendre" : offer.buy() > 0 ? "Acheter" : "Vendre");
        if (offer.buy() > 0) {
            int stack = new ItemStack(offer.material()).getMaxStackSize();
            int[] amounts = stack == 1 ? new int[]{1} : stack == 16 ? new int[]{1, 4, 16} : new int[]{1, 16, 64};
            int slot = 19;
            for (int amount : amounts) menu.set(slot++, button(Material.LIME_WOOL, "Acheter " + amount, amount * offer.buy(), amount),
                    p -> buy(p, menu, offer, amount));
            menu.set(29, Menu.icon(Material.LIME_WOOL, "Remplir mon inventaire", "Autant que ta place et ton argent le permettent"),
                    p -> fill(p, menu, offer));
        }
        menu.set(40, Menu.icon(Material.BARRIER, "Retour"), p -> category(p, category, page));
        refresh(menu, player, offer);
        menu.open(player);
    }

    private ItemStack button(Material material, String name, long total, int amount) {
        ItemStack item = Menu.icon(material, name, "Total : " + module.format(total));
        item.setAmount(amount);
        return item;
    }

    private void refresh(Menu menu, Player player, Shop.Offer offer) {
        int owned = sellable(player, offer.material());
        int held = count(player, offer.material()) - owned;
        if (offer.sell() > 0) {
            int rate = module.market().rate(offer);
            int slot = 23;
            for (int amount : new int[]{1, 16, 64}) {
                menu.set(slot++, button(Material.RED_WOOL, "Vendre " + amount, Rarity.total(offer.sell(), rate, amount), amount),
                        p -> sell(menu, p, offer, amount, rate));
            }
            menu.set(33, Menu.icon(Material.RED_WOOL, "Tout vendre (" + owned + ")",
                            "Total : " + module.format(Rarity.total(offer.sell(), rate, owned))),
                    p -> sell(menu, p, offer, Integer.MAX_VALUE, rate));
        }
        module.attempt(player, () -> {
            List<String> lore = new ArrayList<>(List.of(prices(offer)));
            lore.add("Tu en as : " + (owned + held));
            if (offer.sell() > 0 && held > 0) lore.add("Achetés à des villageois, non rachetés : " + held);
            menu.set(13, Menu.icon(offer.material(), null, lore.toArray(String[]::new)));
            menu.set(4, wallet(player));
        });
    }

    // ─── Vendre l'inventaire ────────────────────────────────────────────

    /** Un objet par ligne : on vend l'un d'eux, ou tout. Rien ne part sans un clic. */
    private void inventory(Player player) {
        module.attempt(player, () -> {
            Menu menu = new Menu(54, "Vendre mon inventaire");
            int slot = 0;
            long total = 0;
            for (Shop.Offer offer : sellable(player)) {
                if (slot == PER_PAGE) break;
                int owned = sellable(player, offer.material());
                int rate = module.market().rate(offer);
                long price = Rarity.total(offer.sell(), rate, owned);
                total += price;
                menu.set(slot++, Menu.icon(offer.material(), null, "Quantité : " + owned, "Total : " + module.format(price),
                        "Clique pour vendre seulement ceci"), p -> {
                    sell(p, offer, Integer.MAX_VALUE, rate);
                    inventory(p);
                });
            }
            if (slot == 0) {
                menu.set(22, Menu.icon(Material.BARRIER, "Rien à vendre", "Seuls les objets neufs sont rachetés", "Pas ceux achetés à des villageois"));
            } else {
                menu.set(51, Menu.icon(Material.RED_WOOL, "Tout vendre", "Total : " + module.format(total), "Barre d'objets comprise"), p -> {
                    for (Shop.Offer offer : sellable(p)) if (!sell(p, offer, Integer.MAX_VALUE, module.market().rate(offer))) break;
                    inventory(p);
                });
            }
            menu.set(47, wallet(player));
            menu.set(49, Menu.icon(Material.BARRIER, "Retour"), this::open);
            menu.open(player);
        });
    }

    /** Ce que le joueur porte et que la boutique rachète. Un objet en double dans shop.yml ne compte qu'une fois. */
    private List<Shop.Offer> sellable(Player player) {
        Map<Material, Shop.Offer> found = new LinkedHashMap<>();
        for (Shop.Category category : module.shop().categories()) {
            for (Shop.Offer offer : category.offers()) {
                if (offer.sell() > 0 && sellable(player, offer.material()) > 0) found.putIfAbsent(offer.material(), offer);
            }
        }
        return List.copyOf(found.values());
    }

    // ─── Échanges ───────────────────────────────────────────────────────

    private void buy(Player player, Menu menu, Shop.Offer offer, int amount) {
        buy(player, offer, amount);
        refresh(menu, player, offer);
    }

    private void fill(Player player, Menu menu, Shop.Offer offer) {
        module.attempt(player, () -> {
            long money = module.store().balance(player.getUniqueId()) / offer.buy();
            int amount = (int) Math.min(money, Bag.room(player, new ItemStack(offer.material())));
            // 0 : on demande quand même un objet, pour afficher ce qui manque.
            buy(player, menu, offer, Math.max(1, amount));
        });
    }

    private void buy(Player player, Shop.Offer offer, int amount) {
        ItemStack sample = new ItemStack(offer.material());
        if (Bag.room(player, sample) < amount) {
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

    private void sell(Menu menu, Player player, Shop.Offer offer, int wanted, int shownRate) {
        sell(player, offer, wanted, shownRate);
        refresh(menu, player, offer);
    }

    /** "shownRate" est le cours affiché sur le bouton : on ne vend jamais à un autre prix. false : inutile de continuer. */
    private boolean sell(Player player, Shop.Offer offer, int wanted, int shownRate) {
        if (module.blockedCreative(player)) return false;
        if (module.market().rate(offer) != shownRate) {
            player.sendMessage(module.messages().get("shop-cours-change"));
            return false;
        }
        int free = sellable(player, offer.material());
        int held = count(player, offer.material()) - free;
        if (held > 0 && wanted > free) {
            player.sendMessage(module.messages().get("shop-villageois", "nombre", held, "objet", name(offer.material())));
            module.suspect(player, offer.material(), held);
            if (free == 0) return true;
        }
        int owned = Math.min(wanted, free);
        long left;
        try {
            left = left(player);
        } catch (SQLException e) {
            module.attempt(player, () -> { throw e; });
            return false;
        }
        // Plafond de l'heure : on vend ce qui rentre encore, le reste est gardé.
        int amount = Rarity.affordable(offer.sell(), shownRate, left, owned);
        boolean capped = owned > 0 && amount < owned;
        if (capped) {
            player.sendMessage(module.messages().get("shop-plafond", "plafond", module.format(cap()),
                    "minutes", Market.minutesLeft()));
            if (amount == 0) return false;
        }
        long price = Rarity.total(offer.sell(), shownRate, amount);
        if (amount == 0) {
            player.sendMessage(module.messages().get("shop-rien"));
        } else if (price == 0) {
            player.sendMessage(module.messages().get("shop-trop-peu"));
        } else {
            module.attempt(player, () -> {
                // On crédite d'abord : si la base échoue, le joueur garde ses objets.
                if (!module.store().sellToShop(player.getUniqueId(), offer.material().name(), amount, price,
                        Market.currentHour())) {
                    throw new SQLException("Compte absent : " + player.getName());
                }
                Bag.remove(player, new ItemStack(offer.material()), amount);
                module.sold(player, "BOUTIQUE", amount);
                player.sendMessage(module.messages().get("shop-vente", "nombre", amount,
                        "objet", name(offer.material()), "montant", module.format(price)));
            });
        }
        return !capped;
    }

    /** Gain maximum par joueur et par heure. 0 = aucun plafond. */
    private long cap() {
        return Math.max(0, module.plugin().getConfig().getLong("economie.plafond-ventes-heure"));
    }

    private long left(Player player) throws SQLException {
        return cap() == 0 ? Money.MAX : Math.max(0, cap() - module.store().shopIncome(player.getUniqueId(), Market.currentHour()));
    }

    private static Component name(Material material) {
        return Component.translatable(material.translationKey());
    }

    /** Ce que la boutique accepte de racheter : sans les quantités achetées à des villageois depuis 24 h. */
    private int sellable(Player player, Material material) {
        return Math.max(0, count(player, material) - module.fromVillagers(player, material));
    }

    /** Seuls les objets neufs comptent : ni nom, ni enchantement, ni usure. */
    private static int count(Player player, Material material) {
        return Bag.count(player, new ItemStack(material));
    }
}
