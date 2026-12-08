package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import cn.cloudxmc.clouddhm.economy.EconomyProvider;
import cn.cloudxmc.clouddhm.model.RedeemCode;
import cn.cloudxmc.clouddhm.util.TimeUtil;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Map;

/**
 * info 子指令：/clouddhm info <兑换码>
 */
public final class InfoSubCommand implements SubCommand {

    private final CloudDHMPlugin plugin;

    public InfoSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "info";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            plugin.messages().send(sender, "info-usage", Map.of());
            return true;
        }
        String codeText = args[0].trim();
        RedeemCode code = plugin.redeem().find(codeText);
        if (code == null) {
            plugin.messages().send(sender, "code-not-found", Map.of("code", codeText));
            return true;
        }

        EconomyProvider provider = plugin.economy().get(code.economy());
        String economyName = provider == null ? code.economy() : provider.displayName();
        String amountText = provider == null ? String.valueOf(code.amount()) : provider.formatAmount(code.amount());

        plugin.messages().send(sender, "info-header", Map.of());
        sendLine(sender, "兑换码", code.code());
        sendLine(sender, "经济类型", economyName);
        sendLine(sender, "金额", amountText);
        sendLine(sender, "状态", statusText(code));
        sendLine(sender, "使用人数", usesText(code));
        sendLine(sender, "剩余人数", remainingText(code));
        sendLine(sender, "已用 IP", code.usedIps().size() + " 个");
        sendLine(sender, "已用玩家名", code.usedNames().size() + " 个");
        sendLine(sender, "有效期至", TimeUtil.formatExpire(code.expiresAt()));
        sendLine(sender, "创建者", code.createdBy());
        sendLine(sender, "创建时间", TimeUtil.format(code.createdAt()));
        sendLine(sender, "最近使用者", code.lastUsedBy().isBlank() ? "无" : code.lastUsedBy());
        sendLine(sender, "最近使用时间", code.lastUsedAt() <= 0L ? "无" : TimeUtil.format(code.lastUsedAt()));
        return true;
    }

    private String statusText(RedeemCode code) {
        if (code.expired()) {
            return "已过期";
        }
        if (code.exhausted()) {
            return "已用完";
        }
        if (code.usedCount() > 0) {
            return "使用中";
        }
        return "未使用";
    }

    private String usesText(RedeemCode code) {
        return code.usedCount() + " / " + (code.unlimitedUses() ? "不限" : code.maxUses());
    }

    private String remainingText(RedeemCode code) {
        return code.unlimitedUses() ? "不限" : String.valueOf(code.remainingUses());
    }

    private void sendLine(CommandSender sender, String key, String value) {
        plugin.messages().send(sender, "info-line", Map.of("key", key, "value", value));
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return plugin.redeem().list("unused").stream().map(RedeemCode::code).limit(50).toList();
        }
        return List.of();
    }
}
