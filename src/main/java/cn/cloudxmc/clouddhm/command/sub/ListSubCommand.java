package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import cn.cloudxmc.clouddhm.economy.EconomyProvider;
import cn.cloudxmc.clouddhm.model.RedeemCode;
import cn.cloudxmc.clouddhm.util.TimeUtil;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * list 子指令：/clouddhm list [unused|used|all]
 */
public final class ListSubCommand implements SubCommand {

    private static final int PAGE_SIZE = 50;

    private final CloudDHMPlugin plugin;

    public ListSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "list";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        String filter = args.length > 0 ? args[0].trim().toLowerCase(Locale.ROOT) : "all";
        if (!filter.equals("unused") && !filter.equals("used") && !filter.equals("expired") && !filter.equals("all")) {
            filter = "all";
        }
        List<RedeemCode> codes = plugin.redeem().list(filter);
        plugin.messages().send(sender, "list-header", Map.of(
                "total", String.valueOf(codes.size()),
                "filter", filter
        ));
        if (codes.isEmpty()) {
            plugin.messages().send(sender, "list-empty", Map.of());
            return true;
        }

        int shown = 0;
        for (RedeemCode code : codes) {
            if (shown >= PAGE_SIZE) {
                break;
            }
            EconomyProvider provider = plugin.economy().get(code.economy());
            String economyName = provider == null ? code.economy() : provider.displayName();
            String amountText = provider == null ? String.valueOf(code.amount()) : provider.formatAmount(code.amount());
            String expireText = TimeUtil.formatExpire(code.expiresAt());
            String usesText = code.unlimitedUses()
                    ? code.usedCount() + " / 不限"
                    : code.usedCount() + " / " + code.maxUses();
            if (code.exhausted()) {
                plugin.messages().send(sender, "list-entry-used", Map.of(
                        "code", code.code(),
                        "amount", amountText,
                        "economy", economyName,
                        "used_by", code.lastUsedBy(),
                        "expire", expireText,
                        "uses", usesText
                ));
            } else if (code.expired()) {
                plugin.messages().send(sender, "list-entry-expired", Map.of(
                        "code", code.code(),
                        "amount", amountText,
                        "economy", economyName,
                        "created_by", code.createdBy(),
                        "expire", expireText,
                        "uses", usesText
                ));
            } else {
                plugin.messages().send(sender, "list-entry-unused", Map.of(
                        "code", code.code(),
                        "amount", amountText,
                        "economy", economyName,
                        "created_by", code.createdBy(),
                        "expire", expireText,
                        "uses", usesText
                ));
            }
            shown++;
        }
        if (codes.size() > PAGE_SIZE) {
            plugin.messages().send(sender, "list-truncated", Map.of(
                    "shown", String.valueOf(PAGE_SIZE),
                    "total", String.valueOf(codes.size())
            ));
        }
        return true;
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return List.of("unused", "used", "expired", "all");
        }
        return List.of();
    }
}

