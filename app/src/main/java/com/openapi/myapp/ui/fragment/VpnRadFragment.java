package com.openapi.myapp.ui.fragment;


import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DialogFragment;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.VpnService;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.king.view.radarview.RadarView;
import com.openapi.common.ui.base.BaseFragment;
import com.openapi.common.util.DeviceInfoUtils;
import com.openapi.common.util.EventBusUtil;
import com.openapi.common.util.GsonUtils;
import com.openapi.common.util.IpUtil;
import com.openapi.common.util.LogUtil;
import com.openapi.common.util.PermissionHelper;
import com.openapi.common.util.PreferenceUtils;
import com.openapi.common.util.StringUtils;
import com.openapi.common.util.ToastUtil;
import com.openapi.data.local.ProtocolPreferences;
import com.openapi.data.vpn.CharonVpnSessionRepository;
import com.openapi.data.local.UserNodeStore;
import com.openapi.domain.model.SplitTunnelingPolicy;
import com.openapi.domain.model.TunnelProtocol;
import com.openapi.domain.model.VpnSessionState;
import com.openapi.domain.repository.TunnelRequest;
import com.openapi.domain.repository.VpnSessionRepository;
import com.openapi.myapp.base.AppContainer;
import com.openapi.myapp.base.MyApplication;
import com.openapi.myapp.bean.DataBuilder;
import androidx.core.content.ContextCompat;
import com.openapi.myapp.bean.vo.HostVo;
import com.openapi.myapp.bean.vo.InfoListVo;
import com.openapi.myapp.bean.vo.LocationVo;
import com.openapi.myapp.bean.vo.VipLocationVo;
import com.openapi.myapp.data.config.PingEvent;
import com.openapi.yewu.net.HttpUtils;
import com.openapi.myapp.ui.globe.GeoCatalog;
import com.openapi.myapp.ui.globe.GlobeWebView;
import com.openapi.myapp.ui.proton.ProtonHomeState;
import com.openapi.myapp.constant.BaseRes;
import com.openapi.myapp.ui.proton.ProtonVpnUi;
import androidx.compose.ui.platform.ComposeView;
import static com.openapi.myapp.ui.proton.ProtonHomeKt.bindProtonHome;
import com.openapi.myapp.bean.vo.IpAdress;
import com.openapi.myapp.bean.vo.ServerVo;
import com.openapi.myapp.bean.vo.VpnProfile;
import com.openapi.myapp.constant.Constants;
import com.openapi.myapp.data.BaseService;
import com.openapi.myapp.data.LocationUtil;
import com.openapi.myapp.data.UserLoginUtil;
import com.openapi.yewu.ads.config.BannerAdsNext;
import com.openapi.myapp.data.config.IsChainEvent;
import com.openapi.ks.free1.R;
import com.openapi.ks.ui.main.MainFragmentViewPage;
import com.openapi.myapp.task.EmuTask;
import com.openapi.myapp.ui.base.NativeHeaderFragment;
import com.openapi.yewu.ads.base.AdsContext;
import com.openapi.yewu.ads.base.AdsManager;
import com.openapi.yewu.ads.mobvista.WallMobvAds;
import com.openapi.yewu.net.HttpUtils;
import com.openapi.yewu.net.request.CommonResponse;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.strongswan.android.logic.imc.ImcState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * VPN 主界面。
 * <p>
 * 只负责渲染 {@link VpnSessionState} 并把用户操作翻译成仓库指令；
 * 连接状态、错误码、绑定/解绑全部由 {@link VpnSessionRepository} 承担。
 */
public class VpnRadFragment extends BaseFragment {
    private static final String DIALOG_TAG = "Dialog";
    private static final String INDEX_TAG = "vvv_status_tag";
    private static final String IPADRESS_TAG = "vvv_ip_get_tag";
    private static final String GLOBE_TAG = "vvv_globe_nodes_tag";

    private static final int PREPARE_VPN_SERVICE = 0;

    private BaseService indexService;
    private final AtomicBoolean connectingStarted = new AtomicBoolean(false);
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    LinearLayout rlContentNative;
    LinearLayout rlContent;
    RadarView vpn;
    pl.bclogic.pulsator4droid.library.PulsatorLayout vpnPulse;
    TextView tvVpnText;
    ImageButton ibVpnStatus;
    TextView tvEmText;
    TextView tvNotChain;
    RelativeLayout vpnBut;
    RelativeLayout rlGift;
    GlobeWebView globe;
    /** 地球 WebView 的占位，首页画出来之后再 inflate（见 setupGlobe）。 */
    private android.view.ViewStub globeStub;
    /** 全部线路节点（用于地球标注与测速）。 */
    private List<LocationVo> globeLocations = new ArrayList<>();
    /** 本轮 pushGlobeNodes 里有多少节点用了城市表兜底（诊断服务端坐标是否生效）。 */
    private int fallbackCount;
    /** 在地球上换了节点后，等断开完成再自动连新节点。 */
    private boolean pendingConnectAfterDisconnect;
    /** 上一秒的累计流量与时间戳，用来算实时速率（地球连线动画用）。 */
    private long lastTrafficTotal;
    private long lastTrafficAt;
    /** 节点 id → 最近一次测得的延迟（毫秒，负数=超时）。 */
    private final Map<String, Integer> globePings = new ConcurrentHashMap<>();
    /** 本次连接实际使用的节点 gateway（Random 时由服务器选出）；断开后仍保留，直到下次连接。 */
    private String connectedGateway;
    /** 进入首页后是否已经自动测过一次延迟（只自动测一次，之后由 Ping 按钮触发）。 */
    private boolean globeAutoPinged;
    private boolean selectedPingRunning;
    LinearLayout cardCurrentNode;
    TextView tvCurrentName;
    TextView tvCurrentPing;
    /** 连接后的计时与流量；旧布局没有这个视图，为 null 时整段逻辑直接跳过。 */
    TextView tvConnStats;
    android.widget.ImageButton btnGift;
    private android.animation.ObjectAnimator giftShake;
    android.widget.ImageView ivCurrentFlag;

    private PingTask task;
    private static boolean allPerm = false;
    private static boolean isEmulator = false;
    private final WallMobvAds wallMobvAds = new WallMobvAds();
    private VpnProfile vpnProfile;
    private ServerVo pendingServer;
    private UserNodeStore.UserNode pendingUserNode;
    private HostVo pendingHost;

    private final CommonResponse.ResponseOkListener<String> ipAddressOk = new CommonResponse.ResponseOkListener<String>() {
        @Override
        public void onResponse(String str) {
            LogUtil.i("ipAddressOk-》" + str);
            try {
                if (!StringUtils.isEmpty(str)) {
                    IpAdress vo = GsonUtils.getInstance().fromJson(str, IpAdress.class);
                    if ("China".equals(vo.geoplugin_countryName) || "CN".equals(vo.geoplugin_countryCode)) {
                        onEvent(new IsChainEvent());
                    }
                }
            } catch (Exception e) {
                LogUtil.e("ipAddressOK", e);
            }
        }
    };

    private final CommonResponse.ResponseErrorListener ipAddressError = new CommonResponse.ResponseErrorListener() {
        @Override
        protected void onError() {
            super.onError();
        }
    };

    private final VpnCheckTask vpnCheck = new VpnCheckTask();

    /** 当前官方节点的候选链；用于在连接回调里判断"上一步是不是真换线"。 */
    @Nullable
    private com.openapi.data.vpn.ProxyFallbackChain proxyChain;

    /**
     * 连接超时的判定交给它：到点先看后台有没有发起新的尝试，有就顺延，
     * 没有才是真失败。之前这里只用一条固定 75 秒定时，独立于后台的候选链，
     * 于是会出现"界面显示失败、过一会儿又显示已连接"。
     */
    private final com.openapi.data.vpn.ConnectWatchdog connectWatchdog =
            new com.openapi.data.vpn.ConnectWatchdog(Constants.VPN_CONNECT_TIMEOUT);

    /** 用户发起连接：重新计时（不能沿用上一次的截止点）。 */
    private void armConnectWatchdog() {
        connectWatchdog.arm(android.os.SystemClock.elapsedRealtime(), connectAttemptCount());
        mHandler.removeCallbacks(vpnCheck);
        mHandler.postDelayed(vpnCheck, Constants.VPN_CONNECT_TIMEOUT);
    }

    /** 连上、报错、主动断开、页面销毁：停止判定。 */
    private void cancelConnectWatchdog() {
        connectWatchdog.cancel();
        mHandler.removeCallbacks(vpnCheck);
    }

    /**
     * 后台已经发起过几次连接尝试。序号还在涨说明还有新尝试在跑，
     * 界面就不能判失败。非仓库实现（测试桩）返回 0。
     */
    private int connectAttemptCount() {
        return repo instanceof com.openapi.data.vpn.CharonVpnSessionRepository
                ? ((com.openapi.data.vpn.CharonVpnSessionRepository) repo).connectAttemptCount()
                : 0;
    }

    private final CommonResponse.ResponseErrorListener serverListenerError = new CommonResponse.ResponseErrorListener() {
        @Override
        protected void onError() {
            super.onError();
            imgError();
            cancelConnectWatchdog();
        }
    };

    private final CommonResponse.ResponseOkListener<ServerVo> serverListener = new CommonResponse.ResponseOkListener<ServerVo>() {
        @Override
        public void onResponse(ServerVo serverVo) {
            if (serverVo.hostList == null) {
                return;
            }
            if (serverVo.hostList.size() == 1) {
                LogUtil.i("one host start ready");
                startVpn(serverVo, serverVo.hostList.get(0));
            } else {
                LogUtil.i("many host start task ping");
                for (HostVo vo : serverVo.hostList) {
                    LogUtil.i("run task " + vo.gateway);
                    task = new PingTask(serverVo);
                    task.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR, vo);
                }
            }
        }
    };

    private VpnSessionRepository repo;
    /** ProtonVPN 风格首页的状态；与旧版首页共用同一份连接状态。 */
    private final ProtonHomeState protonState = new ProtonHomeState();

    private static ProtonVpnUi toProtonUi(VpnSessionState state) {
        if (state.hasError()) {
            return ProtonVpnUi.Error;
        }
        if (state.isConnected()) {
            return ProtonVpnUi.Connected;
        }
        if (state.isConnecting()) {
            return ProtonVpnUi.Connecting;
        }
        return ProtonVpnUi.Idle;
    }

    @Override
    protected int getRootViewId() {
        if (isProtonHome()) {
            return R.layout.vpn_home_proton;
        }
        return isNewHome() ? R.layout.vpn_home_full : R.layout.vpn_rad_loading;
    }

    /** 节点选择：ProtonVPN 风格首页打开新列表页，否则保持原来的列表页。 */
    private void openServerList() {
        if (isProtonHome()) {
            com.openapi.myapp.ui.proton.ProtonServerListActivity.start(getActivity());
        } else {
            LocationPageViewFragment.startFragment(getActivity());
        }
    }

    /** ProtonVPN 风格首页开关（设置页切换，默认关）。 */
    private boolean isProtonHome() {
        return PreferenceUtils.getPrefBoolean(MyApplication.getInstance(), Constants.PROTON_HOME, false);
    }

    /** 新版深色首页开关（设置页可切回旧版）。 */
    private boolean isNewHome() {
        return PreferenceUtils.getPrefBoolean(MyApplication.getInstance(), Constants.NEW_HOME_LAYOUT, true);
    }

    public void onPoints(View v) {
//        if(getActivity() instanceof MainFragmentViewPage){
//            ((MainFragmentViewPage)getActivity()).showReward();
//        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        repo = AppContainer.vpnSession();
        EventBusUtil.getEventBus().register(this);
    }

    @Override
    protected void bindViews(View view) {
        super.bindViews(view);
        rlContentNative = view.findViewById(R.id.rl_content_native);
        rlContent = view.findViewById(R.id.rl_content);
        vpn = view.findViewById(R.id.vpn);
        vpnPulse = view.findViewById(R.id.vpn_pulse);
        tvVpnText = view.findViewById(R.id.tv_vpn_state_text);
        ibVpnStatus = view.findViewById(R.id.iv_vpn_state);
        tvEmText = view.findViewById(R.id.rl_content_em);
        tvNotChain = view.findViewById(R.id.tv_not_chain);
        vpnBut = view.findViewById(R.id.vpn_but);
        rlGift = view.findViewById(R.id.rl_gift);
        globeStub = view.findViewById(R.id.globe_stub);
        globe = view.findViewById(R.id.globe);
        cardCurrentNode = view.findViewById(R.id.card_current_node);
        tvCurrentName = view.findViewById(R.id.tv_current_name);
        tvCurrentPing = view.findViewById(R.id.tv_current_ping);
        tvConnStats = view.findViewById(R.id.tv_conn_stats);
        if (tvConnStats != null) {
            tvConnStats.setOnClickListener(v -> {
                com.openapi.myapp.data.UsageReport.feature(getContext(),
                        com.openapi.myapp.data.UsageReport.FEATURE_USAGE_PAGE);
                com.openapi.myapp.ui.usage.UsageActivity.start(requireContext());
            });
        }
        ivCurrentFlag = view.findViewById(R.id.iv_current_flag);
        btnGift = view.findViewById(R.id.btn_gift);
        if (btnGift != null) {
            btnGift.setOnClickListener(v -> showRewardAd());
        }
        view.findViewById(R.id.rl_points).setOnClickListener(this::onPoints);
        ibVpnStatus.setOnClickListener(this::onVpnClick);
    }

    @Override
    protected void setupViews(View view, Bundle savedInstanceState) {
        super.setupViews(view, savedInstanceState);
        indexService = new BaseService();
        indexService.setup(getActivity());
        if (DeviceInfoUtils.isEmulator(getActivity())) {
            ToastUtil.showShort(R.string.is_emulator);
            tvEmText.setVisibility(View.VISIBLE);
            isEmulator = true;
            EmuTask.start(getActivity());
        }
        wallMobvAds.load(getActivity(), rlGift);
        boolean newHome = PreferenceUtils.getPrefBoolean(getActivity(), Constants.NEW_HOME_LAYOUT, true);
        if (newHome) {
            view.setBackgroundColor(ContextCompat.getColor(getActivity(), R.color.pv_bg));
        }
        cardCurrentNode.setVisibility(newHome ? View.VISIBLE : View.GONE);
        cardCurrentNode.setOnClickListener(v -> openServerList());
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        repo.observeState().observe(getViewLifecycleOwner(), this::render);
        ComposeView proton = view.findViewById(R.id.proton_home);
        if (proton != null) {
            bindProtonHome(proton, protonState,
                    () -> onVpnClick(proton),
                    this::openServerList);
        }
    }

    /** 礼物图标：点击弹出激励视频，看完后由 AdmobRewardAds 上报积分。 */
    private void showRewardAd() {
        if (getActivity() != null) {
            com.openapi.myapp.ui.reward.RewardActivity.start(getActivity());
        }
    }

    /** 让礼物图标持续轻微晃动，吸引注意。 */
    private void startGiftShake() {
        if (btnGift == null) {
            return;
        }
        if (giftShake == null) {
            giftShake = android.animation.ObjectAnimator.ofFloat(btnGift, android.view.View.ROTATION,
                    0f, -14f, 14f, -10f, 10f, -4f, 0f);
            giftShake.setDuration(700);
            giftShake.setStartDelay(1500);
            giftShake.setRepeatCount(android.animation.ObjectAnimator.INFINITE);
            giftShake.setRepeatMode(android.animation.ObjectAnimator.RESTART);
        }
        if (!giftShake.isStarted()) {
            giftShake.start();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        startGiftShake();
        // 选路可能在别的页面改变，回到首页时刷新地球上的目标节点与节点列表。
        setupGlobe();
        updateGlobeConnection(repo.current());
        refreshCurrentNode();
        offerReconnectIfSplitChanged();
        // 观看券 / VIP 即将到期提醒，每天最多一次
        com.openapi.myapp.ui.reward.ExpiryReminder.check(getActivity(), indexService);
    }

    /**
     * 分应用代理名单在别的页面改过、且当前正在连接时，询问是否重连使其生效。
     * 没有连接时只清掉标记，下次连接自然会用新名单。
     */
    private void offerReconnectIfSplitChanged() {
        if (!com.openapi.data.local.SplitTunnelingPreferences.consumeReconnectPending(getContext())) {
            return;
        }
        VpnSessionState current = repo.current();
        if (!current.isConnected() && !current.isConnecting()) {
            return;
        }
        new android.app.AlertDialog.Builder(getActivity())
                .setTitle(R.string.split_reconnect_title)
                .setMessage(R.string.split_reconnect_message)
                .setPositiveButton(R.string.split_reconnect_now, (d, w) -> reconnectNow())
                .setNegativeButton(R.string.split_reconnect_later, null)
                .show();
    }

    /** 先断开，等状态回到空闲，再用同一个节点重新连接（VPN 权限已在首次连接时授予）。 */
    private void reconnectNow() {
        if (pendingHost == null || pendingServer == null) {
            ToastUtil.showShort(R.string.vpn_bg_click_later);
            return;
        }
        repo.disconnect();
        waitIdleThenConnect(0);
    }

    private void waitIdleThenConnect(int tries) {
        if (!isAdded()) {
            return;
        }
        if (repo.current().isIdle()) {
            connectWithBestProtocol();
            return;
        }
        if (tries >= 20) {
            // 约 6 秒仍未断开：放弃自动重连，让用户手动再点一次。
            ToastUtil.showShort(R.string.vpn_bg_click_later);
            return;
        }
        mHandler.postDelayed(() -> waitIdleThenConnect(tries + 1), 300);
    }


    /** 当前节点卡片：显示已选线路的名称与最近一次测得的延迟；未选择时提示点击选择。 */
    private void refreshCurrentNode() {
        refreshCurrentNodeTexts();
        // ProtonVPN 风格首页读取同一份文字，保证两套首页显示一致。
        protonState.setServerName(tvCurrentName.getText().toString());
        protonState.setPingText(tvCurrentPing.getText().toString());
        Integer flag = currentFlagRes();
        protonState.setFlagRes(flag);
        if (ivCurrentFlag != null) {
            if (flag == null) {
                ivCurrentFlag.setVisibility(View.GONE);
            } else {
                ivCurrentFlag.setImageResource(flag);
                ivCurrentFlag.setVisibility(View.VISIBLE);
            }
        }
    }

    /**
     * 没选节点，或者选的就是列表里的 "Random" 项（category=random），都按"随机"展示。
     * 只判断 null 不够：用户在列表里点过 Random 后存下的是一个真实对象
     * （gateway 是随机节点地址），卡片会去 ping 它并显示红色 Timeout。
     */
    private static boolean isRandomChoice(LocationVo chosen) {
        return chosen == null || "random".equalsIgnoreCase(chosen.category);
    }

    /** 当前选中节点的国旗：服务端 img 文件名去 BaseRes 映射表查找，找不到返回 null。 */
    private Integer currentFlagRes() {
        if (getActivity() == null) {
            return null;
        }
        LocationVo chosen = PreferenceUtils.getPrefObj(getActivity(), Constants.LOCATION_CHOOSE, LocationVo.class);
        if (isRandomChoice(chosen)) {
            return BaseRes.img.get("flag_all");   // 随机：与节点列表默认项的 ALL 图标一致
        }
        if (chosen.img == null) {
            return null;
        }
        String name = chosen.img.substring(chosen.img.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        return BaseRes.img.get(name);
    }

    private void refreshCurrentNodeTexts() {
        if (cardCurrentNode == null || cardCurrentNode.getVisibility() != View.VISIBLE || getActivity() == null) {
            return;
        }
        UserNodeStore.UserNode userNode = UserNodeStore.selected(getActivity());
        if (userNode != null) {
            tvCurrentName.setText(userNode.name);
            // 自建节点也有地址（server/port），一样能测：以前直接跳过，白留一个占位
            renderPing(resolvePing(userNode.id), userNode.id, userNode.server);
            return;
        }
        LocationVo chosen = PreferenceUtils.getPrefObj(getActivity(), Constants.LOCATION_CHOOSE, LocationVo.class);
        if (isRandomChoice(chosen)) {
            // 没选节点 = 随机（Random），和节点列表默认项一致；名字短，图标用 ALL
            tvCurrentName.setText(Constants.DEFULT_LOCATION_NAME);
            // 随机线路在服务端也是一条带 gateway 的记录（当前只有一台启用），
            // 测它等于测"这次实际会被分配到的线路"，所以同样显示延迟而不是占位。
            // 只有拿不到 gateway 时才退回占位。
            //
            // 注意 chosen 可能是 null：isRandomChoice(null) 也返回 true（从没选过节点）。
            // 这里曾经直接读 chosen.id，冷启动时必崩——所有 NPE 都是这么来的。
            // 从没选过节点时 chosen 为 null，但节点列表里就有一条 Random 记录，
            // 用它去测才能得到"这次实际会被分配到哪台"的延迟
            LocationVo random = chosen != null ? chosen : findRandomNode();
            if (random == null || !StringUtils.hasText(random.gateway)) {
                showPingPlaceholder();
                return;
            }
            String key = String.valueOf(random.id);
            renderPing(resolvePing(key), key, random.gateway);
            return;
        }
        tvCurrentName.setText(chosen.ename != null ? chosen.ename : chosen.name);
        String key = String.valueOf(chosen.id);
        Integer ms = resolvePing(key);
        if (ms == null && chosen.ping != null) {
            ms = chosen.ping;
        }
        renderPing(ms, key, chosen.gateway);
    }

    /**
     * 在所有已加载的节点里找 Random 那条（category=random 且带网关）。
     * <p>
     * 服务端的 Random 是一个真实存在的 location 行，hostId 指向会被随机选中那组服务器；
     * 当前 enabled 的只有一台，所以测它就是测真实延迟。列表还没加载完时返回 null。
     */
    @Nullable
    private LocationVo findRandomNode() {
        for (LocationVo vo : globeLocations) {
            if (vo == null || !StringUtils.hasText(vo.gateway)) {
                continue;
            }
            if ("random".equalsIgnoreCase(vo.category)) {
                return vo;
            }
        }
        return null;
    }

    /** 首页测速结果优先（{@code globePings}），没有则不猜。 */
    @Nullable
    private Integer resolvePing(@NonNull String key) {
        return globePings.get(key);
    }

    /**
     * 画出延迟胶囊：已有数值就直接显示，没有就显示"测试中"并触发一次测速。
     * <p>
     * 测速需要 target（网关地址或自建节点的 server）；传空表示这条线路确实没有可测的地址，
     * 退回占位文案，不触发无意义的请求。
     */
    private void renderPing(@Nullable Integer ms, @NonNull String key, @Nullable String target) {
        if (getActivity() == null) {
            return;
        }
        tvCurrentPing.setVisibility(View.VISIBLE);
        if (ms == null) {
            if (!StringUtils.hasText(target)) {
                showPingPlaceholder();
                return;
            }
            tvCurrentPing.setText(R.string.ping_testing);
            tvCurrentPing.setTextColor(ContextCompat.getColor(getActivity(), R.color.pv_text_secondary));
            pingTarget(key, target);
            return;
        }
        if (ms > 0) {
            tvCurrentPing.setText(ms + " ms");
            tvCurrentPing.setTextColor(ContextCompat.getColor(getActivity(), R.color.pv_green));
        } else {
            tvCurrentPing.setText(R.string.ping_timeout);
            tvCurrentPing.setTextColor(ContextCompat.getColor(getActivity(), R.color.pv_alert));
        }
    }

    /**
     * 没有可展示的延迟时，胶囊显示 "xxx ms" 而不是隐藏。
     * <p>
     * 隐藏会让卡片底部少一行，高度跳变；而且用户看不出"这里本来会有延迟"，
     * 只会觉得界面缺了一块。占位文案同时暗示"还没测/测不了"，比空白诚实。
     */
    private void showPingPlaceholder() {
        if (getActivity() == null) {
            return;
        }
        tvCurrentPing.setText(R.string.ping_unknown);
        tvCurrentPing.setTextColor(ContextCompat.getColor(getActivity(), R.color.pv_text_secondary));
        tvCurrentPing.setVisibility(View.VISIBLE);
    }

    /**
     * 测一条线路并把结果写进 {@code globePings}，然后刷新卡片。
     *
     * @param key    写结果的键：服务端节点用 id，自建节点用它的 UUID
     * @param target 网关 IP 或自建节点的 server（域名也可以，ping 命令自己会解析）
     */
    private void pingTarget(@NonNull String key, @NonNull String target) {
        if (!StringUtils.hasText(target) || selectedPingRunning) {
            return;
        }
        selectedPingRunning = true;
        new Thread(() -> {
            int ms = HttpUtils.pingVal(target);
            globePings.put(key, ms > 0 ? ms : -1);
            mHandler.post(() -> {
                selectedPingRunning = false;
                if (isAdded()) {
                    refreshCurrentNode();
                    pushGlobeNodes();
                }
            });
        }, "selected-ping").start();
    }

    /** 首页 3D 地球：按设置开关显示；用户位置用时区近似，节点取当前选中线路的类型。 */
    private void setupGlobe() {
        boolean enabled = PreferenceUtils.getPrefBoolean(getActivity(), Constants.GLOBE_VIEW, true);
        if (!enabled) {
            if (globe != null) {
                globe.setVisibility(View.GONE);
            }
            return;
        }
        if (globe == null) {
            if (globeStub == null) {
                return;
            }
            // 首页先绘制，下一帧再创建地球 WebView，避免拖慢启动
            globeStub.post(() -> {
                if (isAdded() && globe == null && globeStub != null) {
                    globe = (GlobeWebView) globeStub.inflate();
                    initGlobe();
                }
            });
            return;
        }
        initGlobe();
    }

    private void initGlobe() {
        globe.setVisibility(View.VISIBLE);
        // 监听必须在这里挂：bindViews 执行时地球还在 ViewStub 里（findViewById 返回 null），
        // 那时设置的监听器会被静默丢掉，表现为"点了没反应"。
        globe.setOnNodeClickListener(this::onGlobeNodeClick);
        globe.setOnNodeLongPressListener(id -> {
            try {
                com.openapi.myapp.ui.proton.ProtonServerListActivity.start(
                        getActivity(), Integer.parseInt(id));
            } catch (NumberFormatException ignored) {
                // 节点 id 不是数字：忽略
            }
        });
        double[] user = GeoCatalog.approximateUser();
        if (user != null) {
            globe.setUser(user[0], user[1], getString(R.string.globe_my_location));
        }
        // 网络体检检测过的出口位置：有才标记，没有就不画
        if (com.openapi.myapp.ui.check.ExitIpStore.hasExit(getActivity())) {
            globe.setExit(com.openapi.myapp.ui.check.ExitIpStore.getExitLat(getActivity()),
                    com.openapi.myapp.ui.check.ExitIpStore.getExitLng(getActivity()),
                    com.openapi.myapp.ui.check.ExitIpStore.getExitLabel(getActivity()));
        }
        loadGlobeNodes();
    }

    /** 节点与列表页同源：VIP 线路接口返回全部分类，展开后即所有节点。 */
    private void loadGlobeNodes() {
        final String url = Constants.getUrl(Constants.API_LOCATION_VIP_URL);
        new Thread(() -> {
            try {
                InfoListVo<VipLocationVo> data = indexService.getInfoListData(url, VipLocationVo.class, GLOBE_TAG);
                List<LocationVo> all = new ArrayList<>();
                if (data.voList != null) {
                    for (VipLocationVo group : data.voList) {
                        if (group.list != null) {
                            all.addAll(group.list);
                        }
                    }
                }
                mHandler.post(() -> {
                    if (isAdded()) {
                        globeLocations = all;
                        pushGlobeNodes();
                        // 进入首页自动测一次延迟，地球上的节点一开始就有延迟标签和颜色
                        if (!globeAutoPinged) {
                            globeAutoPinged = true;
                            pingGlobeNodes();
                        }
                    }
                });
            } catch (Exception e) {
                LogUtil.e("3D 地球节点加载失败: " + e.getMessage());
            }
        }, "globe-nodes").start();
    }

    private static boolean isAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 0x7E) {
                return false;
            }
        }
        return true;
    }

    /** 把节点推给地球：有坐标的才能画；测过速的带上延迟用于分级上色；选中的节点单独放大波纹。 */
    /**
     * 节点经纬度：先用服务端下发的 lat/lng，缺失时才按城市名查本地表。
     * <p>
     * 本地表是子串匹配，新城市没加进去节点就会在地球上消失，所以服务端有值就以服务端为准。
     * 服务端也可能只回了半个（经纬度必须成对，只有一个就当没有）。
     */
    @Nullable
    private double[] coordsOf(@NonNull LocationVo vo) {
        if (vo.lat != null && vo.lng != null) {
            double lat = vo.lat;
            double lng = vo.lng;
            // 越界值直接丢掉：画到球外会出现一个肉眼很怪的点，不如退回城市表
            if (lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180
                    && !(lat == 0 && lng == 0)) {
                return new double[]{lat, lng};
            }
            LogUtil.i("3D 地球：服务端坐标越界 id=" + vo.id + " lat=" + lat + " lng=" + lng);
        }
        double[] fallback = GeoCatalog.lookup(vo.cityName, vo.ename, vo.name);
        // 记录兜底次数：服务端回填覆盖率上来后这个数字应该趋近于 0，
        // 一直是满值就说明 location_v2 的 lat/lng 没下发（列没加、SQL 没跑，或接口没重启）
        if (fallback != null) {
            fallbackCount++;
        } else {
            LogUtil.i("3D 地球：无坐标的节点 id=" + vo.id + " " + vo.ename + " / "
                    + vo.name + " / " + vo.cityName);
        }
        return fallback;
    }

    private void pushGlobeNodes() {
        if (globe == null || getActivity() == null) {
            return;
        }
        List<GlobeWebView.GeoNode> nodes = new ArrayList<>();
        for (LocationVo vo : globeLocations) {
            // 服务端坐标优先：客户端那张城市表只是兜底，匹配不上就会让节点在地球上消失
            double[] ll = coordsOf(vo);
            if (ll != null) {
                String id = String.valueOf(vo.id);
                // 地球标签只能显示 ASCII：中文节点名改用英文名（ename）
                // 显示 "城市, 国家"（英文）；识别不了时退回 ASCII 名或编号
                String display = GeoCatalog.displayName(vo.cityName, vo.ename, vo.name);
                String label = display != null ? display
                        : (vo.name != null && isAscii(vo.name) ? vo.name : "Node " + vo.id);
                nodes.add(new GlobeWebView.GeoNode(id, label, ll[0], ll[1], globePings.get(id)));
            }
        }
        int selected = LocationUtil.getSelectLocationId(getActivity());
        globe.setNodes(nodes, selected > 0 ? String.valueOf(selected) : null);
        // 只报一次汇总：coordsOf 在每个节点上只调用一次（上面那个循环），
        // 之前为了打印明细又跑了一遍，导致兜底计数翻倍、服务端坐标数算成负数。
        LogUtil.i("3D 地球：节点 " + globeLocations.size() + " 个，有坐标 " + nodes.size()
                + " 个，服务端坐标 " + (nodes.size() - fallbackCount)
                + " 个，城市表兜底 " + fallbackCount + " 个");
        fallbackCount = 0;
    }

    /** 对所有节点并行测延迟（与列表页 Ping 按钮共用同一个 PingEvent），结束后重新上色。 */
    private void pingGlobeNodes() {
        final List<LocationVo> locs = new ArrayList<>(globeLocations);
        new Thread(() -> {
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Callable<Void>> tasks = new ArrayList<>();
                for (LocationVo vo : locs) {
                    if (StringUtils.hasText(vo.gateway)) {
                        tasks.add(() -> {
                            // pingVal 超时/异常时返回 0，这里统一记为 -1（超时），否则会被当成最快的节点
                            int ms = HttpUtils.pingVal(vo.gateway);
                            globePings.put(String.valueOf(vo.id), ms > 0 ? ms : -1);
                            return null;
                        });
                    }
                }
                pool.invokeAll(tasks);
            } catch (Exception e) {
                LogUtil.e("3D 地球测速失败: " + e.getMessage());
            } finally {
                pool.shutdown();
            }
            mHandler.post(() -> {
                if (isAdded()) {
                    pushGlobeNodes();
                    // 测速结果变了，最佳线路对应的节点也可能变了，连接状态要重新画
                    updateGlobeConnection(repo.current());
                    refreshCurrentNode();
                    showPingSummary(locs);
                    // 通知 Ping 按钮恢复可点
                    EventBusUtil.getEventBus().post(
                            new com.openapi.myapp.data.config.PingFinishedEvent());
                }
            });
        }, "globe-ping").start();
    }

    /** 测速结束的提示：可用 / 超时 / 地球上能标出的节点数，方便判断覆盖范围。 */
    private void showPingSummary(List<LocationVo> locs) {
        int ok = 0;
        int timeout = 0;
        for (LocationVo vo : locs) {
            Integer ms = globePings.get(String.valueOf(vo.id));
            if (ms == null) {
                continue;
            }
            if (ms > 0) {
                ok++;
            } else {
                timeout++;
            }
        }
        // 之前算完就丢掉了：用户点完 Ping 完全看不到结果，只能自己盯地球上的数字
        if (!locs.isEmpty()) {
            String msg = getString(R.string.ping_summary, ok, timeout, locs.size());
            ToastUtil.showShort(msg);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(PingEvent event) {
        if (globe == null || globe.getVisibility() != View.VISIBLE) {
            return;
        }
        if (globeLocations.isEmpty()) {
            loadGlobeNodes();
            return;
        }
        pingGlobeNodes();
    }

    /** 当前选中节点在地球上的 id；"最佳线路"(id<=0) 返回 null。 */
    private String globeTargetId() {
        // 实际连接的节点优先：连接时记下的 gateway 能对应到地球上的节点。
        // 注意同一个服务器上有多个节点（IKEv2/WireGuard/VLESS…），gateway 完全相同，
        // 只按 gateway 匹配会命中列表里第一个，线就画到别的节点上（看起来像"线不显示"）。
        // 所以先在 gateway 相同的节点里找当前选中的那条线路。
        if (connectedGateway != null) {
            int selected = LocationUtil.getSelectLocationId(getActivity());
            if (selected > 0) {
                for (LocationVo vo : globeLocations) {
                    if (vo.id == selected && connectedGateway.equals(vo.gateway)) {
                        return String.valueOf(vo.id);
                    }
                }
            }
            for (LocationVo vo : globeLocations) {
                if (connectedGateway.equals(vo.gateway)) {
                    return String.valueOf(vo.id);
                }
            }
        }
        int selected = LocationUtil.getSelectLocationId(getActivity());
        if (selected > 0) {
            return String.valueOf(selected);
        }
        // 最佳线路（Random）：连接时取的就是测速最快的节点，状态画在它上面
        String best = null;
        int bestMs = Integer.MAX_VALUE;
        for (LocationVo vo : globeLocations) {
            Integer ms = globePings.get(String.valueOf(vo.id));
            if (ms != null && ms > 0 && ms < bestMs) {
                bestMs = ms;
                best = String.valueOf(vo.id);
            }
        }
        return best;
    }

    /**
     * 地球上的连接线颜色：已连接绿、连接中黄、失败红（带 ✗）、未连接不画线。
     * 目标节点取当前选中的线路；"最佳线路"(id<=0) 无法对应到具体节点，不画线。
     */
    private void updateGlobeConnection(VpnSessionState state) {
        if (globe == null || state == null || globe.getVisibility() != View.VISIBLE || getActivity() == null) {
            return;
        }
        String target = globeTargetId();
        if (state.hasError()) {
            globe.setConnection("failed", target);
        } else if (state.isConnected()) {
            globe.setConnection("connected", target);
        } else if (state.isConnecting()) {
            globe.setConnection("connecting", target);
        } else {
            globe.setConnection("idle", null);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(IsChainEvent event) {
        if (UserLoginUtil.isVIP()) {
            return;
        }
        if (PreferenceUtils.getPrefBoolean(MyApplication.getInstance(), Constants.IS_CHAIN, false)) {
            ToastUtil.showLong(R.string.support_Chinese);
        } else {
            String ip = PreferenceUtils.getPrefString(MyApplication.getInstance(), Constants.USER_IP,
                    IpUtil.getInNetIp(getContext()));
            LogUtil.i("ip=" + ip);
            indexService.getStringData(Constants.IP_ADDRESS + ip, ipAddressOk, ipAddressError, IPADRESS_TAG);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(BannerAdsNext next) {
        // 广告轮换预留：当前实现由 AdsManager 内部调度，这里无需处理。
    }

    public void showBanner() {
        AdsManager.getInstans().showBannerAds(getActivity(), rlContent, AdsContext.Categrey.CATEGREY_VPN, AdsContext.AdsFrom.ADMOB);
        FragmentManager fm = getChildFragmentManager();
        Fragment fragment = fm.findFragmentById(R.id.rl_content_native);
        if (fragment == null) {
            Fragment header = NativeHeaderFragment.getNewInstans(AdsContext.Categrey.CATEGREY_VPN);
            if (header == null) {
                rlContentNative.setVisibility(View.GONE);
            } else {
                fm.beginTransaction().replace(R.id.rl_content_native, header).commitAllowingStateLoss();
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mHandler.removeCallbacks(connStatsTick);
        if (giftShake != null) {
            giftShake.cancel();
        }

        indexService.cancelRequest(INDEX_TAG);
        if (task != null && !task.isCancelled()) {
            task.cancel(true);
        }
        cancelConnectWatchdog();
    }

    @Override
    public void onDestroy() {
        // 与 onCreate 中的 register 配对；放在 onDestroy 而非 onDestroyView，
        // 避免视图重建后收不到事件。
        EventBusUtil.getEventBus().unregister(this);
        super.onDestroy();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(com.openapi.data.vpn.VpnToggleRequestEvent event) {
        // 通知栏按钮请求连接：与界面按钮走同一个入口
        onVpnClick(null);
    }

    public void onVpnClick(View v) {
        // 通知权限：没有就先请求（或引导去设置），授权后再点连接。
        // 不做这一步的话 VPN 通知不显示，用户看不到连接状态，也没法从通知栏断开。
        if (getActivity() != null
                && com.openapi.common.util.NotificationPermissionHelper.requestIfNeeded(getActivity())) {
            return;
        }
        if (!allPerm) {
            if (!PermissionHelper.checkPermissions(getActivity()) && !UserLoginUtil.isVIP()) {
                PermissionHelper.showPermit(getActivity());
                return;
            }
            allPerm = true;
        }
        if (isEmulator && !UserLoginUtil.isVIP()) {
            ToastUtil.showShort(R.string.is_emulator);
            return;
        } else {
            tvEmText.setVisibility(View.GONE);
        }
        VpnSessionState current = repo.current();
        if (!current.isConnected()) {
            if (PreferenceUtils.getPrefBoolean(MyApplication.getInstance(), Constants.CHECK_CHAIN, true)) {
                if (PreferenceUtils.getPrefBoolean(MyApplication.getInstance(), Constants.IS_CHAIN, false)
                        && !UserLoginUtil.isVIP()) {
                    ToastUtil.showLong(R.string.support_Chinese);
                    return;
                }
            }
        }
        toggleVpn();
    }

    /** onVpnClick(View) 需要一个 View 参数，但这里没有点击来源，统一走一个空参包装。 */
    private void onVpnClickOrNoop() {
        if (!isAdded()) {
            return;
        }
        onVpnClick(null);
    }

    private void toggleVpn() {
        VpnSessionState current = repo.current();
        LogUtil.i("toggleVpn " + current.getState());
        if (!current.isBound()) {
            // 仓库会自动重连；这里只把界面恢复到"未连接"。
            imgNormal();
            ToastUtil.showShort(R.string.vpn_bg_click_later);
            return;
        }
        if (current.isConnected() || current.isConnecting()) {
            // 连接中再点一下即取消，避免卡在“连接中”无法退出。
            repo.disconnect();
            return;
        }
        if (!current.isIdle()) {
            ToastUtil.showShort(R.string.vpn_bg_click_later);
            return;
        }
        armConnectWatchdog();
        // 点击后只显示"准备中"，不播放雷达、不画地球上的"连接中"：
        // 那些必须等 VPN 服务真正开始连接（render 收到 CONNECTING）才出现，否则和状态栏不一致。
        tvVpnText.setText(R.string.vpn_preparing);
        // 用户自己添加的节点：不需要服务器节点列表，直接用本地 outbound 连接
        UserNodeStore.UserNode userNode = UserNodeStore.selected(getActivity());
        if (userNode != null) {
            pendingUserNode = userNode;
            prepareVpnService();
            return;
        }
        int id = LocationUtil.getSelectLocationId(getActivity());
        indexService.getData(String.format(Constants.getUrl(Constants.API_SERVERLIST_URL), id),
                serverListener, serverListenerError, INDEX_TAG, ServerVo.class);
    }

    /**
     * 地球节点被点击：选中该节点并连接。
     * <p>
     * 与列表页选节点走同一套持久化（LOCATION_CHOOSE + LocationChooseEvent），否则首页卡片
     * 和列表页会显示不同的节点。已连接时先记下"要切过去"，等断开完再连——直接改选择会让
     * 正在跑的隧道用上旧的配置，界面与状态栏对不上。
     */
    private void onGlobeNodeClick(@NonNull String nodeId) {
        if (getActivity() == null) {
            return;
        }
        final int id;
        try {
            id = Integer.parseInt(nodeId);
        } catch (NumberFormatException e) {
            return;
        }
        LocationVo target = null;
        for (LocationVo vo : globeLocations) {
            if (vo.id == id) {
                target = vo;
                break;
            }
        }
        if (target == null) {
            return;
        }
        // 点的是当前已连着的节点：当作"断开"，和首页大按钮一致，不重新连一次
        VpnSessionState current = repo.current();
        int selectedId = LocationUtil.getSelectLocationId(getActivity());
        if (selectedId == id && (current.isConnected() || current.isConnecting())) {
            toggleVpn();
            return;
        }

        UserNodeStore.select(getActivity(), null);
        PreferenceUtils.setPrefBoolean(getActivity(), Constants.LOCATION_FLAG, true);
        LocationUtil.setLocation(getActivity(), target);
        EventBusUtil.getEventBus().postSticky(
                new com.openapi.myapp.data.config.LocationChooseEvent());
        refreshCurrentNode();
        pushGlobeNodes();

        if (current.isConnected() || current.isConnecting()) {
            // 连接中/已连接：先断开，等状态回到 idle 再连新节点（见 render 的 DISABLED 分支）
            pendingConnectAfterDisconnect = true;
            repo.disconnect();
            ToastUtil.showShort(R.string.globe_switching_node);
        } else if (current.isIdle()) {
            onVpnClick(null);
        }
    }

    /** 状态渲染的唯一入口；由 LiveData 在主线程回调。 */
    // ------------------------------------------------------------ 连接后的计时与流量

    private final Runnable connStatsTick = new Runnable() {
        @Override
        public void run() {
            if (tvConnStats == null || tvConnStats.getVisibility() != View.VISIBLE) {
                return;
            }
            refreshConnStats();
            mHandler.postDelayed(this, 1000L);
        }
    };

    /** 已连接才显示这一行，并每秒刷新；断开/出错立即隐藏并停掉定时器。 */
    private void updateConnStats(boolean connected) {
        if (tvConnStats == null) {
            return;
        }
        mHandler.removeCallbacks(connStatsTick);
        if (!connected) {
            tvConnStats.setVisibility(View.GONE);
            // 断开后清零：否则下次连接的第一秒会用"上次累计"当基准，算出荒谬的速率
            lastTrafficTotal = 0;
            lastTrafficAt = 0;
            if (globe != null) {
                globe.setTraffic(0);
            }
            return;
        }
        tvConnStats.setVisibility(View.VISIBLE);
        refreshConnStats();
        mHandler.postDelayed(connStatsTick, 1000L);
    }

    private void refreshConnStats() {
        com.openapi.myapp.data.SessionRecorder recorder = com.openapi.myapp.data.SessionRecorder.get();
        if (recorder == null || tvConnStats == null) {
            return;
        }
        long startAt = recorder.currentStartAt();
        if (startAt <= 0) {
            // SessionRecorder 与本 Fragment 同时收到"已连接"，顺序不固定；先占位，下一秒会补上
            tvConnStats.setText("");
            return;
        }
        long[] t = recorder.currentTraffic();
        tvConnStats.setText(getString(R.string.conn_stats,
                com.openapi.myapp.data.UsageStats.formatDuration(System.currentTimeMillis() - startAt),
                com.openapi.myapp.data.UsageStats.formatBytes(t[0]),
                com.openapi.myapp.data.UsageStats.formatBytes(t[1])));

        // 地球上的连线跟着真实吞吐跑：每秒的增量就是这一秒的速率
        long total = t[0] + t[1];
        long now = System.currentTimeMillis();
        if (lastTrafficAt > 0 && now > lastTrafficAt) {
            long bps = (total - lastTrafficTotal) * 1000L / (now - lastTrafficAt);
            if (globe != null) {
                globe.setTraffic(bps);
            }
        }
        lastTrafficTotal = total;
        lastTrafficAt = now;
    }

    private void render(VpnSessionState state) {
        if (state == null) {
            return;
        }
        updateGlobeConnection(state);
        protonState.setVpnState(toProtonUi(state));
        updateConnStats(state != null && state.isConnected() && !state.hasError());
        if (state.hasError()) {
            cancelConnectWatchdog();
            imgError();
            showErrorToast(state.getErrorState(), state.getImcState());
            return;
        }
        switch (state.getState()) {
            case CONNECTED:
                cancelConnectWatchdog();
                imgConn();
                // 记入"最近连接"。选"最佳线路"时 id<=0，recordConnected 会忽略
                if (getActivity() != null) {
                    int nodeId = LocationUtil.getSelectLocationId(getActivity());
                    com.openapi.myapp.data.NodeShortcuts.recordConnected(getActivity(), nodeId);
                    // 换过节点的人才算"用了节点切换"：收藏和最近连接这两块改造只对这类用户有意义
                    android.content.SharedPreferences sp = getActivity()
                            .getSharedPreferences("node_shortcuts", android.content.Context.MODE_PRIVATE);
                    if (nodeId > 0 && sp.getInt("lastConnected", 0) != nodeId) {
                        if (sp.getInt("lastConnected", 0) != 0) {
                            com.openapi.myapp.data.UsageReport.feature(getActivity(),
                                    com.openapi.myapp.data.UsageReport.FEATURE_NODE_SWITCH);
                        }
                        sp.edit().putInt("lastConnected", nodeId).apply();
                    }
                }
                break;
            case CONNECTING:
                // 仓库层已经在做指数退避重连，这里只负责动画，不再重排看门狗——
                // 否则总超时会被每次 CONNECTING 回调不断往后推，变成"永远不超时"。
                imgAnim();
                break;
            case DISCONNECTING:
                cancelConnectWatchdog();
                break;
            case DISABLED:
                cancelConnectWatchdog();
                imgNormal();
                // 在地球上换了节点、正在等断开完成：现在可以连新节点了
                if (pendingConnectAfterDisconnect) {
                    pendingConnectAfterDisconnect = false;
                    mHandler.postDelayed(this::onVpnClickOrNoop, 300);
                }
                break;
            default:
                cancelConnectWatchdog();
                imgError();
                break;
        }
    }

    private void showErrorToast(org.strongswan.android.logic.VpnStateService.ErrorState errorState, ImcState imcState) {
        switch (errorState) {
            case AUTH_FAILED:
                if (imcState == ImcState.BLOCK) {
                    ToastUtil.showShort(R.string.error_assessment_failed);
                } else if (UserLoginUtil.getUserCache() == null) {
                    ToastUtil.showShort(R.string.error_auth_failed2);
                } else {
                    ToastUtil.showShort(R.string.error_auth_failed);
                }
                break;
            case PEER_AUTH_FAILED:
                ToastUtil.showShort(R.string.error_peer_auth_failed);
                break;
            case LOOKUP_FAILED:
                ToastUtil.showShort(R.string.error_lookup_failed);
                break;
            case UNREACHABLE:
                ToastUtil.showShort(R.string.error_unreachable);
                break;
            default:
                ToastUtil.showShort(R.string.error_generic);
                break;
        }
    }

    /**
     * Prepare the VpnService. If this succeeds the current VPN profile is
     * started.
     */
    protected void prepareVpnService() {
        Intent intent;
        try {
            intent = VpnService.prepare(getActivity());
        } catch (IllegalStateException ex) {
            /* this happens if the always-on VPN feature (Android 4.2+) is activated */
            VpnNotSupportedError.showWithMessage(getActivity(), R.string.vpn_not_supported_during_lockdown);
            return;
        }
        if (intent != null) {
            try {
                startActivityForResult(intent, PREPARE_VPN_SERVICE);
            } catch (ActivityNotFoundException ex) {
                VpnNotSupportedError.showWithMessage(getActivity(), R.string.vpn_not_supported);
            }
        } else {
            onActivityResult(PREPARE_VPN_SERVICE, Activity.RESULT_OK, null);
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == PREPARE_VPN_SERVICE) {
            if (resultCode == Activity.RESULT_OK) {
                connectWithBestProtocol();
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    private void imgAnim() {
        if (isNewHome()) {
            // 新版首页不再使用雷达/波纹动画：按钮变黄色、文字显示连接中，并做透明度呼吸效果。
            // 连接中：按钮透明，原来的雷达扫描从按钮后面透出来。
            vpnBut.setVisibility(View.VISIBLE);
            ibVpnStatus.setBackgroundResource(R.drawable.pv_connect_connecting);
            tvVpnText.setText(R.string.vpn_bg_connecting_short);
            vpn.setVisibility(View.VISIBLE);
            vpn.start();
            return;
        }
        // 按设置选动画样式：默认原雷达扫描，打开"波纹动画"开关后用开源库 Pulsator4Droid（PulsatorLayout）。
        // 每次都重新读偏好，用户在设置页切换后回到首页无需重启就生效。
        boolean pulse = PreferenceUtils.getPrefBoolean(getContext(), Constants.PULSE_STYLE, true);
        if (pulse) {
            vpn.setVisibility(View.GONE);
            vpnPulse.setVisibility(View.VISIBLE);
            vpnPulse.start();
        } else {
            vpnPulse.stop();
            vpnPulse.setVisibility(View.GONE);
            vpn.setVisibility(View.VISIBLE);
            vpn.start();
        }
        vpnBut.setVisibility(View.GONE);
    }

    private void imgError() {
        stopAnim();
        ibVpnStatus.setBackgroundResource(isNewHome() ? R.drawable.pv_connect_error : R.drawable.vpn_ic_error);
        tvVpnText.setText(R.string.vpn_bg_error);
    }

    private void imgConn() {
        stopAnim();
        ibVpnStatus.setBackgroundResource(isNewHome() ? R.drawable.pv_connect_connected : R.drawable.vpn_ic_conn);
        tvVpnText.setText(R.string.vpn_bg_conned);
    }

    private void imgNormal() {
        stopAnim();
        ibVpnStatus.setBackgroundResource(isNewHome() ? R.drawable.pv_connect_button : R.drawable.vpn_state_bg);
        tvVpnText.setText(R.string.vpn_bg_click);
    }

    private void stopAnim() {
        vpnBut.setVisibility(View.VISIBLE);
        vpn.setVisibility(View.GONE);
        vpnPulse.stop();
        vpnPulse.setVisibility(View.GONE);
    }

    public void startVpn(ServerVo server, HostVo vo) {
        // 记下实际要连接的节点地址：地球上的连接状态据此找到节点（Random 时也能对上）
        connectedGateway = vo != null ? vo.gateway : null;
        connectingStarted.set(true);
        vpnProfile = DataBuilder.builderVpnProfile(server.expire, server.name, server.pwd, vo);
        pendingServer = server;
        pendingHost = vo;
        prepareVpnService();
    }

    /** 用户节点：outbound 已是完整的 Xray 配置，走 Xray 通道。 */
    private void connectUserNode(UserNodeStore.UserNode node) {
        // outboundJson 为空说明链接解析失败过（旧版本存下的节点、或服务端返回的链接不合法）。
        // 这时绝不能继续：引擎看到空 outbound 会回退到"服务端 Reality"分支，
        // 用这个节点的地址 + 空 UUID 去握手，必然失败，还会让用户以为节点本身坏了。
        if (node.outboundJson == null || node.outboundJson.trim().isEmpty()) {
            LogUtil.e("节点配置缺失，无法连接: " + node.name);
            ToastUtil.showShort(R.string.user_node_config_invalid);
            return;
        }
        CharonVpnSessionRepository repo = (CharonVpnSessionRepository) this.repo;
        TunnelRequest request = new TunnelRequest.Builder()
                .server(node.server)
                .port(node.port)
                .splitTunneling(com.openapi.data.local.SplitTunnelingPreferences.getPolicy(getContext()))
                .xrayOutboundJson(node.outboundJson)
                .build();
        LogUtil.i("connectUserNode: " + node.protocol + " " + node.server + ":" + node.port);
        repo.connect(TunnelProtocol.VLESS_REALITY, request);
    }

    /**
     * 官方节点的代理链接：按优先级依次尝试，连不上就换下一个（见 ProxyFallbackChain）。
     * 地址和端口取自各自的链接。
     */
    private void connectProxyCandidates(java.util.List<com.openapi.data.remote.ProxyLinkSelector.Candidate> candidates,
                                        SplitTunnelingPolicy splitPolicy, HostVo host) {
        CharonVpnSessionRepository repo = (CharonVpnSessionRepository) this.repo;
        // 提示文案要问链"上一步是不是真换线"，而链在构造时就要拿到回调，
        // 所以链存到字段里，lambda 通过字段读（connectNext 之前已赋值）。
        proxyChain = new com.openapi.data.vpn.ProxyFallbackChain(candidates,
                candidate -> {
                    String server = candidate.result.server();
                    // 网络体检拿这个地址和出口 IP 对比，必须是真正连接的地址，不是节点的 gateway。
                    com.openapi.myapp.ui.check.ExitIpStore.rememberNode(getContext(), server);
                    TunnelRequest request = new TunnelRequest.Builder()
                            .server(server)
                            .port(candidate.result.port())
                            .mtu(host.mtu)
                            .dnsServer(host.dns)
                            .splitTunneling(splitPolicy)
                            .xrayOutboundJson(candidate.result.outbound.toString())
                            .build();
                    LogUtil.i("connectProxyCandidates: 尝试 " + candidate.protocol + " " + server
                            + ":" + candidate.result.port());
                    if (getContext() != null) {
                        // 只有真的换了一条线路才提示"更优线路"；对同一线路的重试不重复弹。
                        android.widget.Toast.makeText(getContext(),
                                getString(proxyChain != null && proxyChain.lastStepWasSwitch()
                                        ? R.string.proxy_switching : R.string.proxy_trying),
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                    repo.connect(TunnelProtocol.VLESS_REALITY, request);
                });
        repo.setProxyFallback(proxyChain);
        proxyChain.connectNext();
    }

    /**
     * 权限拿到后真正发起连接。
     * <p>
     * 节点声明的 protocols 决定它到底能走哪些协议——这不是"喜好"，是硬约束：
     * 一个只声明 vless-reality 的节点，物理上就没有 IKEv2 服务在监听，无论用户
     * 协议偏好是什么都不能往它身上发 IKEv2 包（会一直重传直到超时）。
     * 所以这里先判定节点"能走哪些协议"，再结合用户偏好决定实际用哪个，
     * 而不是反过来先看偏好、偏好不对就无脑走经典 IKEv2 路径。
     */
    private void connectWithBestProtocol() {
        if (pendingUserNode != null) {
            UserNodeStore.UserNode node = pendingUserNode;
            pendingUserNode = null;
            connectUserNode(node);
            return;
        }
        ServerVo server = pendingServer;
        HostVo host = pendingHost;
        if (server == null || host == null) {
            return;
        }
        CharonVpnSessionRepository repo = (CharonVpnSessionRepository) this.repo;
        // 网络体检需要知道本次连接的节点地址，用来和出口 IP 对比
        com.openapi.myapp.ui.check.ExitIpStore.rememberNode(getContext(), host.gateway);
        TunnelProtocol preferred = ProtocolPreferences.getPreferred(getContext());
        SplitTunnelingPolicy splitPolicy =
                com.openapi.data.local.SplitTunnelingPreferences.getPolicy(getContext());

        boolean vlessReady = host.isVlessRealityReady();
        // 未声明 protocols 时 HostVo.supports() 按旧行为只认 IKEv2；
        // 一旦节点显式声明了 protocols（哪怕只写 vless-reality），这里才会是 false。
        boolean ikev2Supported = host.supports(com.openapi.domain.model.TunnelProtocol.IKEV2.getId());

        if (vlessReady) {
            TunnelRequest vlessRequest = new TunnelRequest.Builder()
                    .server(host.gateway)
                    .port(host.port)
                    .username(server.name)
                    .password(server.pwd)
                    .mtu(host.mtu)
                    .dnsServer(host.dns)
                    .splitTunneling(splitPolicy)
                    .vlessUuid(host.vlessUuid)
                    .vlessFlow(host.vlessFlow)
                    .realityServerName(host.realityServerName)
                    .realityPublicKey(host.realityPublicKey)
                    .realityShortId(host.realityShortId)
                    .realityFingerprint(host.realityFingerprint)
                    .build();

            // 用户显式选了 VLESS，或者这个节点压根不支持 IKEv2（没有退路可言）：
            // 两种情况都应该直接连 VLESS，不能把决定权交给"经典协议"那条分支。
            if (!ikev2Supported) {
                LogUtil.i("connectWithBestProtocol: 使用后端下发的 VLESS+Reality 节点 "
                        + host.gateway + ":" + host.port);
                repo.connect(TunnelProtocol.VLESS_REALITY, vlessRequest);
                return;
            }
        }

        if (!ikev2Supported) {
            // 节点不支持 IKEv2，原生 VLESS 也没配全：看后端是否下发了其他代理协议的分享链接
            // （trojan / vmess / shadowsocks / hysteria2），有就按优先级取第一个连接。
            // 注意：只取第一个，连接失败不会自动换下一个协议。
            java.util.List<com.openapi.data.remote.ProxyLinkSelector.Candidate> proxies =
                    com.openapi.data.remote.ProxyLinkSelector.candidates(host.protocols, host.proxyLinks);
            if (!proxies.isEmpty()) {
                connectProxyCandidates(proxies, splitPolicy, host);
                return;
            }
            // 走到这里说明：没有任何协议可用，绝不能像以前那样默默尝试 IKEv2——
            // 会表现成"连接中"卡住，用户完全看不出原因。这里从未建立过连接，
            // 调用 disconnect() 语义不对，直接提示用户比假装能连、或静默挂起更负责。
            LogUtil.e("connectWithBestProtocol: 节点 " + host.gateway
                    + " 不支持 IKEv2，VLESS 参数不全，也没有可用的代理链接");
            ToastUtil.showShort(R.string.error_unreachable);
            return;
        }

        TunnelRequest request = new TunnelRequest.Builder()
                .server(host.gateway)
                .port(host.port)
                .wireGuardPort(host.wireGuardPort)
                .username(server.name)
                .password(server.pwd)
                .certificate(host.cert)
                .mtu(host.mtu)
                .dnsServer(host.dns)
                .peerPublicKey(host.peerPublicKey)
                .clientAddress(host.clientAddress)
                .splitTunneling(splitPolicy)
                .build();

        // WireGuard 需要服务端公钥；客户端自己的隧道地址在注册时由服务端分配，不看节点上的 clientAddress。
        boolean wgReady = host.peerPublicKey != null && !host.peerPublicKey.trim().isEmpty();
        if (preferred == TunnelProtocol.WIREGUARD && !wgReady) {
            preferred = TunnelProtocol.IKEV2;
        }
        TunnelProtocol chosen = wgReady ? repo.connectAuto(request, preferred) : null;
        if (chosen == null) {
            // 没有任何协议可用，或 WireGuard 参数不全：退回既有的 IKEv2 路径。
            // 此处能安全这样做是因为上面已经确认 ikev2Supported == true。
            LogUtil.i("connectWithBestProtocol: 回退 IKEv2");
            repo.connect(vpnProfile);
        } else {
            LogUtil.i("connectWithBestProtocol: 采用 " + chosen);
        }
    }

    public static class VpnNotSupportedError extends DialogFragment {
        static final String ERROR_MESSAGE_ID = "org.strongswan.android.VpnNotSupportedError.MessageId";

        public static void showWithMessage(Activity activity, int messageId) {
            Bundle bundle = new Bundle();
            bundle.putInt(ERROR_MESSAGE_ID, messageId);
            VpnNotSupportedError dialog = new VpnNotSupportedError();
            dialog.setArguments(bundle);
            dialog.show(activity.getFragmentManager(), DIALOG_TAG);
        }

        @Override
        public Dialog onCreateDialog(Bundle savedInstanceState) {
            final Bundle arguments = getArguments();
            final int messageId = arguments.getInt(ERROR_MESSAGE_ID);
            return new AlertDialog.Builder(getActivity())
                    .setTitle(R.string.vpn_not_supported_title)
                    .setMessage(messageId)
                    .setCancelable(false)
                    .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int id) {
                            dialog.dismiss();
                        }
                    }).create();
        }
    }

    public class PingTask extends AsyncTask<HostVo, Void, HostVo> {
        private final ServerVo server;

        public PingTask(ServerVo server) {
            this.server = server;
        }

        @Override
        protected HostVo doInBackground(HostVo... params) {
            HostVo vo = params[0];
            try {
                vo.ttlTime = HttpUtils.ping(vo.gateway);
                if (vo.ttlTime > 0
                        && repo.current().isIdle()
                        && connectingStarted.compareAndSet(false, true)) {
                    startVpn(server, vo);
                }
            } catch (Exception e) {
                LogUtil.e(e);
            }
            return vo;
        }

        @Override
        protected void onPostExecute(HostVo hostVo) {
            super.onPostExecute(hostVo);
            if (vpn != null) {
                vpn.setClickable(true);
            }
        }
    }

    /** 连接超时看门狗：没在限定时间内连上就重试一次，再失败则报错。 */
    /**
     * 总超时看门狗：不是重试器。
     * <p>
     * 仓库层（{@code CharonVpnSessionRepository}）已经在做指数退避重连，
     * 这里只负责一件事——如果 {@code VPN_CONNECT_TIMEOUT} 内仍未连上，
     * 认为这次尝试彻底失败，主动断开并提示用户，而不是在 UI 层再叠加一套
     * 重试逻辑（两套重试逻辑同时跑会互相打架，且无法互相感知对方的退避节奏）。
     */
    class VpnCheckTask implements Runnable {
        @Override
        public void run() {
            if (repo.current().isConnected() || repo.current().hasError()) {
                return;
            }
            long now = android.os.SystemClock.elapsedRealtime();
            // 表已经撤掉（连上、报错、用户断开）却还剩一次排队回调：静默退出，
            // 不能在这里判失败——cancel 的语义就是"停止判定"。
            if (!connectWatchdog.isArmed()) {
                return;
            }
            // 后台还在发起新尝试（换线路、自动重连）：不能判失败，顺延一个窗口。
            if (!connectWatchdog.isDue(now, connectAttemptCount())) {
                mHandler.postDelayed(this, connectWatchdog.remainingMillis(now));
                ToastUtil.showShort(R.string.vpn_still_trying);
                return;
            }
            connectingStarted.set(false);
            repo.disconnect();
            ToastUtil.showShort(R.string.error_network_retry);
            imgError();
        }
    }
}
