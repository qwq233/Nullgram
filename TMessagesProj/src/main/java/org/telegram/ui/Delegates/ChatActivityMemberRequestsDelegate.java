package org.telegram.ui.Delegates;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarsImageView;
import org.telegram.ui.Components.BlurredFrameLayout;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MemberRequestsBottomSheet;
import org.telegram.ui.Components.SizeNotifierFrameLayout;

import java.util.List;

public class ChatActivityMemberRequestsDelegate {

    private final BaseFragment fragment;
    private final SizeNotifierFrameLayout sizeNotifierFrameLayout;
    private final Callback callback;
    private final TLRPC.Chat currentChat;
    private final int currentAccount;

    public FrameLayout root;
    private AvatarsImageView avatarsView;
    private LinearLayout requestsDataLayout;
    private TextView requestsCountTextView;
    private ImageView closeView;

    @Nullable
    private MemberRequestsBottomSheet bottomSheet;
    @Nullable
    private TLRPC.ChatFull chatInfo;
    private int pendingRequestsCount;
    private int closePendingRequestsCount = -1;
    private ValueAnimator pendingRequestsAnimator;
    private float pendingRequestsEnterOffset;
    private boolean pendingRequestsVisible;

    public ChatActivityMemberRequestsDelegate(BaseFragment fragment, SizeNotifierFrameLayout sizeNotifierFrameLayout, TLRPC.Chat currentChat, Callback callback) {
        this.fragment = fragment;
        this.sizeNotifierFrameLayout = sizeNotifierFrameLayout;
        this.currentChat = currentChat;
        this.currentAccount = fragment.getCurrentAccount();
        this.callback = callback;
    }

    public interface Callback {
        void onEnterOffsetChanged();
    }

    public View getView() {
        if (root == null) {
            root = new BlurredFrameLayout(fragment.getParentActivity(), sizeNotifierFrameLayout) {
                @Override
                protected void onDetachedFromWindow() {
                    ValueAnimator previousAnimator = pendingRequestsAnimator;
                    pendingRequestsAnimator = null;
                    if (previousAnimator != null) {
                        previousAnimator.cancel();
                    }
                    pendingRequestsEnterOffset = pendingRequestsVisible ? 0 : -getViewHeight();
                    setVisibility(pendingRequestsVisible ? View.VISIBLE : View.GONE);
                    super.onDetachedFromWindow();
                }
            };
            root.setBackgroundColor(fragment.getThemedColor(Theme.key_chat_topPanelBackground));
            root.setVisibility(View.GONE);
            pendingRequestsEnterOffset = -getViewHeight();
            View pendingRequestsSelector = new View(fragment.getParentActivity());
            pendingRequestsSelector.setBackground(Theme.getSelectorDrawable(false));
            pendingRequestsSelector.setOnClickListener(v -> showBottomSheet());
            root.addView(pendingRequestsSelector, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.LEFT | Gravity.TOP, 0, 0, 0, 2));
            requestsDataLayout = new LinearLayout(fragment.getParentActivity());
            requestsDataLayout.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(requestsDataLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 0, 36 + 64, 0));

            avatarsView = new AvatarsImageView(fragment.getParentActivity(), false) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    int width = avatarsDrawable.count == 0 ? 0 : (20 * (avatarsDrawable.count - 1) + 24);
                    super.onMeasure(MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(width), MeasureSpec.EXACTLY), heightMeasureSpec);
                }
            };
            avatarsView.setAvatarsTextSize(AndroidUtilities.dp(18));
            avatarsView.reset();
            requestsDataLayout.addView(avatarsView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 8, 0, 10, 0));

            requestsCountTextView = new TextView(fragment.getParentActivity());
            requestsCountTextView.setEllipsize(TextUtils.TruncateAt.END);
            requestsCountTextView.setGravity(Gravity.CENTER_VERTICAL);
            requestsCountTextView.setSingleLine();
            requestsCountTextView.setText(null);
            ThemeBind.textColor(requestsCountTextView, Theme.key_chat_topPanelTitle, fragment.getResourceProvider());
            requestsCountTextView.setTypeface(AndroidUtilities.bold());
            requestsDataLayout.addView(requestsCountTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 0, 0, 0));

            closeView = new ImageView(fragment.getParentActivity());
            final int closeColor = fragment.getThemedColor(Theme.key_inappPlayerClose);
            final Drawable closeSelector = Theme.createSelectorDrawable(closeColor & 0x19ffffff, 1, AndroidUtilities.dp(14));
            if ((closeColor >>> 24) == 0xFF) {
                ThemeBind.selectorBackground(closeView, closeSelector, null, ThemeBind.alpha(Theme.key_inappPlayerClose, 0x19), fragment.getResourceProvider());
            } else {
                closeView.setBackground(closeSelector);
            }
            ThemeBind.colorFilter(closeView, Theme.key_chat_topPanelClose, fragment.getResourceProvider(), PorterDuff.Mode.MULTIPLY);
            closeView.setContentDescription(LocaleController.getString(R.string.Close));
            closeView.setImageResource(R.drawable.miniplayer_close);
            closeView.setScaleType(ImageView.ScaleType.CENTER);
            closeView.setOnClickListener((v) -> {
                fragment.getMessagesController().setChatPendingRequestsOnClose(currentChat.id, pendingRequestsCount);
                closePendingRequestsCount = pendingRequestsCount;
                animatePendingRequests(false, true);
            });
            root.addView(closeView, LayoutHelper.createFrame(36, LayoutHelper.MATCH_PARENT, Gravity.RIGHT | Gravity.TOP, 0, 0, 4, 0));
            if (chatInfo != null) {
                setPendingRequests((ChatActivity.DEBUG_TOP_PANELS ? 1 : 0) + chatInfo.requests_pending, chatInfo.recent_requesters, false);
            }
        }
        return root;
    }

    public void setLeftMargin(float leftMargin) {
        if (requestsDataLayout != null) {
            requestsDataLayout.setTranslationX(leftMargin);
        }
    }

    public void setChatInfo(@Nullable TLRPC.ChatFull chatInfo, boolean animated) {
        this.chatInfo = chatInfo;
        if (chatInfo != null) {
            setPendingRequests((ChatActivity.DEBUG_TOP_PANELS ? 1 : 0) + chatInfo.requests_pending, chatInfo.recent_requesters, animated);
        }
    }

    public int getViewHeight() {
        return AndroidUtilities.dp(40);
    }

    public float getViewEnterOffset() {
        return pendingRequestsEnterOffset;
    }

    public void onBackToScreen() {
        if (bottomSheet != null && bottomSheet.isNeedRestoreDialog()) {
            showBottomSheet();
        }
    }

    private void showBottomSheet() {
        if (bottomSheet == null) {
            bottomSheet = new MemberRequestsBottomSheet(fragment, currentChat.id) {
                @Override
                public void dismiss() {
                    if (bottomSheet != null && !bottomSheet.isNeedRestoreDialog()) {
                        bottomSheet = null;
                    }
                    super.dismiss();
                }
            };
        }
        fragment.showDialog(bottomSheet);
    }

    private void setPendingRequests(int count, List<Long> recentRequestersIdList, boolean animated) {
        if (root == null) {
            return;
        }
        if (count <= 0) {
            if (currentChat != null) {
                fragment.getMessagesController().setChatPendingRequestsOnClose(currentChat.id, 0);
                closePendingRequestsCount = 0;
            }
            animatePendingRequests(false, animated);
            pendingRequestsCount = 0;
            return;
        }
        if (pendingRequestsCount != count) {
            pendingRequestsCount = count;
            requestsCountTextView.setText(LocaleController.formatPluralString("JoinUsersRequests", count));
            animatePendingRequests(true, animated);

            if (recentRequestersIdList != null && !recentRequestersIdList.isEmpty()) {
                int usersCount = Math.min(3, recentRequestersIdList.size());
                for (int i = 0; i < usersCount; ++i) {
                    TLRPC.User user = fragment.getMessagesController().getUser(recentRequestersIdList.get(i));
                    if (user != null) {
                        avatarsView.setObject(i, currentAccount, user);
                    }
                }
                avatarsView.setCount(usersCount);
                avatarsView.commitTransition(true);
            }
        }
    }

    private void animatePendingRequests(boolean appear, boolean animated) {
        if (appear) {
            if (closePendingRequestsCount == -1 && currentChat != null) {
                closePendingRequestsCount = fragment.getMessagesController().getChatPendingRequestsOnClosed(currentChat.id);
            }
            if (pendingRequestsCount == closePendingRequestsCount) {
                return;
            }
            if (closePendingRequestsCount != 0 && currentChat != null) {
                fragment.getMessagesController().setChatPendingRequestsOnClose(currentChat.id, 0);
            }
        }

        float targetOffset = appear ? 0 : -getViewHeight();
        if (pendingRequestsVisible == appear && (animated && pendingRequestsAnimator != null || pendingRequestsEnterOffset == targetOffset)) {
            return;
        }
        pendingRequestsVisible = appear;
        ValueAnimator previousAnimator = pendingRequestsAnimator;
        pendingRequestsAnimator = null;
        if (previousAnimator != null) {
            previousAnimator.cancel();
        }
        if (animated && pendingRequestsEnterOffset != targetOffset) {
            root.setVisibility(View.VISIBLE);
            ValueAnimator animator = pendingRequestsAnimator = ValueAnimator.ofFloat(pendingRequestsEnterOffset, targetOffset);
            animator.addUpdateListener(animation -> {
                if (pendingRequestsAnimator != animator) return;
                pendingRequestsEnterOffset = (float) animation.getAnimatedValue();
                if (callback != null) {
                    callback.onEnterOffsetChanged();
                }
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (pendingRequestsAnimator != animation) return;
                    pendingRequestsAnimator = null;
                    pendingRequestsEnterOffset = targetOffset;
                    root.setVisibility(appear ? View.VISIBLE : View.GONE);
                    if (callback != null) {
                        callback.onEnterOffsetChanged();
                    }
                }
            });
            animator.setDuration(200);
            animator.start();
        } else {
            root.setVisibility(appear ? View.VISIBLE : View.GONE);
            pendingRequestsEnterOffset = targetOffset;
            if (callback != null) {
                callback.onEnterOffsetChanged();
            }
        }
    }

    public void fillThemeDescriptions(List<ThemeDescription> themeDescriptions) {
        themeDescriptions.add(new ThemeDescription(requestsCountTextView, ThemeDescription.FLAG_TEXTCOLOR, null, null, null, null, Theme.key_chat_topPanelTitle));
        themeDescriptions.add(new ThemeDescription(closeView, ThemeDescription.FLAG_IMAGECOLOR, null, null, null, null, Theme.key_chat_topPanelClose));
    }
}
