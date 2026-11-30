package com.openapi.ks.ui.maintab.body;


import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.TextView;

import com.openapi.common.util.CollectionUtils;
import com.openapi.common.util.EventBusUtil;
import com.openapi.common.util.ToastUtil;
import com.openapi.yewu.net.request.CommonResponse;
import com.openapi.myapp.bean.form.CustomeAddForm;
import com.openapi.myapp.bean.vo.InfoListVo;
import com.openapi.myapp.bean.vo.NullReturnVo;
import com.openapi.myapp.bean.vo.RecommendVo;
import com.openapi.common.util.PreferenceUtils;
import com.openapi.myapp.constant.Constants;
import com.openapi.myapp.data.UserLoginUtil;
import com.openapi.myapp.data.config.CustomeAddEvent;
import com.openapi.myapp.data.config.UserLoginEvent;
import com.openapi.myapp.ui.fragment.RecommendFragment;
import com.openapi.myapp.ui.inte.OnBackKeyDownListener;
import com.openapi.myapp.ui.user.AddCustomeInfoActivity;
import com.openapi.myapp.ui.user.LoginActivity;
import com.openapi.ks.free1.R;
import com.openapi.ks.ui.main.MainFragmentViewPage;
import com.openapi.ks.ui.maintab.TabCustomeFragment;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;


/**
 * Created by dengt on 2015/9/1.
 */
public class RecommendCustomeFragment extends RecommendFragment implements OnBackKeyDownListener{
    private static final String INDEX_TAG = "Recommend_custome_tag";
    private View emptyBlock;
    private TextView emptyTitle;
    private TextView emptyDesc;
    private TextView actionBtn;

    @Override
    public String getNetTag() {
        return INDEX_TAG;
    }

    @Override
    protected void onContentViewCreated(LayoutInflater inflater, ViewGroup parent, Bundle savedInstanceState) {
        inflater.inflate(R.layout.layout_recommd_custome, parent, true);
    }
    @Override
    protected void startQuery(boolean showLoading) {
        if(UserLoginUtil.getUserCache()!=null) {
            super.startQuery(showLoading);
        }else{
            hideLoading();
        }
    }
    @Override
    public void onRefresh(int type) {
        if(UserLoginUtil.getUserCache()!=null){
            super.onRefresh(type);
        }else {
            pullView.setRefresh(false);
        }
    }
    @Override
    protected InfoListVo<RecommendVo> loadData(Context context) throws Exception {
        if (UserLoginUtil.getUserCache() != null) {
            return super.loadData(context);
        } else {
            return new InfoListVo<RecommendVo>();
        }
    }

    @Override
    protected void onDataLoaded(InfoListVo<RecommendVo> data) {
        super.onDataLoaded(data);
        dataForView();
        // Sites 列表第 3 位放一条 Banner 广告
        insertSiteAdRow();
    }

    private void dataForView() {
        if (!CollectionUtils.isEmpty(infoListVo.voList)) {
            showEmpty(false);
            for (RecommendVo vo : infoListVo.voList) {
                vo.rate = 0;
            }
        } else {
            showEmpty(true);
        }
    }

    /**
     * 空状态。以前这里是一张 110dp 的灰色方块图，看不出是"点我添加"还是"页面坏了"；
     * 而未登录时列表必然为空，页面却完全不提登录，用户只看到一片黑。
     * 现在按登录状态说明现状和下一步，右下角那个重复的添加 FAB 在空页里隐藏。
     */
    private void showEmpty(boolean show) {
        if (emptyBlock != null) {
            emptyBlock.setVisibility(show ? View.VISIBLE : View.GONE);
        }
        setFabVisible(!show);
        if (!show) {
            return;
        }
        boolean signedIn = UserLoginUtil.getUserCache() != null;
        if (emptyTitle != null) {
            emptyTitle.setText(signedIn ? R.string.site_empty_title : R.string.site_empty_login_title);
        }
        if (emptyDesc != null) {
            emptyDesc.setText(signedIn ? R.string.site_empty_desc : R.string.site_empty_login_desc);
        }
        if (actionBtn != null) {
            actionBtn.setText(signedIn ? R.string.site_empty_add : R.string.site_empty_login);
        }
    }

    /** 通知宿主 tab：空页里隐藏右下角的添加按钮，避免和空状态里的按钮重复。 */
    private void setFabVisible(boolean visible) {
        Fragment parent = getParentFragment();
        if (parent instanceof TabCustomeFragment) {
            ((TabCustomeFragment) parent).setAddFabVisible(visible);
        }
    }

    public void onAdd() {
        AddCustomeInfoActivity.startActivity(getActivity(), null);
    }

    @Override
    public String getUrl(int start) {
        return Constants.getUrlWithParam(Constants.API_RECOMMEND_CUSTOME_URL,start);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(CustomeAddEvent event) {
        refresh();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEvent(UserLoginEvent event) {
        refresh();
    }

    @Override
    public void setupViews(View view, Bundle savedInstanceState) {
        super.setupViews(view,savedInstanceState);
        emptyBlock = view.findViewById(R.id.site_empty);
        emptyTitle = view.findViewById(R.id.tv_site_empty_title);
        emptyDesc = view.findViewById(R.id.tv_site_empty_desc);
        actionBtn = view.findViewById(R.id.btn_site_action);
        actionBtn.setOnClickListener(v -> {
            if (UserLoginUtil.getUserCache() == null) {
                startActivity(new Intent(getActivity(), LoginActivity.class));
            } else {
                onAdd();
            }
        });
        // 首帧就得决定空状态：未登录时根本不发请求，onDataLoaded 不会来
        showEmpty(CollectionUtils.isEmpty(infoListVo.voList));
        EventBusUtil.getEventBus().register(this);
        ((MainFragmentViewPage) getActivity()).addListener(this);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        EventBusUtil.getEventBus().unregister(this);
        ((MainFragmentViewPage) getActivity()).removeListener(this);
    }

    @Override
    public int getSpanCount() {
        return 1;
    }

    @Override
    protected boolean getNeedShimmer() {
        return false;
    }

    @Override
    public void onLongItemClick(View view, final int position) {
        switchFlag(true);
    }

    /**
     * Sites 点击：开启“全屏网页”样式时，http(s) 地址直接在全屏 WebView 页打开（左上角返回键）；
     * 否则沿用原有展示方式。
     */
    @Override
    public void onCustomerItemClick(View v, int position) {
        RecommendVo vo = infoListVo.voList.get(position);
        boolean webUrl = vo.actionUrl != null
                && (vo.actionUrl.startsWith("http://") || vo.actionUrl.startsWith("https://"));
        if (webUrl && getActivity() != null
                && PreferenceUtils.getPrefBoolean(getActivity(), Constants.SITES_FULLSCREEN, false)) {
            if (!checkUserLevel(vo.type)) {
                return;
            }
            com.openapi.myapp.ui.base.SiteWebActivity.start(getActivity(), vo.actionUrl, vo.title, vo.adsShow);
            return;
        }
        super.onCustomerItemClick(v, position);
    }

    @Override
    public void onEditClick(View view, int postion) {
        super.onEditClick(view, postion);
        showPopupWindow(view, postion);
    }

    private void showPopupWindow(View view, final int postion) {
        // 一个自定义的布局，作为显示的内容
        View contentView = LayoutInflater.from(mContext).inflate(
                R.layout.layout_customer_pop, null);
        final PopupWindow popupWindow = new PopupWindow(contentView,
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popupWindow.setTouchable(true);
        popupWindow.setTouchInterceptor(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return false;
            }
        });
        int w = view.getWidth() / 2;
        int h = 0 - view.getHeight() / 2;
        popupWindow.showAsDropDown(view, w, h);
        // 设置按钮的点击事件
        TextView btnDel = (TextView) contentView.findViewById(R.id.btn_del);
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AlertDialog.Builder builder = new AlertDialog.Builder(getActivity());
                builder.setTitle(R.string.del_hint);
                builder.setIcon(R.drawable.ic_small);
                builder.setNegativeButton(R.string.del_cancel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        popupWindow.dismiss();
                    }
                });
                builder.setPositiveButton(R.string.del_ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Object o = infoListVo.voList.get(postion);
                        indexService.postData(Constants.getUrl(Constants.API_DEL_CUSTOME), o, new CommonResponse.ResponseOkListener<NullReturnVo>(o) {
                            @Override
                            public void onResponse(NullReturnVo vo) {
                                ToastUtil.showShort( R.string.custome_del_ok);
                                refresh();
                            }
                        }, null, INDEX_TAG, NullReturnVo.class);
                        popupWindow.dismiss();
                    }
                });
                builder.setCancelable(true);
                builder.show();
            }
        });
        TextView btnEdit = (TextView) contentView.findViewById(R.id.btn_edit);
        btnEdit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popupWindow.dismiss();
                RecommendVo o = infoListVo.voList.get(postion);
                CustomeAddForm form = new CustomeAddForm(o.id, o.title, o.actionUrl);
                AddCustomeInfoActivity.startActivity(getActivity(), form);
            }
        });
    }

    @Override
    public void onStartDrag(RecyclerView.ViewHolder viewHolder) {
        super.onStartDrag(viewHolder);
        mItemTouchHelper.startDrag(viewHolder);
    }

    @Override
    public boolean getCanMove() {
        return false;
    }

    @Override
    public boolean getShowEdit() {
        return true;
    }

    @Override
    public boolean onkeyBackDown() {
        if (getSwitchFlag()) {
            switchFlag(false);
            return true;
        }
        return false;
    }

}
