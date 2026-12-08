package cn.cloudxmc.clouddhm.economy;

import java.util.UUID;

/**
 * 经济适配接口；实现类通过反射对接第三方经济插件，避免把依赖打包进成品。
 */
public interface EconomyProvider {

    /**
     * 唯一标识，用于指令与兑换码数据存储。
     */
    String id();

    /**
     * 展示名称。
     */
    String displayName();

    /**
     * 检测插件与 API 是否可用。
     */
    void detect();

    /**
     * 当前是否可用。
     */
    boolean available();

    /**
     * 发放金额；返回 false 表示发放失败。
     */
    boolean give(UUID uniqueId, String playerName, double amount) throws Exception;

    /**
     * 金额展示格式。
     */
    default String formatAmount(double amount) {
        if (amount == Math.rint(amount)) {
            return String.valueOf((long) amount);
        }
        return String.format("%.2f", amount);
    }
}
