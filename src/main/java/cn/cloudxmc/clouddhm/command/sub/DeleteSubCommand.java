package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import cn.cloudxmc.clouddhm.model.RedeemCode;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.Map;

/**
 * delete 子指令：/clouddhm delete <兑换码>
 */
public final class DeleteSubCommand implements SubCommand {

    private final CloudDHMPlugin plugin;

    public DeleteSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "delete";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            plugin.messages().send(sender, "delete-usage", Map.of());
            return true;
        }
        String codeText = args[0].trim();
        if (!plugin.redeem().delete(codeText)) {
            plugin.messages().send(sender, "code-not-found", Map.of("code", codeText));
            return true;
        }
        plugin.messages().send(sender, "delete-success", Map.of("code", codeText));
        return true;
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return plugin.redeem().list("all").stream().map(RedeemCode::code).limit(50).toList();
        }
        return List.of();
    }
}
