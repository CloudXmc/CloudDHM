package cn.cloudxmc.clouddhm.listener;

import cn.cloudxmc.clouddhm.CloudDHMPlugin;
import cn.cloudxmc.clouddhm.config.ConfigManager;
import cn.cloudxmc.clouddhm.economy.EconomyProvider;
import cn.cloudxmc.clouddhm.model.ClaimResult;
import cn.cloudxmc.clouddhm.model.RedeemCode;
import cn.cloudxmc.clouddhm.model.RedeemLog;
import cn.cloudxmc.clouddhm.util.SchedulerUtil;
import cn.cloudxmc.clouddhm.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 聊天兑换监听器。
 * 触发词与兑换码都会被取消发送，不会出现在公屏；
 * 事件线程只做只读判断，玩家状态读取、经济发放与数据库写入分别调度到实体线程与异步线程。
 */
public final class ChatRedeemListener implements Listener {

    private final CloudDHMPlugin plugin;
    private final Map<UUID, Long> awaitingInput = new ConcurrentHashMap<>();

    public ChatRedeemListener(CloudDHMPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uniqueId = player.getUniqueId();
        String message = TextUtil.plain(event.message()).trim();
        if (message.isEmpty()) {
            return;
        }

        ConfigManager.Settings settings = plugin.config().settings();
        long now = System.currentTimeMillis();

        Long awaitingUntil = awaitingInput.get(uniqueId);
        boolean inFlow = awaitingUntil != null && awaitingUntil > now;
        if (awaitingUntil != null && awaitingUntil <= now) {
            awaitingInput.remove(uniqueId);
        }

        boolean trigger = isTrigger(message, settings);
        boolean directCode = settings.allowDirectCode() && isRandomCode(message, settings.codeLength());
        if (!inFlow && !trigger && !directCode) {
            return;
        }

        // 兑换相关输入一律拦截，不进入公屏。
        event.setCancelled(true);

        if (!player.hasPermission("clouddhm.redeem")) {
            send(player, "redeem-no-permission", Map.of());
            return;
        }
        if (!plugin.redeem().isLoaded()) {
            send(player, "data-loading", Map.of());
            return;
        }

        if (inFlow && isCancel(message)) {
            awaitingInput.remove(uniqueId);
            send(player, "redeem-cancelled", Map.of());
            return;
        }

        if (trigger && !directCode) {
            awaitingInput.put(uniqueId, now + settings.inputTimeoutSeconds() * 1000L);
            send(player, "redeem-prompt", Map.of("length", String.valueOf(settings.codeLength())));
            if (settings.broadcastPrompt()) {
                SchedulerUtil.runAtEntity(plugin, player, () -> plugin.messages().broadcast(
                        "redeem-prompt-broadcast", Map.of("player", player.getName())));
            }
            return;
        }

        awaitingInput.remove(uniqueId);
        handleRedeem(player, message, settings);
    }

    /**
     * 校验并发放兑换码；所有跨线程操作都通过 SchedulerUtil。
     */
    private void handleRedeem(Player player, String input, ConfigManager.Settings settings) {
        UUID uniqueId = player.getUniqueId();

        long lockRemaining = plugin.cooldowns().lockRemaining(uniqueId);
        if (lockRemaining > 0L) {
            send(player, "redeem-locked", Map.of("seconds", String.valueOf(toSeconds(lockRemaining))));
            return;
        }
        long cooldownRemaining = plugin.cooldowns().cooldownRemaining(uniqueId, settings.cooldownMillis());
        if (cooldownRemaining > 0L) {
            send(player, "redeem-cooldown", Map.of("seconds", String.valueOf(toSeconds(cooldownRemaining))));
            return;
        }

        if (!isCodeCandidate(input)) {
            send(player, "redeem-invalid-format", Map.of("length", String.valueOf(settings.codeLength())));
            awaitingInput.put(uniqueId, System.currentTimeMillis() + settings.inputTimeoutSeconds() * 1000L);
            return;
        }

        plugin.cooldowns().markAttempt(uniqueId);

        // 到玩家所属 Region 读取名称、IP，并完成原子领取；经济发放再切到异步线程。
        SchedulerUtil.runAtEntity(plugin, player, () -> {
            String playerName = player.getName();
            String ip = resolveIp(player);
            ClaimResult claim = plugin.redeem().claim(input, uniqueId, playerName, ip);
            if (!claim.success()) {
                switch (claim.status()) {
                    case EXPIRED -> send(player, "redeem-expired", Map.of());
                    case ALREADY_USED -> {
                        recordFailure(uniqueId, settings);
                        send(player, "redeem-already-self", Map.of());
                    }
                    case IP_USED -> {
                        recordFailure(uniqueId, settings);
                        send(player, "redeem-ip-used", Map.of());
                    }
                    case EXHAUSTED -> {
                        recordFailure(uniqueId, settings);
                        send(player, "redeem-exhausted", Map.of());
                    }
                    default -> {
                        recordFailure(uniqueId, settings);
                        send(player, "redeem-invalid-code", Map.of());
                    }
                }
                return;
            }
            RedeemCode taken = claim.code();
            EconomyProvider provider = plugin.economy().get(taken.economy());
            if (provider == null || !provider.available()) {
                plugin.redeem().rollback(taken, uniqueId, playerName, ip);
                send(player, "redeem-economy-unavailable", Map.of("economy", taken.economy()));
                return;
            }
            SchedulerUtil.runAsync(plugin, () -> giveReward(player, uniqueId, playerName, ip, taken, provider));
        });
    }

    /**
     * 异步发放奖励；成功后立刻写入已使用状态与数据库日志，避免玩家掉线导致重复兑换。
     */
    private void giveReward(Player player, UUID uniqueId, String playerName, String ip,
                            RedeemCode code, EconomyProvider provider) {
        boolean success;
        String reason;
        try {
            success = provider.give(uniqueId, playerName, code.amount());
            reason = success ? "" : "经济插件返回失败";
        } catch (Throwable throwable) {
            success = false;
            reason = throwable.getMessage() == null ? throwable.getClass().getSimpleName() : throwable.getMessage();
        }
        final String failureReason = reason;

        if (!success) {
            plugin.redeem().rollback(code, uniqueId, playerName, ip);
            SchedulerUtil.runAtEntity(plugin, player,
                    () -> send(player, "redeem-failed", Map.of("reason", failureReason)));
            return;
        }

        plugin.redeem().finish(code);
        plugin.cooldowns().clear(uniqueId);

        if (plugin.redeemLogs() != null) {
            plugin.redeemLogs().insert(new RedeemLog(
                    0L,
                    playerName,
                    uniqueId,
                    ip,
                    code.code(),
                    code.economy(),
                    code.amount(),
                    System.currentTimeMillis()
            ));
        }

        String amountText = provider.formatAmount(code.amount());
        SchedulerUtil.runAtEntity(plugin, player, () -> {
            send(player, "redeem-success", Map.of(
                    "amount", amountText,
                    "economy", provider.displayName()
            ));
            if (plugin.config().settings().broadcastSuccess()) {
                plugin.messages().broadcast("redeem-broadcast", Map.of(
                        "player", playerName,
                        "amount", amountText,
                        "economy", provider.displayName()
                ));
            }
        });
    }

    private void recordFailure(UUID uniqueId, ConfigManager.Settings settings) {
        plugin.cooldowns().recordFailure(uniqueId, settings.maxFailedAttempts(), settings.lockSeconds());
    }

    private String resolveIp(Player player) {
        InetSocketAddress address = player.getAddress();
        if (address == null || address.getAddress() == null) {
            return "";
        }
        return address.getAddress().getHostAddress();
    }

    private boolean isTrigger(String message, ConfigManager.Settings settings) {
        for (String trigger : settings.triggers()) {
            if (trigger.equalsIgnoreCase(message)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 是否可能是兑换码：随机码为纯数字，自定义码允许字母、数字、下划线、短横线。
     */
    private boolean isCodeCandidate(String message) {
        if (message.length() < 4 || message.length() > 32) {
            return false;
        }
        for (int index = 0; index < message.length(); index++) {
            char character = message.charAt(index);
            if (!Character.isLetterOrDigit(character) && character != '_' && character != '-') {
                return false;
            }
        }
        return true;
    }

    /**
     * 随机码：纯数字且位数与配置一致；用于聊天框直接输入的识别。
     */
    private boolean isRandomCode(String message, int length) {
        return message.length() == length && allDigits(message);
    }

    private boolean allDigits(String text) {
        for (int index = 0; index < text.length(); index++) {
            if (!Character.isDigit(text.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private boolean isCancel(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.equals("取消") || lower.equals("cancel") || lower.equals("退出");
    }

    private long toSeconds(long millis) {
        return Math.max(1L, (millis + 999L) / 1000L);
    }

    private void send(Player player, String key, Map<String, String> placeholders) {
        plugin.messages().send(player, key, placeholders);
    }
}
