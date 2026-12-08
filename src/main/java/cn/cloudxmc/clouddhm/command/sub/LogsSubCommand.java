package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import cn.cloudxmc.clouddhm.economy.EconomyProvider;
import cn.cloudxmc.clouddhm.manager.RedeemLogDao;
import cn.cloudxmc.clouddhm.model.RedeemLog;
import cn.cloudxmc.clouddhm.util.SchedulerUtil;
import cn.cloudxmc.clouddhm.util.TimeUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Map;

/**
 * logs 子指令：
 * /clouddhm logs [页码]
 * /clouddhm logs <玩家> [页码]
 * /clouddhm logs ip <IP> [页码]
 */
public final class LogsSubCommand implements SubCommand {

    private static final int PAGE_SIZE = 10;

    private final CloudDHMPlugin plugin;

    public LogsSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "logs";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        RedeemLogDao dao = plugin.redeemLogs();
        if (dao == null || !dao.available()) {
            plugin.messages().send(sender, "logs-database-unavailable", Map.of());
            return true;
        }

        String player = null;
        String ip = null;
        int page = 1;

        if (args.length >= 1) {
            if (args[0].equalsIgnoreCase("ip") && args.length >= 2) {
                ip = args[1].trim();
                page = parsePage(args.length >= 3 ? args[2] : null);
            } else if (isDigits(args[0])) {
                page = parsePage(args[0]);
            } else {
                player = args[0].trim();
                page = parsePage(args.length >= 2 ? args[1] : null);
            }
        }

        final String queryPlayer = player;
        final String queryIp = ip;
        final int queryPage = page;

        SchedulerUtil.runAsync(plugin, () -> {
            RedeemLogDao.Page result = dao.query(queryPlayer, queryIp, queryPage, PAGE_SIZE);
            Component output = buildOutput(result, queryPlayer, queryIp, queryPage);
            plugin.messages().sendComponent(sender, output);
        });
        return true;
    }

    private Component buildOutput(RedeemLogDao.Page result, String player, String ip, int page) {
        int pages = Math.max(1, (result.total() + PAGE_SIZE - 1) / PAGE_SIZE);
        String filter = ip != null
                ? "IP " + ip
                : (player != null ? "玩家 " + player : "全部");

        Component output = plugin.messages().get("logs-header", Map.of(
                "filter", filter,
                "page", String.valueOf(page),
                "pages", String.valueOf(pages),
                "total", String.valueOf(result.total())
        ));

        if (result.entries().isEmpty()) {
            return output.append(Component.newline())
                    .append(plugin.messages().get("logs-empty", Map.of()));
        }

        for (RedeemLog log : result.entries()) {
            EconomyProvider provider = plugin.economy().get(log.economy());
            String economyName = provider == null ? log.economy() : provider.displayName();
            String amountText = provider == null
                    ? String.valueOf(log.amount())
                    : provider.formatAmount(log.amount());
            output = output.append(Component.newline())
                    .append(plugin.messages().get("logs-entry", Map.of(
                            "id", String.valueOf(log.id()),
                            "time", TimeUtil.formatSeconds(log.redeemedAt()),
                            "player", log.playerName(),
                            "code", log.code(),
                            "amount", amountText,
                            "economy", economyName,
                            "ip", log.ip()
                    )));
        }
        return output;
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            List<String> options = new java.util.ArrayList<>();
            options.add("ip");
            for (org.bukkit.entity.Player player : plugin.getServer().getOnlinePlayers()) {
                options.add(player.getName());
            }
            return options;
        }
        return List.of();
    }

    private int parsePage(String text) {
        if (text == null || !isDigits(text)) {
            return 1;
        }
        try {
            return Math.max(1, Integer.parseInt(text));
        } catch (NumberFormatException exception) {
            return 1;
        }
    }

    private boolean isDigits(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int index = 0; index < text.length(); index++) {
            if (!Character.isDigit(text.charAt(index))) {
                return false;
            }
        }
        return true;
    }
}
