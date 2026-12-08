package cn.cloudxmc.clouddhm.model;

/**
 * 兑换码领取结果；用于区分不存在、过期、重复领取与次数用完。
 */
public record ClaimResult(Status status, RedeemCode code) {

    public enum Status {
        SUCCESS,
        NOT_FOUND,
        EXPIRED,
        ALREADY_USED,
        IP_USED,
        EXHAUSTED
    }

    public boolean success() {
        return status == Status.SUCCESS;
    }
}
