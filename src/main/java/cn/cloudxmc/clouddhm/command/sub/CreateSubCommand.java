package cn.cloudxmc.clouddhm.command.sub;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.command.SubCommand;
import cn.cloudxmc.clouddhm.economy.EconomyProvider;
import cn.cloudxmc.clouddhm.model.RedeemCode;
import cn.cloudxmc.clouddhm.util.TimeUtil;
import org.bukkit.command.CommandSender;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * create 子指令。
 * 随机码：/clouddhm create <金额> <playerpoints|xconomy> [数量]
 * 自定义码：/clouddhm create <金额> <playerpoints|xconomy> custom <兑换码>
 */
public final class CreateSubCommand implements SubCommand {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");
    private static final Pattern CUSTOM_CODE = Pattern.compile("[A-Za-z0-9_-]{4,32}");

    private final CloudDHMPlugin plugin;

    public CreateSubCommand(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "create";
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            plugin.messages().send(sender, "create-usage", Map.of());
            return true;
        }

        BigDecimal amountDecimal;
        try {
            amountDecimal = new BigDecimal(args[0].trim());
        } catch (NumberFormatException exception) {
            plugin.messages().send(sender, "create-invalid-amount", Map.of("input", args[0]));
            return true;
        }
        if (amountDecimal.compareTo(BigDecimal.ZERO) <= 0 || amountDecimal.compareTo(MAX_AMOUNT) > 0) {
            plugin.messages().send(sender, "create-invalid-amount", Map.of("input", args[0]));
            return true;
        }

        String economyId = args[1].trim().toLowerCase(Locale.ROOT);
        EconomyProvider provider = plugin.economy().get(economyId);
        if (provider == null) {
            plugin.messages().send(sender, "create-invalid-type", Map.of("input", args[1]));
            return true;
        }
        if (!provider.available()) {
            plugin.messages().send(sender, "create-economy-missing", Map.of("economy", provider.displayName()));
            return true;
        }
        if ("playerpoints".equals(economyId) && amountDecimal.stripTrailingZeros().scale() > 0) {
            plugin.messages().send(sender, "create-integer-amount", Map.of());
            return true;
        }

        int count = 1;
        String customCode = null;
        int expireIndex = 2;
        if (args.length >= 3) {
            String third = args[2].trim();
            if (third.equalsIgnoreCase("custom")) {
                if (args.length < 4) {
                    plugin.messages().send(sender, "create-usage", Map.of());
                    return true;
                }
                customCode = args[3].trim();
                expireIndex = 4;
            } else if (third.equals("0")) {
                // 0 单独作为“永久有效”的快捷写法，数量保持 1。
                expireIndex = 2;
            } else if (isDigits(third)) {
                try {
                    count = Integer.parseInt(third);
                } catch (NumberFormatException exception) {
                    plugin.messages().send(sender, "create-invalid-count", Map.of("input", third));
                    return true;
                }
                if (count < 1 || count > 100) {
                    plugin.messages().send(sender, "create-invalid-count", Map.of("input", third));
                    return true;
                }
                expireIndex = 3;
            } else {
                // 第三参不是数量时，优先按有效期解析，其次才视为自定义兑换码。
                if (TimeUtil.parseDurationMillis(third) >= 0L) {
                    expireIndex = 2;
                } else {
                    customCode = third;
                    expireIndex = 3;
                }
            }
        }

        int usesIndex = expireIndex + 1;
        if (args.length > usesIndex + 1) {
            plugin.messages().send(sender, "create-usage", Map.of());
            return true;
        }

        String expireText = args.length > expireIndex
                ? args[expireIndex].trim()
                : plugin.config().settings().defaultExpire();
        long duration = TimeUtil.parseDurationMillis(expireText);
        if (duration < 0L) {
            plugin.messages().send(sender, "create-invalid-expire", Map.of("input", expireText));
            return true;
        }
        long expiresAt = duration == 0L ? 0L : System.currentTimeMillis() + duration;

        int uses = plugin.config().settings().defaultMaxUses();
        if (args.length > usesIndex) {
            String usesText = args[usesIndex].trim();
            try {
                uses = Integer.parseInt(usesText);
            } catch (NumberFormatException exception) {
                plugin.messages().send(sender, "create-invalid-uses", Map.of("input", usesText));
                return true;
            }
            if (uses < 0 || uses > 100000) {
                plugin.messages().send(sender, "create-invalid-uses", Map.of("input", usesText));
                return true;
            }
        }
        String usesText = uses == 0 ? "不限人数" : uses + " 人";

        double amount = amountDecimal.doubleValue();
        String amountText = provider.formatAmount(amount);
        List<RedeemCode> created;

        if (customCode != null) {
            if (!CUSTOM_CODE.matcher(customCode).matches()) {
                plugin.messages().send(sender, "create-invalid-code", Map.of());
                return true;
            }
            if (plugin.redeem().exists(customCode)) {
                plugin.messages().send(sender, "code-exists", Map.of("code", customCode));
                return true;
            }
            RedeemCode code = plugin.redeem().createCustom(economyId, amount, customCode,
                    sender.getName(), expiresAt, uses);
            if (code == null) {
                plugin.messages().send(sender, "code-exists", Map.of("code", customCode));
                return true;
            }
            created = List.of(code);
        } else {
            created = plugin.redeem().create(economyId, amount, count, sender.getName(), expiresAt, uses);
        }

        plugin.messages().send(sender, "create-success", Map.of(
                "count", String.valueOf(created.size()),
                "amount", amountText,
                "economy", provider.displayName(),
                "expire", TimeUtil.formatExpire(expiresAt),
                "uses", usesText
        ));
        for (RedeemCode code : created) {
            plugin.messages().send(sender, "create-code-line", Map.of(
                    "code", code.code(),
                    "amount", amountText,
                    "economy", provider.displayName(),
                    "expire", TimeUtil.formatExpire(code.expiresAt()),
                    "uses", usesText
            ));
        }
        return true;
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 2) {
            return plugin.economy().availableIds();
        }
        if (args.length == 3) {
            return List.of("custom", "1", "5", "10", "50", "1d", "7d", "30d", "永久");
        }
        if (args.length == 4) {
            String third = args[2].trim();
            if (third.equalsIgnoreCase("custom")) {
                return List.of();
            }
            if (!isDigits(third) && !third.equals("0") && TimeUtil.parseDurationMillis(third) >= 0L) {
                return usesOptions();
            }
            return expireOptions();
        }
        if (args.length == 5) {
            return args[2].trim().equalsIgnoreCase("custom") ? expireOptions() : usesOptions();
        }
        if (args.length == 6 && args[2].trim().equalsIgnoreCase("custom")) {
            return usesOptions();
        }
        return List.of();
    }

    private List<String> expireOptions() {
        return List.of("1d", "7d", "30d", "永久");
    }

    private List<String> usesOptions() {
        return List.of("1", "5", "10", "50", "100", "0");
    }

    private boolean isDigits(String text) {
        if (text.isEmpty()) {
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
