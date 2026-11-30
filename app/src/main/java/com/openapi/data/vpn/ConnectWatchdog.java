package com.openapi.data.vpn;

/**
 * 连接看门狗：决定什么时候才可以对用户说"连不上"。
 * <p>
 * 界面上那条 75 秒定时器原本独立判定，不知道后台的候选链还在试：
 * 到点就显示失败并拆掉连接，而后台接着连上了下一条，界面又变回已连接——
 * 用户看到的就是"显示失败，过一会又连上了"。
 * <p>
 * 判定靠"尝试序号"：后台每发起一次连接，序号加一。到点时序号推进了，
 * 说明确实有新尝试在跑，就顺延一个窗口；没推进，说明要么卡住、要么候选用尽，
 * 才是真失败。这样既不会误杀正在换线路的连接，也不会让卡死的连接无限挂着。
 * <p>
 * 不依赖 Android，可以单独单元测试（见 ConnectWatchdogTest）。
 */
public final class ConnectWatchdog {

    /** 一个判定窗口的长度。 */
    private final long windowMillis;

    /** 本次窗口的截止时刻；0 表示未挂起。 */
    private long deadline;

    /** 挂起或上次顺延时看到的尝试序号。 */
    private int seqAtDeadline;

    public ConnectWatchdog(long windowMillis) {
        this.windowMillis = windowMillis;
    }

    /**
     * 开始计时。用户发起连接时调用；用户重新发起要重新调用，
     * 不能沿用上一次快到的截止点。
     *
     * @param nowMillis          当前时刻
     * @param attemptSequence    此刻后台已经发起的尝试次数
     */
    public void arm(long nowMillis, int attemptSequence) {
        deadline = nowMillis + windowMillis;
        seqAtDeadline = attemptSequence;
    }

    /** 结束计时（连上、用户主动断开、页面销毁时调用）。 */
    public void cancel() {
        deadline = 0L;
    }

    public boolean isArmed() {
        return deadline != 0L;
    }

    /**
     * 到点了没有。
     *
     * @param nowMillis       当前时刻
     * @param attemptSequence 此刻后台已经发起的尝试次数
     * @return true 表示可以判失败并已解除计时；false 表示要么没到点，
     *         要么后台仍在推进新尝试（此时顺延一个窗口，调用方应给用户一条提示）
     */
    public boolean isDue(long nowMillis, int attemptSequence) {
        if (deadline == 0L || nowMillis < deadline) {
            return false;
        }
        if (attemptSequence > seqAtDeadline) {
            deadline = nowMillis + windowMillis;
            seqAtDeadline = attemptSequence;
            return false;
        }
        deadline = 0L;
        return true;
    }

    /** 距本次窗口截止还剩多少毫秒；未挂起返回 0。用于"还要多久"这类提示。 */
    public long remainingMillis(long nowMillis) {
        if (deadline == 0L) {
            return 0L;
        }
        return Math.max(0L, deadline - nowMillis);
    }
}
