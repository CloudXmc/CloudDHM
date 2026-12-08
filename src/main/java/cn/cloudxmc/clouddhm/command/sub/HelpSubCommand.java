package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import org.bukkit.command.CommandSender;

import java.util.Map;

/**
 * help 子指令：输出指令帮助。
 */
public final class HelpSubCommand implements SubCommand {

    private final CloudDHMPlugin plugin;

    public HelpSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "help";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        plugin.messages().sendList(sender, "help", Map.of());
        return true;
    }
}
