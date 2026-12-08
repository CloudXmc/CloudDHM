package cn.cloudxmc.clouddhm.model;

import java.util.UUID;

/**
 * 领取日志；数据库中的一行记录。
 */
public record RedeemLog(
        long id,
        String playerName,
        UUID playerUuid,
        String ip,
        String code,
        String economy,
        double amount,
        long redeemedAt
) {
}
