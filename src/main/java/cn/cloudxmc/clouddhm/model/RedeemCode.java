package cn.cloudxmc.clouddhm.model;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 兑换码数据；不可变，跨线程读取安全。
 * maxUses 为 0 表示不限使用人数，其余表示最多可由多少个不同玩家领取。
 */
public record RedeemCode(
        String code,
        String economy,
        double amount,
        String createdBy,
        long createdAt,
        long expiresAt,
        int maxUses,
        int usedCount,
        Set<String> usedPlayers,
        Set<String> usedNames,
        Set<String> usedIps,
        String lastUsedBy,
        long lastUsedAt
) {

    public RedeemCode {
        usedPlayers = usedPlayers == null ? Set.of() : Set.copyOf(usedPlayers);
        usedNames = usedNames == null ? Set.of() : Set.copyOf(usedNames);
        usedIps = usedIps == null ? Set.of() : Set.copyOf(usedIps);
    }

    /**
     * 是否已过期；expiresAt 为 0 表示永久有效。
     */
    public boolean expired() {
        return expiresAt > 0L && System.currentTimeMillis() > expiresAt;
    }

    /**
     * 是否不限使用人数。
     */
    public boolean unlimitedUses() {
        return maxUses <= 0;
    }

    /**
     * 是否已经用完；不限人数时永远返回 false。
     */
    public boolean exhausted() {
        return !unlimitedUses() && usedCount >= maxUses;
    }

    /**
     * 剩余可领取人数；不限人数时返回 Integer.MAX_VALUE。
     */
    public int remainingUses() {
        return unlimitedUses() ? Integer.MAX_VALUE : Math.max(0, maxUses - usedCount);
    }

    /**
     * 指定玩家是否已经领取过。
     */
    public boolean usedBy(UUID playerId) {
        return usedPlayers.contains(playerId.toString());
    }

    /**
     * 指定玩家名是否已经领取过；不区分大小写。
     */
    public boolean usedByName(String playerName) {
        String normalized = normalizeName(playerName);
        return !normalized.isEmpty() && usedNames.contains(normalized);
    }

    /**
     * 指定 IP 是否已经领取过。
     */
    public boolean usedByIp(String ip) {
        return ip != null && !ip.isBlank() && usedIps.contains(ip.trim());
    }

    /**
     * 记录一次领取，返回新的不可变实例。
     */
    public RedeemCode withUse(String playerName, UUID playerId, String ip, long time) {
        Set<String> players = new LinkedHashSet<>(usedPlayers);
        players.add(playerId.toString());
        Set<String> names = new LinkedHashSet<>(usedNames);
        String normalizedName = normalizeName(playerName);
        if (!normalizedName.isEmpty()) {
            names.add(normalizedName);
        }
        Set<String> ips = new LinkedHashSet<>(usedIps);
        if (ip != null && !ip.isBlank()) {
            ips.add(ip.trim());
        }
        return new RedeemCode(code, economy, amount, createdBy, createdAt, expiresAt,
                maxUses, usedCount + 1, players, names, ips, playerName, time);
    }

    /**
     * 发放失败时回滚一次领取。
     */
    public RedeemCode withoutUse(UUID playerId, String playerName, String ip) {
        Set<String> players = new LinkedHashSet<>(usedPlayers);
        if (!players.remove(playerId.toString())) {
            return this;
        }
        Set<String> names = new LinkedHashSet<>(usedNames);
        names.remove(normalizeName(playerName));
        Set<String> ips = new LinkedHashSet<>(usedIps);
        if (ip != null && !ip.isBlank()) {
            ips.remove(ip.trim());
        }
        return new RedeemCode(code, economy, amount, createdBy, createdAt, expiresAt,
                maxUses, Math.max(0, usedCount - 1), players, names, ips, lastUsedBy, lastUsedAt);
    }

    /**
     * 兼容旧逻辑：used 表示已经用完。
     */
    public boolean used() {
        return exhausted();
    }

    private static String normalizeName(String playerName) {
        return playerName == null ? "" : playerName.trim().toLowerCase(Locale.ROOT);
    }
}
