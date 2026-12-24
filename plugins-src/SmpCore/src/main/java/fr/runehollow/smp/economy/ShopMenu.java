package fr.runehollow.smp.economy;

import java.util.stream.Stream;
import java.util.function.Consumer;
import java.util.UUID;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.Comparator;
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
    /** Achats récents gardés par joueur, jusqu'au redémarrage. */
    private static final int RECENT = 7;

    private enum Sort {
        BOUTIQUE("Ordre de la boutique"), PRIX("Du moins cher au plus cher"), RACHAT("Seulement ce qui se vend");

        final String label;

        Sort(String label) {
            this.label = label;
        }

        Sort next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private final EconomyModule module;
    private final Map<UUID, Sort> sorts = new HashMap<>();
    private final Map<UUID, LinkedHashSet<Material>> recent = new HashMap<>();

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
            int slot = 38;
            for (Shop.Offer offer : module.shop().promos()) if (slot <= 42) show(menu, slot++, offer, this::open);
            menu.set(46, Menu.icon(Material.SPYGLASS, "Objet en main", "Son prix d'achat et de vente", "Clique pour le voir", "/shop main"), this::held);
            menu.set(47, Menu.icon(Material.CLOCK, "Derniers achats", "Pour racheter la même chose", "Clique pour ouvrir"), this::recent);
            menu.set(51, Menu.icon(Material.COMPARATOR, "Cours du moment", "Ce qui se vend le mieux, et le moins bien", "Clique pour ouvrir"), this::trends);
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
            Sort sort = sorts.getOrDefault(player.getUniqueId(), Sort.BOUTIQUE);
            List<Shop.Offer> offers = sorted(category.offers(), sort);
            int pages = Math.max(1, (offers.size() + PER_PAGE - 1) / PER_PAGE);
            Menu menu = new Menu(54, category.name() + (pages > 1 ? " (" + (page + 1) + "/" + pages + ")" : ""));
            int first = page * PER_PAGE;
            for (int i = first; i < Math.min(offers.size(), first + PER_PAGE); i++) {
                show(menu, i - first, offers.get(i), p -> category(p, category, page));
            }
            if (offers.isEmpty()) menu.set(22, Menu.icon(Material.BARRIER, "Rien ici ne se vend", "Change l'affichage en bas"));
            menu.set(51, Menu.icon(Material.HOPPER, "Affichage", sort.label, "Clique pour changer"), p -> {
                sorts.put(p.getUniqueId(), sort.next());
                category(p, category, 0);
            });
            if (page > 0) menu.set(48, Menu.icon(Material.ARROW, "Page précédente"), p -> category(p, category, page - 1));
            menu.set(47, wallet(player));
            menu.set(49, Menu.icon(Material.BARRIER, "Retour"), this::open);
            if (page < pages - 1) menu.set(50, Menu.icon(Material.ARROW, "Page suivante"), p -> category(p, category, page + 1));
            menu.open(player);
        });
    }

    private void show(Menu menu, int slot, Shop.Offer offer, Consumer<Player> back) {
        List<String> lore = new ArrayList<>(List.of(prices(offer)));
        if (offer.promo()) lore.addFirst("Promotion du jour !");
        lore.add(offer.buy() == 0 ? "Clique pour vendre" : "Clique pour acheter" + (offer.sell() > 0 ? " ou vendre" : ""));
        menu.set(slot, Menu.icon(offer.material(), null, lore.toArray(String[]::new)), p -> offer(p, offer, back));
    }

    private static List<Shop.Offer> sorted(List<Shop.Offer> offers, Sort sort) {
        return switch (sort) {
            case BOUTIQUE -> offers;
            case PRIX -> offers.stream().sorted(Comparator.comparingLong(Shop.Offer::buy)).toList();
            case RACHAT -> offers.stream().filter(o -> o.sell() > 0).toList();
        };
    }

    // ─── Raccourcis ─────────────────────────────────────────────────────

    /** /shop <texte> : "main", une catégorie ou le nom anglais d'un objet. */
    void search(Player player, String text) {
        if (text.equalsIgnoreCase("main")) {
            held(player);
            return;
        }
        for (Shop.Category category : module.shop().categories()) {
            if (category.name().equalsIgnoreCase(text)) {
                category(player, category, 0);
                return;
            }
        }
        offer(player, Material.matchMaterial(text));
    }

    Stream<String> words() {
        return Stream.concat(Stream.of("main"), module.shop().categories().stream().flatMap(c -> Stream.concat(Stream.of(c.name()),
                c.offers().stream().map(o -> o.material().getKey().getKey())))).distinct();
    }

    private void held(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        offer(player, item.isEmpty() ? null : item.getType());
    }

    private void offer(Player player, Material material) {
        List<Shop.Offer> found = material == null ? List.of() : module.shop().find(material);
        if (found.isEmpty()) player.sendMessage(module.messages().get("shop-absent"));
        else offer(player, found.getFirst(), this::open);
    }

    private void recent(Player player) {
        Menu menu = new Menu(27, "Derniers achats");
        int slot = 10;
        for (Material material : List.copyOf(recent.getOrDefault(player.getUniqueId(), new LinkedHashSet<>())).reversed()) {
            List<Shop.Offer> found = module.shop().find(material);
            if (!found.isEmpty() && slot <= 16) show(menu, slot++, found.getFirst(), this::recent);
        }
        if (slot == 10) menu.set(13, Menu.icon(Material.BARRIER, "Aucun achat récent", "Tes " + RECENT + " derniers achats seront ici"));
        menu.set(22, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.open(player);
    }

    private void remember(Player player, Material material) {
        LinkedHashSet<Material> last = recent.computeIfAbsent(player.getUniqueId(), id -> new LinkedHashSet<>());
        // Retiré puis remis : le plus récent est toujours le dernier.
        last.remove(material);
        last.add(material);
        if (last.size() > RECENT) last.removeFirst();
    }

    /** Les sept meilleurs et les sept pires cours de l'heure. */
    private void trends(Player player) {
        Map<Material, Shop.Offer> all = new LinkedHashMap<>();
        for (Shop.Category category : module.shop().categories()) {
            for (Shop.Offer offer : category.offers()) if (offer.sell() > 0) all.putIfAbsent(offer.material(), offer);
        }
        Menu menu = new Menu(54, "Cours du moment");
        menu.set(4, Menu.icon(Material.LIME_WOOL, "En hausse", "À vendre maintenant"));
        menu.set(22, Menu.icon(Material.RED_WOOL, "En baisse", "Mieux vaut attendre"));
        Comparator<Shop.Offer> byRate = Comparator.comparingInt(module.market()::rate);
        int slot = 10;
        for (Shop.Offer offer : all.values().stream().filter(o -> module.market().rate(o) > Rarity.NORMAL).sorted(byRate.reversed()).limit(7).toList()) {
            show(menu, slot++, offer, this::trends);
        }
        if (slot == 10) menu.set(13, Menu.icon(Material.PAPER, "Rien en hausse cette heure"));
        slot = 28;
        for (Shop.Offer offer : all.values().stream().filter(o -> module.market().rate(o) < Rarity.NORMAL).sorted(byRate).limit(7).toList()) {
            show(menu, slot++, offer, this::trends);
        }
        if (slot == 28) menu.set(31, Menu.icon(Material.PAPER, "Rien en baisse cette heure"));
        menu.set(49, Menu.icon(Material.BARRIER, "Retour"), this::open);
        menu.open(player);
    }

    private String[] prices(Shop.Offer offer) {
        String buy = "Achat : " + (offer.buy() > 0 ? module.format(offer.buy()) : "indisponible");
        if (offer.promo()) buy += " au lieu de " + module.format(offer.full()) + ", promo du jour";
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

    private void offer(Player player, Shop.Offer offer, Consumer<Player> back) {
        Menu menu = new Menu(45, offer.sell() > 0 && offer.buy() > 0 ? "Acheter ou vendre" : offer.buy() > 0 ? "Acheter" : "Vendre");
        if (offer.buy() > 0) {
            int stack = new ItemStack(offer.material()).getMaxStackSize();
            int[] amounts = stack == 1 ? new int[]{1} : stack == 16 ? new int[]{1, 4, 16} : new int[]{1, 16, 32, 64};
            int slot = 19;
            for (int amount : amounts) menu.set(slot++, button(Material.LIME_WOOL, "Acheter " + amount, amount * offer.buy(), amount),
                    p -> buy(p, menu, offer, amount));
            if (stack > 1) {
                int stacks = 5 * stack;
                ItemStack five = Menu.icon(Material.LIME_WOOL, "Acheter 5 piles (" + stacks + ")", "Total : " + module.format(stacks * offer.buy()));
                five.setAmount(5);
                menu.set(28, five, p -> buy(p, menu, offer, stacks));
            }
            menu.set(29, Menu.icon(Material.LIME_WOOL, "Remplir mon inventaire", "Autant que ta place et ton argent le permettent"),
                    p -> fill(p, menu, offer));
        }
        menu.set(40, Menu.icon(Material.BARRIER, "Retour"), back);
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
        if (!module.shop().current(offer)) {
            player.sendMessage(module.messages().get("shop-cours-change"));
            player.closeInventory();
            return;
        }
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
            remember(player, offer.material());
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
