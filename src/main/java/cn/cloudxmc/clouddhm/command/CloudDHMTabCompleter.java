package cn.cloudxmc.clouddhm.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 指令补全；与执行逻辑分离，统一处理前缀过滤。
 */
public final class CloudDHMTabCompleter implements TabCompleter {

    private final CloudDHMCommand executor;

    public CloudDHMTabCompleter(CloudDHMCommand executor) {
        this.executor = executor;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("clouddhm.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(executor.all().stream().map(SubCommand::name).toList(), args[0]);
        }
        SubCommand subCommand = executor.get(args[0]);
        if (subCommand == null) {
            return List.of();
        }
        String[] subArgs = Arrays.copyOfRange(args, 1, args.length);
        return filter(subCommand.complete(sender, subArgs), args[args.length - 1]);
    }

    private List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower))
                .toList();
    }
}

