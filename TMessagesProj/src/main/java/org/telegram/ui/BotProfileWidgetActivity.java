package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_bots;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.BotProfileWidgetPage;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.bots.BotWebViewAttachedSheet;
import org.telegram.utils.twidget.WidgetProfileDebug;
import org.telegram.utils.twidget.WidgetSandboxSession;

import java.util.List;

/**
 * A bot's profile page (widget-sandbox docs/integration.md, "The bot's profile page"; docs/sdk-v1.md §2.19, §5.15): the
 * bot's widget full screen ({@link BotProfileWidgetPage}) under the simple glass header (back, a glass pill with the
 * name and the username, the menu), shown instead of ProfileActivity while the server sets bot_profile_widget. "View
 * Info" opens the profile itself.
 *
 * <p>Opened from the bot's chat header it grows out of it: the chat's title pill becomes the page's (it narrows to the
 * centre, the chat's avatar and status give way to the username, the name moves along), and the page opens out of the
 * pill to the whole screen; closing runs it back into the chat's header. The page waits for the widget's first loaded
 * frame (up to {@link #LOAD_WAIT_MS}) so that it never opens blank.
 */
public class BotProfileWidgetActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {

    private static final int MENU_INFO = 1, MENU_CHAT = 2, MENU_SEARCH = 3, MENU_MUTE = 4, MENU_UNMUTE = 5, MENU_SHARE = 6,
            MENU_STOP = 7, MENU_RESTART = 8, MENU_PRIVACY = 9, MENU_REPORT = 10;
    private static final long OPEN_MS = 260, CLOSE_MS = 220, LOAD_WAIT_MS = 250;
    /**
     * A decelerate that keeps more of its way for the second half (72% at the middle, not 80%) and arrives still moving
     * a little: no long crawl into place at the end.
     */
    private static final CubicBezierInterpolator EMPHASIZED = new CubicBezierInterpolator(0.2, 0.1, 0.35, 0.9);

    private final long userId;
    private TLRPC.UserFull userFull;
    private FrameLayout root;
    private BotProfileWidgetPage page;
    private ActionBarMenuItem menuItem;
    private boolean closingToProfile;

    /** The page that shows `userId`'s widget, or null when the bot has none (as far as the client knows): a ProfileActivity then. */
    public static BotProfileWidgetActivity of(int account, long userId) {
        TLRPC.User user = MessagesController.getInstance(account).getUser(userId);
        if (user == null || !user.bot || WidgetSandboxSession.disabledByConfig()) return null;
        TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(userId);
        if (WidgetProfileDebug.override(userId) == null && (full == null || full.bot_profile_widget == null)) return null;
        Bundle args = new Bundle();
        args.putLong("user_id", userId);
        BotProfileWidgetActivity activity = new BotProfileWidgetActivity(args);
        activity.setCurrentAccount(account);
        return activity;
    }

    /** `of`, else the profile: what an entry point presents for `userId`. */
    public static BaseFragment profileOf(int account, long userId) {
        BotProfileWidgetActivity page = of(account, userId);
        return page != null ? page : ProfileActivity.of(userId);
    }

    public BotProfileWidgetActivity(Bundle args) {
        super(args);
        userId = args.getLong("user_id");
        // The page draws its own background: the bot's chat shows around it while it opens out of the header.
        hasOwnBackground = true;
    }

    /** Edge to edge: the bot's design goes under the status bar and the navigation bar, which get no band of their own. */
    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public boolean drawEdgeNavigationBar() {
        return false;
    }



    @Override
    public boolean onFragmentCreate() {
        TLRPC.User user = getMessagesController().getUser(userId);
        if (user == null) return false;
        userFull = getMessagesController().getUserFull(userId);
        if (userFull == null) getMessagesController().loadFullUser(user, classGuid, true);
        getNotificationCenter().addObserver(this, NotificationCenter.userInfoDidLoad);
        getNotificationCenter().addObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().addObserver(this, NotificationCenter.dialogsNeedReload);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        getNotificationCenter().removeObserver(this, NotificationCenter.userInfoDidLoad);
        getNotificationCenter().removeObserver(this, NotificationCenter.updateInterfaces);
        getNotificationCenter().removeObserver(this, NotificationCenter.dialogsNeedReload);
        if (page != null) page.release();
        super.onFragmentDestroy();
    }

    private TL_bots.TL_botProfileWidget widget() {
        TL_bots.TL_botProfileWidget debug = WidgetProfileDebug.override(userId);
        if (debug != null) return debug;
        return userFull != null ? userFull.bot_profile_widget : null;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                onMenu(id);
            }
        });
        menuItem = actionBar.createMenu().addItem(0, R.drawable.ic_ab_other);
        menuItem.setContentDescription(LocaleController.getString(R.string.AccDescrMoreOptions));
        menuItem.addSubItem(MENU_INFO, R.drawable.msg_info, LocaleController.getString(R.string.BotProfileViewInfo));
        menuItem.addSubItem(MENU_CHAT, R.drawable.msg_discussion, LocaleController.getString(R.string.BotProfileOpenChat));
        menuItem.addSubItem(MENU_SEARCH, R.drawable.msg_search, LocaleController.getString(R.string.Search));
        menuItem.addSubItem(MENU_MUTE, R.drawable.msg_mute, LocaleController.getString(R.string.Mute));
        menuItem.addSubItem(MENU_UNMUTE, R.drawable.msg_unmute, LocaleController.getString(R.string.Unmute));
        menuItem.addSubItem(MENU_SHARE, R.drawable.msg_share, LocaleController.getString(R.string.BotShare));
        menuItem.addSubItem(MENU_STOP, R.drawable.msg_block2, LocaleController.getString(R.string.BotProfileStopBot));
        menuItem.addSubItem(MENU_RESTART, R.drawable.msg_retry, LocaleController.getString(R.string.BotRestart));
        menuItem.addSubItem(MENU_PRIVACY, R.drawable.menu_privacy_policy, LocaleController.getString(R.string.BotPrivacyPolicy));
        menuItem.addSubItem(MENU_REPORT, R.drawable.msg_report, LocaleController.getString(R.string.ReportBot));
        updateMenu();

        root = new FrameLayout(context);
        page = new BotProfileWidgetPage(context, currentAccount, userId, getResourceProvider(), pageDelegate());
        // Without its own navigation bar the screen gets the window's insets itself (as ProfileActivity).
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets bars = AndroidUtilities.getDefaultWindowInsets(insets, false);
            page.setInsets(bars.left, 0, bars.right, bars.bottom);
            return androidx.core.view.WindowInsetsCompat.CONSUMED;
        });
        root.addView(page, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;

        updateTitle();
        if (actionBar.getTitleTextView() != null) {
            actionBar.getTitleTextView().setOnClickListener(v -> onMenu(MENU_INFO));
        }

        updateWidget();
        return fragmentView;
    }

    private void updateWidget() {
        TL_bots.TL_botProfileWidget widget = widget();
        if (page == null) return;
        if (widget == null) {
            // The bot took its widget away (a block, "Delete and stop"): the profile in its place.
            if (userFull != null && !closingToProfile && !finishing) {
                closingToProfile = true;
                Bundle args = new Bundle();
                args.putLong("user_id", userId);
                presentFragment(new ProfileActivity(args), true);
            }
            return;
        }
        page.setWidget(widget);
        page.updateState();
    }

    private void updateMenu() {
        if (menuItem == null) return;
        boolean muted = getMessagesController().isDialogMuted(userId, 0);
        boolean blocked = isBlocked();
        setShown(MENU_MUTE, !muted);
        setShown(MENU_UNMUTE, muted);
        setShown(MENU_STOP, !blocked);
        setShown(MENU_RESTART, blocked);
    }

    private void setShown(int id, boolean shown) {
        if (shown) menuItem.showSubItem(id);
        else menuItem.hideSubItem(id);
    }

    private boolean isBlocked() {
        return getMessagesController().blockePeers.indexOfKey(userId) >= 0 || userFull != null && userFull.blocked;
    }

    private void onMenu(int id) {
        TLRPC.User user = getMessagesController().getUser(userId);
        if (id == -1) {
            finishFragment();
        } else if (id == MENU_INFO) {
            Bundle args = new Bundle();
            args.putLong("user_id", userId);
            presentFragment(new ProfileActivity(args));
        } else if (id == MENU_CHAT || id == MENU_SEARCH) {
            openChat(id == MENU_SEARCH);
        } else if (id == MENU_MUTE || id == MENU_UNMUTE) {
            boolean mute = id == MENU_MUTE;
            getNotificationsController().muteDialog(userId, 0, mute);
            BulletinFactory.createMuteBulletin(this, mute, getResourceProvider()).show();
            updateMenu();
        } else if (id == MENU_SHARE) {
            share(user);
        } else if (id == MENU_STOP && user != null) {
            AlertsCreator.createClearOrDeleteDialogAlert(this, false, null, user, false, true, false, true, param -> {
                removePreviousChat();
                finishFragment();
                getNotificationCenter().postNotificationName(NotificationCenter.needDeleteDialog, userId, user, null, param);
            });
        } else if (id == MENU_RESTART) {
            start();
        } else if (id == MENU_PRIVACY) {
            BotWebViewAttachedSheet.openPrivacy(currentAccount, userId);
        } else if (id == MENU_REPORT) {
            ReportBottomSheet.openChat(currentAccount, getContext(), BulletinFactory.of(this), userId);
        }
    }

    private void share(TLRPC.User user) {
        String username = user == null ? null : UserObject.getPublicUsername(user);
        if (TextUtils.isEmpty(username)) return;
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, "https://" + getMessagesController().linkPrefix + "/" + username);
            startActivityForResult(Intent.createChooser(intent, LocaleController.getString(R.string.BotShare)), 500);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** The bot's chat under this page, when the page was opened from it. */
    private ChatActivity previousChat() {
        if (getParentLayout() == null) return null;
        List<BaseFragment> stack = getParentLayout().getFragmentStack();
        int index = stack == null ? -1 : stack.indexOf(this);
        BaseFragment previous = index > 0 ? stack.get(index - 1) : null;
        return previous instanceof ChatActivity && ((ChatActivity) previous).getDialogId() == userId ? (ChatActivity) previous : null;
    }

    private void removePreviousChat() {
        ChatActivity chat = previousChat();
        if (chat != null) chat.removeSelfFromStack();
    }

    private void openChat(boolean search) {
        ChatActivity previous = previousChat();
        if (previous != null && !search) {
            finishFragment();
            return;
        }
        Bundle args = new Bundle();
        args.putLong("user_id", userId);
        ChatActivity chat = new ChatActivity(args);
        presentFragment(chat);
        if (search) AndroidUtilities.runOnUIThread(() -> chat.openSearchWithText(""), 300);
    }

    private void start() {
        Runnable start = () -> getSendMessagesHelper().sendMessage(SendMessagesHelper.SendMessageParams.of("/start", userId, null, null, null, false, null, null, null, true, 0, 0, null, false));
        if (isBlocked()) getMessagesController().unblockPeer(userId, start);
        else start.run();
    }


    private BotProfileWidgetPage.Delegate pageDelegate() {
        return new BotProfileWidgetPage.Delegate() {
            @Override
            public boolean isBlocked() {
                return BotProfileWidgetActivity.this.isBlocked();
            }

            @Override
            public boolean isStarted() {
                TLRPC.Dialog dialog = getMessagesController().getDialog(userId);
                return dialog != null && dialog.top_message != 0;
            }

            @Override
            public boolean hasMainApp() {
                TLRPC.User bot = getMessagesController().getUser(userId);
                return bot != null && bot.bot_has_main_app;
            }

            @Override
            public void onStart() {
                start();
            }

            @Override
            public void onOpenApp() {
                getMessagesController().openApp(BotProfileWidgetActivity.this, getMessagesController().getUser(userId), null, getClassGuid(), null);
            }

            @Override
            public void onOpenChat() {
                openChat(false);
            }

            @Override
            public void onContentChanged() {
                if (root != null) root.invalidate();
            }
        };
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.userInfoDidLoad) {
            if ((Long) args[0] != userId) return;
            userFull = (TLRPC.UserFull) args[1];
            updateWidget();
            updateMenu();
        } else if (id == NotificationCenter.updateInterfaces) {
            updateTitle();
            updateMenu();
        } else if (id == NotificationCenter.dialogsNeedReload) {
            if (page != null) page.updateState();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (page != null) {
            page.setActive(true);
            page.updateState();
        }
        updateMenu();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (page != null) page.setActive(false);
    }

    private void updateTitle() {
        if (actionBar == null) return;
        TLRPC.User bot = getMessagesController().getUser(userId);
        String name = bot == null ? "" : UserObject.getUserName(bot);
        String username = bot == null ? null : UserObject.getPublicUsername(bot);
        actionBar.setTitle(name);
        actionBar.setSubtitle(TextUtils.isEmpty(username) ? LocaleController.getString(R.string.Bot) : "@" + username);
    }
}
