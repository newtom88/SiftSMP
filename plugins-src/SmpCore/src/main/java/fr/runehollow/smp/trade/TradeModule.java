package fr.runehollow.smp.trade;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Items;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** /trade : objets et argent changent de main en une seule fois, quand les deux joueurs ont validé. */
public final class TradeModule implements TabExecutor {

    /** Après un changement, le temps de le voir avant de pouvoir valider. */
    private static final long LOCK = 3000;
    /** Cases de chaque côté du menu, trois rangées de quatre. */
    private static final int[] MINE = {0, 1, 2, 3, 9, 10, 11, 12, 18, 19, 20, 21};
    private static final int[] THEIRS = {5, 6, 7, 8, 14, 15, 16, 17, 23, 24, 25, 26};

    private record Request(UUID from, long until) {
    }

    private static final class Side {
        final Player player;
        final Offer<ItemStack> offer = new Offer<>();
        final Menu menu;

        Side(Player player, String other) {
            this.player = player;
            this.menu = new Menu(54, "Échange avec " + other);
        }
    }

    private static final class Trade {
        final Side a;
        final Side b;
        long changed = System.currentTimeMillis();
        boolean over;

        Trade(Player a, Player b) {
            this.a = new Side(a, b.getName());
            this.b = new Side(b, a.getName());
        }

        Side other(Side side) {
            return side == a ? b : a;
        }
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    /** Destinataire -> demande. */
    private final Map<UUID, Request> requests = new HashMap<>();
    private final Map<UUID, Trade> trades = new HashMap<>();

    public TradeModule(HardcoreModule hardcore, EconomyModule economy) {
        this.hardcore = hardcore;
        this.economy = economy;
    }

    public void start() {
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::watch, 20, 10);
        Commands.register(plugin(), this, "trade");
    }

    // ─── Demande ────────────────────────────────────────────────────────

    /** null si tout va bien, sinon la clé du message qui explique le refus. */
    private String refusal(Player one, Player two) {
        for (Player player : new Player[]{one, two}) {
            if (!player.isOnline() || player.isDead() || hardcore.registry().dead(player.getUniqueId()).isPresent()
                    || player.getGameMode() != GameMode.SURVIVAL || Hidden.onDuty(player)) return "echange-impossible";
            if (hardcore.combat().inCombat(player.getUniqueId())) return "tp-combat";
        }
        int range = Math.max(2, plugin().getConfig().getInt("echange.distance"));
        return one.getWorld().equals(two.getWorld()) && one.getLocation().distanceSquared(two.getLocation()) <= range * range ? null : "echange-loin";
    }

    private void ask(Player player, String name) {
        Player target = plugin().getServer().getPlayerExact(name);
        if (target == null || target.equals(player) || Hidden.from(player, target)) {
            player.sendMessage(messages().get("joueur-introuvable"));
            return;
        }
        String refusal = refusal(player, target);
        if (refusal != null) {
            player.sendMessage(messages().get(refusal, "blocs", plugin().getConfig().getInt("echange.distance")));
            return;
        }
        long now = System.currentTimeMillis();
        Request theirs = requests.get(player.getUniqueId());
        if (theirs != null && theirs.from().equals(target.getUniqueId()) && theirs.until() > now) {
            requests.remove(player.getUniqueId());
            if (trades.containsKey(player.getUniqueId()) || trades.containsKey(target.getUniqueId())) return;
            begin(target, player);
            return;
        }
        requests.put(target.getUniqueId(), new Request(player.getUniqueId(), now + 60_000));
        player.sendMessage(messages().get("echange-envoye", "joueur", target.getName()));
        Component button = messages().get("echange-bouton", "joueur", player.getName()).clickEvent(ClickEvent.runCommand("/trade " + player.getName()));
        target.sendMessage(messages().get("echange-recu", "joueur", player.getName(), "bouton", button));
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.2f);
    }

    private void players(Player player) {
        Menu menu = new Menu(27, "Échanger avec qui ?");
        int slot = 0;
        for (Player other : player.getWorld().getPlayers()) {
            if (other.equals(player) || Hidden.from(player, other) || slot >= 18 || refusal(player, other) != null) continue;
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, other.getName(), "Clique pour proposer un échange");
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(other);
            head.setItemMeta(meta);
            menu.set(slot++, head, p -> {
                p.closeInventory();
                ask(p, other.getName());
            });
        }
        if (slot == 0) menu.set(13, Menu.icon(Material.BARRIER, "Personne à côté de toi", "Approche-toi du joueur"));
        menu.open(player);
    }

    // ─── Échange ────────────────────────────────────────────────────────

    private void begin(Player one, Player two) {
        Trade trade = new Trade(one, two);
        for (Side side : new Side[]{trade.a, trade.b}) {
            side.menu.onBottom((p, slot) -> offer(trade, side, slot));
            side.menu.onClose(p -> {
                if (!trade.over) cancel(trade);
            });
            draw(trade, side);
        }
        // Enregistré avant d'ouvrir : fermer l'ancien menu ne doit rien annuler.
        trades.put(one.getUniqueId(), trade);
        trades.put(two.getUniqueId(), trade);
        trade.a.menu.open(one);
        trade.b.menu.open(two);
    }

    /** Le moindre changement annule les deux validations : pas d'objet retiré à la dernière seconde. */
    private void change(Trade trade) {
        trade.changed = System.currentTimeMillis();
        trade.a.offer.ready(false);
        trade.b.offer.ready(false);
        draw(trade, trade.a);
        draw(trade, trade.b);
    }

    private void offer(Trade trade, Side side, int slot) {
        if (trade.over || slot < 0 || slot >= 36) return;
        ItemStack item = side.player.getInventory().getItem(slot);
        if (item == null || item.isEmpty()) return;
        if (side.offer.add(slot, item.clone())) change(trade);
    }

    private void money(Trade trade, Side side, long amount) {
        if (trade.over) return;
        economy.attempt(side.player, () -> {
            side.offer.money(amount, economy.store().balance(side.player.getUniqueId()));
            change(trade);
        });
    }

    private void draw(Trade trade, Side side) {
        Side other = trade.other(side);
        Menu menu = side.menu;
        int index = 0;
        for (Map.Entry<Integer, ItemStack> each : side.offer.items().entrySet()) {
            menu.set(MINE[index++], each.getValue().clone(), p -> {
                if (trade.over) return;
                side.offer.remove(each.getKey());
                change(trade);
            });
        }
        while (index < MINE.length) menu.set(MINE[index++], ItemStack.empty());
        index = 0;
        for (ItemStack item : other.offer.items().values()) menu.set(THEIRS[index++], item.clone());
        while (index < THEIRS.length) menu.set(THEIRS[index++], ItemStack.empty());

        for (int slot : new int[]{4, 13, 22}) menu.set(slot, Menu.icon(Material.IRON_BARS, "Toi à gauche, " + other.player.getName() + " à droite"));
        menu.set(27, Menu.icon(Material.GOLD_INGOT, "Ton argent : " + economy.format(side.offer.money()), "Clique sur les montants à côté"));
        menu.set(35, Menu.icon(Material.GOLD_INGOT, "Son argent : " + economy.format(other.offer.money())));
        long[] steps = {100, 1000, 10_000};
        Material[] icons = {Material.GOLD_NUGGET, Material.RAW_GOLD, Material.GOLD_BLOCK};
        for (int i = 0; i < steps.length; i++) {
            long step = steps[i];
            menu.set(28 + i, Menu.icon(icons[i], "+ " + economy.format(step)), p -> money(trade, side, side.offer.money() + step));
        }
        menu.set(31, Menu.icon(Material.RED_DYE, "Retirer l'argent"), p -> money(trade, side, 0));

        boolean ready = side.offer.ready();
        menu.set(38, Menu.icon(ready ? Material.LIME_WOOL : Material.YELLOW_WOOL, ready ? "Tu as validé" : "Valider l'échange",
                ready ? "Clique pour revenir en arrière" : "Possible 3 s après le dernier changement"), p -> confirm(trade, side));
        menu.set(42, Menu.icon(other.offer.ready() ? Material.LIME_WOOL : Material.GRAY_WOOL,
                other.player.getName() + (other.offer.ready() ? " a validé" : " n'a pas encore validé")));
        menu.set(40, Menu.icon(Material.HOPPER, "Ajouter un objet", "Clique dessus dans ton inventaire", "Il y reste jusqu'à la fin de l'échange"));
        menu.set(49, Menu.icon(Material.BARRIER, "Annuler"), Player::closeInventory);
        // Pas de menu principal ici : il fermerait l'échange par erreur.
        menu.set(45, Menu.icon(Material.PAPER, "Rien n'est échangé sans vos deux accords"));
    }

    private void confirm(Trade trade, Side side) {
        if (trade.over) return;
        if (!side.offer.ready() && System.currentTimeMillis() - trade.changed < LOCK) {
            side.player.playSound(side.player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
            return;
        }
        side.offer.ready(!side.offer.ready());
        if (trade.a.offer.ready() && trade.b.offer.ready()) {
            finish(trade);
            return;
        }
        draw(trade, trade.a);
        draw(trade, trade.b);
    }

    /** Un objet jeté, usé ou ramassé entre-temps n'est plus celui qui a été montré. */
    private static boolean moved(Side side) {
        return side.offer.items().entrySet().stream()
                .anyMatch(e -> !e.getValue().equals(side.player.getInventory().getItem(e.getKey())));
    }

    /** Le sac tel qu'il sera après l'échange, null s'il n'y a pas assez de place. */
    private static ItemStack[] after(Side side, Side other) {
        ItemStack[] contents = side.player.getInventory().getStorageContents();
        for (int slot : side.offer.items().keySet()) contents[slot] = null;
        Inventory bag = Bukkit.createInventory(null, 36);
        bag.setStorageContents(contents);
        ItemStack[] received = other.offer.items().values().stream().map(ItemStack::clone).toArray(ItemStack[]::new);
        return bag.addItem(received).isEmpty() ? bag.getStorageContents() : null;
    }

    private void finish(Trade trade) {
        Player one = trade.a.player;
        Player two = trade.b.player;
        if (refusal(one, two) != null || moved(trade.a) || moved(trade.b)) {
            cancel(trade);
            return;
        }
        ItemStack[] first = after(trade.a, trade.b);
        ItemStack[] second = after(trade.b, trade.a);
        if (first == null || second == null) {
            Component full = messages().get("echange-place", "joueur", first == null ? one.getName() : two.getName());
            one.sendMessage(full);
            two.sendMessage(full);
            change(trade);
            return;
        }
        economy.attempt(one, () -> {
            // L'argent d'abord, en une seule opération : s'il manque, aucun objet ne bouge.
            long net = trade.a.offer.money() - trade.b.offer.money();
            boolean paid = net == 0 || (net > 0 ? economy.store().transfer(one.getUniqueId(), two.getUniqueId(), net)
                    : economy.store().transfer(two.getUniqueId(), one.getUniqueId(), -net));
            if (!paid) {
                cancel(trade);
                return;
            }
            one.getInventory().setStorageContents(first);
            two.getInventory().setStorageContents(second);
            one.saveData();
            two.saveData();
            log(trade);
            close(trade);
            for (Player player : new Player[]{one, two}) {
                player.sendMessage(messages().get("echange-fait", "joueur", player.equals(one) ? two.getName() : one.getName()));
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
            }
        });
    }

    /** Dans la console, pour trancher un litige. */
    private void log(Trade trade) {
        for (Side side : new Side[]{trade.a, trade.b}) {
            plugin().getLogger().info("Échange, " + side.player.getName() + " donne " + side.offer.money() + " $ et " + side.offer.items().values().stream()
                    .map(i -> i.getAmount() + " x " + Items.readable(i.getType())).toList());
        }
    }

    private void cancel(Trade trade) {
        if (trade.over) return;
        close(trade);
        for (Side side : new Side[]{trade.a, trade.b}) if (side.player.isOnline()) side.player.sendMessage(messages().get("echange-annule"));
    }

    private void close(Trade trade) {
        trade.over = true;
        for (Side side : new Side[]{trade.a, trade.b}) {
            trades.remove(side.player.getUniqueId());
            // Au tick suivant : cet appel peut venir de la fermeture elle-même.
            plugin().getServer().getScheduler().runTask(plugin(), () -> {
                if (side.player.isOnline() && side.player.getOpenInventory().getTopInventory().getHolder() == side.menu) side.player.closeInventory();
            });
        }
    }

    /** Éloignement, combat, mort, ou objet qui a changé. */
    private void watch() {
        for (Trade trade : List.copyOf(trades.values())) {
            if (!trade.over && (refusal(trade.a.player, trade.b.player) != null || moved(trade.a) || moved(trade.b))) cancel(trade);
        }
        requests.values().removeIf(request -> request.until() < System.currentTimeMillis());
    }

    // ─── Commande ───────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        if (args.length == 0) players(player);
        else ask(player, String.join(" ", args));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !(sender instanceof Player player)) return List.of();
        Stream<Player> near = player.getWorld().getPlayers().stream().filter(p -> !p.equals(player) && !Hidden.from(player, p));
        return near.map(Player::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}
