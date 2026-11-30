package com.openapi.data.vpn;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 界面看门狗的判定：什么时候才可以对用户说"连不上"。
 * <p>
 * 之前界面用自己的固定 75 秒定时器独立判定，不知道后台的候选链还在试，
 * 于是出现"显示失败、过一会儿又显示连上了"。这里把判定收成一个可测的对象。
 * <p>
 * 判定靠"尝试序号"：后台每发起一次连接，序号加一。到点时序号推进了，
 * 说明确实有新尝试在跑，就顺延一个窗口；没推进，说明要么卡住、要么候选用尽，
 * 才是真失败。这样既不会误杀还在换线路的连接，也不会让卡死的连接无限挂著。
 */
public class ConnectWatchdogTest {

    private static final long WINDOW = 75_000L;

    @Test
    public void notDueBeforeWindowElapses() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(1_000L, 1);
        assertFalse(w.isDue(20_000L, 1));
        assertEquals(56_000L, w.remainingMillis(20_000L));
    }

    /** 到点但序号推进了（后台开始试新线路）：顺延，不判失败。 */
    @Test
    public void extendsWhileAttemptsKeepStarting() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 1);
        assertFalse(w.isDue(20_000L, 1));    // 还没到点
        assertFalse(w.isDue(80_000L, 2));    // 到点，但后台已发起第 2 次尝试 → 顺延
        assertTrue(w.isArmed());
        assertTrue(w.remainingMillis(80_000L) > 0);
        assertFalse(w.isDue(160_000L, 3));   // 再次到点，仍有新尝试 → 再顺延
        assertTrue(w.isArmed());
    }

    /** 到点且没有新尝试：这才是真失败，并解除计时。 */
    @Test
    public void failsWhenNoNewAttemptStarted() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 1);
        assertFalse(w.isDue(20_000L, 1));
        assertTrue(w.isDue(80_000L, 1));     // 序号没动 → 判失败
        assertFalse(w.isArmed());
        assertFalse(w.isDue(200_000L, 1));   // 已解除，不再判
    }

    /** 候选链跑完的常见形状：尝试一路推进就一路顺延，用尽才判失败。 */
    @Test
    public void followsAttemptsAndFailsWhenTheyRunOut() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 1);
        assertFalse(w.isDue(80_000L, 2));    // 顺延 → 截止 155000
        assertFalse(w.isDue(160_000L, 4));   // 顺延 → 截止 235000
        assertFalse(w.isDue(240_000L, 6));   // 顺延 → 截止 315000
        assertTrue(w.isDue(320_000L, 6));    // 尝试用尽，序号不再推进 → 判失败
        assertFalse(w.isArmed());
    }

    /** 卡死的情况：一次尝试挂住不返回，必须能在第一个窗口就超时。 */
    @Test
    public void hungAttemptStillTimesOut() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 1);
        assertFalse(w.isDue(70_000L, 1));
        assertTrue("卡死的尝试必须在第一个窗口判失败", w.isDue(76_000L, 1));
        assertFalse(w.isArmed());
    }

    /**
     * 序号可能回退（后台的重连计数会 reset）。回退不算"有新尝试"，
     * 否则一个反复 reset 的循环就能让看门狗永远不超时。
     */
    @Test
    public void decreasingSequenceDoesNotExtend() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 5);
        assertTrue("序号变小不是进展，必须判失败", w.isDue(80_000L, 0));
        assertFalse(w.isArmed());
    }

    @Test
    public void cancelStopsJudging() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 1);
        w.cancel();
        assertFalse(w.isArmed());
        assertFalse(w.isDue(999_000L, 1));
        assertEquals(0L, w.remainingMillis(999_000L));
    }

    /** 用户重新发起连接要重新计时，不能沿用上一次快到的截止点。 */
    @Test
    public void armRestartsTheWindow() {
        ConnectWatchdog w = new ConnectWatchdog(WINDOW);
        w.arm(0L, 1);
        w.arm(70_000L, 2);
        assertFalse(w.isDue(80_000L, 2));
        assertTrue(w.isDue(145_000L, 2));
    }
}
