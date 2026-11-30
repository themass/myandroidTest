package com.openapi.data.vpn;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openapi.data.remote.ProxyLinkSelector;

import java.util.Collections;
import java.util.List;

/**
 * 官方代理节点的候选链。一条线路失败后先重试 {@link #RETRIES_PER_LINE} 次，
 * 还不行再切换，最多切换 {@link #MAX_SWITCHES} 次。
 * <p>
 * 只负责顺序和进度，不接触网络或 UI。连接本身由 {@link Connector} 完成，
 * 这样排序和边界行为可以在 JVM 上直接测试。
 */
public final class ProxyFallbackChain implements CharonVpnSessionRepository.ProxyFallback {

    /** 真正发起一次连接。 */
    public interface Connector {
        void connect(@NonNull ProxyLinkSelector.Candidate candidate);
    }

    /** 同一条线路连上失败后，再试多少次才换下一条。 */
    static final int RETRIES_PER_LINE = 1;
    /** 第一条之外，最多再切换多少条线路。 */
    static final int MAX_SWITCHES = 2;

    private final List<ProxyLinkSelector.Candidate> candidates;
    private final Connector connector;
    /** 当前正在尝试的候选下标；-1 表示还没开始。 */
    private int index = -1;
    /** 当前线路已经失败过几次。成功或换线后清零。 */
    private int failuresOnCurrent;
    /** 已经从第一条切走的次数。 */
    private int switches;
    /** 上一步是不是"真的换了一条线路"（首连和对同一线路的重试都不算）。 */
    private boolean lastStepWasSwitch;

    public ProxyFallbackChain(@NonNull List<ProxyLinkSelector.Candidate> candidates,
                              @NonNull Connector connector) {
        this.candidates = Collections.unmodifiableList(candidates);
        this.connector = connector;
    }

    /**
     * 还能不能继续：当前线路没用完重试次数，或者还能切到下一条且没到切换上限。
     */
    @Override
    public boolean hasNext() {
        if (index < 0) {
            return !candidates.isEmpty();
        }
        if (failuresOnCurrent < RETRIES_PER_LINE) {
            return true;
        }
        return switches < MAX_SWITCHES && index + 1 < candidates.size();
    }

    /**
     * 记下一次失败，然后重试当前线路，或者切到下一条。
     * 重试和切换都用完之后不再发起连接。
     */
    @Override
    public void connectNext() {
        if (index < 0) {
            if (candidates.isEmpty()) {
                return;
            }
            index = 0;
            lastStepWasSwitch = false;
        } else if (failuresOnCurrent < RETRIES_PER_LINE) {
            failuresOnCurrent++;
            lastStepWasSwitch = false;
        } else if (switches < MAX_SWITCHES && index + 1 < candidates.size()) {
            index++;
            switches++;
            failuresOnCurrent = 0;
            lastStepWasSwitch = true;
        } else {
            return;
        }
        connector.connect(candidates.get(index));
    }


    /**
     * 上一步是不是真的换了一条线路。首连、以及对同一条线路的重试都返回 false——
     * 界面只在真正的换线时提示用户，避免每次重试都弹一次。
     */
    public boolean lastStepWasSwitch() {
        return lastStepWasSwitch;
    }

    /** 当前尝试的候选；还没开始或已经用完返回 null。 */
    @Nullable
    public ProxyLinkSelector.Candidate current() {
        return index >= 0 && index < candidates.size() ? candidates.get(index) : null;
    }

    public int size() {
        return candidates.size();
    }
}
