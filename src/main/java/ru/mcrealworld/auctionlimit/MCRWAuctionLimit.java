package ru.mcrealworld.auctionlimit;

import com.olziedev.playerauctions.api.auction.Auction;
import com.olziedev.playerauctions.api.events.auction.PlayerAuctionSellEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class MCRWAuctionLimit extends JavaPlugin implements Listener {

    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private FileConfiguration langConfig;
    private double maxSellPrice;
    private double maxBidPrice;
    private final Set<String> commandAliases = new HashSet<>();
    private DecimalFormat priceFormat;

    @Override
    public void onEnable() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        symbols.setGroupingSeparator(' ');
        priceFormat = new DecimalFormat("#,###.##", symbols);

        saveDefaultConfig();
        saveDefaultLangFiles();
        loadSettings();

        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("MCRW-AuctionLimit включён. Лимит продажи: " + formatPrice(maxSellPrice) + "₽, торгов: " + formatPrice(maxBidPrice) + "₽.");
    }

    private void saveDefaultLangFiles() {
        for (String lang : List.of("ru_RU.yml", "en_US.yml")) {
            File file = new File(getDataFolder(), "lang/" + lang);
            if (!file.exists()) {
                saveResource("lang/" + lang, false);
            }
        }
    }

    private void loadSettings() {
        reloadConfig();
        FileConfiguration config = getConfig();
        maxSellPrice = config.getDouble("limits.max-sell-price", 50000.0);
        maxBidPrice = config.getDouble("limits.max-bid-price", 1000000.0);

        commandAliases.clear();
        for (String alias : config.getStringList("command-aliases")) {
            commandAliases.add(alias.toLowerCase(Locale.ROOT));
        }

        String langName = config.getString("language", "ru_RU");
        File langFile = new File(getDataFolder(), "lang/" + langName + ".yml");
        if (!langFile.exists()) {
            langFile = new File(getDataFolder(), "lang/ru_RU.yml");
        }
        langConfig = YamlConfiguration.loadConfiguration(langFile);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("mcrw.auctionlimit.admin")) {
            sender.sendMessage(getMessage("no-permission"));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            loadSettings();
            sender.sendMessage(getMessage("reload-success"));
            return true;
        }
        sender.sendMessage(getMessage("usage"));
        return true;
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerAuctionSell(PlayerAuctionSellEvent event) {
        Player seller = event.getSeller();
        if (seller == null || seller.hasPermission("mcrw.auctionlimit.bypass")) {
            return;
        }

        Auction auction = event.getPlayerAuction();
        double price = auction.getPrice();
        boolean isBidding = auction.isBidding();

        if (!isBidding && price > maxSellPrice) {
            event.setCancelled(true);
            seller.sendMessage(getMessage("sell-limit-exceeded",
                    "{limit}", formatPrice(maxSellPrice),
                    "{bid_limit}", formatPrice(maxBidPrice)));
        } else if (isBidding && price > maxBidPrice) {
            event.setCancelled(true);
            seller.sendMessage(getMessage("bid-limit-exceeded",
                    "{limit}", formatPrice(maxBidPrice)));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("mcrw.auctionlimit.bypass")) {
            return;
        }

        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) {
            return;
        }

        String[] parts = raw.substring(1).split("\\s+");
        if (parts.length < 3) {
            return;
        }

        String baseCmd = parts[0].toLowerCase(Locale.ROOT);
        int colonIdx = baseCmd.indexOf(':');
        if (colonIdx != -1) {
            baseCmd = baseCmd.substring(colonIdx + 1);
        }

        if (!commandAliases.contains(baseCmd)) {
            return;
        }

        String subCmd = parts[1].toLowerCase(Locale.ROOT);
        if (!subCmd.equals("sell") && !subCmd.equals("bid")) {
            return;
        }

        double price;
        try {
            price = Double.parseDouble(parts[2].replace(",", "."));
        } catch (NumberFormatException ignored) {
            return;
        }

        if (subCmd.equals("sell") && price > maxSellPrice) {
            event.setCancelled(true);
            player.sendMessage(getMessage("sell-limit-exceeded",
                    "{limit}", formatPrice(maxSellPrice),
                    "{bid_limit}", formatPrice(maxBidPrice)));
        } else if (subCmd.equals("bid") && price > maxBidPrice) {
            event.setCancelled(true);
            player.sendMessage(getMessage("bid-limit-exceeded",
                    "{limit}", formatPrice(maxBidPrice)));
        }
    }

    private Component getMessage(String path, String... replacements) {
        String prefix = langConfig.getString("prefix", "");
        String raw = langConfig.getString(path, "<red>Missing lang key: " + path + "</red>");
        raw = raw.replace("{prefix}", prefix);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            raw = raw.replace(replacements[i], replacements[i + 1]);
        }
        return miniMessage.deserialize(raw);
    }

    private String formatPrice(double value) {
        return priceFormat.format(value);
    }
}
