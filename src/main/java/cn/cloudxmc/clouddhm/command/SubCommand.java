package cn.cloudxmc.clouddhm.command;

import org.bukkit.command.CommandSender;

import java.util.Collections;
import java.util.List;

/**
 * 子指令统一接口；执行与补全分离在独立类中。
 */
public interface SubCommand {

    /**
     * 子指令名称。
     */
    String name();

    /**
     * 执行子指令；args 不含子指令本身。
     */
    boolean execute(CommandSender sender, String[] args);

    /**
     * 补全子指令参数。
     */
    default List<String> complete(CommandSender sender, String[] args) {
        return Collections.emptyList();
    }
}
