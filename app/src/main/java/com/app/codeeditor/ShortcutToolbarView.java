package com.app.codeeditor;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import androidx.core.content.ContextCompat;

public class ShortcutToolbarView extends HorizontalScrollView {
    private LinearLayout toolbarButtons;
    private OnShortcutClickListener shortcutClickListener;
    private OnSwipeGestureListener swipeGestureListener;

    // 手势检测相关
    private float startX, startY;
    private boolean isSwiping = false;
    private boolean isVerticalSwiping = false;
    private int swipeDirection = 0; // 0: 未确定, 1: 上滑, -1: 下滑
    private final float touchSlop;

    // 添加工具栏隐藏相关变量
    private boolean isToolbarHidden = false;
    private float toolbarHideProgress = 0f;
    private int originalHeight = 0;
    private boolean isHeightMeasured = false;

    public interface OnShortcutClickListener {
        void onShortcutClick(String shortcut);
    }

    public interface OnSwipeGestureListener {
        void onSwipeUp(float deltaY);
        void onSwipeDown(float deltaY);
        void onSwipeEnd(int finalDirection); // 添加方向参数
    }

    public ShortcutToolbarView(Context context) {
        this(context, null);
    }

    public ShortcutToolbarView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ShortcutToolbarView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        initView();
    }

    private void initView() {
        setHorizontalScrollBarEnabled(false);

        toolbarButtons = new LinearLayout(getContext());
        toolbarButtons.setOrientation(LinearLayout.HORIZONTAL);
        toolbarButtons.setLayoutParams(new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        toolbarButtons.setPadding(dp2px(4), dp2px(1), dp2px(4), dp2px(1));

        addView(toolbarButtons);
    }

    public void setShortcuts(String[] shortcuts) {
        toolbarButtons.removeAllViews();

        for (String shortcut : shortcuts) {
            Button button = createShortcutButton(shortcut);
            toolbarButtons.addView(button);
        }
    }

    private Button createShortcutButton(String shortcut) {
        Button button = new Button(getContext());

        // 设置按钮样式
        button.setText(shortcut);
        button.setTextColor(ContextCompat.getColor(getContext(), R.color.text_color));
        button.setTextSize(19);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setAllCaps(false); // 取消 Android Button 文字默认全大写的显示规则
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPaddingRelative(dp2px(12), dp2px(8), dp2px(12), dp2px(8));

        // 设置背景
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(ContextCompat.getColor(getContext(),
                R.color.code_completion_window_type_background_color)),
                null, null
        ));

        // 设置按钮的点击监听器
        button.setOnClickListener(v -> {
            if (shortcutClickListener != null) {
                shortcutClickListener.onShortcutClick(button.getText().toString());
            }
        });

        return button;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getAction()) {
            case MotionEvent.ACTION_DOWN:
                startX = ev.getRawX();
                startY = ev.getRawY();
                isSwiping = false;
                isVerticalSwiping = false;
                swipeDirection = 0;
                break;

            case MotionEvent.ACTION_MOVE:
                if (!isSwiping) {
                    float currentX = ev.getRawX();
                    float currentY = ev.getRawY();
                    float deltaX = Math.abs(currentX - startX);
                    float deltaY = Math.abs(currentY - startY);

                    // 检测到垂直滑动时拦截事件
                    if (deltaY > touchSlop && deltaY > deltaX * 1.2f) {
                        isSwiping = true;
                        isVerticalSwiping = true;

                        // 确定初始滑动方向
                        if (currentY < startY) {
                            swipeDirection = 1; // 上滑
                        } else {
                            swipeDirection = -1; // 下滑
                        }

                        getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                }
                break;
        }

        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        handleGesture(event);

        if (isVerticalSwiping) {
            return true;
        }

        return super.onTouchEvent(event);
    }

    private void handleGesture(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getRawX();
                startY = event.getRawY();
                isSwiping = false;
                isVerticalSwiping = false;
                swipeDirection = 0;
                break;

            case MotionEvent.ACTION_MOVE:
                if (!isSwiping && !isVerticalSwiping) {
                    float currentX = event.getRawX();
                    float currentY = event.getRawY();
                    float deltaX = Math.abs(currentX - startX);
                    float deltaY = Math.abs(currentY - startY);

                    if (deltaY > touchSlop && deltaY > deltaX * 1.2f) {
                        isSwiping = true;
                        isVerticalSwiping = true;

                        // 确定初始滑动方向
                        if (currentY < startY) {
                            swipeDirection = 1; // 上滑
                        } else {
                            swipeDirection = -1; // 下滑
                        }

                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }

                if (isVerticalSwiping && swipeGestureListener != null) {
                    float currentY = event.getRawY();
                    float deltaY = currentY - startY;

                    if (deltaY < 0) {
                        swipeGestureListener.onSwipeUp(-deltaY);
                    } else {
                        swipeGestureListener.onSwipeDown(deltaY);
                    }

                    startY = currentY;
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (isVerticalSwiping && swipeGestureListener != null) {
                    swipeGestureListener.onSwipeEnd(swipeDirection);
                }

                isSwiping = false;
                isVerticalSwiping = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                break;
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        // 保存原始高度
        if (!isHeightMeasured && getMeasuredHeight() > 0) {
            originalHeight = getMeasuredHeight();
            isHeightMeasured = true;
        }
    }

    // 设置工具栏隐藏进度
    public void setToolbarHideProgress(float progress) {
        this.toolbarHideProgress = progress;
        updateToolbarAppearance();
    }

    // 更新工具栏外观
    private void updateToolbarAppearance() {
        if (!isHeightMeasured) return;

        // 计算新的高度（逐渐减小）
        int newHeight = (int) (originalHeight * (1f - toolbarHideProgress));

        // 设置新的高度
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params != null) {
            params.height = Math.max(newHeight, 0);
            setLayoutParams(params);
        }

        // 向下偏移按钮
        float translationY = originalHeight * toolbarHideProgress * 0.8f;
        toolbarButtons.setTranslationY(translationY);

        // 逐渐降低不透明度
        float alpha = 1f - toolbarHideProgress;
        toolbarButtons.setAlpha(alpha);

        // 根据进度决定是否完全隐藏
        isToolbarHidden = toolbarHideProgress == 1f;
    }

    // 快速隐藏工具栏
    public void hideToolbar() {
        if (!isHeightMeasured) return;

        ValueAnimator animator = ValueAnimator.ofFloat(toolbarHideProgress, 1f);
        animator.setDuration(250);
        animator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            setToolbarHideProgress(progress);
        });
        animator.start();
    }

    // 快速显示工具栏
    public void showToolbar() {
        if (!isHeightMeasured) return;

        ValueAnimator animator = ValueAnimator.ofFloat(toolbarHideProgress, 0f);
        animator.setDuration(250);
        animator.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            setToolbarHideProgress(progress);
        });
        animator.start();
    }

    // 检查工具栏是否隐藏
    public boolean isToolbarHidden() {
        return isToolbarHidden;
    }

    public void setOnShortcutClickListener(OnShortcutClickListener listener) {
        this.shortcutClickListener = listener;
    }

    public void setOnSwipeGestureListener(OnSwipeGestureListener listener) {
        this.swipeGestureListener = listener;
    }

    private int dp2px(float dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
}