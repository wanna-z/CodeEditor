package com.app.codeeditor;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.RegionIterator;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.SparseIntArray;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EdgeEffect;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.OverScroller;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Stack;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CustomEditView extends View {

    /** ==================== 数据 ==================== */
    private int mSelectionStart = -1;         // 选中起始位置
    private int mSelectionEnd = -1;           // 选中结束位置
    private boolean mAutoLineBreak = false;   // 是否自动换行，默认禁用
    private float mMaxLineWidth = 0;          // 最大行宽
    private boolean mAutoIndent = true;       // 是否自动添加缩进
    private boolean mEditable = true;         // 是否为编辑模式

    /** ==================== 绘制 ==================== */
    private final CustomPaint mTextPaint = new CustomPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCursorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSelectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG); // 选中背景绘制
    private final int mTextSize = sp2px(14);
    private final int mCursorWidth = dp2px(1);
    private final int mHandleSize = dp2px(26); // 手柄图标大小

    private final Typeface mTextTypeface = Typeface.DEFAULT; // 字体

    // 行号绘制相关
    private final Paint mLineNumberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mLineNumberTextSize = sp2px(14);
    private final int mLineNumberAreaRightOffset = dp2px(6); // 行号区域的右偏移量
    private int mLineNumberAreaWidth = dp2px(10); // 行号区域宽度 - 改为变量
    private int mLineNumberTextMargin = dp2px(4); // 行号与文本区域的间距
    private final int lineNumberAreaBackgroundColor = ContextCompat.getColor(getContext(), R.color.line_number_area_background_color);
    private boolean mDrawLineNumberArea = true;

    /** ==================== 行号区域分割线 ==================== */
    private final Paint mLineNumberDividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mLineNumberDividerWidth = dp2px(1); // 分割线宽度
    private final int lineNumberDividerHighlightColor = ContextCompat.getColor(getContext(), R.color.line_number_divider_highlight_color);

    /** ==================== 括号高亮 ==================== */
    private final Paint mBracketHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mBracketStartIndex = -1;
    private int mBracketEndIndex = -1;
    private static final char[] LEFT_BRACKETS = {'(', '[', '{'};
    private static final char[] RIGHT_BRACKETS = {')', ']', '}'};

    // 滚动条相关
    private final Paint mScrollBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mScrollThumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mScrollBarWidth = dp2px(6); // 滚动条宽度
    private final int mScrollThumbMinHeight = dp2px(50); // 滚动把手最小高度
    private final int mExtraTouchScrollBarWidth = dp2px(8); // 滚动把手额外触摸范围
    private boolean mVerticalScrollBarEnabled = true;    // 垂直滚动条是否可用（内容超出）
    private boolean mHorizontalScrollBarEnabled = true;  // 水平滚动条是否可用（内容超出）
    private boolean mDrawVerticalScrollBar = false;    // 垂直滚动条是否绘制
    private boolean mDrawHorizontalScrollBar = false;  // 水平滚动条是否绘制
    private boolean mVerticalScrollBarVisible = false;    // 垂直滚动条是否可见
    private boolean mHorizontalScrollBarVisible = false;  // 水平滚动条是否可见
    private final RectF mVerticalScrollThumbRect = new RectF(); // 垂直滚动把手区域
    private final RectF mHorizontalScrollThumbRect = new RectF(); // 水平滚动把手区域
    private boolean mDraggingVerticalScroll = false; // 是否正在拖动垂直滚动条
    private boolean mDraggingHorizontalScroll = false; // 是否正在拖动水平滚动条
    private final int scrollThumbColor = ContextCompat.getColor(getContext(), R.color.scroll_thumb_color);
    private final int scrollThumbHighlightColor = ContextCompat.getColor(getContext(), R.color.scroll_thumb_highlight_color);

    // 滚动条动画相关
    private ValueAnimator mVerticalScrollBarAnimator, mHorizontalScrollBarAnimator;
    private float mVerticalScrollBarAlpha = 0f;
    private float mHorizontalScrollBarAlpha = 0f;
    private static final long SCROLL_BAR_FADE_DURATION = 300; // 滚动条淡入淡出动画时长
    private static final long SCROLL_BAR_HIDE_DELAY = 1500; // 滚动条隐藏延迟

    /** ===== 滚动相关 ===== */
    private OverScroller mScroller;
    private VelocityTracker mVelocityTracker;
    private ValueAnimator mScrollAnimator;  // 平滑滚动
    private int mMinimumVelocity;
    private int mMaximumVelocity;
    private int mTouchSlop;
    private boolean mIsBeingDragged = false;
    private boolean mScrollDirectionLocked = false; // 是否已锁定滚动方向
    private int mLockedScrollDirection = 0; // 锁定的滚动方向：0-未锁定，1-水平，2-垂直
    private int mFlingDirection = 0; // 记录 fling 方向: 0=无, 1=水平, 2=垂直
    private static final int defaultScrollDuration = 250;

    /** ==================== 边缘拉伸、回弹效果 ==================== */
    private enum EdgeEffectDirection {
        left, top, right, bottom
    }
    private final EdgeEffect mEdgeEffectLeft = new EdgeEffect(getContext());
    private final EdgeEffect mEdgeEffectRight = new EdgeEffect(getContext());
    private final EdgeEffect mEdgeEffectTop = new EdgeEffect(getContext());
    private final EdgeEffect mEdgeEffectBottom = new EdgeEffect(getContext());
    private boolean mEdgeLeftOnDrag, mEdgeTopOnDrag;  // 记录拖动时水平/垂直效果的方向

    // 滚动条隐藏任务
    private final Runnable mHideScrollBarsRunnable = this::hideScrollBars;
    private final Runnable mHideVerticalBarRunnable = this::hideVerticalScrollBars;
    private final Runnable mHideHorizontalBarRunnable = this::hideHorizontalScrollBars;

    /** ===== 光标动画 ===== */
    private static final long CURSOR_VISIBLE_MS = 500;   // 亮
    private static final long CURSOR_GONE_MS    = 500;   // 灭
    private ValueAnimator mCursorAnimator;
    private boolean mCursorVisible = true;   // 当前是否该画

    // 光标隐藏控制
    private boolean mCursorHandleVisible = false;
    private final Runnable mHideCursorHandleRunnable = () -> {
        mCursorHandleVisible = false;
        invalidate();
    };
    private static final long CURSOR_HANDLE_HIDE_DELAY = 4000; // 4秒后隐藏

    // 光标手柄相关变量
    private final RectF mCursorHandleRect = new RectF(); // 光标手柄区域
    private boolean mDraggingCursorHandle = false; // 是否正在拖动光标手柄
    private Bitmap mCursorHandleBitmap; // 光标手柄图标

    /** ===== 选中文本的光标手柄 ===== */
    private final RectF mStartHandleRect = new RectF(); // 起始手柄区域
    private final RectF mEndHandleRect = new RectF();   // 结束手柄区域
    private boolean mDraggingStartHandle = false; // 是否正在拖动起始手柄
    private boolean mDraggingEndHandle = false;   // 是否正在拖动结束手柄
    private Bitmap mStartHandleBitmap; // 向左下角倾斜的手柄图标
    private Bitmap mEndHandleBitmap;   // 向右下角倾斜的手柄图标
    private boolean mDrawSelectionHandle = false;

    /** ===== 边缘滚动控制 ===== */
    public static class EdgeScrollHelper {
        // 垂直边缘滚动相关
        private static final int EDGE_SCROLL_THRESHOLD_DP = 60;          // 上下边缘触发阈值(dp)
        private static final float MAX_SCROLL_SPEED_DP_PER_SECOND = 800f; // 最大滚动速度(dp/秒)
        private final int mEdgeScrollThresholdPx;
        private final float mMaxScrollSpeedPxPerSecond;
        private float mLastTouchX, mLastTouchY;
        private boolean mInEdgeZone = false;        // 是否处于上下边缘区域
        public interface EdgeScrollInterface {
            int getViewHeight();
            void doFrame(float deltaY, float touchX, float touchY);
        }
        private final EdgeScrollInterface scrollInterface;
        private final Choreographer mChoreographer;
        private final Choreographer.FrameCallback mEdgeScrollCallback = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                if (!mInEdgeZone || scrollInterface == null) {
                    return;
                }

                float yView = mLastTouchY;
                int deltaY = 0;

                boolean isInTopEdge = yView < mEdgeScrollThresholdPx;
                boolean isInBottomEdge = yView > scrollInterface.getViewHeight() - mEdgeScrollThresholdPx;

                if (isInTopEdge) {
                    float distance = mEdgeScrollThresholdPx - yView;
                    float speedFactor = Math.min(1.0f, distance / mEdgeScrollThresholdPx);
                    float speed = mMaxScrollSpeedPxPerSecond * speedFactor;
                    deltaY = (int) (-speed / 60f); // 向上滚动
                } else if (isInBottomEdge) {
                    float distance = yView - (scrollInterface.getViewHeight() - mEdgeScrollThresholdPx);
                    float speedFactor = Math.min(1.0f, distance / mEdgeScrollThresholdPx);
                    float speed = mMaxScrollSpeedPxPerSecond * speedFactor;
                    deltaY = (int) (speed / 60f);  // 向下滚动
                }

                scrollInterface.doFrame(deltaY, mLastTouchX, mLastTouchY);

                mChoreographer.postFrameCallback(this);
            }
        };

        public EdgeScrollHelper(Context context, EdgeScrollInterface scrollInterface) {
            float density = context.getResources().getDisplayMetrics().density;
            mEdgeScrollThresholdPx = (int) (EDGE_SCROLL_THRESHOLD_DP * density + 0.5f);
            mMaxScrollSpeedPxPerSecond = MAX_SCROLL_SPEED_DP_PER_SECOND * density;
            mChoreographer = Choreographer.getInstance();
            this.scrollInterface = scrollInterface;
        }

        public boolean onTouchMove(float x, float y, int viewHeight) {
            mLastTouchX = x;
            mLastTouchY = y;

            // 仅检查垂直边缘（上下）
            boolean isInTopEdge    = y < mEdgeScrollThresholdPx;
            boolean isInBottomEdge = y > viewHeight - mEdgeScrollThresholdPx;
            boolean needEdgeScroll = isInTopEdge || isInBottomEdge;
            if (needEdgeScroll && !mInEdgeZone) {
                mInEdgeZone = true;
                mChoreographer.postFrameCallback(mEdgeScrollCallback);
            }
            return needEdgeScroll;
        }

        public void onTouchUpOrCancel() {
            if (mInEdgeZone) {
                mInEdgeZone = false;
                mChoreographer.removeFrameCallback(mEdgeScrollCallback);
            }
        }
    }
    private final EdgeScrollHelper mEdgeScrollHelper = new EdgeScrollHelper(getContext(), new EdgeScrollHelper.EdgeScrollInterface() {
        @Override
        public int getViewHeight() {
            return getHeight();
        }

        @Override
        public void doFrame(float deltaY, float touchX, float touchY) {
            int targetX = getCurrentScrollX();
            int targetY = (int) (getCurrentScrollY() + deltaY);
            updateStateForDrag(touchX, touchY, targetX, targetY);
        }
    });

    // 滚动条显示倍率阈值常量
    private static final float SCROLL_BAR_THRESHOLD_RATIO = 4.5f; // 内容超出视图4.5倍时显示滚动条
    private boolean mVerticalScrollBarPressed = false;
    private boolean mHorizontalScrollBarPressed = false;

    /** ==================== 语法高亮功能 ==================== */
    private String mLanguage = ""; // 当前语言
    private boolean mSyntaxHighlightEnable = true;
    private final SyntaxHighlighter mSyntaxHighlighter = new SyntaxHighlighter(getContext(), this::postInvalidate); // 语法高亮器

    // 当前行背景高亮
    private final Paint mCurrentLineHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG); // 当前行高亮背景绘制
    private boolean mHighlightCurrentLine = true; // 是否高亮当前行

    /** ==================== 搜索功能 ==================== */
    private static class SearchUtil {
        private static class SearchResult {
            int start, end;

            SearchResult(int start, int end) {
                this.start = start;
                this.end = end;
            }
        }
        private String mSearchQuery = "";
        private final List<SearchResult> mSearchResults = new ArrayList<>();
        private int mCurrentSearchIndex = -1;
        private boolean mCaseSensitive = false;
        private boolean mSearchActive = false;
        private boolean mWholeWord = false;
        private List<List<SearchResult>> mLineToSearchResults;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private Future<?> searchFuture;
        private final CustomEditView editView;

        private SearchUtil(CustomEditView editView) {
            this.editView = editView;
        }

        /** 设置搜索查询并执行搜索 */
        public void setSearchQuery(String query, boolean caseSensitive, boolean wholeWord) {
            if (query == null) query = "";

            mSearchQuery = query;
            mCaseSensitive = caseSensitive;
            mWholeWord = wholeWord;
            mSearchResults.clear();
            mCurrentSearchIndex = -1;
            mSearchActive = true;

            performSearch();
        }

        /** 重建行到搜索结果的映射 */
        private void rebuildLineToSearchResultsMap(List<SearchResult> searchResults) {
            int lineCount = editView.getLineCount();
            if (lineCount <= 0) {
                mLineToSearchResults = null;
                return;
            }
            // 初始化外层 List
            mLineToSearchResults = new ArrayList<>(lineCount);
            for (int i = 0; i < lineCount; i++) {
                mLineToSearchResults.add(new ArrayList<>());
            }
            // 遍历所有搜索结果，根据其 start/end 计算覆盖的行，并添加到对应行的列表中
            for (SearchResult result : searchResults) {
                int startLine = editView.getLineForOffset(result.start);
                if (startLine == -1) continue;
                int endLine = editView.getLineForOffset(result.end);
                if (endLine == -1) endLine = startLine;
                for (int line = startLine; line <= endLine; line++) {
                    if (line < lineCount) {
                        mLineToSearchResults.get(line).add(result);
                    }
                }
            }
        }

        /** 执行搜索，查找所有匹配项 */
        private void performSearch() {
            mSearchResults.clear();
            if (searchFuture != null && !searchFuture.isDone()) {
                searchFuture.cancel(true);
            }

            String text = editView.getText();
            if (mSearchQuery.isEmpty() || text == null || text.isEmpty()) {
                return;
            }

            // 在搜索开始前快照选中状态（这些值不会被后续修改影响）
            boolean hasSelection = editView.hasSelection();
            int selectionStart = editView.getSelectionStart();
            int selectionEnd = editView.getSelectionEnd();

            searchFuture = executor.submit(() -> {
                // 构建正则表达式
                String regex = Pattern.quote(mSearchQuery);
                if (mWholeWord) regex = "\\b" + regex + "\\b";
                int flags = mCaseSensitive ? 0 : Pattern.CASE_INSENSITIVE;
                Pattern pattern = Pattern.compile(regex, flags);
                Matcher matcher = pattern.matcher(text);

                int resultCount = 0;
                int currentIndex = -1;
                List<SearchResult> tempResults = new ArrayList<>();

                while (matcher.find()) {
                    int foundIndex = matcher.start();
                    int end = matcher.end();
                    tempResults.add(new SearchResult(foundIndex, end));
                    if (hasSelection && selectionStart == foundIndex && selectionEnd == end) {
                        currentIndex = resultCount;
                    }
                    resultCount++;
                }

                // 将结果同步到成员变量，并切换到 UI 线程完成后续处理
                if (!tempResults.isEmpty()) {
                    mSearchResults.addAll(tempResults);
                    int finalCurrentIndex = currentIndex;
                    // 重建行映射
                    rebuildLineToSearchResultsMap(tempResults);
                    editView.post(() -> {
                        // 确定当前选中的结果索引
                        if (finalCurrentIndex == -1) {
                            mCurrentSearchIndex = findClosestResultToCursor();
                        } else {
                            mCurrentSearchIndex = finalCurrentIndex;
                        }
                        // 若有选中区域，滚动到对应结果
                        if (hasSelection) scrollToSearchResult(mCurrentSearchIndex);
                        if (editView.textSearchInterface != null) {
                            editView.textSearchInterface.onUpdateSearchCount();
                        }
                    });
                } else {
                    // 无搜索结果，清除搜索状态（需在 UI 线程）
                    editView.post(this::clearSearch);
                }
            });
        }

        /**
         * 更新所有搜索结果的行号（当文本行数变化时调用，如切换自动换行/非自动换行时）
         * 只需重建行映射，因为行号变化但绝对偏移量不变
         */
        private void updateSearchResultLines() {
            if (!mSearchActive || mSearchResults.isEmpty()) {
                return;
            }
            rebuildLineToSearchResultsMap(mSearchResults);
        }

        /** 定位到下一个搜索结果 */
        public void findNext() {
            if (!mSearchActive || mSearchResults.isEmpty()) {
                return;
            }

            if (!editView.hasSelection()) {
                mCurrentSearchIndex = findNextResultFromCursor();
            } else {
                mCurrentSearchIndex = (mCurrentSearchIndex + 1) % mSearchResults.size();
            }
            scrollToSearchResult(mCurrentSearchIndex);
        }

        /** 定位到上一个搜索结果 */
        public void findPrevious() {
            if (!mSearchActive || mSearchResults.isEmpty()) {
                return;
            }

            if (!editView.hasSelection()) {
                mCurrentSearchIndex = findPreviousResultFromCursor();
            } else {
                mCurrentSearchIndex = (mCurrentSearchIndex - 1 + mSearchResults.size()) % mSearchResults.size();
            }
            scrollToSearchResult(mCurrentSearchIndex);
        }

        /** 找到光标位置之后的下一个搜索结果 */
        private int findNextResultFromCursor() {
            int cursorPosition = editView.mCursor.currentPosition();
            for (int i = 0; i < mSearchResults.size(); i++) {
                if (mSearchResults.get(i).start >= cursorPosition) {
                    return i;
                }
            }
            return 0;
        }

        /** 找到光标位置之前的上一个搜索结果 */
        private int findPreviousResultFromCursor() {
            int cursorPosition = editView.mCursor.currentPosition();
            for (int i = mSearchResults.size() - 1; i >= 0; i--) {
                if (mSearchResults.get(i).end <= cursorPosition) {
                    return i;
                }
            }
            return mSearchResults.size() - 1;
        }

        /** 找到距离光标最近的搜索结果 */
        private int findClosestResultToCursor() {
            if (mSearchResults.isEmpty()) {
                return 0;
            }
            int cursorPosition = editView.mCursor.currentPosition();
            int closestIndex = 0;
            int minDistance = Integer.MAX_VALUE;

            for (int i = 0; i < mSearchResults.size(); i++) {
                SearchResult result = mSearchResults.get(i);
                if (cursorPosition >= result.start && cursorPosition <= result.end) {
                    return i;
                }
                int distanceToStart = Math.abs(cursorPosition - result.start);
                int distanceToEnd = Math.abs(cursorPosition - result.end);
                int distance = Math.min(distanceToStart, distanceToEnd);
                if (distance < minDistance) {
                    minDistance = distance;
                    closestIndex = i;
                }
            }
            return closestIndex;
        }

        /** 滚动到指定的搜索结果 */
        private void scrollToSearchResult(int index) {
            if (index < 0 || index >= mSearchResults.size()) {
                return;
            }
            SearchResult result = mSearchResults.get(index);
            editView.post(() -> {
                editView.setSelection(result.start, result.end);
                editView.makeIndexVisible(result.end);
                editView.invalidate();
            });
        }

        /** 获取当前搜索结果信息 */
        public String getSearchStatus() {
            if (!mSearchActive || mSearchResults.isEmpty()) {
                return "无搜索结果";
            }
            return String.format(Locale.US, "%d/%d", mCurrentSearchIndex + 1, mSearchResults.size());
        }

        /** 清除搜索高亮 */
        public void clearSearch() {
            mSearchActive = false;
            mSearchQuery = "";
            mSearchResults.clear();
            mCurrentSearchIndex = -1;
            mLineToSearchResults = null;
            editView.post(()-> {
                if (editView.textSearchInterface != null) {
                    editView.textSearchInterface.onUpdateSearchCount();
                }
                editView.invalidate();
            });
        }

        /** 获取搜索结果数量 */
        public int getSearchResultCount() {
            return mSearchResults.size();
        }

        /** 判断是否有激活的搜索 */
        public boolean isSearchActive() {
            return mSearchActive;
        }

        /** 获取 lineIndex 内的搜索结果 */
        public List<SearchResult> getLineSearchResult(int lineIndex) {
            return (mLineToSearchResults != null && lineIndex < mLineToSearchResults.size())
                    ? mLineToSearchResults.get(lineIndex) : null;
        }

        public void localSearch(String fullText, int searchStart, int searchEnd, SearchResult oldCurrent) {
            // 1. 仅在受影响区间内重新搜索，合并结果
            String regex = Pattern.quote(mSearchQuery);
            if (mWholeWord) regex = "\\b" + regex + "\\b";
            int flags = mCaseSensitive ? 0 : Pattern.CASE_INSENSITIVE;
            Pattern pattern = Pattern.compile(regex, flags);
            Matcher matcher = pattern.matcher(fullText);

            // 使用 Map 按起始位置去重（起始位置唯一）
            Map<Integer, SearchResult> resultMap = new HashMap<>();
            for (SearchResult sr : mSearchResults) {
                resultMap.put(sr.start, sr);
            }
            while (matcher.find()) {
                int start = matcher.start();
                int end = matcher.end();
                // 只添加与受影响区间有重叠的新结果
                if (end > searchStart && start < searchEnd) {
                    resultMap.put(start, new SearchResult(start, end));
                }
            }

            mSearchResults.clear();
            mSearchResults.addAll(resultMap.values());
            mSearchResults.sort(Comparator.comparingInt(a -> a.start));

            // 2. 更新当前索引（尽量保留原选中的结果）
            if (mCurrentSearchIndex >= 0 && oldCurrent != null) {
                int newIndex = mSearchResults.indexOf(oldCurrent);
                mCurrentSearchIndex = (newIndex != -1) ? newIndex : findClosestResultToCursor();
            } else {
                mCurrentSearchIndex = findClosestResultToCursor();
            }

            // 3. 重建行映射并刷新界面
            rebuildLineToSearchResultsMap(mSearchResults);
            editView.post(()-> {
                if (editView.textSearchInterface != null) {
                    editView.textSearchInterface.onUpdateSearchCount();
                }
                editView.invalidate();
            });
        }

        /** 当文本插入时局部更新搜索结果（高效） */
        public void onInsert(int insertOffset, int insertLen) {
            if (!mSearchActive || mSearchQuery.isEmpty() || insertLen <= 0) {
                return;
            }
            // 1. 调整现有结果偏移，移除与插入区间重叠的结果
            List<SearchResult> keptResults = new ArrayList<>();
            for (SearchResult sr : mSearchResults) {
                if (sr.end <= insertOffset) {
                    // 完全在插入点之前，不变
                    keptResults.add(sr);
                } else if (sr.start >= insertOffset) {
                    // 完全在插入点之后，整体后移
                    sr.start += insertLen;
                    sr.end += insertLen;
                    keptResults.add(sr);
                }
                // 否则与插入区间重叠，丢弃（后续重新搜索）
            }
            mSearchResults.clear();
            mSearchResults.addAll(keptResults);

            // 2. 确定需要重新搜索的区间（插入点前后扩展一个单词边界长度，保证跨边界匹配）
            int wholeWordExtra = mWholeWord ? 1 : 0; // 简单扩展一个字符
            int searchStart = Math.max(0, insertOffset - wholeWordExtra);
            String fullText = editView.getText();
            if (fullText == null) fullText = "";
            int searchEnd = Math.min(fullText.length(), insertOffset + insertLen + wholeWordExtra);
            // 扩展至完整单词边界（如果开启全词匹配）
            if (mWholeWord && searchStart > 0 && Character.isLetterOrDigit(fullText.charAt(searchStart - 1))) {
                while (searchStart > 0 && Character.isLetterOrDigit(fullText.charAt(searchStart - 1))) searchStart--;
            }
            if (mWholeWord && searchEnd < fullText.length() && Character.isLetterOrDigit(fullText.charAt(searchEnd))) {
                while (searchEnd < fullText.length() && Character.isLetterOrDigit(fullText.charAt(searchEnd))) searchEnd++;
            }

            localSearch(fullText, searchStart, searchEnd, (mCurrentSearchIndex >= 0 && mCurrentSearchIndex < keptResults.size()) ?
                    keptResults.get(mCurrentSearchIndex) : null);
        }

        /** 当文本删除时局部更新搜索结果（高效） */
        public void onDelete(int deleteStart, int deleteEnd) {
            if (!mSearchActive || mSearchQuery.isEmpty()) {
                return;
            }
            int delLen = deleteEnd - deleteStart;
            if (delLen <= 0) {
                return;
            }

            // 1. 调整现有结果偏移，移除与删除区间重叠的结果
            List<SearchResult> keptResults = new ArrayList<>();
            for (SearchResult sr : mSearchResults) {
                if (sr.end <= deleteStart) {
                    // 完全在删除区间之前，不变
                    keptResults.add(sr);
                } else if (sr.start >= deleteEnd) {
                    // 完全在删除区间之后，整体前移
                    sr.start -= delLen;
                    sr.end -= delLen;
                    keptResults.add(sr);
                }
                // 与删除区间重叠则丢弃
            }
            mSearchResults.clear();
            mSearchResults.addAll(keptResults);

            // 2. 确定需要重新搜索的区间（删除区间前后扩展查询词长度及单词边界）
            String fullText = editView.getText();
            if (fullText == null) fullText = "";
            int expand = mSearchQuery.length() + 1; // 扩展长度
            int searchStart = Math.max(0, deleteStart - expand);
            int searchEnd = Math.min(fullText.length(), deleteEnd + expand);
            // 若开启全词匹配，扩展至完整单词边界
            if (mWholeWord) {
                while (searchStart > 0 && Character.isLetterOrDigit(fullText.charAt(searchStart - 1))) {
                    searchStart--;
                }
                while (searchEnd < fullText.length() && Character.isLetterOrDigit(fullText.charAt(searchEnd))) {
                    searchEnd++;
                }
            }

            localSearch(fullText, searchStart, searchEnd, (mCurrentSearchIndex >= 0 && mCurrentSearchIndex < keptResults.size()) ?
                    keptResults.get(mCurrentSearchIndex) : null);
        }

        /** 当文本替换时局部更新搜索结果（高效） */
        public void onReplace(int replaceStart, int replaceEnd, int newLen) {
            if (!mSearchActive || mSearchQuery.isEmpty() || newLen < 0) {
                return;
            }
            int oldLen = replaceEnd - replaceStart;
            int delta = newLen - oldLen;

            // 1. 调整现有结果偏移，移除与替换区间重叠的结果
            List<SearchResult> keptResults = new ArrayList<>();
            for (SearchResult sr : mSearchResults) {
                if (sr.end <= replaceStart) {
                    // 完全在替换区间之前，不变
                    keptResults.add(sr);
                } else if (sr.start >= replaceEnd) {
                    // 完全在替换区间之后，整体偏移
                    sr.start += delta;
                    sr.end += delta;
                    keptResults.add(sr);
                }
                // 与替换区间重叠则丢弃（内容已变）
            }
            mSearchResults.clear();
            mSearchResults.addAll(keptResults);

            // 2. 确定需要重新搜索的区间（替换区间前后扩展查询词长度及单词边界）
            String fullText = editView.getText();
            if (fullText == null) fullText = "";
            int expand = mSearchQuery.length() + 1;
            int searchStart = Math.max(0, replaceStart - expand);
            int searchEnd = Math.min(fullText.length(), replaceStart + newLen + expand);
            // 若开启全词匹配，扩展至完整单词边界
            if (mWholeWord) {
                while (searchStart > 0 && Character.isLetterOrDigit(fullText.charAt(searchStart - 1))) {
                    searchStart--;
                }
                while (searchEnd < fullText.length() && Character.isLetterOrDigit(fullText.charAt(searchEnd))) {
                    searchEnd++;
                }
            }

            localSearch(fullText, searchStart, searchEnd, (mCurrentSearchIndex >= 0 && mCurrentSearchIndex < keptResults.size()) ?
                    keptResults.get(mCurrentSearchIndex) : null);
        }
    }
    private final SearchUtil mSearchUtil = new SearchUtil(this);
    private final Paint mSearchHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public interface textChangedInterface {
        void afterChanged();
    }
    public interface textSearchInterface {
        void onSearchActive(String searchText);
        void onUpdateSearchCount();
    }
    public interface cursorPositionChangedInterface {
        void afterChanged(int lineIndex, int cursorPositionInLine, boolean hasSelection, int selectionCount);
    }

    public void setTextChangeInterface(textChangedInterface changeInterface) {
        this.textChangedInterface = changeInterface;
    }
    public void setTextSearchInterface(textSearchInterface searchInterface) {
        this.textSearchInterface = searchInterface;
    }
    public void setCursorPositionChangeInterface(cursorPositionChangedInterface changeInterface, boolean updatePosition) {
        this.cursorPositionChangedInterface = changeInterface;
        if (updatePosition) this.mCursor.updatePosition();
    }
    public void notifyTextChangeInterface() {
        if (textChangedInterface != null) textChangedInterface.afterChanged();
    }

    private textChangedInterface textChangedInterface; // 更新重做/恢复栈可用状态接口
    private textSearchInterface textSearchInterface; // 更新搜索状态接口
    private cursorPositionChangedInterface cursorPositionChangedInterface; // 光标位置更新接口

    /**
     * 可见字符信息封装类
     */
    private static class VisibleCharInfo {
        int visibleStart;          // 全局起始索引
        int visibleEnd;            // 全局结束索引
        float baseOffsetX;         // 可见部分起始字符的累积宽度（用于计算绘制 X 坐标）
        float[] cumulativeWidths;  // 整行字符的累积宽度数组（长度为行字符数+1）
    }
    private final VisibleCharInfo visibleCharInfo = new VisibleCharInfo();

    /** 放大镜类 */
    public static class CustomMagnifier {
        // 放大镜配置
        private static final float MAGNIFIER_BASE_RADIUS = 80f;
        private static final float MAGNIFIER_ZOOM = 1.5f; // 放大倍数
        private final int MAGNIFIER_WIDTH; // 宽度
        private final int MAGNIFIER_HEIGHT; // 高度
        private static final int MAGNIFIER_CORNER_RADIUS = 10; // 矩形圆角半径
        private static final int SHADOW_SIZE = 10; // 阴影大小
        private final int SHADOW_COLOR; // 半透明黑色阴影
        private final int BACKGROUND_COLOR; // canvas背景颜色

        // 视图引用
        private final CustomEditView mEditView;

        // WindowManager相关
        private final ImageView mMagnifierView;
        private final WindowManager mWindowManager;
        private final Handler mHandler;
        private boolean mIsShowing = false;

        public CustomMagnifier(CustomEditView editView) {
            mEditView = editView;
            mHandler = new Handler(Looper.getMainLooper());
            Context context = editView.getContext();
            BACKGROUND_COLOR = ContextCompat.getColor(context, R.color.code_editor_background_color);
            SHADOW_COLOR = ContextCompat.getColor(context, R.color.magnifier_shadow_color);
            mWindowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);

            mMagnifierView = new ImageView(context);
            mMagnifierView.setScaleType(ImageView.ScaleType.FIT_XY);

            // 获取屏幕密度
            float mDensity = context.getResources().getDisplayMetrics().density;

            // 根据屏幕密度动态计算放大镜尺寸
            int magnifierWidth = (int) (MAGNIFIER_BASE_RADIUS * 1.5 * mDensity);
            int magnifierHeight = (int) (MAGNIFIER_BASE_RADIUS * 0.6 * mDensity);

            // 确保最小尺寸
            MAGNIFIER_WIDTH = Math.max(magnifierWidth, 180); // 最小宽度180px
            MAGNIFIER_HEIGHT = Math.max(magnifierHeight, 90); // 最小高度90px

            // 设置圆角
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mMagnifierView.setClipToOutline(true);
            }
        }

        /**
         * 显示放大镜
         */
        public void show(float x, float y, float offsetY) {
            if (mEditView == null || !mEditView.isShown()) {
                return;
            }

            mHandler.removeCallbacksAndMessages(null);

            // 捕获放大区域内容
            Bitmap magnifiedBitmap = captureMagnifierArea(x, y, offsetY);
            if (magnifiedBitmap != null) {
                // 显示放大镜
                showMagnifierWindow(magnifiedBitmap, x, y, offsetY);
            }
        }

        /**
         * 捕获放大区域
         */
        private Bitmap captureMagnifierArea(float centerX, float centerY, float offsetY) {
            try {
                // 计算捕获区域（放大前的区域）, 固定捕获区域大小为完整大小
                int actualWidth = (int) (MAGNIFIER_WIDTH / MAGNIFIER_ZOOM);
                int actualHeight = (int) (MAGNIFIER_HEIGHT / MAGNIFIER_ZOOM);

                // 计算捕获区域的初始位置（以触摸点为中心）
                float left = centerX - actualWidth / 2f;
                float top = centerY - actualHeight / 2f;

                if (top < 0) {
                    top = 0;
                } else if (top + actualHeight > mEditView.getHeight()) {
                    top = mEditView.getHeight() - actualHeight;
                }

                // 确保top非负
                top = Math.max(0, top);

                // 如果视图大小不足以容纳整个捕获区域，调整捕获区域大小
                if (mEditView.getWidth() < actualWidth) {
                    actualWidth = mEditView.getWidth();
                    left = 0;
                }

                if (mEditView.getHeight() < actualHeight) {
                    actualHeight = mEditView.getHeight();
                    top = 0;
                }

                if (actualWidth <= 0 || actualHeight <= 0) {
                    return null;
                }

                // 创建Bitmap并绘制内容
                Bitmap captureBitmap = createCaptureBitmap(actualWidth, actualHeight, left, top, offsetY);

                // 创建放大后的Bitmap
                return createMagnifiedBitmap(captureBitmap);

            } catch (Exception e) {
                return null;
            }
        }

        /**
         * 创建捕获区域的Bitmap
         */
        private Bitmap createCaptureBitmap(int width, int height, float left, float top, float offsetY) {
            Bitmap captureBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(captureBitmap);

            // 设置背景颜色
            canvas.drawColor(BACKGROUND_COLOR);

            // 计算绘制到Bitmap的偏移
            float drawLeft = left + mEditView.getCurrentScrollX();
            float drawTop = top + offsetY + mEditView.getCurrentScrollY();
            canvas.translate(-drawLeft, -drawTop);

            // 绘制可见行
            mEditView.drawVisibleLines(canvas);

            return captureBitmap;
        }

        /**
         * 创建放大后的Bitmap
         */
        private Bitmap createMagnifiedBitmap(Bitmap captureBitmap) {
            // 创建放大后的Bitmap（包含阴影的空间）
            Bitmap magnifiedBitmap = Bitmap.createBitmap(MAGNIFIER_WIDTH + SHADOW_SIZE * 2,
                    MAGNIFIER_HEIGHT + SHADOW_SIZE * 2, Bitmap.Config.ARGB_8888
            );
            Canvas magnifiedCanvas = new Canvas(magnifiedBitmap);

            // 创建圆角矩形路径，用于阴影和内容
            RectF shadowRect = new RectF(SHADOW_SIZE, SHADOW_SIZE, SHADOW_SIZE + MAGNIFIER_WIDTH, SHADOW_SIZE + MAGNIFIER_HEIGHT);

            // 绘制阴影
            Paint shadowPaint = new Paint();
            shadowPaint.setColor(SHADOW_COLOR);
            shadowPaint.setAntiAlias(true);

            // 设置阴影效果（使用模糊效果模拟阴影）
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                shadowPaint.setMaskFilter(new BlurMaskFilter(SHADOW_SIZE, BlurMaskFilter.Blur.NORMAL));
            }

            // 先绘制阴影
            magnifiedCanvas.drawRoundRect(shadowRect, MAGNIFIER_CORNER_RADIUS, MAGNIFIER_CORNER_RADIUS, shadowPaint);

            // 放大绘制内容
            if (captureBitmap.getWidth() > 0 && captureBitmap.getHeight() > 0) {
                Rect srcRect = new Rect(0, 0, captureBitmap.getWidth(), captureBitmap.getHeight());

                // 计算目标矩形，使内容居中（考虑阴影偏移）
                int offsetX = (int) (SHADOW_SIZE + (MAGNIFIER_WIDTH - captureBitmap.getWidth() * MAGNIFIER_ZOOM) / 2);
                int offsetY = (int) (SHADOW_SIZE + (MAGNIFIER_HEIGHT - captureBitmap.getHeight() * MAGNIFIER_ZOOM) / 2);
                Rect dstRect = new Rect(offsetX, offsetY, (int) (offsetX + captureBitmap.getWidth() * MAGNIFIER_ZOOM),
                        (int) (offsetY + captureBitmap.getHeight() * MAGNIFIER_ZOOM)
                );

                Paint paint = new Paint();
                paint.setFilterBitmap(true);
                paint.setAntiAlias(true);

                // 创建圆角矩形路径，内容也需要圆角
                Path path = new Path();
                path.addRoundRect(new RectF(dstRect), MAGNIFIER_CORNER_RADIUS, MAGNIFIER_CORNER_RADIUS, Path.Direction.CW);

                magnifiedCanvas.save();
                magnifiedCanvas.clipPath(path);
                magnifiedCanvas.drawBitmap(captureBitmap, srcRect, dstRect, paint);
                magnifiedCanvas.restore();
            }

            captureBitmap.recycle();
            return magnifiedBitmap;
        }

        /**
         * 显示放大镜窗口
         */
        private void showMagnifierWindow( Bitmap bitmap, float screenX, float screenY, float offsetY) {
            mMagnifierView.setImageBitmap(bitmap);

            // 获取 EditView 在屏幕上的位置
            int[] location = new int[2];
            mEditView.getLocationInWindow(location);
            screenX = location[0] + screenX;
            screenY = location[1] + screenY + offsetY;

            // 计算放大镜窗口的尺寸（包括阴影）
            int windowWidth = MAGNIFIER_WIDTH + SHADOW_SIZE * 2;
            int windowHeight = MAGNIFIER_HEIGHT + SHADOW_SIZE * 2;

            // 计算初始位置，使放大镜底部中心对准目标点（考虑阴影大小）
            int x = (int) (screenX - windowWidth / 2f);
            int y = (int) Math.max(0, Math.min(screenY - windowHeight,
                    mEditView.getHeight()) - mEditView.getLineHeight() * MAGNIFIER_ZOOM);

            if (!mIsShowing) {
                try {
                    WindowManager.LayoutParams params = new WindowManager.LayoutParams(windowWidth, windowHeight,
                            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                            PixelFormat.TRANSLUCENT
                    );

                    params.gravity = Gravity.TOP | Gravity.START;
                    params.x = x;
                    params.y = y;

                    // 关键：设置 token 为 EditView 所在窗口的 token
                    if (mEditView.getWindowToken() != null) {
                        params.token = mEditView.getWindowToken();
                    }

                    mWindowManager.addView(mMagnifierView, params);
                    mIsShowing = true;
                } catch (Exception e) {
                    // 处理异常
                }
            } else {
                // 更新位置
                try {
                    WindowManager.LayoutParams params = (WindowManager.LayoutParams) mMagnifierView.getLayoutParams();
                    params.x = x;
                    params.y = y;
                    mWindowManager.updateViewLayout(mMagnifierView, params);
                } catch (Exception e) {
                    // 处理异常
                }
            }

            // 自动隐藏（防止内存泄漏）
            mHandler.postDelayed(this::dismiss, 5000);
        }

        /**
         * 隐藏放大镜
         */
        public void dismiss() {
            mHandler.removeCallbacksAndMessages(null);

            if (mIsShowing) {
                try {
                    mWindowManager.removeView(mMagnifierView);
                    mIsShowing = false;
                } catch (Exception e) {
                    // 忽略异常
                }
            }
        }

    }
    private CustomMagnifier mCustomMagnifier;
    private boolean mMagnifierEnabled = true;

    /** 浮动菜单 */
    private PopupWindow functionMenuWindow;
    private static final SparseIntArray MENU_ICON = new SparseIntArray();

    static {
        MENU_ICON.put(0, R.drawable.ic_select_all);   // 全选
        MENU_ICON.put(1, R.drawable.ic_paste);        // 粘贴
        MENU_ICON.put(2, R.drawable.ic_copy);         // 复制
        MENU_ICON.put(3, R.drawable.ic_cut);          // 剪切
        MENU_ICON.put(4, R.drawable.ic_search);       // 搜索
        MENU_ICON.put(5, R.drawable.ic_text_edit);       // 搜索
    }

    public static class LineInfo {
        public int start;      // 行起始位置
        public int end;        // 行结束位置
        public float width;    // 行宽度
        public float top;      // 行顶部位置
        public float bottom;   // 行底部位置

        public LineInfo(int start, int end, float width, float top, float bottom) {
            this.start = start;
            this.end = end;
            this.width = width;
            this.top = top;
            this.bottom = bottom;
        }

    }

    /** 光标控制类 */
    public static class CustomCursor {
        private int position = 0;     // 光标字符索引
        private int lastPosition = 0;       // 光标上个位置索引
        private int firstPositionAfterTextChanged = 0; // 文本改变后光标字符首个索引
        private int line = 0;    // 光标所在行
        private float offsetX = 0;      // 光标所在行水平位移量
        public interface CursorInterface {
            int getLineForOffset(int lineIndex, int offset);
            void afterCursorPositionChanged(int lineIndex, int cursorPosition);
        }
        private final CursorInterface cursorInterface;

        public CustomCursor(CursorInterface cursorInterface) {
            this.cursorInterface = cursorInterface;
        }
        public void updatePositionBy(int move) {
            if (move != 0) {
                updatePosition(this.position + move);
            }
        }
        public void updatePosition() {
            updatePosition(this.position, cursorInterface.getLineForOffset(this.line, this.position));
        }
        public void updatePosition(int newPosition) {
            updatePosition(newPosition, cursorInterface.getLineForOffset(this.line, newPosition));
        }
        public void updatePosition(int newPosition, int newLine) {
            this.lastPosition = this.position;
            this.position = newPosition;
            this.line = newLine;
            cursorInterface.afterCursorPositionChanged(newLine, newPosition);
        }
        public void updateFirstPositionAfterTextChanged() {
            this.firstPositionAfterTextChanged = this.position;
        }
        public void updateOffsetX(float offsetX) {
            this.offsetX = offsetX;
        }
        public int currentPosition() {
            return position;
        }
        public int lastTextChangedPosition() {
            return firstPositionAfterTextChanged;
        }
        public int currentLine() {
            return line;
        }
        public float currentOffsetX() {
            return this.offsetX;
        }
        public void reset() {
            this.position = 0;
            this.lastPosition = 0;
            this.firstPositionAfterTextChanged = 0;
            this.line = 0;
            this.offsetX = 0;
        }
        public void set(CustomCursor cursor) {
            if (cursor == null) return;
            this.position = cursor.position;
            this.lastPosition = cursor.lastPosition;
            this.firstPositionAfterTextChanged = cursor.firstPositionAfterTextChanged;
            this.line = cursor.line;
            this.offsetX = cursor.offsetX;
            cursorInterface.afterCursorPositionChanged(line, position);
        }
    }

    /** 文本绘制、长度测量 */
    public static class CustomPaint extends Paint {
        private static int tabWidth = 4; // 制表符宽度

        // 字符宽度缓存
        private final float[] charWidthCache = new float[65536];
        private final boolean[] charWidthCached = new boolean[65536];

        // 临时缓冲区
        private final char[] tempBuffer = new char[10];
        private final float[] tempWidths = new float[4];
        // 用于自动换行测量的临时缓冲区
        private final char[] autoBreakBuffer = new char[4];

        public CustomPaint(int flags) {
            super(flags);
        }

        @Override
        public void setTextSize(float textSize) {
            super.setTextSize(textSize);
            clearCache();
        }

        // 测量单个字符（考虑缓存）
        public float measureChar(char ch) {
            // 检查是否已缓存
            if (charWidthCached[ch]) {
                return charWidthCache[ch];
            }

            // 测量并缓存
            tempBuffer[0] = ch;
            float width = super.measureText(tempBuffer, 0, 1);
            charWidthCache[ch] = width;
            charWidthCached[ch] = true;

            return width;
        }

        public float measureText(char[] text) {
            if (text == null || text.length == 0) {
                return 0;
            }
            return measureText(text, 0, text.length);
        }

        @Override
        public float measureText(char[] text, int index, int count) {
            if (text == null || text.length == 0) {
                return 0;
            }
            return super.measureText(text, index, count);
        }

        @Override
        public float measureText(String text) {
            if (text == null || text.isEmpty()) {
                return 0;
            }
            return super.measureText(text);
        }

        // 测量文本（逐字符测量，支持特殊字符处理）
        public float measureTextVerbatim(char[] text) {
            return measureTextVerbatim(text, 0, text != null ? text.length : 0);
        }

        public float measureTextVerbatim(char[] text, int start, int end) {
            if (text == null || start < 0 || end > text.length || start >= end) {
                return 0;
            }

            float totalWidth = 0;
            // 空格宽度缓存
            float spaceWidth = 0;

            for (int i = start; i < end; i++) {
                char ch = text[i];

                // 处理制表符
                if (ch == '\t') {
                    // 测量空格宽度（如果还没测量过）
                    if (spaceWidth <= 0) spaceWidth = measureChar(' ');
                    totalWidth += spaceWidth * tabWidth;
                }
                // 处理emoji起始字符
                else if (isEmojiStartChar(ch)) {
                    // 尝试处理可能的4字符emoji序列
                    if (i + 4 <= end) {
                        // 填充临时数组
                        System.arraycopy(text, i, tempBuffer, 0, 4);

                        // 获取4个字符的宽度
                        super.getTextWidths(tempBuffer, 0, 4, tempWidths);

                        // 如果第一个字符有宽度，后面三个为0，则可能是单个emoji字符
                        if (tempWidths[0] > 0 && tempWidths[1] == 0 && tempWidths[2] == 0 && tempWidths[3] == 0) {
                            totalWidth += tempWidths[0];
                            // 缓存这4个字符的宽度
                            for (int k = 0; k < 4; k++) {
                                char emojiChar = text[i + k];
                                if (!charWidthCached[emojiChar]) {
                                    charWidthCache[emojiChar] = tempWidths[k];
                                    charWidthCached[emojiChar] = true;
                                }
                            }
                            i += 3; // 跳过后面3个字符
                            continue;
                        }
                    }

                    // 如果不是4字符emoji，处理2字符的代理对
                    int commitEnd = Math.min(end, i + 2);
                    int len = commitEnd - i;

                    // 测量代理对
                    float pairWidth;
                    if (len == 2) {
                        // 使用字符数组测量
                        pairWidth = super.measureText(text, i, len);
                    } else {
                        // 只有一个字符
                        pairWidth = measureChar(ch);
                    }
                    totalWidth += pairWidth;

                    // 缓存代理对中的每个字符
                    for (int k = 0; k < len; k++) {
                        char emojiChar = text[i + k];
                        if (!charWidthCached[emojiChar]) {
                            // 对于代理对字符，我们缓存一个特殊值
                            charWidthCache[emojiChar] = -1;
                            charWidthCached[emojiChar] = true;
                        }
                    }

                    i += len - 1; // 跳过代理对中的第二个字符
                }
                // 普通字符
                else {
                    totalWidth += measureChar(ch);
                }
            }

            return totalWidth;
        }

        // 自动换行测量：获取下一个字符（或字符序列）的宽度, 返回一个数组：[宽度, 字符数]
        public float[] measureNextGrapheme(char[] text, int startIndex, int textLength) {
            if (text == null || textLength <= 0) {
                return new float[]{0, 0};
            }

            float[] result = new float[2]; // result[0] = 宽度, result[1] = 字符数

            if (startIndex >= textLength) {
                result[0] = 0;
                result[1] = 0;
                return result;
            }

            char ch = text[startIndex];

            // 处理制表符
            if (ch == '\t') {
                result[0] = measureChar(' ') * tabWidth;
                result[1] = 1;
                return result;
            }

            // 处理emoji起始字符
            if (isEmojiStartChar(ch)) {
                // 尝试处理可能的4字符emoji序列
                if (startIndex + 4 <= textLength) {
                    // 填充临时数组
                    System.arraycopy(text, startIndex, autoBreakBuffer, 0, 4);
                    // 获取4个字符的宽度
                    super.getTextWidths(autoBreakBuffer, 0, 4, tempWidths);

                    // 如果第一个字符有宽度，后面三个为0，则可能是单个emoji字符
                    if (tempWidths[0] > 0 && tempWidths[1] == 0 && tempWidths[2] == 0 && tempWidths[3] == 0) {
                        result[0] = tempWidths[0];
                        result[1] = 4;

                        // 缓存这4个字符的宽度
                        for (int k = 0; k < 4; k++) {
                            char emojiChar = text[startIndex + k];
                            if (!charWidthCached[emojiChar]) {
                                charWidthCache[emojiChar] = tempWidths[k];
                                charWidthCached[emojiChar] = true;
                            }
                        }

                        return result;
                    }
                }

                // 如果不是4字符emoji，尝试处理2字符的代理对
                if (startIndex + 2 <= textLength) {
                    char nextChar = text[startIndex + 1];
                    if (Character.isLowSurrogate(nextChar)) {
                        // 这是一个代理对
                        autoBreakBuffer[0] = ch;
                        autoBreakBuffer[1] = nextChar;
                        result[0] = super.measureText(autoBreakBuffer, 0, 2);
                        result[1] = 2;

                        // 缓存代理对中的每个字符
                        if (!charWidthCached[ch]) {
                            charWidthCache[ch] = -1;
                            charWidthCached[ch] = true;
                        }
                        if (!charWidthCached[nextChar]) {
                            charWidthCache[nextChar] = -1;
                            charWidthCached[nextChar] = true;
                        }

                        return result;
                    }
                }
            }

            // 普通字符
            result[0] = measureChar(ch);
            result[1] = 1;
            return result;
        }

        // 清除缓存（当字体大小改变时调用）
        public void clearCache() {
            for (int i = 0; i < charWidthCached.length; i++) {
                charWidthCached[i] = false;
                charWidthCache[i] = 0;
            }
        }

        // 判断是否是emoji起始字符
        private boolean isEmojiStartChar(char ch) {
            return ch == 0xd83c || ch == 0xd83d || ch == 0xd83e;
        }

    }

    /** 维护文本内容、行数统计和最长行信息 */
    public static class TextLines {
        private final CustomEditView editView;
        private final StringBuilder mText = new StringBuilder();
        private final List<LineInfo> mLinesInfo = new ArrayList<>(); // 按行存储的数据
        private int mWidestLineIndex = 0;  // 最长行索引
        private final BreakIterator mBreakIterator = BreakIterator.getCharacterInstance();

        public TextLines(CustomEditView editView) {
            this.editView = editView;
        }

        public void replace(int start, int end, String str) {
            mText.replace(start, end, str);

            // 完全重新计算
            if (editView.isAutoLineBreak()) {
                recalculateAllLinesWithAutoBreak();
            } else {
                recalculateAllLines();
            }

            // 更新最长行索引
            updateWidestLineIndex();
        }

        /** 从索引index插入文本str */
        public void insert(int index, String str) {
            mText.insert(index, str);
            if (editView.isAutoLineBreak()) {
                updateLinesAfterInsertWithAutoBreak(index, str);
            } else {
                updateLinesAfterInsert(index, str);
            }
        }

        /** 删除区间 [start, end) */
        public void delete(int start, int end) {
            String deletedText = mText.substring(start, end);
            mText.delete(start, end);

            if (editView.isAutoLineBreak()) {
                // 优化：局部更新，而不是重新计算所有行
                updateLinesAfterDeleteWithAutoBreak(start, end - start, deletedText);
            } else {
                updateLinesAfterDelete(start, end - start, deletedText);
            }
        }

        /** 自动换行模式下的删除优化实现 */
        private void updateLinesAfterDeleteWithAutoBreak(int deleteStart, int deleteLength, String deletedText) {
            // 1. 找到受影响的起始和结束行
            int affectedStartLine = -1;
            int affectedEndLine = -1;

            // 查找包含删除起始位置的行
            for (int i = 0; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                if (deleteStart >= line.start && deleteStart <= line.end) {
                    affectedStartLine = i;
                    break;
                }
            }

            // 查找包含删除结束位置的行
            int deleteEnd = deleteStart + deleteLength;
            for (int i = mLinesInfo.size() - 1; i >= 0; i--) {
                LineInfo line = mLinesInfo.get(i);
                if (deleteEnd >= line.start && deleteEnd <= line.end) {
                    affectedEndLine = i;
                    break;
                }
            }

            // 如果没有找到受影响的行，说明是空文本
            if (affectedStartLine == -1 || affectedEndLine == -1) {
                recalculateAllLinesWithAutoBreak();
                return;
            }

            // 2. 扩展分析范围：找到起始原始行的第一个片段和结束原始行的最后一个片段
            int expandedStartLine = affectedStartLine;
            int expandedEndLine = affectedEndLine;

            // 向前查找，找到起始原始行的第一个片段
            while (expandedStartLine > 0 && !mIsOriginalLineStart[expandedStartLine]) {
                expandedStartLine--;
            }

            // 向后查找，找到结束原始行的最后一个片段
            int endOriginalLineNumber = mOriginalLineNumbers[affectedEndLine];
            while (expandedEndLine < mLinesInfo.size() - 1 && mOriginalLineNumbers[expandedEndLine + 1] == endOriginalLineNumber) {
                expandedEndLine++;
            }

            // 3. 计算删除的文本中包含多少换行符
            int deletedNewlines = 0;
            for (int i = 0; i < deletedText.length(); i++) {
                if (deletedText.charAt(i) == '\n') {
                    deletedNewlines++;
                }
            }

            // 4. 获取删除前的行号映射信息
            int startLineOriginalNumber = mOriginalLineNumbers[expandedStartLine];
            boolean startLineIsOriginalStart = mIsOriginalLineStart[expandedStartLine];

            // 5. 构建需要重新分析的文本区域
            StringBuilder regionText = new StringBuilder();
            int regionStart = mLinesInfo.get(expandedStartLine).start;

            // 获取扩展区域的结束位置
            LineInfo lastLineInExpandedRegion = mLinesInfo.get(expandedEndLine);

            // 添加扩展区域在删除点之前的部分
            LineInfo firstLineInExpandedRegion = mLinesInfo.get(expandedStartLine);
            if (deleteStart > firstLineInExpandedRegion.start) {
                regionText.append(mText.substring(firstLineInExpandedRegion.start, deleteStart));
            }

            // 添加扩展区域在删除点之后的部分
            if (deleteEnd < lastLineInExpandedRegion.end) {
                int adjustedDeleteEnd = deleteEnd - deleteLength;
                regionText.append(mText.substring(adjustedDeleteEnd, lastLineInExpandedRegion.end - deleteLength));
            }

            // 6. 从mLinesInfo中移除扩展区域的所有行
            int removedLineCount = expandedEndLine - expandedStartLine + 1;
            if (expandedEndLine >= expandedStartLine) {
                mLinesInfo.subList(expandedStartLine, expandedEndLine + 1).clear();
            }

            // 7. 重新分析扩展区域的文本
            int remainingRegionStart = regionStart;
            float lineHeight = editView.getLineHeight();

            List<LineInfo> newLines = new ArrayList<>();
            List<Integer> newOriginalLineNumbers = new ArrayList<>();
            List<Boolean> newIsOriginalLineStart = new ArrayList<>();

            // 获取布局宽度
            int mLayoutWidth = editView.recalculateLayoutWidth();
            char[] regionChars = regionText.toString().toCharArray();
            int regionLength = regionChars.length;
            int regionIndex = 0;

            // 关键修复：处理原始行号
            int currentOriginalLineNumber = startLineOriginalNumber;
            boolean isFirstLineOfSegment = startLineIsOriginalStart;

            // 如果删除包含了换行符，需要调整原始行号
            if (deletedNewlines > 0) {
                // 删除跨越了多个原始行，需要重新计算原始行号
                // 找到删除后受影响区域后面的第一个行的原始行号
                int nextLineIndex = expandedStartLine + removedLineCount;
                if (nextLineIndex < mOriginalLineNumbers.length) {
                    int nextLineOriginalNumber = mOriginalLineNumbers[nextLineIndex];
                    // 使用最小的原始行号
                    currentOriginalLineNumber = Math.min(startLineOriginalNumber, nextLineOriginalNumber);
                }
            }

            // 处理空文本的情况
            if (regionLength == 0) {
                // 如果删除后没有文本，创建一个空行
                // 使用乘法计算top和bottom
                float top = expandedStartLine * lineHeight;
                float bottom = (expandedStartLine + 1) * lineHeight;

                LineInfo emptyLine = new LineInfo(regionStart, regionStart, 0, top, bottom);

                newLines.add(emptyLine);
                newOriginalLineNumbers.add(currentOriginalLineNumber);
                newIsOriginalLineStart.add(isFirstLineOfSegment);
            } else {
                // 逐段处理文本
                while (regionIndex < regionLength) {
                    // 查找下一个换行符或行尾
                    int lineEnd = regionIndex;
                    float currentWidth = 0;
                    boolean foundNewline = false;

                    while (lineEnd < regionLength) {
                        if (regionChars[lineEnd] == '\n') {
                            foundNewline = true;
                            break;
                        }

                        float[] clusterInfo = editView.getTextPaint().measureNextGrapheme(regionChars, lineEnd, regionLength);
                        float clusterWidth = clusterInfo[0];
                        int clusterCharCount = (int) clusterInfo[1];

                        if (clusterCharCount == 0) {
                            break;
                        }

                        // 如果添加下一个字符会超出宽度，则停止（除非这是第一个字符）
                        if (currentWidth + clusterWidth > mLayoutWidth && lineEnd > regionIndex) {
                            break;
                        }

                        currentWidth += clusterWidth;
                        lineEnd += clusterCharCount;
                    }

                    if (lineEnd == regionIndex && !foundNewline) {
                        // 至少一个字符
                        lineEnd++;
                    }

                    // 调整断点：避免在单词中间断开
                    if (lineEnd < regionLength && regionChars[lineEnd] != '\n' && !Character.isWhitespace(regionChars[lineEnd - 1])) {
                        int adjustedEnd = findBreakPoint(regionChars, regionIndex, lineEnd, regionLength);
                        if (adjustedEnd > regionIndex && adjustedEnd <= regionLength) {
                            lineEnd = adjustedEnd;
                        }
                    }

                    // 提取行文本
                    int lineLength = lineEnd - regionIndex;
                    char[] lineText = new char[lineLength];
                    System.arraycopy(regionChars, regionIndex, lineText, 0, lineLength);

                    // 测量行宽度
                    float lineWidth = editView.getTextPaint().measureTextVerbatim(lineText, 0, lineLength);

                    // 使用乘法计算top和bottom
                    int lineIndex = expandedStartLine + newLines.size();
                    float top = lineIndex * lineHeight;
                    float bottom = (lineIndex + 1) * lineHeight;

                    // 创建新行信息
                    LineInfo newLine = new LineInfo(remainingRegionStart, remainingRegionStart + lineLength, lineWidth,
                            top, bottom
                    );

                    newLines.add(newLine);
                    newOriginalLineNumbers.add(currentOriginalLineNumber);
                    newIsOriginalLineStart.add(isFirstLineOfSegment);

                    // 更新状态：如果这是当前原始行的第一行，下一行就不是原始行起始了
                    if (isFirstLineOfSegment) {
                        isFirstLineOfSegment = false;
                    }

                    remainingRegionStart += lineLength;
                    regionIndex = lineEnd;

                    // 处理换行符（开始新的原始行）
                    if (foundNewline && regionIndex < regionLength && regionChars[regionIndex] == '\n') {
                        // 跳过换行符，开始新的原始行
                        remainingRegionStart++;
                        regionIndex++;
                        currentOriginalLineNumber++;
                        isFirstLineOfSegment = true;
                    }
                }
            }

            // 8. 将新行插入到mLinesInfo中
            mLinesInfo.addAll(expandedStartLine, newLines);

            // 9. 更新受影响区域之后的所有行的start、end、top、bottom
            int lineCountDiff = newLines.size() - removedLineCount;

            // 更新受影响区域之后的行
            for (int i = expandedStartLine + newLines.size(); i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                line.start -= deleteLength;
                line.end -= deleteLength;

                // 使用乘法重新计算top和bottom
                float top = i * lineHeight;
                float bottom = (i + 1) * lineHeight;
                line.top = top;
                line.bottom = bottom;
            }

            // 10. 更新行号映射
            updateLineNumberMappings(expandedStartLine, newOriginalLineNumbers, newIsOriginalLineStart, lineCountDiff, deletedNewlines, false);

            // 11. 重新计算最长行索引
            updateWidestLineIndex();
        }

        /** 自动换行模式下的插入优化实现 */
        private void updateLinesAfterInsertWithAutoBreak(int insertIndex, String insertedText) {
            // 1. 找到插入点所在的行
            int affectedLine = -1;
            for (int i = 0; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                if (insertIndex >= line.start && insertIndex <= line.end) {
                    affectedLine = i;
                    break;
                }
            }

            // 如果没有找到受影响的行，说明是空文本或者插入在末尾
            if (affectedLine == -1) {
                recalculateAllLinesWithAutoBreak();
                return;
            }

            // 2. 找到插入点所在原始行的第一个片段
            int originalLineStartIndex = affectedLine;
            while (originalLineStartIndex > 0 && !mIsOriginalLineStart[originalLineStartIndex]) {
                originalLineStartIndex--;
            }

            // 找到插入点所在原始行的最后一个片段
            int originalLineEndIndex = originalLineStartIndex;
            int currentOriginalLineNumber = mOriginalLineNumbers[originalLineStartIndex];
            while (originalLineEndIndex < mLinesInfo.size() - 1 && mOriginalLineNumbers[originalLineEndIndex + 1] == currentOriginalLineNumber) {
                originalLineEndIndex++;
            }

            // 3. 检查是否是空行插入换行符的特殊情况
            LineInfo affectedLineInfo = mLinesInfo.get(affectedLine);
            boolean isEmptyLineInsertNewline = affectedLineInfo.end - affectedLineInfo.start == 0 && insertIndex == affectedLineInfo.start && insertedText.equals("\n");

            if (isEmptyLineInsertNewline) {
                // 特殊情况：在空行中插入换行符
                handleEmptyLineInsertNewline(affectedLine, insertIndex);
                return;
            }

            // 4. 计算插入文本中的换行符数量
            int insertedNewlines = 0;
            for (int i = 0; i < insertedText.length(); i++) {
                if (insertedText.charAt(i) == '\n') {
                    insertedNewlines++;
                }
            }

            // 5. 获取插入前的行号映射信息
            int startLineOriginalNumber = mOriginalLineNumbers[originalLineStartIndex];
            boolean startLineIsOriginalStart = mIsOriginalLineStart[originalLineStartIndex];

            // 6. 构建需要重新分析的文本区域
            StringBuilder regionText = new StringBuilder();
            int regionStart = mLinesInfo.get(originalLineStartIndex).start;

            // 获取原始行结束位置（插入前的）
            int originalLineEnd = mLinesInfo.get(originalLineEndIndex).end;

            // 添加原始行在插入点之前的部分（这部分在插入前后没有变化）
            regionText.append(mText.substring(regionStart, insertIndex));

            // 添加插入的文本
            regionText.append(insertedText);

            // 添加原始行在插入点之后的部分（需要跳过已插入的文本）
            int afterInsertStart = insertIndex + insertedText.length();
            int afterInsertEnd = originalLineEnd + insertedText.length();
            if (afterInsertStart < afterInsertEnd) {
                regionText.append(mText.substring(afterInsertStart, afterInsertEnd));
            }

            // 7. 从mLinesInfo中移除受影响原始行的所有片段
            int removedLineCount = originalLineEndIndex - originalLineStartIndex + 1;
            if (originalLineEndIndex >= originalLineStartIndex) {
                mLinesInfo.subList(originalLineStartIndex, originalLineEndIndex + 1).clear();
            }

            // 8. 重新分析扩展区域的文本
            int remainingRegionStart = regionStart;
            float lineHeight = editView.getLineHeight();

            List<LineInfo> newLines = new ArrayList<>();
            List<Integer> newOriginalLineNumbers = new ArrayList<>();
            List<Boolean> newIsOriginalLineStart = new ArrayList<>();

            // 获取布局宽度
            int mLayoutWidth = editView.recalculateLayoutWidth();
            char[] regionChars = regionText.toString().toCharArray();
            int regionLength = regionChars.length;
            int regionIndex = 0;

            // 处理原始行号
            int currentOriginalLineNumberForRegion = startLineOriginalNumber;
            boolean isFirstLineOfSegment = startLineIsOriginalStart;

            // 处理剩余的文本
            while (regionIndex < regionLength) {
                // 查找下一个换行符或行尾
                int lineEnd = regionIndex;
                float currentWidth = 0;
                boolean foundNewline = false;

                while (lineEnd < regionLength) {
                    if (regionChars[lineEnd] == '\n') {
                        foundNewline = true;
                        break;
                    }

                    float[] clusterInfo = editView.getTextPaint().measureNextGrapheme(regionChars, lineEnd, regionLength);
                    float clusterWidth = clusterInfo[0];
                    int clusterCharCount = (int) clusterInfo[1];

                    if (clusterCharCount == 0) {
                        break;
                    }

                    // 如果添加下一个字符会超出宽度，则停止（除非这是第一个字符）
                    if (currentWidth + clusterWidth > mLayoutWidth && lineEnd > regionIndex) {
                        break;
                    }

                    currentWidth += clusterWidth;
                    lineEnd += clusterCharCount;
                }

                if (lineEnd == regionIndex && !foundNewline) {
                    // 至少一个字符
                    lineEnd++;
                }

                // 调整断点：避免在单词中间断开
                if (lineEnd < regionLength && regionChars[lineEnd] != '\n' && !Character.isWhitespace(regionChars[lineEnd - 1])) {
                    int adjustedEnd = findBreakPoint(regionChars, regionIndex, lineEnd, regionLength);
                    if (adjustedEnd > regionIndex && adjustedEnd <= regionLength) {
                        lineEnd = adjustedEnd;
                    }
                }

                // 提取行文本
                int lineLength = lineEnd - regionIndex;
                char[] lineText = new char[lineLength];
                System.arraycopy(regionChars, regionIndex, lineText, 0, lineLength);

                // 测量行宽度
                float lineWidth = editView.getTextPaint().measureTextVerbatim(lineText, 0, lineLength);

                // 使用乘法计算top和bottom
                int lineIndex = originalLineStartIndex + newLines.size();
                float top = lineIndex * lineHeight;
                float bottom = (lineIndex + 1) * lineHeight;

                // 创建新行信息
                LineInfo newLine = new LineInfo(remainingRegionStart, remainingRegionStart + lineLength, lineWidth, top, bottom);

                newLines.add(newLine);
                newOriginalLineNumbers.add(currentOriginalLineNumberForRegion);
                newIsOriginalLineStart.add(isFirstLineOfSegment);

                // 更新状态：如果这是当前原始行的第一行，下一行就不是原始行起始了
                if (isFirstLineOfSegment) {
                    isFirstLineOfSegment = false;
                }

                remainingRegionStart += lineLength;
                regionIndex = lineEnd;

                // 处理换行符（开始新的原始行）
                if (foundNewline && regionIndex < regionLength && regionChars[regionIndex] == '\n') {
                    // 跳过换行符，开始新的原始行
                    remainingRegionStart++;
                    regionIndex++;
                    currentOriginalLineNumberForRegion++;
                    isFirstLineOfSegment = true;

                    // 关键修复：如果换行符在末尾，创建一个空行
                    if (regionIndex >= regionLength) {
                        int lineIndexForEmpty = originalLineStartIndex + newLines.size();
                        float topForEmpty = lineIndexForEmpty * lineHeight;
                        float bottomForEmpty = (lineIndexForEmpty + 1) * lineHeight;

                        LineInfo emptyLine = new LineInfo(remainingRegionStart, remainingRegionStart, 0,
                                topForEmpty, bottomForEmpty
                        );

                        newLines.add(emptyLine);
                        newOriginalLineNumbers.add(currentOriginalLineNumberForRegion);
                        newIsOriginalLineStart.add(true);
                    }
                }
            }

            // 9. 将新行插入到mLinesInfo中
            mLinesInfo.addAll(originalLineStartIndex, newLines);

            // 10. 更新受影响区域之后的所有行的start、end、top、bottom
            int totalShift = insertedText.length();
            int lineCountDiff = newLines.size() - removedLineCount;

            // 更新受影响区域之后的行
            for (int i = originalLineStartIndex + newLines.size(); i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                line.start += totalShift;
                line.end += totalShift;

                // 使用乘法重新计算top和bottom
                float top = i * lineHeight;
                float bottom = (i + 1) * lineHeight;
                line.top = top;
                line.bottom = bottom;
            }

            // 11. 更新行号映射
            updateLineNumberMappings(originalLineStartIndex, newOriginalLineNumbers, newIsOriginalLineStart, lineCountDiff, insertedNewlines, true);

            // 12. 重新计算最长行索引
            updateWidestLineIndex();
        }

        /**
         * 处理空行中插入换行符的特殊情况
         */
        private void handleEmptyLineInsertNewline(int affectedLineIndex, int insertIndex) {
            float lineHeight = editView.getLineHeight();

            // 创建两个空行
            LineInfo emptyLine1 = new LineInfo(insertIndex, insertIndex, 0, affectedLineIndex * lineHeight,
                    (affectedLineIndex + 1) * lineHeight
            );

            LineInfo emptyLine2 = new LineInfo(insertIndex + 1, insertIndex + 1, 0, (affectedLineIndex + 1) * lineHeight,
                    (affectedLineIndex + 2) * lineHeight
            );

            // 获取原始行号信息
            int originalLineNumber = mOriginalLineNumbers[affectedLineIndex];
            boolean isOriginalStart = mIsOriginalLineStart[affectedLineIndex];

            // 移除原来的空行
            mLinesInfo.remove(affectedLineIndex);

            // 插入两个新的空行
            mLinesInfo.add(affectedLineIndex, emptyLine1);
            mLinesInfo.add(affectedLineIndex + 1, emptyLine2);

            // 更新受影响区域之后的所有行的start、end、top、bottom
            for (int i = affectedLineIndex + 2; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                line.start += 1; // 因为插入了换行符
                line.end += 1;

                // 更新top和bottom
                float top = i * lineHeight;
                float bottom = (i + 1) * lineHeight;
                line.top = top;
                line.bottom = bottom;
            }

            // 更新行号映射
            updateLineNumberMappingsForEmptyLineInsert(affectedLineIndex, originalLineNumber, isOriginalStart);

            // 重新计算最长行索引
            updateWidestLineIndex();
        }

        /**
         * 更新空行插入换行符时的行号映射
         */
        private void updateLineNumberMappingsForEmptyLineInsert(int affectedLineIndex, int originalLineNumber, boolean isOriginalStart) {
            // 创建新的映射数组
            int oldSize = mOriginalLineNumbers.length;
            int newSize = oldSize + 1; // 增加了一个行
            int[] newOriginalLineNumbersArray = new int[newSize];
            boolean[] newIsOriginalLineStartArray = new boolean[newSize];

            // 复制受影响行之前的部分
            for (int i = 0; i < affectedLineIndex; i++) {
                newOriginalLineNumbersArray[i] = mOriginalLineNumbers[i];
                newIsOriginalLineStartArray[i] = mIsOriginalLineStart[i];
            }

            // 第一个空行：保持原始行号和起始标记
            newOriginalLineNumbersArray[affectedLineIndex] = originalLineNumber;
            newIsOriginalLineStartArray[affectedLineIndex] = isOriginalStart;

            // 第二个空行：新的原始行
            newOriginalLineNumbersArray[affectedLineIndex + 1] = originalLineNumber + 1;
            newIsOriginalLineStartArray[affectedLineIndex + 1] = true;

            // 复制受影响行之后的部分，并调整原始行号
            for (int i = affectedLineIndex + 2; i < newSize; i++) {
                int oldIndex = i - 1;
                int originalLineNum = mOriginalLineNumbers[oldIndex];
                // 原始行号加1（因为插入了一个换行符，创建了新的原始行）
                newOriginalLineNumbersArray[i] = originalLineNum + 1;
                newIsOriginalLineStartArray[i] = mIsOriginalLineStart[oldIndex];
            }

            // 更新成员变量
            mOriginalLineNumbers = newOriginalLineNumbersArray;
            mIsOriginalLineStart = newIsOriginalLineStartArray;
        }

        /**
         * 更新行号映射（适用于插入和删除操作）
         * @param startLineIndex 操作开始的行索引
         * @param newOriginalLineNumbers 新的原始行号列表
         * @param newIsOriginalLineStart 新的原始行起始标记列表
         * @param lineCountDiff 行数变化量（正数表示插入，负数表示删除）
         * @param newlinesDiff 换行符变化量（正数表示插入，负数表示删除）
         * @param isInsert 操作类型（true表示插入，false表示删除）
         */
        private void updateLineNumberMappings(int startLineIndex, List<Integer> newOriginalLineNumbers, List<Boolean> newIsOriginalLineStart,
                                              int lineCountDiff, int newlinesDiff, boolean isInsert) {

            // 创建新的映射数组
            int oldSize = mOriginalLineNumbers.length;
            int newSize = oldSize + lineCountDiff;
            int[] newOriginalLineNumbersArray = new int[newSize];
            boolean[] newIsOriginalLineStartArray = new boolean[newSize];

            // 复制操作点之前的行号映射
            for (int i = 0; i < startLineIndex; i++) {
                newOriginalLineNumbersArray[i] = mOriginalLineNumbers[i];
                newIsOriginalLineStartArray[i] = mIsOriginalLineStart[i];
            }

            // 插入新的行号映射
            for (int i = 0; i < newOriginalLineNumbers.size(); i++) {
                int newIndex = startLineIndex + i;
                newOriginalLineNumbersArray[newIndex] = newOriginalLineNumbers.get(i);
                newIsOriginalLineStartArray[newIndex] = newIsOriginalLineStart.get(i);
            }

            // 复制操作点之后的行号映射（需要调整索引和行号）
            for (int i = startLineIndex + newOriginalLineNumbers.size(); i < newSize; i++) {
                int oldIndex = i - lineCountDiff;
                // 根据换行符变化量调整原始行号
                int originalLineNumber = mOriginalLineNumbers[oldIndex];
                if (newlinesDiff > 0 && isInsert) {
                    originalLineNumber += newlinesDiff;
                } else if (newlinesDiff > 0){
                    originalLineNumber = Math.max(1, originalLineNumber - newlinesDiff);
                }
                newOriginalLineNumbersArray[i] = originalLineNumber;
                newIsOriginalLineStartArray[i] = mIsOriginalLineStart[oldIndex];
            }

            // 更新成员变量
            mOriginalLineNumbers = newOriginalLineNumbersArray;
            mIsOriginalLineStart = newIsOriginalLineStartArray;
        }

        /** 合并两个字符数组 */
        private char[] mergeCharArrays(char[] arr1, char[] arr2) {
            if (arr1 == null && arr2 == null) return new char[0];
            if (arr1 == null) return arr2;
            if (arr2 == null) return arr1;

            char[] result = new char[arr1.length + arr2.length];
            System.arraycopy(arr1, 0, result, 0, arr1.length);
            System.arraycopy(arr2, 0, result, arr1.length, arr2.length);
            return result;
        }

        /** 检查字符串是否包含换行符 */
        private boolean notContainsNewline(String str) {
            return str.indexOf('\n') < 0;
        }

        /** 插入字符串后更新行信息 */
        private void updateLinesAfterInsert(int insertIndex, String insertedStr) {
            if (insertedStr.isEmpty()) return;

            // 检查是否包含换行符
            if (notContainsNewline(insertedStr)) {
                // 单行插入：只更新受影响的行
                updateSingleLineInsert(insertIndex, insertedStr);
            } else {
                // 多行插入：重新计算受影响区域
                updateMultiLineInsert(insertIndex, insertedStr);
            }

            // 更新最长行索引
            updateWidestLineIndex();
        }

        /** 单行插入更新 */
        private void updateSingleLineInsert(int insertIndex, String insertedStr) {
            int lineIndex = findLineContainingIndex(insertIndex);
            if (lineIndex == -1) return;

            LineInfo oldLine = mLinesInfo.get(lineIndex);

            // 更新当前行
            char[] newLineChars = new char[oldLine.end + insertedStr.length() - oldLine.start];
            mText.getChars(oldLine.start, oldLine.end + insertedStr.length(), newLineChars, 0);
            float newWidth = editView.getTextPaint().measureText(newLineChars);
            LineInfo newLine = new LineInfo(oldLine.start, oldLine.end + insertedStr.length(), newWidth, oldLine.top, oldLine.bottom);

            mLinesInfo.set(lineIndex, newLine);

            // 更新后续行的位置
            for (int i = lineIndex + 1; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                mLinesInfo.set(i, new LineInfo(line.start + insertedStr.length(), line.end + insertedStr.length(),
                        line.width, line.top, line.bottom
                ));
            }
        }

        /** 多行插入更新 */
        private void updateMultiLineInsert(int insertIndex, String insertedStr) {
            int lineIndex = findLineContainingIndex(insertIndex);
            if (lineIndex == -1) {
                recalculateAllLines();
                return;
            }

            LineInfo oldLine = mLinesInfo.get(lineIndex);

            // 构建新的行列表
            List<LineInfo> newLines = new ArrayList<>();

            // 添加插入点之前的所有行（完全复用）
            for (int i = 0; i < lineIndex; i++) {
                newLines.add(mLinesInfo.get(i));
            }

            float lineHeight = editView.getLineHeight();
            int currentLineIndex = lineIndex; // 使用行索引，而不是top位置
            int currentPos = oldLine.start;

            // 将插入的字符串转换为字符数组
            char[] insertedChars = insertedStr.toCharArray();

            // 直接处理插入文本的分行逻辑，分割成字符数组
            List<char[]> newLineCharArrays = new ArrayList<>();
            int start = 0;
            for (int i = 0; i <= insertedChars.length; i++) {
                if (i == insertedChars.length || insertedChars[i] == '\n') {
                    int segmentLength = i - start;
                    if (segmentLength > 0) {
                        char[] segment = new char[segmentLength];
                        System.arraycopy(insertedChars, start, segment, 0, segmentLength);
                        newLineCharArrays.add(segment);
                    } else {
                        // 空行或连续换行符的情况
                        newLineCharArrays.add(new char[0]);
                    }
                    start = i + 1;
                }
            }

            if (newLineCharArrays.isEmpty()) return;

            // 处理原始行的前半部分
            int firstPartStart = oldLine.start;
            int firstPartLength = insertIndex - firstPartStart;
            char[] firstPartChars = new char[firstPartLength];
            mText.getChars(firstPartStart, insertIndex, firstPartChars, 0);

            // 合并前半部分和插入文本的第一行
            char[] firstLineChars = newLineCharArrays.get(0);
            char[] mergedFirstLine = mergeCharArrays(firstPartChars, firstLineChars);
            float firstLineWidth = editView.getTextPaint().measureText(mergedFirstLine, 0, mergedFirstLine.length);

            // 使用乘法计算top和bottom
            float top = currentLineIndex * lineHeight;
            float bottom = (currentLineIndex + 1) * lineHeight;

            newLines.add(new LineInfo(currentPos, currentPos + mergedFirstLine.length, firstLineWidth, top, bottom));

            currentPos += mergedFirstLine.length + 1; // +1 是换行符
            currentLineIndex++; // 移动到下一行

            // 处理插入文本的中间行（如果有）
            for (int i = 1; i < newLineCharArrays.size() - 1; i++) {
                char[] lineChars = newLineCharArrays.get(i);
                float lineWidth = editView.getTextPaint().measureText(lineChars, 0, lineChars.length);

                // 使用乘法计算top和bottom
                top = currentLineIndex * lineHeight;
                bottom = (currentLineIndex + 1) * lineHeight;

                LineInfo newLine = new LineInfo(currentPos, currentPos + lineChars.length, lineWidth, top, bottom);

                newLines.add(newLine);
                currentPos += lineChars.length + 1; // +1 是换行符
                currentLineIndex++; // 移动到下一行
            }

            int insertedStrLength = insertedChars.length;

            // 处理插入文本的最后一行 + 原始行的后半部分
            if (newLineCharArrays.size() > 1) {
                char[] lastLineChars = newLineCharArrays.get(newLineCharArrays.size() - 1);

                // 获取原始行的后半部分
                int lastPartStart = insertIndex + insertedStrLength;
                int lastPartEnd = oldLine.end + insertedStrLength;
                int lastPartLength = lastPartEnd - lastPartStart;
                char[] lastPartChars = new char[lastPartLength];
                mText.getChars(lastPartStart, lastPartEnd, lastPartChars, 0);

                // 合并最后一行和后半部分
                char[] mergedLastLine = mergeCharArrays(lastLineChars, lastPartChars);
                float lastLineWidth = editView.getTextPaint().measureText(mergedLastLine, 0, mergedLastLine.length);

                // 使用乘法计算top和bottom
                top = currentLineIndex * lineHeight;
                bottom = (currentLineIndex + 1) * lineHeight;

                LineInfo lastLine = new LineInfo(currentPos, currentPos + mergedLastLine.length, lastLineWidth, top, bottom);

                newLines.add(lastLine);
                currentLineIndex++; // 移动到下一行
            } else {
                // 如果只有一行插入文本，将后半部分添加到第一行
                int lastPartStart = insertIndex + insertedStrLength;
                int lastPartEnd = oldLine.end + insertedStrLength;
                int lastPartLength = lastPartEnd - lastPartStart;

                if (lastPartLength > 0) {
                    // 获取原始行的后半部分
                    char[] lastPartChars = new char[lastPartLength];
                    mText.getChars(lastPartStart, lastPartEnd, lastPartChars, 0);

                    // 更新第一行，添加后半部分
                    LineInfo firstLine = newLines.get(newLines.size() - 1);
                    char[] originalLineText = new char[firstLine.end - firstLine.start];
                    mText.getChars(firstLine.start, firstLine.end, originalLineText, 0);
                    char[] updatedFirstLine = mergeCharArrays(originalLineText, lastPartChars);
                    float updatedWidth = editView.getTextPaint().measureText(updatedFirstLine, 0, updatedFirstLine.length);

                    // 更新第一行，但top和bottom保持不变（因为行索引没变）
                    newLines.set(newLines.size() - 1, new LineInfo(firstLine.start, firstLine.end + lastPartLength,
                            updatedWidth, firstLine.top, firstLine.bottom
                    ));
                }
            }

            // 更新后续行的位置和坐标
            for (int i = lineIndex + 1; i < mLinesInfo.size(); i++) {
                LineInfo oldLaterLine = mLinesInfo.get(i);

                // 使用乘法计算top和bottom
                top = currentLineIndex * lineHeight;
                bottom = (currentLineIndex + 1) * lineHeight;

                LineInfo newLaterLine = new LineInfo(oldLaterLine.start + insertedStrLength, oldLaterLine.end + insertedStrLength,
                        oldLaterLine.width, top, bottom
                );
                newLines.add(newLaterLine);
                currentLineIndex++; // 移动到下一行
            }

            // 替换整个行列表
            mLinesInfo.clear();
            mLinesInfo.addAll(newLines);
        }

        /** 删除后更新行信息 */
        private void updateLinesAfterDelete(int deleteIndex, int deleteLength, String deletedText) {
            // 检查删除是否涉及换行符
            if (notContainsNewline(deletedText)) {
                // 单行删除：只更新受影响的行
                updateSingleLineDelete(deleteIndex, deleteLength);
            } else {
                // 多行删除：重新计算受影响区域，并检查是否是只删除了单个换行符
                updateMultiLineDelete(deleteIndex, deleteLength);
            }

            // 更新最长行索引
            updateWidestLineIndex();
        }

        /** 单行删除更新 */
        private void updateSingleLineDelete(int deleteIndex, int deleteLength) {
            int lineIndex = findLineContainingIndex(deleteIndex);
            if (lineIndex == -1) return;

            LineInfo oldLine = mLinesInfo.get(lineIndex);

            // 更新当前行
            char[] newLineChars = new char[oldLine.end - deleteLength - oldLine.start];
            mText.getChars(oldLine.start, oldLine.end - deleteLength, newLineChars, 0);
            float newWidth = editView.getTextPaint().measureText(newLineChars);
            LineInfo newLine = new LineInfo(oldLine.start, oldLine.end - deleteLength, newWidth, oldLine.top, oldLine.bottom);

            mLinesInfo.set(lineIndex, newLine);

            // 更新后续行的位置
            for (int i = lineIndex + 1; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                mLinesInfo.set(i, new LineInfo(line.start - deleteLength, line.end - deleteLength,
                        line.width, line.top, line.bottom
                ));
            }
        }

        /** 多行删除更新 - 只重新计算受影响区域 */
        private void updateMultiLineDelete(int deleteIndex, int deleteLength) {
            // 找到删除操作影响的第一行和最后一行
            int firstAffectedLine = findLineContainingIndex(deleteIndex);
            int lastAffectedLine = findLineContainingIndex(deleteIndex + deleteLength - 1);

            if (firstAffectedLine == -1 || lastAffectedLine == -1 || firstAffectedLine > lastAffectedLine) {
                recalculateAllLines();
                return;
            }

            // 如果删除在同一行内但包含换行符（非单个换行符\n）
            if (firstAffectedLine == lastAffectedLine && deleteLength != 1) {
                recalculateLinesFromIndex(firstAffectedLine);
                return;
            }

            // 删除跨越了多行，合并受影响的行并更新后续行
            mergeAndUpdateLinesAfterMultiLineDelete(firstAffectedLine, lastAffectedLine, deleteIndex, deleteLength);
        }

        /** 合并和更新多行删除后的行信息 */
        private void mergeAndUpdateLinesAfterMultiLineDelete(int firstLine, int lastLine, int deleteIndex, int deleteLength) {
            List<LineInfo> newLines = new ArrayList<>();

            // 添加删除开始前的所有行（完全复用）
            for (int i = 0; i < firstLine; i++) {
                newLines.add(mLinesInfo.get(i));
            }

            float lineHeight = editView.getLineHeight();
            int currentLineIndex = firstLine; // 使用行索引，而不是top位置

            // 获取第一行的剩余部分（删除开始前的内容）
            LineInfo firstAffectedLineInfo = mLinesInfo.get(firstLine);
            int firstLineRemainingStart = firstAffectedLineInfo.start;
            int firstLineRemainingLength = deleteIndex - firstLineRemainingStart;
            char[] firstLineRemainingChars = new char[firstLineRemainingLength];
            mText.getChars(firstLineRemainingStart, deleteIndex, firstLineRemainingChars, 0);

            // 获取最后一行的剩余部分（删除结束后的内容）
            LineInfo lastAffectedLineInfo = mLinesInfo.get(lastLine);
            int lastLineRemainingEnd = lastAffectedLineInfo.end - deleteLength;

            // 处理删除内容最后一个字符是换行符的情况
            if (lastLineRemainingEnd < deleteIndex) {
                // 删除内容最后一个字符是换行符，需要合并下一行内容
                lastLine++;
                if (lastLine < mLinesInfo.size()) {
                    lastAffectedLineInfo = mLinesInfo.get(lastLine);
                    lastLineRemainingEnd = lastAffectedLineInfo.end - deleteLength;
                } else {
                    // 如果已经超出范围，设置合适的值
                    lastLineRemainingEnd = deleteIndex;
                }
            }

            int lastLineRemainingLength = lastLineRemainingEnd - deleteIndex;
            char[] lastLineRemainingChars = new char[lastLineRemainingLength];

            if (lastLineRemainingLength > 0) {
                mText.getChars(deleteIndex, lastLineRemainingEnd, lastLineRemainingChars, 0);
            }

            // 合并第一行剩余部分和最后一行剩余部分
            char[] mergedLineChars = mergeCharArrays(firstLineRemainingChars, lastLineRemainingChars);
            float mergedLineWidth = editView.getTextPaint().measureText(mergedLineChars, 0, mergedLineChars.length);

            // 使用乘法计算top和bottom
            float top = currentLineIndex * lineHeight;
            float bottom = (currentLineIndex + 1) * lineHeight;

            // 创建合并后的行
            LineInfo mergedLine = new LineInfo(firstAffectedLineInfo.start, firstAffectedLineInfo.start + mergedLineChars.length,
                    mergedLineWidth, top, bottom
            );

            newLines.add(mergedLine);
            currentLineIndex++; // 移动到下一行

            // 处理删除范围之后的行，复用已有的行信息但更新位置
            for (int i = lastLine + 1; i < mLinesInfo.size(); i++) {
                LineInfo oldLine = mLinesInfo.get(i);

                // 使用乘法计算top和bottom
                top = currentLineIndex * lineHeight;
                bottom = (currentLineIndex + 1) * lineHeight;

                // 复用已有的行信息，只更新位置索引和坐标
                LineInfo updatedLine = new LineInfo(oldLine.start - deleteLength, // 计算位置偏移量（即删除的字符数）
                        oldLine.end - deleteLength, oldLine.width, top, bottom
                );

                newLines.add(updatedLine);
                currentLineIndex++; // 移动到下一行
            }

            // 替换行列表
            mLinesInfo.clear();
            mLinesInfo.addAll(newLines);
        }

        /** 从指定行开始重新计算后续所有行 */
        private void recalculateLinesFromIndex(int startLineIndex) {
            if (startLineIndex < 0 || startLineIndex >= mLinesInfo.size()) {
                recalculateAllLines();
                return;
            }

            // 保存受影响区域之前的所有行
            List<LineInfo> newLines = new ArrayList<>();
            for (int i = 0; i < startLineIndex; i++) {
                newLines.add(mLinesInfo.get(i));
            }

            // 获取整个文本的字符数组
            int textLength = mText.length();
            char[] fullText = new char[textLength];
            mText.getChars(0, textLength, fullText, 0);

            // 重新计算从起始行开始的所有行
            float lineHeight = editView.getLineHeight();
            int currentLineIndex = startLineIndex; // 使用行索引而不是top位置

            // 从currentPos开始重新计算行
            int textPos = startLineIndex > 0 ? mLinesInfo.get(startLineIndex - 1).end + 1 : 0;

            while (textPos < textLength) {
                // 查找下一个换行符
                int newlinePos = -1;
                for (int i = textPos; i < textLength; i++) {
                    if (fullText[i] == '\n') {
                        newlinePos = i;
                        break;
                    }
                }

                // 提取行文本（从textPos到newlinePos或文本末尾）
                int lineEnd = (newlinePos == -1) ? textLength : newlinePos;
                int lineLength = lineEnd - textPos;

                if (lineLength > 0) {
                    // 复制行文本到字符数组
                    char[] lineText = new char[lineLength];
                    System.arraycopy(fullText, textPos, lineText, 0, lineLength);

                    // 测量行宽度
                    float lineWidth = editView.getTextPaint().measureText(lineText, 0, lineLength);

                    // 使用乘法计算top和bottom
                    float top = currentLineIndex * lineHeight;
                    float bottom = (currentLineIndex + 1) * lineHeight;

                    // 创建新行
                    LineInfo newLine = new LineInfo(textPos, textPos + lineLength, lineWidth, top, bottom);

                    newLines.add(newLine);
                    currentLineIndex++;
                }

                // 更新位置
                if (newlinePos == -1) {
                    break; // 已处理到文本末尾
                } else {
                    textPos = newlinePos + 1; // 跳过换行符
                }
            }

            // 替换行列表
            mLinesInfo.clear();
            mLinesInfo.addAll(newLines);
        }

        /** 查找包含指定字符位置的行索引 */
        private int findLineContainingIndex(int index) {
            for (int i = 0; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                if (index >= line.start && index <= line.end) {
                    return i;
                }
            }
            return -1;
        }

        /** 更新最长行索引 */
        private void updateWidestLineIndex() {
            if (mLinesInfo.isEmpty()) {
                mWidestLineIndex = 0;
                return;
            }

            float maxWidth = 0;
            int widestIndex = 0;

            for (int i = 0; i < mLinesInfo.size(); i++) {
                LineInfo line = mLinesInfo.get(i);
                if (line.width > maxWidth) {
                    maxWidth = line.width;
                    widestIndex = i;
                }
            }

            mWidestLineIndex = widestIndex;
        }

        /** 完全重新计算所有行信息 */
        private void recalculateAllLines() {
            mLinesInfo.clear();

            // 获取文本长度
            int textLength = mText.length();
            float lineHeight = editView.getLineHeight();

            updateLineNumberMappings();

            if (textLength == 0) {
                mLinesInfo.add(new LineInfo(0, 0, 0, 0, lineHeight));
                mWidestLineIndex = 0;
                return;
            }

            // 将整个文本转换为字符数组
            char[] textChars = new char[textLength];
            mText.getChars(0, textLength, textChars, 0);

            int lineStart = 0;
            int currentLineIndex = 0;
            float maxWidth = 0;
            mWidestLineIndex = 0;

            // 逐行测量
            for (int i = 0; i <= textLength; i++) {
                if (i == textLength || textChars[i] == '\n') {
                    int lineLength = i - lineStart;

                    // 提取行文本为字符数组
                    char[] lineTextChars;
                    if (lineLength > 0) {
                        lineTextChars = new char[lineLength];
                        System.arraycopy(textChars, lineStart, lineTextChars, 0, lineLength);
                    } else {
                        lineTextChars = new char[0];
                    }

                    // 使用测量器测量行宽度
                    float lineWidth = editView.getTextPaint().measureTextVerbatim(lineTextChars);

                    float top = currentLineIndex * lineHeight;
                    float bottom = (currentLineIndex + 1) * lineHeight;

                    mLinesInfo.add(new LineInfo(lineStart, i, lineWidth, top, bottom));

                    if (lineWidth > maxWidth) {
                        mWidestLineIndex = currentLineIndex;
                        maxWidth = lineWidth;
                    }

                    lineStart = i + 1;
                    currentLineIndex++;
                }
            }
        }

        private void updateLineNumberMappings() {
            updateLineNumberMappings(new ArrayList<>(), new ArrayList<>());
        }

        // 优化：使用数组存储原始行号映射，避免循环计算
        private int[] mOriginalLineNumbers; // 每个显示行对应的原始行号
        private boolean[] mIsOriginalLineStart; // 标记是否为原始行起始段

        private int findBreakPoint(char[] text, int start, int end, int maxEnd) {
            // 从后向前查找，限制查找范围（最多向前查找15个字符）
            int searchStart = Math.max(start, end - 15);
            int actualEnd = Math.min(end, maxEnd);

            // 优先在空格处断行
            for (int i = actualEnd - 1; i >= searchStart; i--) {
                if (Character.isWhitespace(text[i])) {
                    return i + 1; // 在空格后断行
                }
            }

            // 其次在标点处断行
            for (int i = actualEnd - 1; i >= searchStart; i--) {
                if (isPunctuation(text[i])) {
                    return i + 1;
                }
            }

            // 在连字符处断行
            for (int i = actualEnd - 1; i >= searchStart; i--) {
                if (text[i] == '-') {
                    return i + 1;
                }
            }

            // 没有合适的断点，保持原断点
            return actualEnd;
        }

        private boolean isPunctuation(char c) {
            return c == ',' || c == '.' || c == ';' || c == ':' || c == '!' || c == '?' ||
                    c == '，' || c == '。' || c == '；' || c == '：' || c == '！' || c == '？';
        }

        /** 自动换行模式下的行计算 */
        private void recalculateAllLinesWithAutoBreak() {
            mLinesInfo.clear();

            // 获取文本长度
            int textLength = mText.length();
            float lineHeight = editView.getLineHeight();

            List<Integer> originalLineNumbersList = new ArrayList<>();
            List<Boolean> isOriginalLineStartList = new ArrayList<>();
            int originalLineNumber = 1;

            if (textLength == 0) {
                mLinesInfo.add(new LineInfo(0, 0, 0, 0, lineHeight));
                mWidestLineIndex = 0;
                originalLineNumbersList.add(originalLineNumber);
                isOriginalLineStartList.add(true);
                updateLineNumberMappings(originalLineNumbersList, isOriginalLineStartList);
                return;
            }

            // 将整个文本转换为字符数组
            char[] textChars = new char[textLength];
            mText.getChars(0, textLength, textChars, 0);

            int lineStart = 0;
            int currentLineIndex = 0;
            float maxWidth = 0;
            mWidestLineIndex = 0;

            // 获取布局宽度
            int mLayoutWidth = editView.recalculateLayoutWidth();

            // 首先按换行符分行（第一轮：确定原始行）
            List<int[]> rawLines = new ArrayList<>();
            for (int i = 0; i <= textLength; i++) {
                if (i == textLength || textChars[i] == '\n') {
                    rawLines.add(new int[]{lineStart, i});
                    lineStart = i + 1;
                }
            }

            // 处理每个原始行
            for (int lineIdx = 0; lineIdx < rawLines.size(); lineIdx++) {
                int[] rawLine = rawLines.get(lineIdx);
                int rawStart = rawLine[0];
                int rawEnd = rawLine[1];
                int rawLength = rawEnd - rawStart;

                // 检查是否是空行（只包含换行符的行）
                boolean isEmptyLine = (rawLength == 0);

                if (isEmptyLine) {
                    // 空行
                    float top = currentLineIndex * lineHeight;
                    float bottom = (currentLineIndex + 1) * lineHeight;

                    // 创建空行的LineInfo
                    LineInfo emptyLine = new LineInfo(rawStart, rawEnd, 0, top, bottom);
                    mLinesInfo.add(emptyLine);

                    // 记录原始行号信息
                    originalLineNumbersList.add(originalLineNumber);
                    isOriginalLineStartList.add(true);

                    currentLineIndex++;
                    originalLineNumber++;
                    continue;
                }

                // 处理有内容的行：可能需要根据宽度分割
                int segmentStart = rawStart;
                boolean isFirstSegmentOfLine = true;

                while (segmentStart < rawEnd) {
                    // 跳过当前段落开头的换行符
                    while (segmentStart < rawEnd && textChars[segmentStart] == '\n') {
                        segmentStart++;
                    }

                    if (segmentStart >= rawEnd) {
                        break;
                    }

                    // 逐字符测量以确定断行位置
                    int lineEnd = segmentStart;
                    float currentWidth = 0;

                    while (lineEnd < rawEnd) {
                        // 测量下一个字符或字符簇
                        float[] clusterInfo = editView.getTextPaint().measureNextGrapheme(textChars, lineEnd, rawEnd);
                        float clusterWidth = clusterInfo[0];
                        int clusterCharCount = (int) clusterInfo[1];

                        if (clusterCharCount == 0) {
                            break;
                        }

                        // 如果添加下一个字符会超出宽度，则停止（除非这是第一个字符）
                        if (currentWidth + clusterWidth > mLayoutWidth && lineEnd > segmentStart) {
                            break;
                        }

                        currentWidth += clusterWidth;
                        lineEnd += clusterCharCount;
                    }

                    if (lineEnd == segmentStart) {
                        // 至少一个字符
                        lineEnd++;
                    }

                    // 调整断点：避免在单词中间断开
                    if (lineEnd < rawEnd && !Character.isWhitespace(textChars[lineEnd - 1])) {
                        int adjustedEnd = findBreakPoint(textChars, segmentStart, lineEnd, rawEnd);
                        if (adjustedEnd > segmentStart && adjustedEnd <= rawEnd) {
                            lineEnd = adjustedEnd;
                        }
                    }

                    // 提取行文本字符数组
                    int lineLength = lineEnd - segmentStart;
                    char[] lineText = new char[lineLength];
                    System.arraycopy(textChars, segmentStart, lineText, 0, lineLength);

                    // 使用测量器测量行宽度
                    float lineWidth = editView.getTextPaint().measureTextVerbatim(lineText, 0, lineLength);

                    // 计算top和bottom
                    float top = currentLineIndex * lineHeight;
                    float bottom = (currentLineIndex + 1) * lineHeight;

                    LineInfo newLine = new LineInfo(segmentStart, lineEnd, lineWidth, top, bottom);
                    mLinesInfo.add(newLine);

                    // 记录原始行号信息
                    originalLineNumbersList.add(originalLineNumber);
                    isOriginalLineStartList.add(isFirstSegmentOfLine);

                    if (isFirstSegmentOfLine) {
                        isFirstSegmentOfLine = false;
                    }

                    // 更新最长行索引
                    if (lineWidth > maxWidth) {
                        mWidestLineIndex = currentLineIndex;
                        maxWidth = lineWidth;
                    }

                    currentLineIndex++;
                    segmentStart = lineEnd;

                    // 跳过行尾的空白字符
                    while (segmentStart < rawEnd && Character.isWhitespace(textChars[segmentStart])) {
                        segmentStart++;
                    }
                }

                originalLineNumber++;
            }

            // 更新映射数组
            updateLineNumberMappings(originalLineNumbersList, isOriginalLineStartList);
        }

        /**
         * 更新行号映射数组
         */
        private void updateLineNumberMappings(List<Integer> originalLineNumbersList, List<Boolean> isOriginalLineStartList) {
            mOriginalLineNumbers = new int[originalLineNumbersList.size()];
            mIsOriginalLineStart = new boolean[isOriginalLineStartList.size()];

            for (int i = 0; i < originalLineNumbersList.size(); i++) {
                mOriginalLineNumbers[i] = originalLineNumbersList.get(i);
                mIsOriginalLineStart[i] = isOriginalLineStartList.get(i);
            }

        }

        /**
         * 判断指定行是否为原始行的起始段 - O(1)复杂度
         */
        public boolean isOriginalLineStart(int lineIndex) {
            if (!editView.isAutoLineBreak()) {
                return true;
            }
            if (lineIndex < 0 || lineIndex >= mIsOriginalLineStart.length) {
                return false;
            }
            return mIsOriginalLineStart[lineIndex];
        }

        /**
         * 获取原始行号 - O(1)复杂度
         */
        public int getOriginalLineNumber(int lineIndex) {
            if (!editView.isAutoLineBreak()) {
                return lineIndex + 1;
            }
            if (lineIndex < 0 || lineIndex >= mOriginalLineNumbers.length) {
                return 1;
            }
            return mOriginalLineNumbers[lineIndex];
        }

        /**
         * 获取显示行所在原始行片段的起始显示行索引
         * @param lineIndex 当前显示行索引
         * @return 片段起始显示行索引，如果找不到返回 -1
         */
        public int getSegmentStartLineIndex(int lineIndex) {
            if (!editView.isAutoLineBreak()) {
                return lineIndex; // 没有自动换行，每行都是原始行开始
            }

            if (lineIndex < 0 || lineIndex >= mIsOriginalLineStart.length) {
                return -1;
            }

            // 向前查找直到找到原始行开始
            int start = lineIndex;
            while (start >= 0 && !mIsOriginalLineStart[start]) {
                start--;
            }

            return start;
        }

        /** 获取index所在行位置, int[0]: 行内索引, int[1]: 所在行 */
        public int[] getIndexAtLine(int index, int nearbyLineIndex) {
            int lineIndex = getLineForOffset(nearbyLineIndex, index);
            int originalLine = getOriginalLineNumber(lineIndex) - 1;
            int indexAtLine = index - getIndexLineInfo(getSegmentStartLineIndex(lineIndex)).start;
            return new int[]{indexAtLine, originalLine};
        }

        /** 获取全局start所在行内索引: int[0]、行索引: int[2]；end所在行内索引: int[1]、行索引：int[3] */
        public int[] getLineByIndex(int startIndex, int endIndex) {
            if (startIndex > endIndex) {
                int tmp = startIndex; startIndex = endIndex; endIndex = tmp;
            }
            int startLine = getLineForOffset(startIndex);
            int endLine = getLineForOffset(startLine, endIndex);
            int startAtLine = startIndex - getIndexLineInfo(getSegmentStartLineIndex(startLine)).start;
            int endAtLine = endIndex - getIndexLineInfo(getSegmentStartLineIndex(endLine)).start;
            return new int[]{startAtLine, endAtLine, getOriginalLineNumber(startLine) - 1, getOriginalLineNumber(endLine) - 1};
        }

        public char charAt(int index) {
            return mText.charAt(index);
        }

        public int length() {
            return mText.length();
        }

        public String substring(int start, int end) {
            return mText.substring(start, end);
        }

        public char[] getChars(int start, int end) {
            char[] chars = new char[end - start];
            mText.getChars(start, end, chars, 0);
            return chars;
        }

        public String getFullText() {
            return mText.toString();
        }

        public String getTextAfterInsert(int insertIndex, String text) {
            StringBuilder ectype = new StringBuilder(mText);
            ectype.insert(insertIndex, text);
            return ectype.toString();
        }

        public String getTextAfterDelete(int start, int end) {
            StringBuilder ectype = new StringBuilder(mText);
            ectype.delete(start, end);
            return ectype.toString();
        }

        public String getTextAfterReplace(int start, int end, String text) {
            StringBuilder ectype = new StringBuilder(mText);
            ectype.replace(start, end, text);
            return ectype.toString();
        }

        public boolean isTextChanged(String text) {
            if (text.length() != mText.length()) {
                return true;
            }
            return !mText.toString().equals(text);
        }

        public boolean isEndWithNewline(LineInfo lineInfo) {
            if (lineInfo == null) return false;
            int index = lineInfo.end;
            return index >= 0 && index < length() && charAt(index) == '\n';
        }

        public int getWidestLineIndex() {
            return mWidestLineIndex;
        }

        public List<LineInfo> getLinesData() {
            return mLinesInfo;
        }

        public int getLineCount() {
            return mLinesInfo.size();
        }

        public float getTotalTextHeight() {
            if (mLinesInfo.isEmpty()) return 0;
            return mLinesInfo.get(mLinesInfo.size() - 1).bottom;
        }

        /**
         * 获取指定行的信息
         * @param index 行索引
         * @return 行的对应信息
         */
        public LineInfo getIndexLineInfo(int index) {
            return mLinesInfo.get(index);
        }

        /**
         * 根据垂直滚动量获取对应行位置
         * @param vertical 垂直滚动量
         * @return 行号
         */
        public int getLineForVertical(float vertical) {
            int line = (int) (vertical / editView.getLineHeight());
            return Math.max(0, Math.min(line, mLinesInfo.size() - 1));
        }

        /**
         * 获取指定行和字符索引位置的水平偏移（相对于行起始）
         * @param lineIndex 行索引
         * @param index 字符索引（全局索引）
         * @return 水平偏移
         */
        public float getPrimaryHorizontal(int lineIndex, int index) {
            if (lineIndex < 0 || lineIndex >= mLinesInfo.size()) return 0;

            // 计算从行起始到clampedIndex的字符宽度
            return getPrimaryHorizontal(mLinesInfo.get(lineIndex), index);
        }

        /**
         * 获取光标所在位置的水平偏移
         * @param line 行
         * @param index 光标索引
         * @return 水平偏移
         */
        public float getPrimaryHorizontal(@NonNull LineInfo line, int index) {
            return editView.getTextPaint().measureText(getChars(line.start, Math.min(Math.max(index, line.start), line.end)));
        }

        /**
         * 获取指定行的基线位置
         * @param line 行号
         * @return 基线位置的y坐标
         */
        public float getLineBaseline(int line) {
            if (line < 0 || line >= getLineCount()) return 0;

            LineInfo lineInfo = mLinesInfo.get(line);
            Paint.FontMetrics fm = editView.getTextPaint().getFontMetrics();
            return lineInfo.top - fm.ascent;
        }

        /**
         * 二分查找找到包含指定索引的行
         */
        private int binarySearchLineForIndex(int index, int left, int right) {
            while (left <= right) {
                int mid = left + (right - left) / 2;
                LineInfo line = mLinesInfo.get(mid);

                if (index >= line.start && index <= line.end) {
                    return mid; // 找到了包含索引的行
                }

                if (index < line.start) {
                    // 索引在当前行之前
                    right = mid - 1;
                } else {
                    // 索引在当前行之后（或正好在行尾）
                    left = mid + 1;
                }
            }

            // 如果没有精确匹配，找到最接近的行
            return Math.max(0, Math.min(left, mLinesInfo.size() - 1));
        }

        /**
         * 根据字符偏移量/光标位置获取所在行号
         * @param offset 字符偏移量/光标位置
         * @return 行号
         */
        public int getLineForOffset(int offset) {
            if (mLinesInfo.isEmpty() || offset <= 0) {
                return 0;
            }

            int size = mLinesInfo.size();
            if (offset >= mLinesInfo.get(size - 1).end) {
                return size - 1;
            }

            // 使用二分查找
            return binarySearchLineForIndex(offset, 0, size - 1);
        }

        /**
         * 根据字符偏移量获取start, end所在行号（简化版本）
         * @param start 起始索引
         * @param end 结束索引
         * @return 返回长度为 2 的数组：{startLine, endLine}
         */
        public int[] getLinesForOffset(int start, int end) {
            // 确保 start <= end
            if (start > end) {
                int temp = start;
                start = end;
                end = temp;
            }

            int size = mLinesInfo.size();

            // 使用已有的二分查找方法
            int startLine = getLineForOffset(start);

            // 如果 end 超出范围，返回最后一行
            if (end >= mLinesInfo.get(size - 1).end) {
                return new int[]{startLine, size - 1};
            }

            // 检查是否在同一行
            LineInfo startLineInfo = mLinesInfo.get(startLine);
            if (end <= startLineInfo.end) {
                return new int[]{startLine, startLine};
            }

            // 使用二分查找找到结束行
            // 因为 end >= start，所以可以从 startLine 开始查找
            int endLine = binarySearchLineForIndex(end, startLine, size - 1);

            return new int[]{startLine, endLine};
        }

        /**
         * 根据字符偏移量/光标位置获取所在行号 - 优化版本
         * 先在指定行附近小范围内查找，找不到再使用二分查找
         * @param lineIndex 开始查找的基准行索引（通常是当前行）
         * @param offset 字符偏移量/光标位置
         * @return 行号
         */
        public int getLineForOffset(int lineIndex, int offset) {
            if (mLinesInfo.isEmpty() || offset < 0) {
                return 0;
            }

            int size = mLinesInfo.size();

            // 如果offset超过了最后一行，返回最后一行
            if (offset >= mLinesInfo.get(size - 1).end) {
                return size - 1;
            }

            // 如果lineIndex在有效范围内，先检查该行
            if (lineIndex >= 0 && lineIndex < size) {
                LineInfo line = mLinesInfo.get(lineIndex);
                if (offset >= line.start && offset <= line.end) {
                    return lineIndex; // 偏移量就在当前行
                }
            }

            // 在lineIndex附近小范围查找（前后各5行）
            int searchRadius = 5;
            int startSearch = Math.max(0, lineIndex - searchRadius);
            int endSearch = Math.min(size - 1, lineIndex + searchRadius);

            for (int i = startSearch; i <= endSearch; i++) {
                LineInfo line = mLinesInfo.get(i);
                if (offset >= line.start && offset <= line.end) {
                    return i; // 在附近找到
                }
            }

            // 如果还没找到，使用二分查找
            return binarySearchLineForIndex(offset, 0, size - 1);
        }

        /**
         * 在指定行上，根据水平位置x获取最接近的字符偏移量
         * @param line 行号
         * @param x 水平位置
         * @return 字符偏移量
         */
        public int getOffsetForHorizontal(int line, float x) {
            if (line < 0 || line >= getLineCount()) return 0;

            LineInfo lineInfo = mLinesInfo.get(line);
            char[] lineChars = getChars(lineInfo.start, lineInfo.end);

            if (x <= 0) return lineInfo.start;
            if (x >= lineInfo.width) return lineInfo.end;

            float[] charWidths = new float[lineChars.length];
            editView.getTextPaint().getTextWidths(lineChars, 0, lineChars.length, charWidths);

            int candidate = 0;
            // 构建累积宽度数组（累积到每个字符之后的位置）
            float[] cumWidths = new float[lineChars.length + 1];
            cumWidths[0] = 0;
            for (int i = 0; i < lineChars.length; i++) {
                cumWidths[i + 1] = cumWidths[i] + charWidths[i];
                if (cumWidths[i] > x) {
                    candidate = i;
                    break;
                }
            }

            if (x > cumWidths[candidate]) {
                candidate = lineChars.length;
            } else if (candidate > 0) {
                float next = cumWidths[candidate] - x;
                float pre = x - cumWidths[candidate - 1];
                if (pre < next) candidate--;
            }

            // 替换原有的代理对处理逻辑，改为字形簇边界调整
            int absPos = lineInfo.start + candidate;
            // 如果光标已在行末，直接返回
            if (candidate == lineChars.length) {
                return absPos;
            }

            // 计算前后40个字符的范围（边界检查）
            int contextStart = Math.max(0, candidate - 40);
            int contextEnd = Math.min(lineChars.length, candidate + 40);
            int contextLength = contextEnd - contextStart;

            // 提取候选位置前后40个字符的子串
            String contextText = substring(lineInfo.start + contextStart, lineInfo.start + contextEnd);
            mBreakIterator.setText(contextText);

            // 计算候选位置在子串中的相对偏移
            int relativeOffset = candidate - contextStart;

            // 获取包含 relativeOffset 的字形簇起始边界
            int boundaryStart = mBreakIterator.preceding(relativeOffset + 1);
            if (boundaryStart == BreakIterator.DONE) {
                boundaryStart = 0;
            }
            // 获取该字形簇的结束边界
            int boundaryEnd = mBreakIterator.following(boundaryStart);
            if (boundaryEnd == BreakIterator.DONE) {
                boundaryEnd = contextLength;
            }

            // 将边界转换回原始行内索引
            boundaryStart += contextStart;
            boundaryEnd += contextStart;

            // 确保边界在有效范围内
            boundaryStart = Math.max(0, Math.min(boundaryStart, lineChars.length));
            boundaryEnd = Math.max(boundaryStart, Math.min(boundaryEnd, lineChars.length));

            // 计算左右两侧累积宽度
            float leftX = cumWidths[boundaryStart];
            float rightX = cumWidths[boundaryEnd];
            float distLeft = Math.abs(x - leftX);
            float distRight = Math.abs(x - rightX);

            // 选择更近的边界作为最终光标位置
            if (distLeft <= distRight) {
                candidate = boundaryStart;
            } else {
                candidate = boundaryEnd;
            }

            return lineInfo.start + candidate;
        }

        /**
         * 根据全局坐标获取在指定行内的相对坐标
         * @param lineIndex 行索引（显示行索引）
         * @param cursorPosition 光标位置（全局文本中的字符索引）
         * @return 相对坐标（字符在行内的偏移量），如果光标不在该行范围内则返回-1
         */
        public int getRelativePositionInLine(int lineIndex, int cursorPosition, boolean isAutoBreak) {
            // 检查参数有效性
            if (lineIndex < 0 || lineIndex >= mLinesInfo.size()) {
                return -1;
            }

            if (isAutoBreak ){
                int originalLineNumber = getOriginalLineNumber(lineIndex);

                int startSegmentIndex = lineIndex;
                while (startSegmentIndex > 0 && getOriginalLineNumber(startSegmentIndex - 1) == originalLineNumber) {
                    startSegmentIndex--;
                }

                // 获取第一个片段行的信息
                LineInfo firstSegmentLine = mLinesInfo.get(startSegmentIndex);
                LineInfo currentLine = mLinesInfo.get(lineIndex);

                // 确保相对位置在当前行范围内
                if (cursorPosition < firstSegmentLine.start || cursorPosition > currentLine.end) {
                    return -1;
                }

                // 计算相对位置：光标位置 - 行起始位置
                return cursorPosition - firstSegmentLine.start;
            } else {
                // 获取指定行的信息
                LineInfo line = mLinesInfo.get(lineIndex);

                // 检查光标位置是否在该行范围内 [start, end)
                if (cursorPosition < line.start || cursorPosition > line.end) {
                    return -1;
                }

                // 计算相对位置：光标位置 - 行起始位置
                return cursorPosition - line.start;
            }
        }

        public int getGraphemeLength(int cursorIndex, boolean forward) {
            if (forward) {
                // 获取光标后的字形簇长度
                if (cursorIndex >= length()) return 0;
                int lookforward = 40;
                int end = Math.min(length(), cursorIndex + lookforward);
                String sub = substring(cursorIndex, end);
                if (sub.isEmpty()) return 0;

                mBreakIterator.setText(sub);
                int boundary = mBreakIterator.next();
                if (boundary == BreakIterator.DONE) boundary = sub.length();
                return boundary; // 即第一个字形簇的长度
            } else {
                // 获取光标前的字形簇长度
                if (cursorIndex <= 0) return 0;
                int lookback = 40;
                int start = Math.max(0, cursorIndex - lookback);
                String sub = substring(start, cursorIndex);
                if (sub.isEmpty()) return 0;

                mBreakIterator.setText(sub);
                int boundary = mBreakIterator.preceding(sub.length());
                if (boundary == BreakIterator.DONE) boundary = 0;
                return sub.length() - boundary; // 最后一个字形簇的长度
            }
        }

        public float getLineTop(int line) {
            return mLinesInfo.get(line).top;
        }

        public float getLineBottom(int line) {
            return mLinesInfo.get(line).bottom;
        }
    }

    private final TextLines mTextLines = new TextLines(this);
    // 光标位置管理
    private final CustomCursor mCursor = new CustomCursor(new CustomCursor.CursorInterface() {
        @Override
        public int getLineForOffset(int lineIndex, int offset) {
            return CustomEditView.this.getLineForOffset(lineIndex, offset);
        }

        @Override
        public void afterCursorPositionChanged(int lineIndex, int cursorPosition) {
            CustomEditView.this.afterCursorPositionChanged(lineIndex, cursorPosition);
        }
    });

    public CustomEditView(Context context) {
        this(context, null);
    }

    public CustomEditView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);

        // 允许触摸事件获取焦点
        setFocusableInTouchMode(true);

        initPaints(context);

        startCursorBlink();

        // 初始化滚动相关
        initScrolling(context);

        // 加载手柄图标
        loadHandleBitmap();

        // 初始化滚动条动画
        initScrollBarAnimators();

        scaleListener = new ScaleListener(context);

        // 初始化放大镜
        initMagnifier();

        generateEmptyLayout();
    }

    private void generateEmptyLayout() {
        rebuildLayout();
        mCursor.updatePosition();
        postDelayed(this::requestFocus,500); // 延迟执行，防止键盘弹出
    }

    private void initScrolling(Context context) {
        mScroller = new OverScroller(context);
        ViewConfiguration configuration = ViewConfiguration.get(context);
        mTouchSlop = configuration.getScaledTouchSlop();
        mMinimumVelocity = configuration.getScaledMinimumFlingVelocity();
        mMaximumVelocity = configuration.getScaledMaximumFlingVelocity();
    }

    private void initPaints(Context context) {
        int black = ContextCompat.getColor(context, R.color.text_color);
        // 初始化文本绘制
        mTextPaint.setTextSize(mTextSize);
        mTextPaint.setColor(black);
        mTextPaint.setTypeface(mTextTypeface);

        // 初始化光标绘制
        mCursorPaint.setColor(black);
        mCursorPaint.setStrokeWidth(mCursorWidth);

        // 初始化行号绘制
        mLineNumberPaint.setTextSize(mLineNumberTextSize);
        mLineNumberPaint.setColor(ContextCompat.getColor(context, R.color.line_number_text_color));
        mLineNumberPaint.setTextAlign(Paint.Align.RIGHT); // 右对齐
        mLineNumberPaint.setTypeface(Typeface.MONOSPACE); // 设置为等宽字体

        int selection_background_color = ContextCompat.getColor(context, R.color.selection_background_color);

        // 初始化选中背景绘制
        mSelectionPaint.setColor(selection_background_color); // 半透明蓝色
        mSelectionPaint.setStyle(Paint.Style.FILL);

        // 初始化滚动条绘制
        mScrollBarPaint.setColor(ContextCompat.getColor(context, R.color.scrollbar_background_color)); // 半透明黑色
        mScrollBarPaint.setStyle(Paint.Style.FILL);

        mScrollThumbPaint.setColor(scrollThumbColor); // 半透明黑色
        mScrollThumbPaint.setStyle(Paint.Style.FILL);

        // 初始化当前行高亮背景绘制
        mCurrentLineHighlightPaint.setColor(ContextCompat.getColor(context, R.color.highlighted_line_background_color));
        mCurrentLineHighlightPaint.setStyle(Paint.Style.FILL);

        // 初始化括号高亮绘制
        mBracketHighlightPaint.setColor(selection_background_color); // 半透明蓝色
        mBracketHighlightPaint.setStyle(Paint.Style.FILL);

        // 初始化行号区域分割线绘制
        mLineNumberDividerPaint.setColor(ContextCompat.getColor(context, R.color.line_number_divider_color));
        mLineNumberDividerPaint.setStyle(Paint.Style.FILL);
        mLineNumberDividerPaint.setStrokeWidth(mLineNumberDividerWidth);

        // 初始化搜索高亮绘制
        mSearchHighlightPaint.setColor(ContextCompat.getColor(context, R.color.search_result_background_color));
        mSearchHighlightPaint.setStyle(Paint.Style.FILL);
    }

    private void startCursorBlink() {
        if (mCursorAnimator != null) {
            mCursorAnimator.cancel();
        }
        mCursorAnimator = ValueAnimator.ofInt(0, 1);
        mCursorAnimator.setDuration(CURSOR_VISIBLE_MS + CURSOR_GONE_MS);
        mCursorAnimator.setRepeatCount(ValueAnimator.INFINITE);
        mCursorAnimator.setRepeatMode(ValueAnimator.RESTART);
        mCursorAnimator.addUpdateListener(animation -> {
            long pos = animation.getCurrentPlayTime() % (CURSOR_VISIBLE_MS + CURSOR_GONE_MS);
            boolean show = pos < CURSOR_VISIBLE_MS;
            if (show != mCursorVisible) {
                mCursorVisible = show;
                invalidate();
            }
        });
        mCursorAnimator.start();
    }

    private void startCursorBlinkDelay() {
        postDelayed(this::startCursorBlink, 100);
    }

    private void afterCursorPositionChanged(int lineIndex, int cursorPosition) {
        updateComposingRange();
        updateBracketHighlight();
        boolean hasSelection = hasSelection();
        int start = getSelectionStart(); int end = getSelectionEnd();
        if (hasSelection) {
            lineIndex = mTextLines.getLineForOffset(start);
            cursorPosition = start;
        }
        int positionInLine = mTextLines.getRelativePositionInLine(lineIndex, cursorPosition, isAutoLineBreak());
        if (cursorPositionChangedInterface != null) {
            cursorPositionChangedInterface.afterChanged(mTextLines.getOriginalLineNumber(lineIndex), positionInLine + 1,
                    hasSelection, end - start);
        }
    }

    /** 初始化滚动条动画 */
    private void initScrollBarAnimators() {
        // 垂直滚动条动画
        mVerticalScrollBarAnimator = ValueAnimator.ofFloat(0f, 1f);
        mVerticalScrollBarAnimator.setDuration(SCROLL_BAR_FADE_DURATION);
        mVerticalScrollBarAnimator.addUpdateListener(animation -> {
            mVerticalScrollBarAlpha = (float) animation.getAnimatedValue();
            invalidate();
        });

        // 水平滚动条动画
        mHorizontalScrollBarAnimator = ValueAnimator.ofFloat(0f, 1f);
        mHorizontalScrollBarAnimator.setDuration(SCROLL_BAR_FADE_DURATION);
        mHorizontalScrollBarAnimator.addUpdateListener(animation -> {
            mHorizontalScrollBarAlpha = (float) animation.getAnimatedValue();
            invalidate();
        });
    }

    /** 加载手柄图标 */
    private void loadHandleBitmap() {
        Context context = getContext();
        mCursorHandleBitmap = createHandleBitmap(context, R.drawable.ic_cursor_drop);
        mStartHandleBitmap = createHandleBitmap(context, R.drawable.ic_cursor_drop_right_corner);
        mEndHandleBitmap = createHandleBitmap(context, R.drawable.ic_cursor_drop_left_corner);
    }

    /** 创建位图 */
    private Bitmap createHandleBitmap(Context context, int id) {
        Drawable vectorDrawable = ContextCompat.getDrawable(context, id);
        if (vectorDrawable != null) {
            // 如果需要着色，可以在这里设置颜色
            Drawable wrappedDrawable = DrawableCompat.wrap(vectorDrawable);
            DrawableCompat.setTint(wrappedDrawable, 0xFF34AADC); // 蓝色

            // 创建位图
            int handleSize = mHandleSize;
            Bitmap handleBitmap = Bitmap.createBitmap(handleSize, handleSize, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(handleBitmap);
            wrappedDrawable.setBounds(0, 0, handleSize, handleSize);
            wrappedDrawable.draw(canvas);

            return handleBitmap;
        }
        return null;
    }

    /** ==================== 放大镜功能 ==================== */
    /* 初始化自定义放大镜 */
    private void initMagnifier() {
        try {
            mCustomMagnifier = new CustomMagnifier(this);
        } catch (Exception e) {
            mMagnifierEnabled = false;
        }
    }

    /** 显示放大镜 */
    private void showMagnifier(float x, float y) {
        showMagnifier(x, y, true);
    }

    private void showMagnifier(float x, float y, boolean addOffsetY) {
        if (!mMagnifierEnabled || (scaleListener != null && scaleListener.getLastScaleFactor() > 1.3)) return;

        try {
            if (mCustomMagnifier != null) mCustomMagnifier.show(x, y, addOffsetY ? -(mHandleSize * 1.2f) : 0); // 在手柄之上显示
        } catch (Exception e) {
            mMagnifierEnabled = false;
        }
    }

    /** 隐藏放大镜 */
    private void dismissMagnifier() {
        if (!mMagnifierEnabled) return;

        try {
            if (mCustomMagnifier != null) mCustomMagnifier.dismiss();
        } catch (Exception e) {
            mMagnifierEnabled = false;
        }
    }

    /** ==================== 测量 ==================== */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);

        if (heightMode == MeasureSpec.EXACTLY) {
            // 使用精确的高度
            setMeasuredDimension(width, heightSize);
        } else {
            // 计算文本布局的期望高度
            int desiredHeight = (int) getLineHeight() * 3;

            if (heightMode == MeasureSpec.AT_MOST) {
                // 在 AT_MOST 模式下，取最小值（期望高度和可用高度）
                desiredHeight = Math.min(desiredHeight, heightSize);
            }

            // 确保高度至少为父容器的高度
            if (heightMode != MeasureSpec.UNSPECIFIED) {
                desiredHeight = Math.max(desiredHeight, heightSize);
            }

            setMeasuredDimension(width, desiredHeight);
        }
    }

    private float getLineHeight() {
        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        return fm.descent - fm.ascent;
    }

    public CustomPaint getTextPaint() {
        return mTextPaint;
    }

    /** 获取绘制文本的起始位置 */
    private int getTextBeginOffset() {
        return isLineNumberAreaEnabled() ? mLineNumberAreaRightOffset + mLineNumberAreaWidth + mLineNumberTextMargin : 0;
    }

    /** 获取自动换行时的布局宽度 */
    private int getViewWidthOnAutoLineBreak() {
        return getWidth() - getTextBeginOffset() - mHandleSize;
    }

    private int recalculateLayoutWidth() {
        if (isAutoLineBreak()) {
            mMaxLineWidth = getViewWidthOnAutoLineBreak();
        } else {
            int maxIdx = mTextLines.getWidestLineIndex();
            LineInfo widestLine = mTextLines.getIndexLineInfo(maxIdx);
            mMaxLineWidth = mTextPaint.measureText(getLineText(widestLine)) + mLineNumberTextMargin;
//            if (mMaxLineWidth > mMaxLineWidthLimit) {}
        }
        return (int) mMaxLineWidth;
    }

    private List<LineInfo> getLinesData() {
        return mTextLines.getLinesData();
    }

    public LineInfo getIndexLineInfo(int index) {
        return mTextLines.getIndexLineInfo(index);
    }

    private char[] getLineText(LineInfo lineInfo) {
        return mTextLines.getChars(lineInfo.start, lineInfo.end);
    }

    private int getLineForVertical(float vertical) {
        return mTextLines.getLineForVertical(vertical);
    }

    public float getPrimaryHorizontal(int lineIndex, int index) {
        return mTextLines.getPrimaryHorizontal(lineIndex, index);
    }

    private float getPrimaryHorizontal(LineInfo line, int index) {
        return mTextLines.getPrimaryHorizontal(line, index);
    }

    private float getTotalTextHeight() {
        return mTextLines.getTotalTextHeight();
    }

    private int getLineCount() {
        return mTextLines.getLineCount();
    }

    private float getLineTop(int line) {
        return mTextLines.getLineTop(line);
    }

    private float getLineBottom(int line) {
        return mTextLines.getLineBottom(line);
    }

    /**
     * 获取指定行的基线位置
     * @param line 行号
     * @return 基线位置的y坐标
     */
    private float getLineBaseline(int line) {
        return mTextLines.getLineBaseline(line);
    }

    /**
     * 根据字符偏移量获取所在行号
     * @param offset 字符偏移量
     * @return 行号
     */
    private int getLineForOffset(int offset) {
        return mTextLines.getLineForOffset(offset);
    }

    /**
     * @param start 起始索引
     * @param end 结束索引
     * @return 返回长度为 2 的数组：{startLine, endLine}
     */
    private int[] getLinesForOffset(int start, int end) {
        return mTextLines.getLinesForOffset(start, end);
    }

    public int getLineForOffset(int lineIndex, int offset) {
        return mTextLines.getLineForOffset(lineIndex, offset);
    }

    /**
     * 在指定行上，根据水平位置x获取最接近的字符偏移量
     * @param line 行号
     * @param x 水平位置
     * @return 字符偏移量
     */
    private int getOffsetForHorizontal(int line, float x) {
        return mTextLines.getOffsetForHorizontal(line, x);
    }

    /** ==================== 布局生成 ==================== */
    private void rebuildLayout() {
        if (isAutoLineBreak()) {
            mTextLines.recalculateAllLinesWithAutoBreak();
        } else {
            mTextLines.recalculateAllLines();
            recalculateLayoutWidth();
        }

        // 更新行号区域宽度
        updateLineNumberAreaWidth();

        // 更新滚动条可见性
        updateScrollBarVisibility();
    }

    /** 动态计算行号区域宽度 */
    private void updateLineNumberAreaWidth() {
        int lineCount = getLineCount();
        String maxLineNumber = String.valueOf(lineCount);
        // 更新最大行号区域宽度，设置行号区域宽度为数字宽度
        mLineNumberAreaWidth = (int) mLineNumberPaint.measureText(maxLineNumber);
        int baseMargin = dp2px(4);
        mLineNumberTextMargin = (int) (baseMargin * Math.min(scaleListener != null ? scaleListener.getLastScaleFactor() : 1, 1.5));
    }

    /** 更新滚动条可用性（是否应该显示） */
    private void updateScrollBarVisibility() {
        // 垂直滚动条：内容高度大于视图高度时需要显示
        mDrawVerticalScrollBar = isVerticalScrollBarEnabled() && getTotalTextHeight() > getHeight() * SCROLL_BAR_THRESHOLD_RATIO;

        // 水平滚动条：非自动换行模式下，内容宽度大于视图宽度时需要显示
        if (!isAutoLineBreak() && isHorizontalScrollBarEnabled()) {
            int contentWidth = (int) mMaxLineWidth;
            int viewWidth = getViewWidthOnAutoLineBreak();
            mDrawHorizontalScrollBar = contentWidth > viewWidth * SCROLL_BAR_THRESHOLD_RATIO;
        } else {
            mDrawHorizontalScrollBar = false;
        }
    }

    /** ==================== 绘制 ==================== */
    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        // 应用过度滚动效果
        drawEdgeEffect(canvas);

        // 应用水平/垂直滚动到整个画布（如果未 setScrollX/Y）
//        canvas.translate(-getCurrentScrollX(), -getCurrentScrollY());

        // 绘制行号区域、文本、当前行高亮背景、选中文本高亮背景、光标、光标手柄、选中文本开始/结束手柄
        drawVisibleLines(canvas);

        // 绘制滚动条（在文本之上绘制）
        drawScrollBars(canvas);
    }

    /** 绘制过度滚动效果 */
    private void drawEdgeEffect(Canvas canvas) {
        boolean needsInvalidate = false;

        // ===== 水平边缘（左/右）=====
        if (!isAutoLineBreak()) {
            EdgeEffect left = getEdgeEffectFromDirection(EdgeEffectDirection.left);
            if (!left.isFinished()) {
                canvas.save();
                // 左边缘：从左向右
                canvas.translate(0, 0);
                canvas.rotate(-90);
                left.setSize(getHeight(), getWidth()); // 交换宽高
                if (left.draw(canvas)) {
                    needsInvalidate = true;
                }
                canvas.restore();
            }

            EdgeEffect right = getEdgeEffectFromDirection(EdgeEffectDirection.right);
            if (!right.isFinished()) {
                canvas.save();
                // 右边缘：从右向左
                canvas.translate(getWidth(), 0);
                canvas.rotate(90);
                right.setSize(getHeight(), getWidth()); // 交换宽高
                if (right.draw(canvas)) {
                    needsInvalidate = true;
                }
                canvas.restore();
            }
        }

        // ===== 垂直边缘（上/下）=====
        {
            EdgeEffect top = getEdgeEffectFromDirection(EdgeEffectDirection.top);
            if (!top.isFinished()) {
                canvas.save();
                // 上边缘：从上向下
                canvas.translate(0, 0);
                // 无需旋转
                top.setSize(getWidth(), getHeight());
                if (top.draw(canvas)) {
                    needsInvalidate = true;
                }
                canvas.restore();
            }

            EdgeEffect bottom = getEdgeEffectFromDirection(EdgeEffectDirection.bottom);
            if (!bottom.isFinished()) {
                canvas.save();
                // 下边缘：从下向上
                canvas.translate(0, getHeight());
                canvas.rotate(180, getWidth() / 2f, 0);
                bottom.setSize(getWidth(), getHeight());
                if (bottom.draw(canvas)) {
                    needsInvalidate = true;
                }
                canvas.restore();
            }
        }

        if (needsInvalidate) {
            postInvalidateOnAnimation();
        }
    }

    /** 返回 rect 与 avoid 列表的差集（可能多个矩形） */
    private static List<RectF> diffRect(RectF rect, List<RectF> avoid) {
        Region dst = new Region();
        dst.set((int) rect.left, (int) rect.top, (int) rect.right, (int) rect.bottom);

        for (RectF a : avoid) {
            Region op = new Region();
            op.set((int) a.left, (int) a.top, (int) a.right, (int) a.bottom);
            dst.op(op, Region.Op.DIFFERENCE);   // 抠掉相交部分
        }

        /* 把 Region 转回 List<RectF> */
        List<RectF> out = new ArrayList<>();
        RegionIterator it = new RegionIterator(dst);
        Rect tmp = new Rect();
        while (it.next(tmp)) {
            out.add(new RectF(tmp));
        }
        return out;
    }

    private boolean isLineVisible(int lineIndex, int firstVisibleLine, int lastVisibleLine) {
        return lineIndex >= firstVisibleLine && lineIndex <= lastVisibleLine;
    }

    /** 绘制行号区域、文本、当前行高亮背景、选中文本高亮背景、光标、光标手柄、选中文本开始/结束手柄 */
    private void drawVisibleLines(Canvas canvas) {
        List<LineInfo> mLines = getLinesData();

        // 获取可见行范围
        int scrollY = getCurrentScrollY();
        int firstVisibleLine = getLineForVertical(scrollY);
        int lastVisibleLine = getLineForVertical(scrollY + getHeight());

        int currentLine = mCursor.currentLine();
        boolean isCurrentLineVisible = isLineVisible(currentLine, firstVisibleLine, lastVisibleLine);
        boolean hasFocus  = hasFocus();
        boolean hasSelection = hasSelection();
        int[] selectionRange = hasSelection ? getSelectionRange() : null;
        float[] selectionPosition = hasSelection ? new float[]{-1, -1, -1, -1} : null;

        // 用于存储绘制搜索高亮时排除区域的列表
        List<RectF> exclusionRects = new ArrayList<>();

        // 绘制当前行高亮背景（如果有焦点且启用高亮, 在行号区域绘制前绘制，否则会将行号区域的行号数字与分割线覆盖）
        if (!hasSelection && mHighlightCurrentLine && (isCurrentLineVisible || isAutoLineBreak())) {
            drawCurrentLineHighlightForLine(canvas, currentLine, mLines, firstVisibleLine, lastVisibleLine);
        }

        // 绘制行号区域
        if (isLineNumberAreaEnabled()) drawLineNumberArea(canvas, mLines, firstVisibleLine, lastVisibleLine);

        // 按行绘制
        for (int i = firstVisibleLine; i <= lastVisibleLine; i++) {
            LineInfo line = mLines.get(i);

            // 跳过完全不可见的行
            if (line.bottom < scrollY || line.top > scrollY + getHeight()) continue;

            // 清空排除区域列表（每行重新开始）
            exclusionRects.clear();

            VisibleCharInfo info = getLineVisibleCharIndex(getLineText(line), line, getWidth(), getTextBeginOffset(), i);

            // 绘制选中背景（如果该行有选中文本）
            if (hasSelection) drawSelectionForLine(canvas, line, i, selectionRange, mTextLines.isEndWithNewline(line), info,
                    selectionPosition, exclusionRects);

            // 绘制括号高亮背景（如果该行有括号高亮）
            if (hasFocus && !hasSelection) drawBracketHighlightForLine(canvas, line, info, exclusionRects);

            // 绘制搜索高亮（如果该行有搜索匹配）
            if (mSearchUtil.isSearchActive()) drawSearchHighlightForLine(canvas, line, i, info, exclusionRects);

            // 绘制文字 - 使用高亮文本或普通文本
            if (mLanguage != null && !mLanguage.isEmpty() && mSyntaxHighlightEnable) {
                drawHighlightedTextForLine(canvas, line, i, info);
            } else {
                drawNormalTextForLine(canvas, line, info);
            }
        }

        // 绘制光标与手柄（如果光标在该行且没有选中文本）
        if (hasFocus && isEditable() && !hasSelection && (mCursorVisible || mCursorHandleVisible)
                && isCurrentLineVisible && mCursor.currentOffsetX() != -1) {
            drawCursorWithHandleForLine(canvas, mLines.get(currentLine));
        }

        // 绘制选中文本的选择手柄（如果该行是选中文本的起始或结束行）
        if (hasSelection && mDrawSelectionHandle) drawSelectionHandlesForLine(canvas, selectionPosition);
    }

    /** 绘制当前行高亮背景（针对单行） */
    private void drawCurrentLineHighlightForLine(Canvas canvas, int currentLineIndex, List<LineInfo> mLines,
                                                 int firstVisibleLine, int lastVisibleLine) {
        if (isAutoLineBreak()) {
            // 1. 找到当前片段行所在的原始行号
            int originalLineNumber = mTextLines.getOriginalLineNumber(currentLineIndex);

            // 2. 找到该原始行的所有片段行
            int startSegmentIndex = currentLineIndex;
            while (startSegmentIndex > 0 && mTextLines.getOriginalLineNumber(startSegmentIndex - 1) == originalLineNumber) {
                startSegmentIndex--;
            }

            int endSegmentIndex = currentLineIndex;
            while (endSegmentIndex < mTextLines.getLineCount() - 1 &&
                    mTextLines.getOriginalLineNumber(endSegmentIndex + 1) == originalLineNumber) {
                endSegmentIndex++;
            }

            // 3. 计算原始行在可见区域内的相交部分
            int visibleStart = Math.max(startSegmentIndex, firstVisibleLine);
            int visibleEnd = Math.min(endSegmentIndex, lastVisibleLine);

            // 4. 如果没有相交部分，则不绘制
            if (visibleStart > visibleEnd) {
                return;
            }

            // 5. 获取相交部分的顶部和底部
            LineInfo visibleStartLine = mLines.get(visibleStart);
            LineInfo visibleEndLine = mLines.get(visibleEnd);

            // 6. 计算矩形区域
            float lineLeft = 0;
            float lineRight = Math.max(mMaxLineWidth, getWidth()) + getTextBeginOffset() * 2;

            // 7. 绘制与可见区域相交的部分
            canvas.drawRect(lineLeft, visibleStartLine.top, lineRight, visibleEndLine.bottom, mCurrentLineHighlightPaint);
        } else {
            float lineLeft = 0;
            float lineRight = Math.max(mMaxLineWidth, getWidth()) + getTextBeginOffset() + mHandleSize;
            LineInfo line = mLines.get(currentLineIndex);
            canvas.drawRect(lineLeft, line.top, lineRight, line.bottom, mCurrentLineHighlightPaint);
        }
    }

    /**
     * 计算一行中可见的字符范围，并返回累积宽度数组
     */
    private VisibleCharInfo getLineVisibleCharIndex(char[] lineText, LineInfo line, int viewWidth, int textBeginOffset, int lineIndex) {
        int lineStart = line.start; int lineEnd = line.end; int lineLength = lineText.length;
        int cursorLine = mCursor.currentLine(); int cursorPosition = mCursor.currentPosition();

        // 测量整行每个字符宽度
        float[] charWidths = new float[lineLength];
        mTextPaint.getTextWidths(lineText, 0, lineLength, charWidths);
        float[] cumulativeWidths = new float[lineLength + 1];

        if (isAutoLineBreak()) {
            // 计算累积宽度数组
            for (int i = 0; i < lineLength; i++) {
                cumulativeWidths[i + 1] = cumulativeWidths[i] + charWidths[i];
            }

            if (cursorLine == lineIndex && cursorPosition >= lineStart && cursorPosition <= lineEnd) {
                mCursor.updateOffsetX(cumulativeWidths[cursorPosition - lineStart]);
            }
            visibleCharInfo.visibleStart = lineStart;
            visibleCharInfo.visibleEnd = lineEnd;
            visibleCharInfo.baseOffsetX = 0;
            visibleCharInfo.cumulativeWidths = cumulativeWidths; // 自动换行模式返回完整累积宽度
            return visibleCharInfo;
        } else {
            int scrollX = getCurrentScrollX();
            float leftBorderWidth = Math.max(0, scrollX - textBeginOffset * 2);
            float rightBorderWidth = scrollX + viewWidth;
            int startCharIndex = -1; int endCharIndex = lineLength;

            // 计算累积宽度数组
            for (int i = 0; i < lineLength; i++) {
                cumulativeWidths[i + 1] = cumulativeWidths[i] + charWidths[i];
                if (cumulativeWidths[i + 1] > leftBorderWidth && startCharIndex == -1) startCharIndex = i;
                if (cumulativeWidths[i + 1] > rightBorderWidth || i + 1 == lineLength) {
                    endCharIndex = i + 1;
                    break;
                }
            }

            if (startCharIndex == -1) startCharIndex = 0;
            endCharIndex = Math.min(Math.max(endCharIndex, startCharIndex), lineLength);

            int visibleStart = startCharIndex + lineStart;
            int visibleEnd = endCharIndex + lineStart;

            if (cursorLine == lineIndex && cursorPosition >= visibleStart && cursorPosition <= visibleEnd) {
                mCursor.updateOffsetX(cumulativeWidths[cursorPosition - lineStart]);
            }

            visibleCharInfo.visibleStart = visibleStart;
            visibleCharInfo.visibleEnd = visibleEnd;
            visibleCharInfo.baseOffsetX = cumulativeWidths[startCharIndex];
            visibleCharInfo.cumulativeWidths = cumulativeWidths; // 返回整行累积宽度供后续复用
            return visibleCharInfo;
        }
    }

    /** 获取应绘制选中背景范围（针对单行） */
    private int[] getDrawnSelectionRangeForLine(int lineStart, int lineEnd, int lineIndex, int[] selectionRange) {
        int selectionStart = selectionRange[0]; int selectionEnd = selectionRange[1];
        int startLine = selectionRange[2]; int endLine = selectionRange[3];

        int[] range;
        if (lineIndex == startLine && lineIndex == endLine) {
            // 选中文本在同一行
            range = new int[]{selectionStart, selectionEnd};
        } else if (lineIndex == startLine) {
            // 选中文本的起始行
            range = new int[]{selectionStart, lineEnd};
        } else if (lineIndex == endLine) {
            // 选中文本的结束行
            range = new int[]{lineStart, selectionEnd};
        } else if (selectionStart <= lineStart && selectionEnd >= lineEnd) {
            // 选中文本完全包含该行
            range = new int[]{lineStart, lineEnd};
        } else {
            range = new int[]{-1, -1}; // 没有交集
        }
        return range;
    }

    /** 绘制选中背景（针对单行） */
    private void drawSelectionForLine(Canvas canvas, LineInfo line, int lineIndex, int[] selectionRange, boolean endWithNewline,
                                      VisibleCharInfo visibleCharInfo, float[] selectionPosition, List<RectF> exclusionRects) {
        if (!hasSelection() || selectionRange == null) return;

        int lineStart = line.start; int lineEnd = line.end;
        int selectionStart = selectionRange[0]; int selectionEnd = selectionRange[1];
        int startLine = selectionRange[2]; int endLine = selectionRange[3];
        float[] widths = visibleCharInfo.cumulativeWidths;

        // 检查选中区域是否与该行有交集
        if (selectionEnd < lineStart || selectionStart > lineEnd || widths == null) return;

        int[] range = getDrawnSelectionRangeForLine(lineStart, lineEnd, lineIndex, selectionRange);
        int textBeginOffset = getTextBeginOffset();
        int visibleStart = visibleCharInfo.visibleStart; int visibleEnd = visibleCharInfo.visibleEnd;

        if (range[0] > visibleEnd || range[1] < visibleStart) return;
        float left = widths[Math.max(visibleCharInfo.visibleStart, range[0]) - lineStart];
        float right = widths[Math.min(visibleCharInfo.visibleEnd, range[1]) - lineStart];
        if (endWithNewline && lineIndex != endLine && (lineIndex == startLine || (selectionStart <= lineStart && selectionEnd >= lineEnd))) {
            right += mTextPaint.measureChar(' ');
        }

        if (lineIndex == startLine && selectionPosition != null && selectionPosition.length > 3) {
            selectionPosition[0] = line.bottom;
            selectionPosition[1] = left;
        }
        if (lineIndex == endLine && selectionPosition != null && selectionPosition.length > 3) {
            selectionPosition[2] = line.bottom;
            selectionPosition[3] = right;
        }

        left += textBeginOffset;
        right += textBeginOffset;

        // 确保right不小于left
        if (right < left) right = left;

        // 处理只包含换行符的行
        if (left == right) {
            // 如果当前行是结束手柄所在行，则不绘制空格宽度的背景
            if (lineIndex == endLine) return;
            float spaceWidth = mTextPaint.measureChar(' ');
            right = left + spaceWidth;
        }

        canvas.drawRect(left, line.top, right, line.bottom, mSelectionPaint);

        exclusionRects.add(new RectF(left, line.top, right, line.bottom));
    }

    /** 绘制括号高亮背景（针对单行） */
    private void drawBracketHighlightForLine(Canvas canvas, LineInfo line, VisibleCharInfo visibleCharInfo, List<RectF> exclusionRects) {
        int startIndex = this.mBracketStartIndex; int endIndex = this.mBracketEndIndex;
        int visibleStart = visibleCharInfo.visibleStart; int visibleEnd = visibleCharInfo.visibleEnd;
        if (startIndex != -1 && startIndex >= visibleStart && startIndex <= visibleEnd && startIndex != line.end) {
            drawBracketHighlightForLine(canvas, line, startIndex, visibleCharInfo.cumulativeWidths, exclusionRects);
        }

        if (endIndex != -1 && endIndex >= visibleStart && endIndex <= visibleEnd && endIndex != line.end) {
            drawBracketHighlightForLine(canvas, line, endIndex, visibleCharInfo.cumulativeWidths, exclusionRects);
        }
    }

    /** 绘制单个括号高亮背景（针对单行） */
    private void drawBracketHighlightForLine(Canvas canvas, LineInfo line, int bracketIndex, float[] widths, List<RectF> exclusionRects) {
        int relativeIndex = bracketIndex - line.start;
        if (bracketIndex == -1 || widths == null || relativeIndex < 0 || relativeIndex >= widths.length) {
            return;
        }

        float left = widths[relativeIndex] + getTextBeginOffset();
        float charWidth = mTextPaint.measureText(String.valueOf(mTextLines.charAt(bracketIndex)));

        canvas.drawRect(left, line.top, left + charWidth, line.bottom, mBracketHighlightPaint);
        exclusionRects.add(new RectF(left, line.top, left + charWidth, line.bottom));
    }

    /** 绘制搜索高亮（针对单行） */
    private void drawSearchHighlightForLine(Canvas canvas, LineInfo line, int lineIndex, VisibleCharInfo visibleCharInfo,
                                            List<RectF> exclusionRects) {
        if (!mSearchUtil.isSearchActive() || mSearchUtil.getSearchResultCount() == 0) {
            return;
        }

        // 获取当前行对应的搜索结果列表
        List<SearchUtil.SearchResult> resultsForLine = mSearchUtil.getLineSearchResult(lineIndex);

        if (resultsForLine == null || resultsForLine.isEmpty()) {
            return;
        }

        int visibleStart = visibleCharInfo.visibleStart; int visibleEnd = visibleCharInfo.visibleEnd;
        float[] widths = visibleCharInfo.cumulativeWidths;
        int lineStart = line.start; int lineEnd = line.end;
        int textBeginOffset = getTextBeginOffset();
        RectF region = new RectF();
        for (SearchUtil.SearchResult result : resultsForLine) {
            int start = Math.max(lineStart, result.start);
            int end = Math.min(lineEnd, result.end);
            if (start > visibleEnd) break;
            if (end < visibleStart) continue;
            float startX = widths[Math.max(start, visibleStart) - lineStart] + textBeginOffset;
            float endX = widths[Math.min(end, visibleEnd) - lineStart] + textBeginOffset;

            region.set(startX, line.top, endX, line.bottom);
            List<RectF> remains = diffRect(region, exclusionRects);
            for (RectF rectF : remains) canvas.drawRect(rectF, mSearchHighlightPaint);
        }
    }

    /**
     * 绘制普通文本行（无高亮）
     */
    private void drawNormalTextForLine(Canvas canvas, LineInfo line, VisibleCharInfo info) {
        char[] lineText = mTextLines.getChars(line.start, line.end);
        int textBeginOffset = getTextBeginOffset();
        int startCharIndex = info.visibleStart; int endCharIndex = info.visibleEnd;

        if (startCharIndex >= endCharIndex) return;

        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        float baseline = line.top - fm.ascent;

        int lineRelStart = startCharIndex - line.start;
        float offsetX = info.baseOffsetX + textBeginOffset;

        canvas.drawText(lineText, lineRelStart, endCharIndex - startCharIndex, offsetX, baseline, mTextPaint);
    }

    /**
     * 查找原始行的起始位置
     */
    private int findOriginalLineStart(int originalLineNumber, int currentDisplayLineIndex) {
        if (!isAutoLineBreak()) {
            // 非自动换行模式，直接返回0
            return 0;
        }

        // 向前查找，直到找到原始行的起始显示行
        for (int i = currentDisplayLineIndex; i >= 0; i--) {
            if (mTextLines.isOriginalLineStart(i) && mTextLines.getOriginalLineNumber(i) == originalLineNumber) {
                // 找到原始行的起始显示行
                LineInfo startLine = mTextLines.getIndexLineInfo(i);
                return startLine.start;
            }
        }

        // 如果没找到，假设从文本开始处
        return 0;
    }

    /**
     * 绘制普通可见文本
     */
    private void drawNormalVisibleText(Canvas canvas, char[] lineText, int visibleStart, int visibleEnd, float lineTop, float offsetX) {
        if (visibleStart >= visibleEnd) return;

        // 计算基线位置
        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        float baseline = lineTop - fm.ascent;

        // 绘制文本
        canvas.drawText(lineText, visibleStart, visibleEnd - visibleStart, offsetX, baseline, mTextPaint);
    }

    /**
     * 绘制高亮文本行
     */
    private void drawHighlightedTextForLine(Canvas canvas, LineInfo line, int lineIndex, VisibleCharInfo info) {
        char[] lineText = getLineText(line);
        int textBeginOffset = getTextBeginOffset();
        int visibleStartRel = info.visibleStart - line.start; int visibleEndRel = info.visibleEnd - line.start;

        if (visibleStartRel >= visibleEndRel) return;

        List<SyntaxHighlighter.HighlightSpan> visibleSpans;

        if (isAutoLineBreak()) {
            int originalLineNumber = mTextLines.getOriginalLineNumber(lineIndex);
            LineInfo displayLine = mTextLines.getIndexLineInfo(lineIndex);
            int originalLineStart = findOriginalLineStart(originalLineNumber, lineIndex);
            visibleSpans = mSyntaxHighlighter.getHighlightSpansForDisplayLine(originalLineNumber, visibleStartRel, visibleEndRel,
                    originalLineStart, displayLine.start, displayLine.end);
        } else {
            visibleSpans = mSyntaxHighlighter.getVisibleSpansForLine(lineIndex, visibleStartRel, visibleEndRel);
        }

        if (visibleSpans == null || visibleSpans.isEmpty()) {
            // 无高亮，绘制普通文本
            drawNormalVisibleText(canvas, lineText, visibleStartRel, visibleEndRel, line.top, textBeginOffset + info.baseOffsetX);
            return;
        }

        // 绘制高亮文本
        drawHighlightedTextWithCumulative(canvas, lineText, line.top, visibleStartRel, visibleEndRel,
                textBeginOffset + info.baseOffsetX, info.cumulativeWidths, visibleSpans);
    }

    /**
     * 利用累积宽度数组绘制高亮文本
     */
    private void drawHighlightedTextWithCumulative(Canvas canvas, char[] lineText, float lineTop, int visibleStartRel, int visibleEndRel,
                                                   float offsetX, float[] cumulativeWidths,
                                                   List<SyntaxHighlighter.HighlightSpan> spans) {
        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        float baseline = lineTop - fm.ascent;

        int currentPos = visibleStartRel; // 当前已绘制到的字符索引（相对于行首）
        int originalColor = mTextPaint.getColor();

        for (SyntaxHighlighter.HighlightSpan span : spans) {
            int spanStart = span.start; // 相对于行首的起始索引
            int spanEnd = span.end;     // 相对于行首的结束索引（不包含）

            // 绘制 span 之前的普通文本
            if (currentPos < spanStart) {
                int drawLength = spanStart - currentPos;
                float startX = offsetX + (cumulativeWidths[currentPos] - cumulativeWidths[visibleStartRel]);
                mTextPaint.setColor(originalColor);
                canvas.drawText(lineText, currentPos, drawLength, startX, baseline, mTextPaint);
                currentPos = spanStart;
            }

            // 绘制高亮文本
            if (currentPos < spanEnd) {
                int drawLength = spanEnd - currentPos;
                float startX = offsetX + (cumulativeWidths[currentPos] - cumulativeWidths[visibleStartRel]);
                mTextPaint.setColor(span.color);
                canvas.drawText(lineText, currentPos, drawLength, startX, baseline, mTextPaint);
                currentPos = spanEnd;
            }
        }

        // 绘制剩余普通文本
        if (currentPos < visibleEndRel) {
            int drawLength = visibleEndRel - currentPos;
            float startX = offsetX + (cumulativeWidths[currentPos] - cumulativeWidths[visibleStartRel]);
            mTextPaint.setColor(originalColor);
            canvas.drawText(lineText, currentPos, drawLength, startX, baseline, mTextPaint);
        }

        // 恢复原始颜色
        mTextPaint.setColor(originalColor);
    }

    /** 绘制光标与手柄（针对单行） */
    private void drawCursorWithHandleForLine(Canvas canvas, LineInfo line) {
        int textBeginOffset = getTextBeginOffset();
        float x = mCursor.currentOffsetX() + textBeginOffset;
        mCursor.updateOffsetX(-1);
        int scrollX = getCurrentScrollX(); int scrollY = getCurrentScrollY();
        float leftBorderWidth = Math.max(0, scrollX - textBeginOffset * 2);
        float rightBorderWidth = scrollX + getWidth();

        if (x > rightBorderWidth && x < leftBorderWidth) return;

        if (mCursorVisible) {
            float scaleRatio = scaleListener != null ? Math.min(scaleListener.getLastScaleFactor(), 1f) : 1f;
            mCursorPaint.setStrokeWidth(mCursorWidth * scaleRatio);
            canvas.drawLine(x, line.top, x, line.bottom, mCursorPaint);
        }

        if (mCursorHandleVisible) {
            int handleSize = mHandleSize;
            float handleY = line.bottom;
            float handleX = x - handleSize / 2f;

            mCursorHandleRect.set(handleX - scrollX, handleY - scrollY,
                    handleX - scrollX + handleSize, handleY - scrollY + handleSize);

            if (mCursorHandleBitmap != null) {
                canvas.drawBitmap(mCursorHandleBitmap, handleX, handleY, null);
            }
        }
    }

    /** 绘制选中文本的选择手柄（针对单行） */
    private void drawSelectionHandlesForLine(Canvas canvas, float[] selectionPosition) {
        if (!hasSelection() || mStartHandleBitmap == null || mEndHandleBitmap == null) return;

        int textBeginOffset = getTextBeginOffset();
        float startX = selectionPosition[1];
        float startY = selectionPosition[0];
        float endX = selectionPosition[3];
        float endY = selectionPosition[2];

        if (startX != -1 && startY != -1) {
            startX += textBeginOffset;
            float startHandleX = startX - mHandleSize; // 向左调整
            mStartHandleRect.set(startX - mHandleSize * 0.7f, startY, startX, startY + mHandleSize);
            canvas.drawBitmap(mStartHandleBitmap, startHandleX, startY, null);
        }

        if (endX != -1 && endY != -1) {
            endX += textBeginOffset;
            mEndHandleRect.set(endX - mHandleSize * 0.3f, endY, endX + mHandleSize, endY + mHandleSize);
            canvas.drawBitmap(mEndHandleBitmap, endX, endY, null);
        }
    }

    /** 绘制行号区域 - 在左侧区域绘制，考虑水平滚动偏移 */
    private void drawLineNumberArea(Canvas canvas, List<LineInfo> mLines, int firstVisibleLine, int lastVisibleLine) {
        if (mLines.isEmpty()) return;

        // 计算行号区域 - 在左侧区域内，考虑水平滚动偏移（如果canvas已经平移过，不用考虑水平滚动偏移）
        int lineNumberRight = mLineNumberAreaWidth + (mLineNumberAreaRightOffset * 3 / 5);

        // 如果行号区域已经完全滚出屏幕左侧，则不绘制
        if (lineNumberRight < 0) return;

        // 计算分割线位置（行号区域右边界）
        float dividerX = mLineNumberAreaWidth + mLineNumberAreaRightOffset;
        float dividerTop = mLines.get(firstVisibleLine).top;
        float dividerBottom = mLines.get(lastVisibleLine).bottom;
        if (lastVisibleLine == mLines.size() - 1) {
            int maxY = getMaxScrollY();
            dividerBottom = (maxY + Math.abs(maxY - dividerBottom));
        }

        int viewHeight = getHeight();
        if (dividerBottom - dividerTop < viewHeight) dividerBottom += viewHeight; // 行数较少，无法垂直滚动时

        // 绘制行号区域背景
        int originalColor = mLineNumberPaint.getColor();
        mLineNumberPaint.setColor(lineNumberAreaBackgroundColor);
        canvas.drawRect(0, dividerTop, dividerX, dividerBottom, mLineNumberPaint);
        mLineNumberPaint.setColor(originalColor);

        // 绘制可见行的行号
        for (int line = firstVisibleLine; line <= lastVisibleLine; line++) {
            // 在自动换行模式下，只绘制原始行的起始段
            if (isAutoLineBreak() && !mTextLines.isOriginalLineStart(line)) continue;
            // 绘制行号，考虑水平滚动偏移
            canvas.drawText(String.valueOf(mTextLines.getOriginalLineNumber(line)), lineNumberRight, getLineBaseline(line), mLineNumberPaint);
        }

        float scaleRatio = scaleListener != null ? Math.max(scaleListener.getLastScaleFactor(), 0.8f) : 1f;

        // 绘制分割线（包括高亮竖线）
        drawLineNumberDivider(canvas, dividerX, dividerTop, dividerBottom, scaleRatio);
    }

    /**
     * 绘制行号区域的分割线，包括高亮竖线
     * 注意：先绘制高亮竖线，然后绘制普通分割线时跳过高亮区域
     *
     * @param canvas     画布
     * @param dividerX   分割线X坐标（行号区域右边界）
     * @param dividerTop 分割线顶部位置
     * @param dividerBottom 分割线底部位置
     * @param scaleRatio 缩放比例
     */
    private void drawLineNumberDivider(Canvas canvas, float dividerX, float dividerTop, float dividerBottom, float scaleRatio) {
        // 设置分割线画笔的基本宽度
        mLineNumberDividerPaint.setStrokeWidth(mLineNumberDividerWidth * scaleRatio);

        // 如果有括号高亮，先绘制高亮竖线
        float highlightTop = -1f, highlightBottom = -1f;
        int start = mBracketStartIndex; int end = mBracketEndIndex;
        if (start > end) { int tmp = start; start = end; end = tmp; }
        if (start != -1 && end != -1 && !hasSelection()) {
            int[] se = getLinesForOffset(start, end);
            int startLine = se[0];
            int endLine = se[1];
            int lineCount = getLineCount();
            boolean autoLineBreak = isAutoLineBreak();

            // 自动换行时，相邻片段行中上一行结尾字符索引=下一行的起始字符索引，反括号在下一片段行
            if (autoLineBreak && endLine < lineCount - 1 && getIndexLineInfo(endLine + 1).start == end) endLine++;
            if (autoLineBreak && startLine < lineCount - 1 && startLine > 1 && getIndexLineInfo(startLine + 1).start == start) startLine++;

            if (startLine != endLine && startLine >= 0 && endLine >= 0 && startLine < lineCount && endLine < lineCount) {

                // 计算高亮竖线的区域
                highlightTop = getLineTop(startLine);
                highlightBottom = getLineBottom(endLine);

                int scrollY = getCurrentScrollY();

                // 确保区域在可见范围内
                highlightTop = Math.max(highlightTop, scrollY);
                highlightBottom = Math.min(highlightBottom, scrollY + getHeight());

                if (highlightTop < highlightBottom) {
                    // 保存原始颜色
                    int originalColor = mLineNumberDividerPaint.getColor();

                    // 设置画笔高亮颜色
                    mLineNumberDividerPaint.setColor(lineNumberDividerHighlightColor);
                    mLineNumberDividerPaint.setStrokeWidth(mLineNumberDividerWidth * 2 * scaleRatio); // 加粗高亮线

                    // 绘制高亮竖线
                    canvas.drawLine(dividerX, highlightTop, dividerX, highlightBottom, mLineNumberDividerPaint);

                    // 恢复画笔设置
                    mLineNumberDividerPaint.setColor(originalColor);
                    mLineNumberDividerPaint.setStrokeWidth(mLineNumberDividerWidth * scaleRatio);
                }
            }
        }

        // 绘制普通分割线，跳过高亮区域（如果存在）
        if (highlightTop >= 0 && highlightBottom > highlightTop) {
            // 高亮区域上方绘制分割线
            if (dividerTop < highlightTop) {
                canvas.drawLine(dividerX, dividerTop, dividerX, highlightTop, mLineNumberDividerPaint);
            }

            // 高亮区域下方绘制分割线
            if (highlightBottom < dividerBottom) {
                canvas.drawLine(dividerX, highlightBottom, dividerX, dividerBottom, mLineNumberDividerPaint);
            }
            // 高亮区域本身不绘制普通分割线，已经绘制了高亮竖线
        } else {
            // 没有高亮区域时，绘制完整的分割线
            canvas.drawLine(dividerX, dividerTop, dividerX, dividerBottom, mLineNumberDividerPaint);
        }
    }

    /** 绘制滚动条区域 */
    private void drawScrollBars(Canvas canvas) {
        // 绘制垂直滚动条
        if (mDrawVerticalScrollBar && mVerticalScrollBarAlpha > 0) {
            int scrollX = getCurrentScrollX();
            int scrollBarRight = scrollX + getWidth();
            int scrollBarLeft = scrollBarRight - mScrollBarWidth;

            // 设置透明度
            int originalAlpha = mScrollBarPaint.getAlpha();
            int originalThumbAlpha = mScrollThumbPaint.getAlpha();

            mScrollBarPaint.setAlpha((int) (originalAlpha * mVerticalScrollBarAlpha));
            mScrollThumbPaint.setAlpha((int) (originalThumbAlpha * mVerticalScrollBarAlpha));

            int viewHeight = getHeight();
            int scrollY = getCurrentScrollY();

            // 绘制滚动条背景
            canvas.drawRect(scrollBarLeft, scrollY, scrollBarRight, scrollY + viewHeight, mScrollBarPaint);

            // 计算滚动把手位置和大小
            float thumbHeight = Math.max(mScrollThumbMinHeight, viewHeight * viewHeight / getTotalTextHeight());
            float thumbTop = scrollY + (viewHeight - thumbHeight) * scrollY / getMaxScrollY();
            float thumbBottom = thumbTop + thumbHeight;

            // 转换成屏幕坐标，不考虑滚动偏移，这样可直接与event.getX(), event.getY()比较，同时添加触摸范围
            mVerticalScrollThumbRect.set(scrollBarLeft - scrollX - mExtraTouchScrollBarWidth, thumbTop - scrollY,
                    scrollBarRight - scrollX + mExtraTouchScrollBarWidth, thumbBottom - scrollY);

            // 设置滚动把手颜色（仅在拖动时高亮）
            mScrollThumbPaint.setColor(mDraggingVerticalScroll ? scrollThumbHighlightColor : scrollThumbColor);

            // 绘制滚动把手（圆角矩形）
//            canvas.drawRoundRect(mVerticalScrollThumbRect, mScrollBarWidth, mScrollBarWidth, thumbPaint);

            // 无圆角矩形
            canvas.drawRect(scrollBarLeft, thumbTop, scrollBarRight, thumbBottom, mScrollThumbPaint);

            // 恢复透明度
            mScrollBarPaint.setAlpha(originalAlpha);
            mScrollThumbPaint.setAlpha(originalThumbAlpha);
        }

        // 绘制水平滚动条（仅在非自动换行模式下）
        if (mDrawHorizontalScrollBar && mHorizontalScrollBarAlpha > 0) {
            int scrollY = getCurrentScrollY();
            int scrollBarBottom = scrollY + getHeight();
            int scrollBarTop = scrollBarBottom - mScrollBarWidth;

            // 设置透明度
            int originalAlpha = mScrollBarPaint.getAlpha();
            int originalThumbAlpha = mScrollThumbPaint.getAlpha();

            mScrollBarPaint.setAlpha((int) (originalAlpha * mHorizontalScrollBarAlpha));
            mScrollThumbPaint.setAlpha((int) (originalThumbAlpha * mHorizontalScrollBarAlpha));

            int viewWidth = getWidth();
            int scrollX = getCurrentScrollX();

            // 绘制滚动条背景
            canvas.drawRect(scrollX, scrollBarTop, scrollX + viewWidth, scrollBarBottom, mScrollBarPaint);

            // 计算滚动把手位置和大小
            int contentWidth = (int) mMaxLineWidth;

            float thumbWidth = Math.max(mScrollThumbMinHeight, viewWidth * viewWidth / (float) contentWidth);
            float thumbLeft = scrollX +  (viewWidth - thumbWidth) * scrollX / getMaxScrollX();
            float thumbRight = thumbLeft + thumbWidth;

            // 转换成屏幕坐标，不考虑滚动偏移，这样可直接与event.getX(), event.getY()比较，同时添加触摸范围
            mHorizontalScrollThumbRect.set(thumbLeft - scrollX, scrollBarTop - scrollY,
                    thumbRight - scrollX, scrollBarBottom - scrollY);

            // 设置滚动把手颜色（仅在拖动时高亮）
            mScrollThumbPaint.setColor(mDraggingHorizontalScroll ? scrollThumbHighlightColor : scrollThumbColor);

            // 绘制滚动把手（圆角矩形）
//            canvas.drawRoundRect(mHorizontalScrollThumbRect, mScrollBarWidth, mScrollBarWidth, thumbPaint);

            // 无圆角矩形
            canvas.drawRect(thumbLeft, scrollBarTop, thumbRight, scrollBarBottom, mScrollThumbPaint);

            // 恢复透明度
            mScrollBarPaint.setAlpha(originalAlpha);
            mScrollThumbPaint.setAlpha(originalThumbAlpha);
        }
    }

    /** 检查并更新括号高亮 */
    private void updateBracketHighlight() {
        mBracketStartIndex = -1;
        mBracketEndIndex = -1;

        int cursorIndex = mCursor.currentPosition();
        int length = mTextLines.length();

        if (length == 0 || hasSelection()) {
            return;
        }

        // 检查光标左侧字符
        if (cursorIndex > 0 && cursorIndex <= length) {
            char leftChar = mTextLines.charAt(cursorIndex - 1);
            int matchingIndex = findMatchingBracket(cursorIndex - 1, leftChar);
            if (matchingIndex != -1) {
                mBracketStartIndex = cursorIndex - 1;
                mBracketEndIndex = matchingIndex;
                return;
            }
        }

        // 检查光标右侧字符
        if (cursorIndex < length) {
            char rightChar = mTextLines.charAt(cursorIndex);
            int matchingIndex = findMatchingBracket(cursorIndex, rightChar);
            if (matchingIndex != -1) {
                mBracketStartIndex = cursorIndex;
                mBracketEndIndex = matchingIndex;
            }
        }
    }

    /** 查找匹配的括号 */
    private int findMatchingBracket(int index, char bracket) {
        // 确定括号类型和搜索方向
        int direction = 0;
        char leftBracket = 0;
        char rightBracket = 0;

        for (int i = 0; i < LEFT_BRACKETS.length; i++) {
            if (bracket == LEFT_BRACKETS[i]) {
                direction = 1; // 向右搜索
                leftBracket = LEFT_BRACKETS[i];
                rightBracket = RIGHT_BRACKETS[i];
                break;
            } else if (bracket == RIGHT_BRACKETS[i]) {
                direction = -1; // 向左搜索
                leftBracket = LEFT_BRACKETS[i];
                rightBracket = RIGHT_BRACKETS[i];
                break;
            }
        }

        if (direction == 0) return -1; // 不是括号

        int count = 0;
        if (direction > 0) {
            // 向右搜索匹配的右括号
            for (int i = index + 1; i < mTextLines.length(); i++) {
                char c = mTextLines.charAt(i);
                if (c == leftBracket) {
                    count++;
                } else if (c == rightBracket) {
                    if (count == 0) {
                        return i; // 找到匹配的右括号
                    }
                    count--;
                }
            }
        } else {
            // 向左搜索匹配的左括号
            for (int i = index - 1; i >= 0; i--) {
                char c = mTextLines.charAt(i);
                if (c == rightBracket) {
                    count++;
                } else if (c == leftBracket) {
                    if (count == 0) {
                        return i; // 找到匹配的左括号
                    }
                    count--;
                }
            }
        }

        return -1; // 没有找到匹配的括号
    }

    /** 获取选中范围start: int[0], end: int[1], startLine: int[3], endLine: int[4] */
    private int[] getSelectionRange() {
        int selectionStart = getSelectionStart(); int selectionEnd = getSelectionEnd();
        int[] selectionLineIndex = getLinesForOffset(selectionStart, selectionEnd);
        int startLine = selectionLineIndex[0]; int endLine = selectionLineIndex[1];
        if (isAutoLineBreak() && getIndexLineInfo(startLine).end == selectionStart
                && mTextLines.charAt(selectionStart) != '\n') startLine = startLine < endLine ? startLine + 1 : endLine;
        return new int[]{selectionStart, selectionEnd, startLine, endLine};
    }

    /** 选中起始位置 */
    public int getRealSelectionStart() { return mSelectionStart; }

    /** 选中结束位置 */
    public int getRealSelectionEnd() { return mSelectionEnd; }

    /** 选中起始位置-最小值 */
    public int getSelectionStart() { return Math.min(getRealSelectionStart(), getRealSelectionEnd()); }

    /** 选中结束位置-最大值 */
    public int getSelectionEnd() { return Math.max(getRealSelectionStart(), getRealSelectionEnd()); }

    /** 是否有选中文本 */
    private boolean hasSelection() {
        return mSelectionStart >= 0 && mSelectionEnd >= 0 && mSelectionStart != mSelectionEnd;
    }

    /** 设置选中区域, mSelectionEnd 可能小于 mSelectionStart */
    public void setSelection(int start, int end) {
        mSelectionStart = Math.max(0, Math.min(start, mTextLines.length()));
        mSelectionEnd = Math.max(0, Math.min(end, mTextLines.length()));
        mCursor.updatePosition(Math.max(start, end));
        invalidate();
    }

    /** 清除选中状态 */
    private void clearSelection() {
        mSelectionStart = -1;
        mSelectionEnd = -1;
        mDraggingStartHandle = false;
        mDraggingEndHandle = false;
        mCursor.updatePosition();
        invalidate();
    }

    /** 调整选中位置 */
    private void adjustSelectionPosition() {
        int start = getRealSelectionStart(); int end = getRealSelectionEnd();
        if (start > end) {
            mSelectionStart = end; mSelectionEnd = start;
        }
    }

    /** index在边界时调整滚动量 */
    private int[] getVisibleScrollXY(int scrollX, int scrollY, int index, float extraOffsetX, float extraOffsetY) {
        int line = getLineForOffset(index);
        int targetScrollX = scrollX;
        int targetScrollY = scrollY;

        int viewHeight = getHeight();

        // 垂直方向可见性检查
        float lineTop = getLineTop(line) + extraOffsetY;
        float lineBottom = getLineBottom(line) + extraOffsetY;
        int handleSize = mHandleSize;
        int visibleBottom = scrollY + viewHeight - handleSize; // 保持光标手柄可见

        if (lineTop < scrollY) {
            targetScrollY = (int) lineTop;
        } else if (lineBottom > visibleBottom) {
            targetScrollY = (int) (lineBottom - (viewHeight - handleSize * 1.5));
        }

        targetScrollY = Math.max(0, Math.min(targetScrollY, getMaxScrollY()));

        // 水平方向可见性检查（仅在非自动换行模式下）
        if (!isAutoLineBreak()) {
            float x = getPrimaryHorizontal(line, index) + extraOffsetX;
            int textOffset = getTextBeginOffset();
            int visibleLeft = scrollX - textOffset + handleSize;
            int visibleRight = scrollX - textOffset + getWidth() - handleSize;

            // 如果光标在左侧不可见区域，向右滚动使其可见
            if (x < visibleLeft - handleSize) {
                targetScrollX = (int) (x + textOffset - handleSize);
            }
            // 如果光标靠近左侧区域，稍微向右滚动使其可见
            else if (x > visibleLeft - handleSize && x < visibleLeft) {
                // 不是完全滚动到中心，而是稍微向中心滚动一定距离
                targetScrollX = (int) (scrollX - (visibleLeft - x));
            }
            // 如果光标靠近右侧区域，稍微向左滚动使其可见
            else if (x > visibleRight) {
                // 不是完全滚动到中心，而是稍微向中心滚动一定距离
                targetScrollX = (int) (scrollX + (x - visibleRight));
            }

            targetScrollX = Math.max(0, Math.min(targetScrollX, getMaxScrollX()));
        }

        return new int[]{targetScrollX, targetScrollY};
    }

    /** 保证光标在行内可见, 默认开启动画*/
    private void makeCursorVisible() {
        makeIndexVisible(getCurrentScrollX(), getCurrentScrollY(), mCursor.currentPosition(), 0, 0, true);
    }

    /** 确保指定索引在视图中可见，默认无动画 */
    private void makeIndexVisible(int index) {
        makeIndexVisible(getCurrentScrollX(), getCurrentScrollY(), index, 0, 0, false);
    }

    /** 确保指定索引在视图中可见 */
    private void makeIndexVisible(int scrollX, int scrollY, int index, float extraOffsetX, float extraOffsetY, boolean animate) {
        int[] t = getVisibleScrollXY(scrollX, scrollY, index, extraOffsetX, extraOffsetY);
        mScrollTo(t[0], t[1], animate);
    }

    /** ==================== 浮动功能菜单 ==================== */
    private void showFunctionMenu() {
        showFunctionMenu(false, false);
    }

    /** 显示横向排列的浮动菜单 */
    private void showFunctionMenu(boolean draggingStartHandle, boolean draggingEndHandle) {
        if (functionMenuWindow != null && functionMenuWindow.isShowing()) functionMenuWindow.dismiss();
        // 内部横向布局（无背景）
        LinearLayout menuLayout = new LinearLayout(getContext());
        menuLayout.setOrientation(LinearLayout.HORIZONTAL);

        // 创建菜单项
        String[] menuItems;
        int[] itemIds;
        boolean canEdit = isEditable();
        if (mTextLines.length() == 0) {
            menuItems = canEdit? new String[]{"粘贴"} : new String[]{};
            itemIds = canEdit ? new int[]{1} : new int[]{};
        } else {
            boolean noSelection = !hasSelection();
            if (noSelection && canEdit) {
                menuItems = new String[]{"全选","粘贴", "选择"};
                itemIds = new int[]{0, 1, 5};
            } else if (!noSelection && canEdit) {
                menuItems = new String[]{"全选", "复制", "剪切", "粘贴", "搜索"};
                itemIds = new int[]{0, 2, 3, 1, 4};
            } else if (noSelection) {
                menuItems = new String[]{"全选", "选择"};
                itemIds = new int[]{0, 5};
            } else {
                menuItems = new String[]{"全选", "复制", "搜索"};
                itemIds = new int[]{0, 2, 4};
            }
        }

        for (int i = 0; i < menuItems.length; i++) {
            final int itemId = itemIds[i];

            // 1. 换成 ImageView
            ImageView menuItem = new ImageView(getContext());
            menuItem.setId(itemId);
            int iconRes = MENU_ICON.get(itemId);
            menuItem.setImageResource(iconRes);
            TooltipCompat.setTooltipText(menuItem, menuItems[i]);

            // 2. 统一尺寸 48×48 dp（Material 推荐最小触摸靶）
            int size = dp2px(48);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            menuItem.setLayoutParams(lp);
            menuItem.setScaleType(ImageView.ScaleType.CENTER_INSIDE);

            menuItem.setOnClickListener(v -> {
                handleMenuAction(itemId);

                if (functionMenuWindow != null && functionMenuWindow.isShowing()) functionMenuWindow.dismiss();

                if (itemId == 0 || itemId == 5) {
                    postDelayed(this::showFunctionMenu, mScroller.isFinished() ? 0 : defaultScrollDuration);
                }
            });

            // 添加触摸反馈效果
            // 1. 解析有边界波纹
            int[] attrs = new int[]{android.R.attr.selectableItemBackground};
            Drawable ripple;
            try (TypedArray ta = getContext().obtainStyledAttributes(attrs)) {
                ripple = ta.getDrawable(0);
            }

            //  圆角透明背景（替代 MaterialShapeDrawable）
            GradientDrawable roundRect = new GradientDrawable();
            roundRect.setShape(GradientDrawable.RECTANGLE);
            roundRect.setCornerRadius(dp2px(4));   // 4dp 圆角
            roundRect.setColor(Color.TRANSPARENT);

            // 3. 叠在一起：背景 + 波纹
            // 注意顺序：index 0 在下面，index 1 在上面
            LayerDrawable layer = new LayerDrawable(new Drawable[]{roundRect, ripple});
            menuItem.setBackground(layer);

            menuLayout.addView(menuItem);
        }

        // 外层 CardView 提供阴影和圆角背景
        CardView cardView = new CardView(getContext());
        cardView.setRadius(dp2px(30));
        cardView.setCardBackgroundColor(ContextCompat.getColor(getContext(), R.color.code_editor_background_color));
        cardView.setPreventCornerOverlap(false);
        cardView.addView(menuLayout);

        // 创建 PopupWindow
        PopupWindow popupWindow = new PopupWindow(cardView, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        popupWindow.setFocusable(false);
        popupWindow.setOutsideTouchable(true);
        popupWindow.setAnimationStyle(R.style.SelectionMenuPopAnimStyle);
        popupWindow.setElevation(dp2px(4));
//        popupWindow.setOnDismissListener(() -> mShownFunctionMenu = false);

        // 测量 CardView 尺寸用于定位
        cardView.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int menuWidth = cardView.getMeasuredWidth();
        int menuHeight = cardView.getMeasuredHeight();

        // 计算选中文本的中心位置（如果有选中文本）
        int selectionMiddle;
        int line;
        if (hasSelection()) {
            int start = getRealSelectionStart(); int end = getRealSelectionEnd();
            if (draggingStartHandle) {
                selectionMiddle = start;
            } else if (draggingEndHandle) {
                selectionMiddle = end;
            } else {
                selectionMiddle = (getSelectionStart() + getSelectionEnd()) / 2;
            }
            line = getLineForOffset(selectionMiddle);
        } else {
            // 如果没有选中文本，使用光标位置
            selectionMiddle = mCursor.currentPosition();
            line = mCursor.currentLine();
        }

        float x = hasSelection() ? getWidth() * 0.5f : getPrimaryHorizontal(line, selectionMiddle) + getTextBeginOffset() - getCurrentScrollX();
        float y = getLineTop(line);

        // 转换为屏幕坐标
        int[] location = new int[2];
        getLocationInWindow(location); // // 可能位于小窗中，不使用 getLocationOnScreen
        int screenX = location[0] + (int) x;
        int screenY = location[1] + (int) y - getCurrentScrollY();

        // 调整位置，使菜单居中显示在选中文本上方
        screenX -= menuWidth / 2;
        screenY -= menuHeight + dp2px(8); // 上方留一些间距

        // 确保菜单不会超出屏幕边界
        DisplayMetrics displayMetrics = getResources().getDisplayMetrics();
        int screenWidth = displayMetrics.widthPixels;
        int screenHeight = displayMetrics.heightPixels;
        int viewHeight = getHeight();

        if (hasSelection()) {
            // 检查选中文本的起始和结束位置是否在可见区域内
            int start = getRealSelectionStart(); int end = getRealSelectionEnd();
            int[] se = getLinesForOffset(start, end);
            int startLine = se[0]; int endLine = se[1];
            int scrollY = getCurrentScrollY();
            int handleSize = mHandleSize;

            float startLineTop = getLineTop(startLine) - scrollY;
            float startLineBottom = getLineBottom(startLine) - scrollY;
            float endLineTop = getLineTop(endLine) - scrollY;
            float endLineBottom = getLineBottom(endLine) - scrollY + handleSize;

            boolean isStartVisible = (startLineTop >= 0 && startLineTop <= viewHeight) ||
                    (startLineBottom >= 0 && startLineBottom <= viewHeight);
            boolean isEndVisible = (endLineTop >= 0 && endLineTop <= viewHeight) ||
                    (endLineBottom >= 0 && endLineBottom <= viewHeight);

            if ((draggingStartHandle && end > start) || (draggingEndHandle && end < start)) {
                screenY = location[1] + (int) startLineTop - menuHeight - dp2px(8);
            } else if ((draggingStartHandle && end < start) || (draggingEndHandle && end > start)) {
                float remainHeight = viewHeight - endLineBottom - dp2px(8);
                if (remainHeight < dp2px(48)) {
                    screenY = location[1] + (int) endLineBottom - handleSize * 2 - dp2px(48);
                } else {
                    screenY = location[1] + (int) endLineBottom + dp2px(8);
                }
            } else {
                if (isStartVisible && isEndVisible) {
                    screenY = location[1] + (int) startLineTop - menuHeight - dp2px(8);
                }
                // 如果起始位置可见而结束位置不可见，菜单显示在起始位置上方
                else if (isStartVisible) {
                    screenY = location[1] + (int) startLineTop - menuHeight - dp2px(8);
                }
                // 如果结束位置可见而起始位置不可见，下方有空余：菜单显示在结束手柄位置下方，无空余：显示在末尾行上方
                else if (isEndVisible) {
                    float remainHeight = viewHeight - endLineBottom - dp2px(8);
                    if (remainHeight < dp2px(48)) {
                        screenY = location[1] + (int) endLineBottom - handleSize * 2 - dp2px(48);
                    } else {
                        screenY = location[1] + (int) endLineBottom + dp2px(8);
                    }
                }
                // 起始、结束位置均不可见
                else {
                    screenY = viewHeight / 2 - menuHeight / 2 + location[1];
                }
            }
        }

        // 确保菜单在屏幕可见范围内
        screenX = Math.max(0, Math.min(screenX, screenWidth - menuWidth));
        screenY = Math.max(0, Math.min(screenY, screenHeight - menuHeight));

        popupWindow.showAtLocation(this, Gravity.NO_GRAVITY, screenX, screenY);

        postDelayed(()-> closeFunctionMenu(popupWindow), CURSOR_HANDLE_HIDE_DELAY);

        functionMenuWindow = popupWindow;
    }

    /** 处理菜单项点击 */
    private void handleMenuAction(int itemId) {
        switch (itemId) {
            case 0: // 全选
                selectAllText();
                mScrollTo(0, getMaxScrollY(), true);
                break;
            case 1: // 粘贴
                pasteText();
                break;
            case 2: // 复制
                copySelectedText();
                clearSelection();
                break;
            case 3: // 剪切
                cutSelectedText();
                break;
            case 4: // 搜索
                if (textSearchInterface != null) textSearchInterface.onSearchActive(getSelectedText());
                break;
            case 5: // 扩选
                handleExtendSelection(mCursor.currentLine(), mCursor.currentPosition());
                break;
        }
    }

    /** 关闭菜单 */
    private void closeFunctionMenu() {
        closeFunctionMenu(functionMenuWindow);
    }

    /** 关闭菜单 */
    private void closeFunctionMenu(PopupWindow window) {
        if (window != null && window.isShowing()) window.dismiss();
    }

    /** ==================== 语法高亮功能 ==================== */
    private void updateSyntaxHighlight() {
        if (mSyntaxHighlightEnable && mLanguage != null) {
            // 获取完整文本并设置到高亮器
            mSyntaxHighlighter.setText(mTextLines.getFullText(), mLanguage);
        }
    }

    /** 更新插入文本后的高亮信息 */
    private void updateSyntaxHighlightOnInsert(int insertIndex, String text) {
        if (mSyntaxHighlightEnable && mLanguage != null) {
            int[] position = mTextLines.getIndexAtLine(insertIndex, mCursor.currentLine());
            mSyntaxHighlighter.insertText(text, insertIndex, position[1], mTextLines.getTextAfterInsert(insertIndex, text));
        }
    }

    /** 更新删除文本后的高亮信息 */
    private void updateSyntaxHighlightOnDelete(int startIndex, int endIndex) {
        if (mSyntaxHighlightEnable && mLanguage != null) {
            int[] position = mTextLines.getLineByIndex(startIndex, endIndex);
            mSyntaxHighlighter.deleteText(startIndex, endIndex, position[2], position[3],
                    mTextLines.getTextAfterDelete(startIndex, endIndex));
        }
    }

    /** 更新替换文本后的高亮信息 */
    private void updateSyntaxHighlightOnReplace(int startIndex, int endIndex, String newText) {
        if (mSyntaxHighlightEnable && mLanguage != null) {
            int[] position = mTextLines.getLineByIndex(startIndex, endIndex);
            mSyntaxHighlighter.replaceText(newText, startIndex, endIndex, position[2], position[3],
                    mTextLines.getTextAfterReplace(startIndex, endIndex, newText));
        }
    }

    /** ==================== 撤销/重做功能 ==================== */
    private final Stack<EditAction> mUndoStack = new Stack<>();
    private final Stack<EditAction> mRedoStack = new Stack<>();
    private static final int MAX_HISTORY = 100;
    private boolean mIsUndoing = false;
    private boolean mIsRedoing = false;

    // 连续输入相关的状态变量
    private EditAction mCurrentContinuousInputAction = null;
    private long mLastInputTime = 0;
    private static final long CONTINUOUS_INPUT_TIMEOUT = 800; // 0.8秒内视为连续输入

    // 连续删除相关的状态变量
    private DeleteAction mCurrentContinuousDeleteAction = null;
    private long mLastDeleteTime = 0;
    private static final long CONTINUOUS_DELETE_TIMEOUT = 800; // 0.8秒内视为连续删除

    // 编辑类型
    private enum EditType { insert, delete, replace }

    // 编辑动作抽象类
    private abstract static class EditAction {
        abstract void execute(CustomEditView view);
        abstract void undo(CustomEditView view);
        abstract int getEditEndPosition(boolean isUndo);
    }

    // 文本插入动作（支持连续插入）
    private static class InsertAction extends EditAction {
        private final int mIndex;
        private String mText;
        private int mCursorOffset;

        InsertAction(int index, String text, int cursorOffset) {
            mIndex = index;
            mText = text;
            mCursorOffset = cursorOffset;
        }

        // 追加文本方法，用于连续插入
        void appendText(CustomEditView view, String text, int cursorOffset) {
            mText += text;
            mCursorOffset += cursorOffset;

            int currentPosition = view.mCursor.currentPosition();
            view.beforeTextChanged(EditType.insert, currentPosition, currentPosition + text.length(), text);
            view.mTextLines.insert(currentPosition, text);
            view.mCursor.updatePosition(currentPosition + cursorOffset);
            view.afterTextChanged(EditType.insert, currentPosition, currentPosition + text.length(), text);
        }

        @Override
        void execute(CustomEditView view) {
            view.beforeTextChanged(EditType.insert, mIndex, mIndex + mCursorOffset, mText);
            view.mTextLines.insert(mIndex, mText);
            view.mCursor.updatePosition(mIndex + mCursorOffset);
            view.afterTextChanged(EditType.insert, mIndex, mIndex + mCursorOffset, mText);
        }

        @Override
        void undo(CustomEditView view) {
            int end = mIndex + mText.length();
            view.beforeTextChanged(EditType.delete, mIndex, end, mText);
            view.mTextLines.delete(mIndex, end);
            view.mCursor.updatePosition(mIndex);
            view.afterTextChanged(EditType.delete, mIndex, end, mText);
        }

        @Override
        int getEditEndPosition(boolean isUndo) {
            return mIndex + (isUndo ? mText.length() : 0);
        }
    }

    // 删除动作类（支持连续删除和选中文本删除）
    private static class DeleteAction extends EditAction {
        private int mStartIndex;
        private String mDeletedText;
        private final int mCursorIndexBefore;
        private final boolean mIsForwardDelete; // true:向前删除, false:向后删除
        private final boolean mHasSelection; // 是否有选中文本

        // 构造选中文本删除动作
        DeleteAction(int start, String deletedText, int cursorIndexBefore) {
            this(start, deletedText, cursorIndexBefore, false, true);
            // 选中文本删除时，mStartIndex就是start，不需要方向判断
        }

        // 构造连续删除动作
        DeleteAction(int startIndex, String deletedText, int cursorIndexBefore, boolean isForwardDelete) {
            this(startIndex, deletedText, cursorIndexBefore, isForwardDelete, false);
        }

        // 私有构造方法
        private DeleteAction(int startIndex, String deletedText, int cursorIndexBefore, boolean isForwardDelete, boolean hasSelection) {
            mStartIndex = startIndex;
            mDeletedText = deletedText;
            mCursorIndexBefore = cursorIndexBefore;
            mIsForwardDelete = isForwardDelete;
            mHasSelection = hasSelection;
        }

        // 追加删除文本，用于连续删除
        void appendDeletedText(CustomEditView view, String text, int newStartIndex, int newEndIndex, boolean isForwardDelete) {
            // 只有同方向的删除才能合并，且不能是选中文本删除
            if (!mHasSelection && mIsForwardDelete == isForwardDelete) {
                if (mIsForwardDelete) {
                    // 向前删除：新删除的字符追加到已删除文本的末尾
                    mDeletedText += text;
                } else {
                    // 向后删除：新删除的字符插入到已删除文本的开头，并更新起始位置
                    mDeletedText = text + mDeletedText;
                    mStartIndex = newStartIndex; // 重要：更新起始位置
                }
            }

            view.beforeTextChanged(EditType.delete, newStartIndex, newEndIndex, mDeletedText);

            // 执行删除
            view.mTextLines.delete(newStartIndex, newEndIndex);
            view.mCursor.updatePosition(newStartIndex);
            view.afterTextChanged(EditType.delete, newStartIndex, newEndIndex, mDeletedText);
        }

        // 获取删除方向
        public boolean isForwardDelete() {
            return mIsForwardDelete;
        }

        @Override
        void execute(CustomEditView view) {
            view.beforeTextChanged(EditType.delete, mStartIndex, mStartIndex + mDeletedText.length(), mDeletedText);
            // 执行删除
            view.mTextLines.delete(mStartIndex, mStartIndex + mDeletedText.length());
            // 设置光标位置
            if (mHasSelection) {
                view.clearSelection();
                // 选中文本删除：光标移动到删除开始位置
                view.mCursor.updatePosition(mStartIndex);
            } else {
                // 连续删除：向前删除时光标位置不变，向后删除时光标向前移动
                view.mCursor.updatePosition(mStartIndex);
            }
            view.afterTextChanged(EditType.delete, mStartIndex, mStartIndex + mDeletedText.length(), mDeletedText);
        }

        @Override
        void undo(CustomEditView view) {
            view.beforeTextChanged(EditType.insert, mStartIndex, mStartIndex + mDeletedText.length(), mDeletedText);
            // 撤销删除：恢复文本
            view.mTextLines.insert(mStartIndex, mDeletedText);
            // 恢复光标到删除前的位置
            view.mCursor.updatePosition(mCursorIndexBefore);
            // 如果是选中文本删除，恢复选中状态
            if (mHasSelection) {
                // 注意：mStartIndex是选中文本的开始位置
                // 需要计算结束位置
                view.setSelection(mStartIndex, mStartIndex + mDeletedText.length());
            }
            view.afterTextChanged(EditType.insert, mStartIndex, mStartIndex + mDeletedText.length(), mDeletedText);
        }

        @Override
        int getEditEndPosition(boolean isUndo) {
            return mStartIndex + (isUndo ? 0 : mDeletedText.length());
        }
    }

    // 替换类，删除+插入
    private static class ReplaceAction extends EditAction {
        private final int mStart;
        private final int mEnd;
        private final String mDeletedText;
        private final String mInsertedText;
        private final int mCursorIndexBefore;
        private final int mNewCursorPosition;
        private final boolean mSetSelection;

        ReplaceAction(int start, int end, String deletedText, String insertedText, int cursorIndexBefore) {
            this(start, end, deletedText, insertedText, cursorIndexBefore, true);
        }

        ReplaceAction(int start, int end, String deletedText, String insertedText, int cursorIndexBefore, boolean setSelection) {
            this(start, end, deletedText, insertedText, cursorIndexBefore, start + insertedText.length(), setSelection);
        }

        ReplaceAction(int start, int end, String deletedText, String insertedText, int cursorIndexBefore, int newCursorPosition,
                      boolean setSelection) {
            mStart = start;
            mEnd = end;
            mDeletedText = deletedText;
            mInsertedText = insertedText;
            mCursorIndexBefore = cursorIndexBefore;
            mNewCursorPosition = newCursorPosition;
            mSetSelection = setSelection;
        }

        @Override
        void execute(CustomEditView view) {
            view.beforeTextChanged(EditType.replace, mStart, mEnd, mInsertedText);
            // 执行替换：先删除选中文本，再插入新文本
            view.mTextLines.delete(mStart, mEnd);
            view.mTextLines.insert(mStart, mInsertedText);
            view.clearSelection();
            view.mCursor.updatePosition(mNewCursorPosition);
            view.afterTextChanged(EditType.replace, mStart, mEnd, mInsertedText);
        }

        @Override
        void undo(CustomEditView view) {
            view.beforeTextChanged(EditType.replace, mStart, mStart + mInsertedText.length(), mDeletedText);
            // 撤销替换：删除插入的文本，恢复原来的文本和选中状态
            view.mTextLines.delete(mStart, mStart + mInsertedText.length());
            view.mTextLines.insert(mStart, mDeletedText);
            if (mSetSelection) view.setSelection(mStart, mEnd); // 恢复选中状态
            view.mCursor.updatePosition(mCursorIndexBefore);
            view.afterTextChanged(EditType.replace, mStart, mStart + mInsertedText.length(), mDeletedText);
        }

        @Override
        int getEditEndPosition(boolean isUndo) {
            return mStart + (isUndo ? mInsertedText.length() : mDeletedText.length());
        }
    }

    private void beforeTextChanged(EditType editType, int start, int end, String difText) {
        if (editType == null) return;
        switch (editType) {
            case insert:
                updateSyntaxHighlightOnInsert(start, difText);
                break;
            case delete:
                updateSyntaxHighlightOnDelete(start, end);
                break;
            case replace:
                updateSyntaxHighlightOnReplace(start, end, difText);
                break;
        }
    }

    private void afterTextChanged(EditType editType, int start, int end, String difText) {
        mCursor.updateFirstPositionAfterTextChanged();
        recalculateLayoutWidth();     // 重新测量布局宽度
        updateLineNumberAreaWidth();  // 更新行号区域宽度
        makeCursorVisible();
        updateSearchResultAfterTextChanged(editType, start, end, difText);
        updateScrollBarVisibility();
        invalidate();
        notifyTextChangeInterface();
    }

    private void updateSearchResultAfterTextChanged(EditType editType, int start, int end, String difText) {
        if (editType == null) return;
        switch (editType) {
            case insert:
                mSearchUtil.onInsert(start, difText == null ? 0 : difText.length());
                break;
            case delete:
                mSearchUtil.onDelete(start, end);
                break;
            case replace:
                mSearchUtil.onReplace(start, end, difText == null ? 0 : difText.length());
                break;
        }
    }

    /** 将动作压入撤销栈 */
    private void pushToUndoStack(EditAction action) {
        if(mIsUndoing || mIsRedoing) return;
        if (mUndoStack.size() >= MAX_HISTORY) {
            mUndoStack.remove(0); // 移除最旧的记录
        }
        mUndoStack.push(action);
        mRedoStack.clear();
    }

    /** 执行撤销操作 */
    public void undo() {
        if (canUndo()) {
            abortScroll();
            clearSelection();
            endContinuousEdition(); // 防止连续插入/删除未push到栈

            mIsUndoing = true;
            EditAction action = mUndoStack.pop();
            int editEndPosition = action.getEditEndPosition(true);
            if (editEndPosition == mCursor.currentPosition()) {
                mRedoStack.push(action);
                action.undo(this);
            } else {
                mUndoStack.push(action);
                mCursor.updatePosition(editEndPosition);
                makeIndexVisible(getCurrentScrollX(), getCurrentScrollY(), editEndPosition, 0, 0, true);
            }
            mIsUndoing = false;
        }
    }

    /** 执行重做操作 */
    public void redo() {
        if (canRedo()) {
            abortScroll();
            clearSelection();
            endContinuousEdition(); // 防止连续插入/删除未push到栈

            mIsRedoing = true;
            EditAction action = mRedoStack.pop();
            int editEndPosition = action.getEditEndPosition(false);
            if (editEndPosition == mCursor.currentPosition()) {
                mUndoStack.push(action);
                action.execute(this);
            } else {
                mRedoStack.push(action);
                mCursor.updatePosition(editEndPosition);
                makeIndexVisible(getCurrentScrollX(), getCurrentScrollY(), editEndPosition, 0, 0, true);
            }
            mIsRedoing = false;
        }
    }

    /** 是否可以执行撤销操作 */
    public boolean canUndo() {
        return isEditable() && !mUndoStack.isEmpty();
    }

    /** 是否可以执行重做操作 */
    public boolean canRedo() {
        return isEditable() && !mRedoStack.isEmpty();
    }

    /** 清空撤销/重做栈 */
    public void clearHistory() {
        mUndoStack.clear();
        mRedoStack.clear();
    }

    /** ==================== 字符/光标操作 ==================== */
    private String getNewTextWithIndent(char[] lineText, String originalText) {
        if (lineText == null) return "";
        if (originalText == null) return "";
        if (!originalText.equals("\n")) return originalText;
        StringBuilder sb = new StringBuilder();
        for (char c : lineText) {
            if (c == ' ' || c == '\t') {
                sb.append(c);
            } else {
                break;
            }
        }
        String indent = sb.toString();
        return originalText + indent;
    }

    /**
     * 插入文本，光标默认移动到文本末尾
     * @param text 要插入的文本
     */
    private void insertTextInternal(String text) {
        if (text == null) return;
        insertTextInternal(text, text.length());
    }

    /**
     * 插入文本并设置光标偏移量（会自动合并连续的字符输入）
     * @param text 要插入的文本
     * @param cursorOffset 光标相对于插入位置的偏移量
     */
    private void insertTextInternal(String text, int cursorOffset) {
        if (text == null || !isEditable()) return;
        long currentTime = System.currentTimeMillis();

        if (cursorOffset < 0) cursorOffset = 0;
        if (cursorOffset > text.length()) cursorOffset = text.length();

        // 处理包含换行符的特殊情况
        String actualText = text;
        int cursorIndex = mCursor.currentPosition(); // 保存删除前的光标位置
        if (mAutoIndent) {
            // 手动遍历检测并处理多行文本
            int currentLine = getLineForOffset(cursorIndex);
            LineInfo lineInfo = getIndexLineInfo(currentLine);
            actualText = getNewTextWithIndent(getLineText(lineInfo), text);
            cursorOffset = actualText.length(); // 光标放在末尾
        }

        boolean isContinuous = (currentTime - mLastInputTime < CONTINUOUS_INPUT_TIMEOUT) && cursorOffset == actualText.length() &&
                mCurrentContinuousInputAction != null && !mIsUndoing && !mIsRedoing && mCursor.lastTextChangedPosition() == cursorIndex;

        // 检查是否有选中文本
        boolean hasSelection = hasSelection();
        int selectionStart = -1;
        int selectionEnd = -1;
        String deletedSelectionText = "";

        if (hasSelection) {
            selectionStart = getSelectionStart();
            selectionEnd = getSelectionEnd();
            deletedSelectionText = mTextLines.substring(selectionStart, selectionEnd);
        }

        if (isContinuous && !hasSelection && mCurrentContinuousInputAction instanceof InsertAction) {
            // 连续输入单个字符，合并到当前动作
            ((InsertAction) mCurrentContinuousInputAction).appendText(this, actualText, cursorOffset);
        } else {
            endContinuousEdition(); // 结束之前的连续输入

            // 开始新的连续输入动作
            if (hasSelection) {
                // 有选中文本：创建替换动作（删除选中文本 + 插入新文本）
                mCurrentContinuousInputAction = new ReplaceAction(selectionStart, selectionEnd, deletedSelectionText, actualText, cursorIndex);
            } else {
                // 没有选中文本：创建普通的连续插入动作
                mCurrentContinuousInputAction = new InsertAction(cursorIndex, actualText, cursorOffset);
            }

            // 记录到撤销栈
            pushToUndoStack(mCurrentContinuousInputAction);

            // 执行插入 or 执行替换：先删除选中文本，再插入新文本
            mCurrentContinuousInputAction.execute(this);
        }

        mLastInputTime = currentTime;
    }

    /** 结束当前的连续输入（如果有） */
    private void endContinuousInput() {
        mCurrentContinuousInputAction = null;
    }

    /** 向后删除一个完整的字形簇（删除光标前的字符） */
    private void deleteBackwardContinuous() {
        int length = mTextLines.getGraphemeLength(mCursor.currentPosition(), false);
        if (length > 0) {
            deleteBackwardContinuous(length);
        }
    }

    /** 向前删除一个完整的字形簇（删除光标后的字符） */
    private void deleteForwardContinuous() {
        int length = mTextLines.getGraphemeLength(mCursor.currentPosition(), true);
        if (length > 0) {
            deleteForwardContinuous(length);
        }
    }

    /** 连续向前删除（删除光标后的字符） */
    private void deleteForwardContinuous(int afterLength) {
        if (!isEditable()) return;
        if (hasSelection()) {
            endContinuousEdition();
            deleteSelectedText();
            return;
        }

        int cursorIndex = mCursor.currentPosition();

        if (cursorIndex >= mTextLines.length() || afterLength <= 0 || afterLength + cursorIndex > mTextLines.length()) {
            return; // 没有可删除的字符
        }

        long currentTime = System.currentTimeMillis();
        boolean isContinuous = (currentTime - mLastDeleteTime < CONTINUOUS_DELETE_TIMEOUT) && mCurrentContinuousDeleteAction != null
                && mCursor.lastTextChangedPosition() == cursorIndex && !mIsUndoing && !mIsRedoing
                && mCurrentContinuousDeleteAction.isForwardDelete(); // 同方向才能合并

        String deletedText = mTextLines.substring(cursorIndex, cursorIndex + afterLength);
        if (isContinuous) {
            // 连续删除，合并到当前动作
            mCurrentContinuousDeleteAction.appendDeletedText(this, deletedText, cursorIndex, cursorIndex + 1,
                    true);
        } else {
            endContinuousEdition();

            // 创建新的连续删除动作
            mCurrentContinuousDeleteAction = new DeleteAction(cursorIndex, deletedText, cursorIndex, true);

            // 记录到撤销栈
            pushToUndoStack(mCurrentContinuousDeleteAction);

            // 执行删除
            mCurrentContinuousDeleteAction.execute(this);

        }

        mLastDeleteTime = currentTime;
    }

    /** 连续向后删除（删除光标前的字符） */
    private void deleteBackwardContinuous(int beforeLength) {
        if (!isEditable()) return;
        if (hasSelection()) {
            endContinuousEdition();
            deleteSelectedText();
            return;
        }

        int cursorIndex = mCursor.currentPosition();

        if (cursorIndex <= 0 || beforeLength <= 0 || cursorIndex - beforeLength < 0) {
            return; // 没有可删除的字符
        }

        long currentTime = System.currentTimeMillis();
        boolean isContinuous = (currentTime - mLastDeleteTime < CONTINUOUS_DELETE_TIMEOUT) && mCurrentContinuousDeleteAction != null
                && mCursor.lastTextChangedPosition() == cursorIndex && !mIsUndoing && !mIsRedoing
                && !mCurrentContinuousDeleteAction.isForwardDelete(); // 同方向才能合并

        int deleteIndex = cursorIndex - beforeLength;
        String deletedText = mTextLines.substring(deleteIndex, cursorIndex);

        if (isContinuous) {
            // 连续删除，合并到当前动作
            mCurrentContinuousDeleteAction.appendDeletedText(this, deletedText, deleteIndex, cursorIndex, false);
        } else {
            endContinuousEdition();

            // 创建新的连续删除动作
            mCurrentContinuousDeleteAction = new DeleteAction(deleteIndex, deletedText, cursorIndex, false);

            // 记录到撤销栈
            pushToUndoStack(mCurrentContinuousDeleteAction);

            // 执行删除
            mCurrentContinuousDeleteAction.execute(this);

        }

        mLastDeleteTime = currentTime;
    }

    /** 结束当前的连续删除（如果有） */
    private void endContinuousDelete() {
        mCurrentContinuousDeleteAction = null;
    }

    /** 结束当前的连续插入/删除（如果有） */
    private void endContinuousEdition() {
        endContinuousInput();
        endContinuousDelete();
    }

    /** 替换文本内容 */
    private void replaceTextInternal(int start, int end, String insertedText, int newCursorPosition, boolean setSelection) {
        if (!isEditable()) return;
        // 结束之前的连续操作
        endContinuousEdition();

        if (insertedText == null || end < start || start < 0 || end > mTextLines.length()) return;

        // 获取被替换的文本
        String deletedText = mTextLines.substring(start, end);

        // 创建替换动作
        ReplaceAction action = new ReplaceAction(start, end, deletedText, insertedText, mCursor.currentPosition(),
                Math.min(newCursorPosition, start + insertedText.length()), setSelection);

        // 记录到撤销栈
        pushToUndoStack(action);

        action.execute(this);
    }

    /** 删除选中文本 */
    private void deleteSelectedText() {
        if (!hasSelection() || !isEditable()) return;

        int start = getSelectionStart(); int end = getSelectionEnd();
        String deletedText = mTextLines.substring(start, end);
        int cursorIndexBefore = mCursor.currentPosition();

        // 创建删除选中动作
        DeleteAction action = new DeleteAction(start, deletedText, cursorIndexBefore);

        // 记录到撤销栈
        pushToUndoStack(action);

        // 执行动作
        action.execute(this);
    }

    /** 获取选中文本 */
    public String getSelectedText() {
        return !hasSelection() ? "" : mTextLines.substring(getSelectionStart(), getSelectionEnd());
    }

    /** 复制选中文本到剪贴板 */
    private void copySelectedText() {
        if (!hasSelection()) return;
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("text", getSelectedText());
        clipboard.setPrimaryClip(clip);
    }

    /** 剪切选中文本到剪贴板 */
    private void cutSelectedText() {
        if (!hasSelection() || !isEditable()) return;
        copySelectedText();
        deleteSelectedText();
    }

    /** 从剪贴板粘贴文本 */
    private void pasteText() {
        if (!isEditable()) return;
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard.hasPrimaryClip() && clipboard.getPrimaryClip() != null) {
            ClipData.Item item = clipboard.getPrimaryClip().getItemAt(0);
            String text = item.getText().toString();
            // 如果有选中文本，创建复合的粘贴动作
            if (hasSelection()) {
                int start = getSelectionStart();
                int end = getSelectionEnd();
                String deletedText = mTextLines.substring(start, end);
                int cursorIndexBefore = mCursor.currentPosition();

                // 创建粘贴动作（包含删除和插入）
                ReplaceAction action = new ReplaceAction(start, end, deletedText, text, cursorIndexBefore);

                // 记录到撤销栈
                pushToUndoStack(action);

                // 执行动作
                action.execute(this);
            } else {
                // 没有选中文本，只记录插入动作
                insertTextInternal(text);
            }
        }
    }

    /** 全选文本 */
    private void selectAllText() {
        if (mTextLines.length() > 0) {
            setSelection(0, mTextLines.length());
        }
    }

    /** ======= 较早requestFocus()时软键盘行为（true：弹出，false：忽略） ======= */
    @Override
    public boolean onCheckIsTextEditor() {
        return isEnabled() && isEditable();
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (isEditable()) {
            outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
            outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE;
            return new softKeyboardInputConnection();
        } else {
            return null;
        }
    }

    /** ==================== 软键盘 ==================== */
    private class softKeyboardInputConnection extends BaseInputConnection {
        // 添加组合文本管理
        private int mComposingTextStart = -1;
        private int mComposingTextEnd = -1;
        private static final int MAX_EXTRACT_TEXT_LENGTH = 100000;

        public softKeyboardInputConnection() {
            super(CustomEditView.this, true);
        }

        // 重置组合文本
        private void resetComposingText() {
            mComposingTextStart = -1;
            mComposingTextEnd = -1;
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            if (text == null) {
                return false;
            }

            // 处理回车键的特殊情况
            if ("\n".equals(text.toString())) {
                int keyCode = KeyEvent.KEYCODE_ENTER;
                long eventTime = SystemClock.uptimeMillis();
                sendKeyEvent(new KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0, 0,
                        KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
                sendKeyEvent(new KeyEvent(SystemClock.uptimeMillis(), eventTime, KeyEvent.ACTION_UP, keyCode, 0, 0,
                        KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
                return true;
            }

            // 如果有组合文本，先删除组合文本
            if (isComposing()) {
                String composingText = getComposingText();
                String commitText = text.toString();

                // 如果提交的文本以组合文本开头，则只插入剩余部分
                if (mComposingTextEnd == CustomEditView.this.mCursor.currentPosition() && !CustomEditView.this.hasSelection() &&
                        commitText.startsWith(composingText) && commitText.length() > composingText.length()) {
                    text = commitText.substring(composingText.length());
                } else {
                    CustomEditView.this.setSelection(mComposingTextStart, mComposingTextEnd);
                }
                resetComposingText();
            }

            // 提交文本, 空字符串时可以删除已选内容
            if (text.length() >= 0) {
                insertTextInternal(text.toString());
                checkAndShowCompletion();
            }

            return true;
        }

        // 获取组合文本
        private String getComposingText() {
            if (!isComposing() || mComposingTextEnd > CustomEditView.this.mTextLines.length()) {
                return "";
            }
            return CustomEditView.this.mTextLines.substring(mComposingTextStart, mComposingTextEnd);
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            if (beforeLength < 0 || afterLength < 0) {
                return false;
            }

            boolean composing = isComposing();

            // Gboard兼容性处理
            if (beforeLength >= 1 && afterLength == 0 && !composing) {
                deleteBackwardContinuous(beforeLength);
                checkAndShowCompletionAfterDelete();
                return true;
            } else if (afterLength >= 1 && beforeLength == 0 && !composing) {
                deleteForwardContinuous(afterLength);
                return true;
            }

            return true;
        }

        @Override
        public boolean setSelection(int start, int end) {
            start = getWrappedIndex(start);
            end = getWrappedIndex(end);

            if (start > end) {
                int tmp = start;
                start = end;
                end = tmp;
            }

            int cursorIndex = CustomEditView.this.mCursor.currentPosition();

            if (start == cursorIndex && end == cursorIndex) {
                return true;
            }

            CustomEditView.this.setSelection(start, end);
            return true;
        }

        // 包装索引，确保在有效范围内
        private int getWrappedIndex(int index) {
            if (index < 0) {
                return 0;
            }
            return Math.min(index, CustomEditView.this.mTextLines.length());
        }

        @Override
        public boolean finishComposingText() {
            // 结束组合文本
            resetComposingText();
            // 确保输入法不会影响我们的选中状态
            return super.finishComposingText();
        }

        // 检查是否正在组合文本
        private boolean isComposing() {
            return mComposingTextStart >= 0 && mComposingTextEnd > mComposingTextStart;
        }

        // 新增方法：设置组合文本
        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {

            if (text == null || text.length() == 0) {
                return false;
            }

            // 如果文本包含换行符，不处理
            if (TextUtils.indexOf(text, '\n') != -1) {
                return false;
            }

            // 记录操作前的状态，用于创建撤销动作
            boolean wasComposing = isComposing();
            int composingStartBefore = mComposingTextStart;
            int composingEndBefore = mComposingTextEnd;
            String oldComposingText = wasComposing ? CustomEditView.this.mTextLines.substring(composingStartBefore, composingEndBefore) : "";

            int cursorBefore = CustomEditView.this.mCursor.currentPosition();
            boolean hadSelection = CustomEditView.this.hasSelection();
            int selectionStartBefore = CustomEditView.this.getSelectionStart();
            int selectionEndBefore = CustomEditView.this.getSelectionEnd();
            String selectedTextBefore = hadSelection ? CustomEditView.this.mTextLines.substring(selectionStartBefore, selectionEndBefore) : "";

            if (!isComposing()) {
                mComposingTextStart = cursorBefore;
                mComposingTextEnd = cursorBefore + text.length();

                // 创建替换动作（删除选中文本 + 插入组合文本）
                int actionStart = hadSelection ? selectionStartBefore : cursorBefore;
                int actionEnd = hadSelection ? selectionEndBefore : cursorBefore;
                String deletedText = hadSelection ? selectedTextBefore : "";

                ReplaceAction action = new ReplaceAction(actionStart, actionEnd, deletedText, text.toString(), cursorBefore);
                CustomEditView.this.pushToUndoStack(action);
                action.execute(CustomEditView.this);
            } else {
                // 已经有组合文本，替换它
                String newText = text.toString();
                // 更新组合文本范围
                mComposingTextEnd = mComposingTextStart + newText.length();

                // 创建替换动作（替换组合文本）
                ReplaceAction action = new ReplaceAction(composingStartBefore, composingEndBefore, oldComposingText, newText, cursorBefore);
                CustomEditView.this.pushToUndoStack(action);
                action.execute(CustomEditView.this);
            }

            checkAndShowCompletion();
            return true;
        }

        // 新增方法：设置组合区域
        @Override
        public boolean setComposingRegion(int start, int end) {

            if (start == end) {
                finishComposingText();
                return true;
            }

            try {
                if (start > end) {
                    int tmp = start;
                    start = end;
                    end = tmp;
                }

                if (start < 0) {
                    start = 0;
                }

                if (end > CustomEditView.this.mTextLines.length()) {
                    end = CustomEditView.this.mTextLines.length();
                }

                if (start >= end) {
                    return false;
                }

                mComposingTextStart = start;
                mComposingTextEnd = end;

                CustomEditView.this.invalidate();
            } catch (IndexOutOfBoundsException e) {
                return false;
            }

            return true;
        }

        // 新增方法：获取光标前文本
        @Override
        public CharSequence getTextBeforeCursor(int length, int flags) {
            int end = CustomEditView.this.mCursor.currentPosition();
            int start = Math.max(end - Math.min(length, MAX_EXTRACT_TEXT_LENGTH), 0);
            return getTextRegion(start, end, flags);
        }

        // 新增方法：获取光标后文本
        @Override
        public CharSequence getTextAfterCursor(int length, int flags) {
            int start = CustomEditView.this.mCursor.currentPosition();
            int end = Math.min(start + Math.min(length, MAX_EXTRACT_TEXT_LENGTH), CustomEditView.this.mTextLines.length());
            return getTextRegion(start, end, flags);
        }

        // 新增方法：获取选中文本
        @Override
        public CharSequence getSelectedText(int flags) {
            if (!CustomEditView.this.hasSelection()) {
                return null;
            }

            int left = CustomEditView.this.getSelectionStart();
            int right = CustomEditView.this.getSelectionEnd();
            return left == right ? null : getTextRegion(left, right, flags);
        }

        // 获取文本区域
        private CharSequence getTextRegion(int start, int end, int flags) {
            if (CustomEditView.this.hasSelection()) return ""; // 有选中内容时不需要联想

            if (start > end) {
                int tmp = start;
                start = end;
                end = tmp;
            }

            if (start < 0) {
                start = 0;
            }

            if (end > CustomEditView.this.mTextLines.length()) {
                end = CustomEditView.this.mTextLines.length();
            }

            if (end < start) {
                start = end = 0;
            }

            String sub = CustomEditView.this.mTextLines.substring(start, end);

            if (flags == GET_TEXT_WITH_STYLES) {
                SpannableStringBuilder text = new SpannableStringBuilder(sub);

                // 应用组合文本样式
                if (isComposing() && text.length() > 0) {
                    try {
                        int originalComposingStart = mComposingTextStart;
                        int originalComposingEnd = mComposingTextEnd;
                        int transferredStart = originalComposingStart - start;

                        if (transferredStart >= text.length()) {
                            return text;
                        }

                        if (transferredStart < 0) {
                            transferredStart = 0;
                        }

                        int transferredEnd = originalComposingEnd - start;

                        if (transferredEnd <= 0) {
                            return text;
                        }

                        if (transferredEnd >= text.length()) {
                            transferredEnd = text.length();
                        }

                        text.setSpan(Spanned.SPAN_COMPOSING, transferredStart, transferredEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } catch (IndexOutOfBoundsException e) {
                        // 忽略
                    }
                }

                return text;
            }

            return sub;
        }

        // 返回较长字符串时可能造成键盘延迟弹出
        @Override
        public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
            ExtractedText et = new ExtractedText();

            if (hasSelection()) {
                et.text = "";
                return et;
            }

            int cursorIndex = mCursor.currentPosition();

            // 如果没有指定请求或文本较短，返回完整文本
            if (request == null || mTextLines.length() <= request.hintMaxChars) {
                et.text = mTextLines.getFullText();
                et.startOffset = 0;
                et.partialStartOffset = -1;
                et.partialEndOffset = -1;
                et.selectionStart = cursorIndex;
                et.selectionEnd = cursorIndex;
                et.flags = isComposing() ? ExtractedText.FLAG_SELECTING : 0;
                return et;
            }

            // 只提取光标周围的局部文本
            int maxChars = request.hintMaxChars > 0 ? request.hintMaxChars : 1000;
            int textLength = mTextLines.length();

            // 计算提取范围（以光标为中心）
            int start = Math.max(0, cursorIndex - maxChars / 2);
            int end = Math.min(textLength, start + maxChars);

            // 调整起始位置，确保提取足够的文本
            if (end - start < maxChars) {
                start = Math.max(0, end - maxChars);
            }

            // 提取局部文本
            CharSequence extractedText;
            if (start == 0 && end == textLength) {
                // 如果提取范围等于整个文本，直接返回
                extractedText = mTextLines.getFullText();
                et.partialStartOffset = -1;
                et.partialEndOffset = -1;
            } else {
                // 提取部分文本
                extractedText = mTextLines.substring(start, end);
                et.partialStartOffset = start;
                et.partialEndOffset = end;
            }

            // 处理组合文本样式
            if (isComposing()) {
                SpannableStringBuilder spannableText = new SpannableStringBuilder(extractedText);

                // 调整组合文本范围到局部文本坐标
                int composingStartInExtracted = Math.max(0, mComposingTextStart - start);
                int composingEndInExtracted = Math.min(extractedText.length(), mComposingTextEnd - start);

                if (composingStartInExtracted < composingEndInExtracted) {
                    spannableText.setSpan(Spanned.SPAN_COMPOSING, composingStartInExtracted, composingEndInExtracted,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }

                extractedText = spannableText;
            }

            et.text = extractedText;
            et.startOffset = start;
            et.selectionStart = cursorIndex - start;
            et.selectionEnd = cursorIndex - start;
            et.flags = isComposing() ? ExtractedText.FLAG_SELECTING : 0;
            return et;
        }

        // 获取光标大写模式
        @Override
        public int getCursorCapsMode(int reqModes) {
            return TextUtils.getCapsMode(CustomEditView.this.mTextLines.getFullText(),
                    CustomEditView.this.mCursor.currentPosition(), reqModes);
        }

        @Override
        public synchronized void closeConnection() {
            super.closeConnection();
            resetComposingText();
        }
    }

    /** 更新单词联想范围 */
    private void updateComposingRange() {
        int length = mTextLines.length();
        if (length >= 0) {
            int cursorIndex = mCursor.currentPosition();
            int selStart = cursorIndex; int selEnd = cursorIndex;

            if (hasSelection()) selStart = selEnd = -1;

            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            // 通知 IMS 光标/选取区域已变，它会重新调用
            // getTextBeforeCursor / getTextAfterCursor 来更新联想
            imm.updateSelection(this, selStart, selEnd, -1, -1);
        }
    }

    private void openKeyboard() {
        if (!isEditable()) return;
        if (!hasFocus()) requestFocus(); // 请求焦点
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT); // 呼出键盘
    }

    public void closeKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    /** 光标左移（按字形簇移动） */
    private void moveCursorLeft() {
        clearSelection();
        int cursorPos = mCursor.currentPosition();
        if (cursorPos > 0) {
            int length = mTextLines.getGraphemeLength(cursorPos, false); // 获取前一个字形簇的长度
            if (length > 0) {
                mCursor.updatePositionBy(-length);
                makeCursorVisible();
                startCursorBlinkDelay();
                invalidate();
            }
        }
    }

    /** 光标右移（按字形簇移动） */
    private void moveCursorRight() {
        clearSelection();
        int cursorPos = mCursor.currentPosition();
        if (cursorPos < mTextLines.length()) {
            int length = mTextLines.getGraphemeLength(cursorPos, true); // 获取后一个字形簇的长度
            if (length > 0) {
                mCursor.updatePositionBy(length);
                makeCursorVisible();
                startCursorBlinkDelay();
                invalidate();
            }
        }
    }

    /** 光标上移 */
    private void moveCursorUp() {
        clearSelection();
        int cursorIndex = mCursor.currentPosition();
        int line = getLineForOffset(cursorIndex);
        if (line > 0) {
            float x = getPrimaryHorizontal(line, cursorIndex);
            mCursor.updatePosition(getOffsetForHorizontal(line - 1, x));
            makeCursorVisible();
            startCursorBlinkDelay();
            invalidate();
        }
    }

    /** 光标下移 */
    private void moveCursorDown() {
        clearSelection();
        if (getLinesData().isEmpty()) return;
        int cursorIndex = mCursor.currentPosition();
        int line = getLineForOffset(cursorIndex);
        if (line < getLineCount() - 1) {
            float x = getPrimaryHorizontal(line, cursorIndex);
            mCursor.updatePosition(getOffsetForHorizontal(line + 1, x));
            makeCursorVisible();
            startCursorBlinkDelay();
            invalidate();
        }
    }

    /** ==================== 物理按键 ==================== */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
//        Logger.e("keyCode: " + KeyEvent.keyCodeToString(keyCode) + ", isCtrlPressed: " + event.isCtrlPressed() + ", hasSelection: " + hasSelection());
        // 单字符输入逻辑
        boolean editable = isEditable();
        if (!event.isCtrlPressed() && !event.isAltPressed() && !event.isFunctionPressed() && editable) {
            boolean inputSuccessfully = false;
            // 获取按键对应的字符
            int unicodeChar = event.getUnicodeChar();
            if (unicodeChar != 0) {
                // 处理字符输入
                char inputChar = (char) unicodeChar;

                // 如果有选中文本，先删除选中文本
                if (hasSelection()) deleteSelectedText();

                // 插入字符
                insertTextInternal(String.valueOf(inputChar));

                inputSuccessfully =  true;
            }
            if (inputSuccessfully) {
                checkAndShowCompletion();
                return true;
            }
        }
        if (keyCode != KeyEvent.KEYCODE_DEL) mCodeCompletion.dismiss();

        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (hasSelection()) {
                    clearSelection();
                } else {
                    moveCursorLeft();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (hasSelection()) {
                    clearSelection();
                } else {
                    moveCursorRight();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (hasSelection()) {
                    clearSelection();
                } else {
                    moveCursorUp();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (hasSelection()) {
                    clearSelection();
                } else {
                    moveCursorDown();
                }
                return true;
            case KeyEvent.KEYCODE_ENTER:
                if (editable) insertTextInternal("\n");
                return true;
            case KeyEvent.KEYCODE_DEL:
                if (editable) {
                    deleteBackwardContinuous();
                    checkAndShowCompletionAfterDelete();
                }
                return true;
            case KeyEvent.KEYCODE_FORWARD_DEL:
                if (editable) deleteForwardContinuous();
                return true;
            case KeyEvent.KEYCODE_A:
                if (event.isCtrlPressed()) {
                    // Ctrl+A 全选
                    selectAllText();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_C:
                if (event.isCtrlPressed() && hasSelection()) {
                    // Ctrl+C 复制
                    copySelectedText();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_X:
                if (event.isCtrlPressed() && hasSelection() && editable) {
                    // Ctrl+X 剪切
                    cutSelectedText();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_V:
                if (event.isCtrlPressed() && editable) {
                    // Ctrl+V 粘贴
                    pasteText();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_Y:
                if (event.isCtrlPressed() && editable) {
                    // Ctrl+Y 重做
                    if (canRedo()) redo();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_Z:
                if (event.isCtrlPressed() && editable) {
                    // Ctrl+Z 撤销
                    if (canUndo()) undo();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_CUT:
                if (hasSelection() && editable) {
                    // 剪切
                    cutSelectedText();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_COPY:   // KEYCODE_COPY 复制
                if (hasSelection()) {
                    copySelectedText();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_PASTE:   // KEYCODE_PASTE 粘贴
                if (editable) pasteText();
                return true;
        }

        return super.onKeyDown(keyCode, event);
    }

    /** ==================== 鼠标滚轮 ==================== */
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        // 鼠标滚轮滚动控制
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            // 反转滚动方向：原向下 +1 → 现在 -1
            float delta = -event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            int lines   = (int) (delta * 3);              // 一次滚 3 行
            int dy      = (int) (lines * getLineHeight());
            mScrollTo(getCurrentScrollX(), Math.max(0, Math.min(getCurrentScrollY() + dy, getMaxScrollY())));
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    /** ==================== 搜索字符串 ==================== */
    /* 设置搜索查询并执行搜索 */
    public void setSearchQuery(String query, boolean caseSensitive, boolean wholeWord) {
        mSearchUtil.setSearchQuery(query, caseSensitive, wholeWord);
    }

    /**
     * 更新所有搜索结果的行号（当文本行数变化时调用，如切换自动换行/非自动换行时）
     * 例如：插入/删除换行符导致行号变化
     */
    private void updateSearchResultLines() {
        mSearchUtil.updateSearchResultLines();
    }

    /** 定位到下一个搜索结果 */
    public void findNext() {
        mSearchUtil.findNext();
    }

    /** 定位到上一个搜索结果 */
    public void findPrevious() {
        mSearchUtil.findPrevious();
    }

    /** 获取当前搜索结果信息 */
    public String getSearchStatus() {
        return mSearchUtil.getSearchStatus();
    }

    /** 清除搜索高亮 */
    public void clearSearch() {
        mSearchUtil.clearSearch();
    }

    /** 获取搜索结果数量 */
    public int getSearchResultCount() {
        return mSearchUtil.getSearchResultCount();
    }

    /**
     * 判断是否有激活的搜索
     */
    public boolean isSearchActive() {
        return mSearchUtil.isSearchActive();
    }

    /** ==================== 代码补全 ==================== */
    private final CodeCompletionPopup mCodeCompletion = new CodeCompletionPopup(this);
    private boolean mEnableCodeCompletion = true;

    /** 代码补全框 */
    public static class CodeCompletionPopup {
        private final CustomEditView editView;
        private PopupWindow mPopupWindow;
        private ListView mListView;
        private CodeCompletionAdapter mAdapter;
        private final List<CodeCompletionItem> mItems = new ArrayList<>();
        private boolean mIsShowing = false;
        // 与编辑器相关的上下文
        private int mTriggerPosition = -1;          // 补全替换的开始位置（前缀起始位置）
        private int mPrefixStart = -1;               // 光标前单词前缀的开始位置
        private String mCurrentPrefix = "";          // 光标前的单词前缀（用于过滤和高亮）
        private String mCurrentSuffix = "";          // 光标后的文本（如有）
        private int mSuffixEnd = -1;                 // 光标后单词的结束位置
        // 样式相关
        private static final int mItemHeight = 40; // dp
        private static final int mPopupWidth = 300; // dp
        private static final int MAX_VISIBLE_ITEMS = 4; // 最大可见项数
        private final Map<String, List<CodeCompletionItem>> mCachedCompletionMap = new HashMap<>(); // 缓存各语言的补全项
        private boolean caseSensitive;

        /** 代码补全项 */
        public static class CodeCompletionItem {
            private final String name;         // 补全项名称
            private final String type;         // 类型：class, method, variable, keyword等
            private final String returnType;   // 返回值类型（对于方法）
            private final String description;  // 描述信息
            private final String insertText;   // 实际插入的文本（可能包含参数等）

            public CodeCompletionItem(String name, String type, String returnType, String description, String insertText) {
                this.name = name;
                this.type = type;
                this.returnType = returnType;
                this.description = description;
                this.insertText = insertText != null ? insertText : (name != null ? name : "");
            }

            public String getName() { return name; }
            public String getType() { return type; }
            public String getReturnType() { return returnType; }
            public String getDescription() { return description; }
            public String getInsertText() { return insertText; }

            @NonNull
            @Override
            public String toString() {
                if (returnType != null && !returnType.isEmpty()) {
                    return name + " : " + returnType;
                }
                return name;
            }
        }

        /** 补全列表适配器 */
        private static class CodeCompletionAdapter extends BaseAdapter {
            private final int mTypeTextColor;
            private final int mWindowBackgroundColor;
            private final int mTypeTextBackgroundColor;
            private final int mRippleColor;
            private final int itemHeight;
            private final List<CodeCompletionItem> mItems;
            private String mHighlightPrefix = "";  // 需要高亮的前缀
            private final static int matchColor = 0xFF2196F3;

            CodeCompletionAdapter(Context context, List<CodeCompletionItem> items, int itemHeight) {
                mTypeTextColor = ContextCompat.getColor(context, R.color.text_color);
                mWindowBackgroundColor = ContextCompat.getColor(context, R.color.code_completion_window_background_color);
                mTypeTextBackgroundColor = ContextCompat.getColor(context, R.color.code_completion_window_type_background_color);
                mRippleColor = ContextCompat.getColor(context, R.color.code_completion_window_ripple_color);
                this.itemHeight = itemHeight;
                this.mItems = items;
            }

            public void setHighlightPrefix(String prefix) {
                this.mHighlightPrefix = prefix == null ? "" : prefix;
                notifyDataSetChanged();  // 刷新高亮
            }

            @Override
            public int getCount() {
                return mItems.size();
            }

            @Override
            public Object getItem(int position) {
                return mItems.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                ViewHolder holder;

                if (convertView == null) {
                    convertView = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_code_completion, parent, false);
                    holder = new ViewHolder();
                    holder.textView = convertView.findViewById(R.id.tv_completion_name);
                    holder.typeView = convertView.findViewById(R.id.tv_completion_type);
                    holder.descriptionView = convertView.findViewById(R.id.tv_completion_desc);
                    convertView.setTag(holder);
                } else {
                    holder = (ViewHolder) convertView.getTag();
                }

                // 动态创建RippleDrawable
                RippleDrawable rippleDrawable = createRippleDrawable();
                convertView.setBackground(rippleDrawable);

                CodeCompletionItem item = mItems.get(position);

                // 设置文本
                String itemName = item.getName();

                // 高亮处理：匹配前缀（不区分大小写）
                if (!mHighlightPrefix.isEmpty() && itemName.toLowerCase().startsWith(mHighlightPrefix.toLowerCase())) {
                    SpannableString spannable = new SpannableString(itemName);
                    int start = 0;
                    int end = mHighlightPrefix.length();
                    spannable.setSpan(new ForegroundColorSpan(matchColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    holder.textView.setText(spannable);
                } else {
                    holder.textView.setText(itemName);
                }
                holder.typeView.setText(item.getType());

                // 创建带圆角的背景
                GradientDrawable background = new GradientDrawable();
                background.setColor(mTypeTextBackgroundColor);
                background.setCornerRadius(dpToPx(4, holder.typeView.getContext())); // 圆角半径

                // 设置背景
                holder.typeView.setBackground(background);
                String description = item.getDescription();
                if (description != null && !description.isEmpty()) {
                    holder.descriptionView.setVisibility(View.VISIBLE);
                    holder.descriptionView.setText(description);

                    AbsListView.LayoutParams params = new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    convertView.setLayoutParams(params);
                } else {
                    holder.descriptionView.setVisibility(View.GONE);
                    // 直接设置convertView的高度
                    AbsListView.LayoutParams params = new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, itemHeight);
                    convertView.setLayoutParams(params);
                }

                // 根据类型设置颜色
                int textColor = getTextColor(item);

                holder.typeView.setTextColor(textColor);
                holder.descriptionView.setTextColor(ContextCompat.getColor(holder.descriptionView.getContext(), R.color.comment_color));

                return convertView;
            }

            private int getTextColor(CodeCompletionItem item) {
                int textColor = mTypeTextColor;
                if ("keyword".equals(item.getType())) {
                    textColor = 0xFF0B9AFF; // 蓝色
                } else if ("method".equals(item.getType()) || "function".equals(item.getType())) {
                    textColor = 0xFFA9B7C6; // 浅钢蓝
                } else if ("class".equals(item.getType())) {
                    textColor = 0xFF7B1FA2; // 紫色
                } else if ("tag".equals(item.getType()) || "doctype".equals(item.getType())) {
                    textColor = 0xFFE8BF6A; // 琥珀黄，HTML标签
                } else if ("attribute".equals(item.getType())) {
                    textColor = 0xFF9876AA; // 淡紫罗兰灰，HTML属性
                } else if ("property".equals(item.getType())) {
                    textColor = 0xFFE91E63; // 粉红色，CSS属性
                } else if ("selector".equals(item.getType())) {
                    textColor = 0xFF4CAF50; // 绿色，CSS选择器
                } else if ("color".equals(item.getType())) {
                    textColor = 0xFFFF9800; // 橙色，CSS单位/颜色
                } else if ("opcode".equals(item.getType())) {
                    textColor = 0xFF009688; // 青色，用于指令
                } else if ("type".equals(item.getType())) {
                    textColor = 0xFF7986CB; // 靛蓝色，用于类型
                }

                return textColor;
            }

            private RippleDrawable createRippleDrawable() {
                // 创建默认状态背景
                GradientDrawable defaultBg = new GradientDrawable();
                defaultBg.setColor(mWindowBackgroundColor); // surfaceColor

                // 创建选中状态背景
                GradientDrawable selectedBg = new GradientDrawable();
                selectedBg.setColor(mRippleColor); // surfaceVariantColor

                // 创建StateListDrawable
                StateListDrawable stateListDrawable = new StateListDrawable();
                stateListDrawable.addState(new int[]{android.R.attr.state_selected}, selectedBg);
                stateListDrawable.addState(new int[]{}, defaultBg);

                // 创建RippleDrawable, rippleColor
                return new RippleDrawable(ColorStateList.valueOf(mRippleColor), stateListDrawable, null);
            }

            private int dpToPx(int dp, Context context) {
                return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
            }

            static class ViewHolder {
                TextView textView;
                TextView typeView;
                TextView descriptionView;
            }
        }

        public CodeCompletionPopup(CustomEditView editView) {
            this.editView = editView;
            initPopupWindow(editView.getContext());
        }

        private void initPopupWindow(Context context) {
            // 创建背景
            GradientDrawable background = new GradientDrawable();
            background.setColor(ContextCompat.getColor(context, R.color.code_completion_window_background_color));
            background.setCornerRadius(dpToPx(4));

            // 创建ListView
            mListView = new ListView(context);
            mAdapter = new CodeCompletionAdapter(context, mItems, dpToPx(mItemHeight));
            mListView.setAdapter(mAdapter);
            mListView.setBackground(background);
            mListView.setClipToOutline(true); // 裁剪边缘为圆角

            // 设置ListView样式 - 确保滚动条可见且样式合适
            mListView.setDividerHeight(dpToPx(1));
            // 添加快速滚动功能（可拖动滚动条）
//            mListView.setFastScrollEnabled(true);

            // 设置点击事件
            mListView.setOnItemClickListener((parent, view, position, id) -> {
                insertCompletionItem(position);
                dismiss();
            });

            // 创建PopupWindow
            mPopupWindow = new PopupWindow(mListView, dpToPx(mPopupWidth), ViewGroup.LayoutParams.WRAP_CONTENT);
            mPopupWindow.setOutsideTouchable(true); // 点击外部区域自动关闭
            mPopupWindow.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED); // 操控输入法时不关闭弹窗
            mPopupWindow.setElevation(dpToPx(8)); // 阴影

            // 设置消失监听器
            mPopupWindow.setOnDismissListener(() -> {
                mIsShowing = false;
                mTriggerPosition = -1;
                mCurrentPrefix = "";
                mCurrentSuffix = "";
                mPrefixStart = -1;
                mSuffixEnd = -1;
            });

            // 添加动画样式
            mPopupWindow.setAnimationStyle(R.style.CodeCompletionPopupAnimation);
        }

        /** 检查并显示代码补全 */
        public void checkAndShowCompletion() {
            if (!editView.isEnableCodeCompletion() || !editView.isEditable()) {
                return;
            }
            int cursorIndex = editView.mCursor.currentPosition();
            if (cursorIndex > 0) {
                char lastChar = editView.mTextLines.charAt(cursorIndex - 1);
                if (isAllowedLetter(lastChar)) {
                    showCodeCompletion();
                } else {
                    dismiss();
                }
            } else {
                dismiss();
            }
        }

        /** 更新光标上下文：记录光标位置、光标前的单词前缀、光标后的文本及范围 */
        private void updateCompletionContext() {
            int cursorIndex = editView.mCursor.currentPosition();
            if (cursorIndex < 0 || cursorIndex > editView.mTextLines.length()) {
                mPrefixStart = -1;
                mCurrentPrefix = "";
                mCurrentSuffix = "";
                mSuffixEnd = -1;
                return;
            }

            // 向前查找单词前缀的开始位置
            int start = cursorIndex;
            while (start > 0) {
                char c = editView.mTextLines.charAt(start - 1);
                if (!isAllowedLetter(c)) break;
                start--;
            }
            mPrefixStart = start;
            mCurrentPrefix = editView.mTextLines.substring(start, cursorIndex);

            // 向后查找光标后的文本（直到非单词字符）
            int end = cursorIndex;
            while (end < editView.mTextLines.length()) {
                char c = editView.mTextLines.charAt(end);
                if (!isAllowedLetter(c)) break;
                end++;
            }
            mSuffixEnd = end;
            mCurrentSuffix = editView.mTextLines.substring(cursorIndex, end);
        }

        private boolean isAllowedLetter(char c) {
            return Character.isLetter(c) || c == '.' || c == '_' || c == '-';
        }

        /**
         * 检查光标所在单词的前后边界是否合法。
         * 规则：
         * - 前边界：必须是行首、空格、点号(.)
         * - 后边界：必须是行尾、空格、
         * 如果前后边界不符合上述条件，则不触发补全（避免如 "/an" 等情况）。
         */
        private boolean isValidWordBoundary() {
            int length = editView.mTextLines.length();
            String lang = editView.getLanguage().toLowerCase();
            boolean isXml = lang.equals("html") || lang.equals("xml");

            // 检查前边界
            if (mPrefixStart > 0 && length > 0) {
                char prevChar = editView.mTextLines.charAt(mPrefixStart - 1);
                boolean isPrevValid = (Character.isWhitespace(prevChar) || prevChar == '.' || (isXml && prevChar == '<'));
                if (!isPrevValid) {
                    return false;
                }
            }

            // 检查后边界
            if (mSuffixEnd < length) {
                char nextChar = editView.mTextLines.charAt(mSuffixEnd);
                return (Character.isWhitespace(nextChar) || nextChar == ',' || nextChar == ';' || (isXml && nextChar == '>'));
            }
            return true;
        }

        public void updateList() {
            if (getItemsCount() == 0) {
                dismiss();
                return;
            }
            int[] pos = calculateCompletionPopupPosition();
            mListView.setSelection(0);
            mPopupWindow.update(pos[0], pos[1], dpToPx(CodeCompletionPopup.mPopupWidth), calculatePopupHeight());
        }

        /** 显示代码补全框 */
        private void showCodeCompletion() {
            if (!editView.isEnableCodeCompletion()) return;

            // 更新光标上下文（记录光标前后文本和范围）
            updateCompletionContext();

            if (mCurrentPrefix.isEmpty() || !isValidWordBoundary()) {
                dismiss();
                return;
            }

            // 设置触发位置和当前前缀
            setTriggerPosition(mPrefixStart);

            // 过滤补全项（使用光标前的单词前缀，并考虑光标后的后缀长度）
            filterItems(mCurrentPrefix, mCurrentSuffix);

            if (isShowing()) {
                updateList();
            } else {
                show();
            }
        }

        /** 计算PopupWindow的高度 */
        private int calculatePopupHeight() {
            int itemCount = Math.min(mItems.size(), MAX_VISIBLE_ITEMS);
            return itemCount * dpToPx(mItemHeight);
        }

        /** dp转px */
        private int dpToPx(int dp) {
            return (int) (dp * editView.getResources().getDisplayMetrics().density + 0.5f);
        }

        private void setListViewHeight() {
            // 计算实际需要显示的高度
            int totalHeight = calculatePopupHeight();

            // 设置 ListView 的高度
            ViewGroup.LayoutParams params = mListView.getLayoutParams();
            if (params == null) {
                params = new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            params.height = totalHeight;
            mListView.setLayoutParams(params);

            mPopupWindow.setHeight(totalHeight);

            // 如果项数超过最大显示数，显示滚动条
            if (mItems.size() > MAX_VISIBLE_ITEMS) {
                mListView.setVerticalScrollBarEnabled(true);
                mListView.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
            } else {
                mListView.setVerticalScrollBarEnabled(false);
            }
        }

        /** 调整补全框位置以避免被键盘遮挡 */
        private int adjustPositionForKeyboard(int y) {
            int offset = dpToPx(4);
            y += offset;

            // 计算补全框的预估高度（假设显示最大项数）
            int popupHeight = calculatePopupHeight();

            // 计算补全框底部的位置
            int popupBottom = y + popupHeight;

            // 使用View的可见区域检测
            Rect visibleRect = new Rect();
            editView.getGlobalVisibleRect(visibleRect);

            // 使用可见区域的底部作为参考
            int visibleBottom = visibleRect.bottom;

            int distance = popupBottom - visibleBottom;

            // 如果补全框底部会超过底部，就显示在当前位置上方
            if (distance > 0) {
                int currentY = editView.getCurrentScrollY();
                if (editView.getMaxScrollY() - currentY >= distance) {
                    editView.mScrollTo(editView.getCurrentScrollX(), currentY + distance);
                    return y - distance;
                }

                // 尝试显示在当前行上方
                int newY = (int) (y - popupHeight - editView.getLineHeight() - offset * 2);

                // 确保不会超出屏幕顶部
                if (newY < 0) {
                    newY = 0;
                }

                return newY;
            }

            return y;
        }

        /** 计算代码补全框显示位置 - 始终水平居中显示在输入行下方 */
        private int[] calculateCompletionPopupPosition() {
            // 获取光标所在行
            int lineIndex = editView.mCursor.currentLine();
            int lineCount = editView.getLineCount();
            if (lineIndex < 0) {
                lineIndex = 0;
            } else if (lineIndex > lineCount) {
                lineIndex = lineCount;
            }

            float currentLineBottom = editView.getLineBottom(lineIndex);

            // 获取编辑器在屏幕上的位置
            int[] editorLocation = new int[2];
            editView.getLocationInWindow(editorLocation); // 可能位于小窗中，不能使用 getLocationOnScreen

            // 修正：将行的底部坐标转换为屏幕坐标
            // currentLineBottom 是相对于编辑器内容区域顶部的坐标，需要减去垂直滚动偏移
            float lineBottomOnScreen = editorLocation[1] + currentLineBottom - editView.getCurrentScrollY();

            // 计算补全框的宽度（使用dp转px）
            int popupWidth = dpToPx(mPopupWidth);

            // 计算水平居中位置
            int editorWidth = editView.getWidth();
            int centerX = editorLocation[0] + (editorWidth - popupWidth) / 2;

            // 确保不超出屏幕左边界
            if (centerX < 0) {
                centerX = 0;
            }

            // 确保不超出屏幕右边界
            DisplayMetrics metrics = editView.getResources().getDisplayMetrics();
            int screenWidth = metrics.widthPixels;
            if (centerX + popupWidth > screenWidth) {
                centerX = screenWidth - popupWidth;
            }

            // Y坐标：显示在行的下方，使用修正后的屏幕坐标
            int y = adjustPositionForKeyboard((int) lineBottomOnScreen);

            return new int[]{centerX, y};
        }

        /** 显示补全框 */
        public void show() {
            if (mItems.isEmpty()) return;

            // 更新列表
            mAdapter.notifyDataSetChanged();

            // 设置选中项

            // 设置列表高度限制
            setListViewHeight();

            // 调整位置，确保不会超出屏幕
            DisplayMetrics metrics = editView.getResources().getDisplayMetrics();
            int screenWidth = metrics.widthPixels;
            int screenHeight = metrics.heightPixels;

            // 计算显示位置
            int[] pos = calculateCompletionPopupPosition();
            int x = pos[0], y = pos[1];

            // 如果右边超出屏幕，向左移动
            if (x + dpToPx(mPopupWidth) > screenWidth) {
                x = screenWidth - dpToPx(mPopupWidth) - 10;
            }

            // 如果下方空间不够，显示在上方
            int popupHeight = calculatePopupHeight();
            if (y + popupHeight > screenHeight) {
                y = (int) (y - popupHeight - editView.getLineHeight());
            }

            // 显示PopupWindow
            mPopupWindow.showAtLocation(editView, Gravity.NO_GRAVITY, x, y);
            mIsShowing = true;
            mListView.postDelayed(() -> mListView.setSelection(0), 50);
        }

        /** 隐藏补全框 */
        public void dismiss() {
            if (mIsShowing) {
                mPopupWindow.dismiss();
            }
        }

        /** 是否正在显示 */
        public boolean isShowing() {
            return mIsShowing;
        }

        /** 获取总项数 */
        public int getItemsCount() {
            return mItems.size();
        }

        private void insertCompletionItem(int position) {
            if (position < 0 || position >= mItems.size()) return;

            CodeCompletionItem item = mItems.get(position);
            if (item == null) return;

            // 获取插入文本
            String preInsertText = item.getInsertText();

            // 确定要替换的范围
            int cursorIndex = editView.mCursor.currentPosition();
            int start = mPrefixStart != -1 ? mPrefixStart : (mTriggerPosition != -1 ? mTriggerPosition : cursorIndex);
            // 替换终点：光标后单词的结束位置，若无效则回退到光标位置
            int end = (mSuffixEnd != -1 && mSuffixEnd >= cursorIndex) ? mSuffixEnd : cursorIndex;

            String insertText = editView.getNewTextWithIndent(editView.getLineText(editView.getIndexLineInfo(
                    editView.getLineForOffset(cursorIndex))), preInsertText);

            // 计算插入后的光标位置
            int cursorAfterInsert = start + insertText.length();

            // 使用替换操作完成补全插入
            editView.replaceTextInternal(start, end, insertText, cursorAfterInsert, true);

            // 隐藏补全框
            dismiss();
        }

        /** 设置触发位置 */
        public void setTriggerPosition(int position) {
            mTriggerPosition = position;
        }

        /** 从 assets/completion/{language}.json 加载补全项列表 */
        private List<CodeCompletionItem> loadCompletionItemsForLanguage(String language) {
            if (mCachedCompletionMap.containsKey(language)) {
                return mCachedCompletionMap.get(language);
            }

            List<CodeCompletionItem> items = new ArrayList<>();
            Context context = editView.getContext();
            String fileName = "completion/" + language + ".json";
            try (InputStream inputStream = context.getAssets().open(fileName)) {
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];  // 合理的缓冲区大小
                int length;
                while ((length = inputStream.read(buffer)) != -1) {
                    result.write(buffer, 0, length);
                }
                String json = result.toString(StandardCharsets.UTF_8.name());

                // 解析顶层对象
                JSONObject root = new JSONObject(json);

                // 可选：读取 caseSensitive 标志（可存储到成员变量或用于过滤逻辑）
                caseSensitive = root.optBoolean("caseSensitive", true);

                // 获取 items 数组
                JSONArray jsonArray = root.getJSONArray("items");

                for (int i = 0; i < jsonArray.length(); i++) {
                    JSONObject obj = jsonArray.getJSONObject(i);
                    String name = obj.optString("name", "");
                    String type = obj.optString("type", "");
                    String returnType = obj.optString("returnType", null);
                    String description = obj.optString("description", "");
                    String insertText = obj.optString("insertText", name);
                    if (!name.isEmpty()) {
                        items.add(new CodeCompletionItem(name, type, returnType, description, insertText));
                    }
                }
            } catch (IOException | JSONException e) {
//                e.printStackTrace();
                // 文件不存在或格式错误，返回空列表
            }
            mCachedCompletionMap.put(language, items);
            return items;
        }

        /** 过滤并显示补全项（从动态加载的 JSON 中获取） */
        public void filterItems(String prefix, String suffix) {
            if (prefix == null || prefix.isEmpty()) return;
            mItems.clear();

            String language = editView.getLanguage().toLowerCase();
            List<CodeCompletionItem> allItems = loadCompletionItemsForLanguage(language);

            // 根据前缀过滤，并考虑光标后的后缀：要求补全项名称长度足够覆盖整个单词（前缀+后缀）
            for (CodeCompletionItem item : allItems) {
                boolean matches;
                if (caseSensitive) {
                    matches = item.getName().startsWith(prefix);
                } else {
                    matches = item.getName().toLowerCase().startsWith(prefix.toLowerCase());
                }
                if (matches) {
                    // 如果光标后有文本，要求补全项名称长度至少为 prefix.length() + suffix.length()
                    if (suffix != null && !suffix.isEmpty()) {
                        int minLength = prefix.length() + suffix.length();
                        if (item.getName().length() < minLength) {
                            continue; // 补全项太短，无法完整覆盖光标后的文本，跳过
                        }
                    }
                    mItems.add(item);
                }
            }

            mAdapter.setHighlightPrefix(prefix);
            mAdapter.notifyDataSetChanged();
        }

        /** 清理缓存 */
        public void clearCache() {
            mItems.clear();
            mCachedCompletionMap.clear();
            dismiss();
        }
    }

    /** 检查并显示代码补全 */
    private void checkAndShowCompletion() {
        if (mIsUndoing || mIsRedoing || !mEnableCodeCompletion || !isEditable()) {
            return;
        }
        mCodeCompletion.checkAndShowCompletion();
    }

    /** 删除内容后检查并显示代码补全，仅在补全框显示时 */
    private void checkAndShowCompletionAfterDelete() {
        if (mCodeCompletion.isShowing()) checkAndShowCompletion();
    }

    /** ==================== 触摸控制：点击+滚动+缩放 ==================== */
    private float mLastX, mLastY;
    private float mStartX, mStartY, mEdgeEffectStartX, mEdgeEffectStartY;
    private boolean mLongPressTriggered = false; // 标记是否已触发长按
    private Runnable mLongPressRunnable; // 长按Runnable
    private static final int mLimitedLongPressTime = 400;
    private boolean mIsClick = false; // 标记是否为点击
    private boolean mInSelectionArea = false; // 标记是否在选中区域内
    private long mLastClickTime = System.currentTimeMillis();
    private final RectF mLastClickArea = new RectF();
    private final float mDoubleClickAreaRadius = dp2px(50);
    private boolean mShowFunctionMenu = true;

    /** 检查点是否在选中区域内 */
    private boolean isInSelectionArea(float x, float y) {
        if (!hasSelection()) return false;

        int start = getSelectionStart();
        int end = getSelectionEnd();

        // 获取选中文本所在的行
        int[] se = getLinesForOffset(start, end);
        int startLine, endLine;
        if (se[0] >= 0 && se[1] >= 0) {
            startLine = se[0];
            endLine = se[1];
        } else {
            return false;
        }

        RectF rect = new RectF();
        List<LineInfo> mLines = getLinesData();
        int textBeginOffset = getTextBeginOffset();

        for (int line = startLine; line <= endLine; line++) {
            LineInfo lineInfo = mLines.get(line);
            float lineTop = lineInfo.top;
            float lineBottom = lineInfo.bottom;

            float left, right;

            if (line == startLine && line == endLine) {
                // 选中文本在同一行
                left = getPrimaryHorizontal(lineInfo, start);
                right = getPrimaryHorizontal(lineInfo, end);
            } else if (line == startLine) {
                // 选中文本的起始行
                left = getPrimaryHorizontal(lineInfo, start);
                right = lineInfo.width;
            } else if (line == endLine) {
                // 选中文本的结束行
                left = 0;
                right = getPrimaryHorizontal(lineInfo, end);
            } else {
                // 选中文本的中间行
                left = 0;
                right = lineInfo.width;
            }

            // 起始位置加上行号区域宽度
            left += textBeginOffset;
            right += textBeginOffset;

            // 创建矩形并检查点是否在其中
//            RectF rect = new RectF(left, lineTop, right, lineBottom);
            rect.set(left, lineTop, right, lineBottom);
            if (rect.contains(x, y)) {
                return true;
            }
        }

        return false;
    }

    /** 获取当前水平滚动距离 */
    public int getCurrentScrollX() {
        return mScroller.getCurrX();
    }

    /** 获取当前垂直滚动距离 */
    public int getCurrentScrollY() {
        return mScroller.getCurrY();
    }

    /** 获取最大水平滚动范围 */
    private int getMaxScrollX() {
        if (isAutoLineBreak()) return 0;
        return Math.max(0, (int) (mMaxLineWidth - getViewWidthOnAutoLineBreak()));
    }

    /** 获取最大垂直滚动范围 */
    private int getMaxScrollY() {
        return Math.max(0, (int) (getTotalTextHeight() - (getHeight() - mHandleSize * 3)));
    }

    /** 隐藏滚动条 */
    private void hideScrollBars() {
        hideVerticalScrollBars();
        hideHorizontalScrollBars();
    }

    /** 隐藏垂直滚动条 */
    private void hideVerticalScrollBars() {
        if (mVerticalScrollBarVisible) {
            mVerticalScrollBarVisible = false;
            if (mVerticalScrollBarAnimator != null) {
                mVerticalScrollBarAnimator.cancel();
                mVerticalScrollBarAnimator.setFloatValues(mVerticalScrollBarAlpha, 0f);
                mVerticalScrollBarAnimator.start();
            }
        }
    }

    /** 隐藏水平滚动条 */
    private void hideHorizontalScrollBars() {
        if (mHorizontalScrollBarVisible) {
            mHorizontalScrollBarVisible = false;
            if (mHorizontalScrollBarAnimator != null) {
                mHorizontalScrollBarAnimator.cancel();
                mHorizontalScrollBarAnimator.setFloatValues(mHorizontalScrollBarAlpha, 0f);
                mHorizontalScrollBarAnimator.start();
            }
        }
    }

    @Override
    public void computeScroll() {
        if (mScroller.computeScrollOffset()) {
            int currX = mScroller.getCurrX();
            int finalX = mScroller.getFinalX();
            int currY = mScroller.getCurrY();
            int finalY = mScroller.getFinalY();
            setScrollXY(currX, currY);
            handleScroll(0, currY != finalY, currX != finalX);

            // ========== 水平边界吸收 ==========
            if (mFlingDirection == 1) {
                int maxX = getMaxScrollX();
                boolean atLeft = (currX <= 0 && finalX <= 0);
                boolean atRight = (currX >= maxX && finalX >= maxX);
                float velX = mScroller.getCurrVelocity();
                EdgeEffect left = getEdgeEffectFromDirection(EdgeEffectDirection.left);
                EdgeEffect right = getEdgeEffectFromDirection(EdgeEffectDirection.right);
                if (atLeft && left.isFinished()) {
                    left.onAbsorb((int) Math.abs(velX));
                }
                if (atRight && right.isFinished()) {
                    right.onAbsorb((int) Math.abs(velX));
                }
            }

            // ========== 垂直边界吸收 ==========
            if (mFlingDirection == 2) {
                int maxY = getMaxScrollY();
                boolean atTop = (currY <= 0 && finalY <= 0);
                boolean atBottom = (currY >= maxY && finalY >= maxY);
                float velY = mScroller.getCurrVelocity();
                EdgeEffect top = getEdgeEffectFromDirection(EdgeEffectDirection.top);
                EdgeEffect bottom = getEdgeEffectFromDirection(EdgeEffectDirection.bottom);
                if (atTop && top.isFinished()) {
                    top.onAbsorb((int) Math.abs(velY));
                }
                if (atBottom && bottom.isFinished()) {
                    bottom.onAbsorb((int) Math.abs(velY));
                }
            }

            postInvalidateOnAnimation();
        }
    }

    private void setScrollXY(int targetX, int targetY) {
        setScrollX(targetX);
        setScrollY(targetY);
    }

    private Runnable getHideScrollbarsRunnable(boolean handleVertical, boolean handleHorizontal) {
        Runnable runnable = null;
        if (handleVertical && handleHorizontal) {
            runnable = mHideScrollBarsRunnable;
        } else if (handleVertical) {
            runnable = mHideVerticalBarRunnable;
        } else if (handleHorizontal) {
            runnable = mHideHorizontalBarRunnable;
        }
        return runnable;
    }

    /** 处理垂直/水平滚动事件，显示滚动条 */
    private void handleScroll(int delay, boolean handleVertical, boolean handleHorizontal) {
        if (mDrawVerticalScrollBar || mDrawHorizontalScrollBar) {
            Runnable runnable = getHideScrollbarsRunnable(handleVertical, handleHorizontal);
            if (runnable == null) return;

            removeCallbacks(runnable);

            if (handleVertical && mDrawVerticalScrollBar && !mVerticalScrollBarVisible) {
                mVerticalScrollBarVisible = true;
                if (mVerticalScrollBarAnimator != null) {
                    mVerticalScrollBarAnimator.cancel();
                    mVerticalScrollBarAnimator.setFloatValues(mVerticalScrollBarAlpha, 1f);
                    mVerticalScrollBarAnimator.start();
                }
            }

            if (handleHorizontal && mDrawHorizontalScrollBar && !mHorizontalScrollBarVisible) {
                mHorizontalScrollBarVisible = true;
                if (mHorizontalScrollBarAnimator != null) {
                    mHorizontalScrollBarAnimator.cancel();
                    mHorizontalScrollBarAnimator.setFloatValues(mHorizontalScrollBarAlpha, 1f);
                    mHorizontalScrollBarAnimator.start();
                }
            }

            // 延迟隐藏滚动条
            postDelayed(runnable, SCROLL_BAR_HIDE_DELAY + delay);
        }
    }

    /** 滚动到指定位置 */
    public void mScrollTo(int x, int y) {
        mScrollTo(x, y, false);
    }

    /** 滚动到指定位置 */
    public void mScrollTo(int targetX, int targetY, boolean animate) {
        int currentX = getCurrentScrollX();
        int currentY = getCurrentScrollY();
        int maxX = getMaxScrollX();
        int maxY = getMaxScrollY();

        final boolean dx = targetX != currentX;
        final boolean dy = targetY != currentY;
        if (!dx && !dy) return;          // 没有实际位移，直接返回

        targetX = Math.max(0, Math.min(targetX, maxX));
        targetY = Math.max(0, Math.min(targetY, maxY));

        int duration = animate ? defaultScrollDuration : 0;

        // 更新滚动位置
        mFlingDirection = 0;
        mScroller.startScroll(currentX, currentY, targetX - currentX, targetY - currentY, duration);
        handleScroll(duration, dy, dx);
        setScrollXY(targetX, targetY);
        invalidate();
    }

    /** 拖动逻辑 */
    private void mOverScrollByOnDrag(int deltaX, int deltaY, float eventX, float eventY) {
        if (deltaX == 0 && deltaY == 0) return;          // 没有实际位移，直接返回
        int currentX = getCurrentScrollX();
        int currentY = getCurrentScrollY();
        int maxX = getMaxScrollX();
        int maxY = getMaxScrollY();

        // 处理水平方向的 EdgeEffect pull
        float distanceX = eventX - mEdgeEffectStartX;
        boolean atLeft = currentX <= 0 && distanceX > 0;   // 向左超出
        boolean atRight = currentX >= maxX && distanceX < 0; // 向右超出
        if (atLeft || atRight) {
            if (deltaX > 0 && mEdgeLeftOnDrag) {
                getEdgeEffectFromDirection(EdgeEffectDirection.left).onRelease();
                mEdgeLeftOnDrag = atLeft;
                mEdgeEffectStartX = eventX;
            } else if (deltaX < 0 && !mEdgeLeftOnDrag) {
                getEdgeEffectFromDirection(EdgeEffectDirection.right).onRelease();
                mEdgeLeftOnDrag = atLeft;
                mEdgeEffectStartX = eventX;
            } else {
                float width = getWidth();
                float pullDistance = Math.abs(deltaX) / width;
                pullDistance = Math.min(1f, pullDistance);
                getEdgeEffectFromDirection(atLeft ? EdgeEffectDirection.left : EdgeEffectDirection.right)
                        .onPull(Math.min(1f, pullDistance), atLeft ? eventX / width : 1 - (eventX / width));
                mEdgeLeftOnDrag = atLeft; // 左边缘
            }
        }

        // 处理垂直方向的 EdgeEffect pull
        float distanceY = eventY - mEdgeEffectStartY;
        boolean atTop = currentY <= 0 && distanceY > 0;    // 向上超出
        boolean atBottom = currentY >= maxY && distanceY < 0; // 向下超出
        if (deltaY > 0 && mEdgeTopOnDrag) {
            getEdgeEffectFromDirection(EdgeEffectDirection.top).onRelease();
            mEdgeTopOnDrag = atTop;
            mEdgeEffectStartY = eventY;
        } else if (deltaY < 0 && !mEdgeTopOnDrag) {
            getEdgeEffectFromDirection(EdgeEffectDirection.bottom).onRelease();
            mEdgeTopOnDrag = atTop;
            mEdgeEffectStartY = eventY;
        } else if (atTop || atBottom) {
            float height = getHeight();
            float pullDistance = Math.abs(deltaY) / height;
            getEdgeEffectFromDirection(atTop ? EdgeEffectDirection.top : EdgeEffectDirection.bottom)
                    .onPull(Math.min(1f, pullDistance), atTop ? eventY / height : 1 - (eventY / height));
            mEdgeTopOnDrag = atTop; // 上边缘
        }

        int targetX = Math.max(0, Math.min(currentX + deltaX, maxX));
        int targetY = Math.max(0, Math.min(currentY + deltaY, maxY));

        // 更新滚动位置
        mScroller.startScroll(currentX, currentY, targetX - currentX, targetY - currentY, 0);
        mScroller.abortAnimation();
        handleScroll(0, targetY != currentY, targetX != currentX);
        setScrollXY(targetX, targetY);
        invalidate();
    }

    /** 获取对应方向的 EdgeEffect */
    private EdgeEffect getEdgeEffectFromDirection(EdgeEffectDirection direction) {
        switch (direction) {
            case left:
                return mEdgeEffectLeft;
            case top:
                return mEdgeEffectTop;
            case right:
                return mEdgeEffectRight;
            case bottom:
                return mEdgeEffectBottom;
        }
        return new EdgeEffect(getContext());
    }

    /** 释放所有 EdgeEffect */
    private void releaseAllEdgeEffect() {
        mEdgeEffectTop.onRelease();
        mEdgeEffectBottom.onRelease();
        mEdgeEffectLeft.onRelease();
        mEdgeEffectRight.onRelease();
    }

    /** 结束所有 EdgeEffect */
    private void finishAllEdgeEffect() {
        mEdgeEffectTop.finish();
        mEdgeEffectBottom.finish();
        mEdgeEffectLeft.finish();
        mEdgeEffectRight.finish();
    }

    /** 惯性滚动到指定位置 */
    private void fling(float xVelocity, float yVelocity) {
        // 应用方向锁定到惯性滚动
        if (mScrollDirectionLocked) {
            if (mLockedScrollDirection == 1) {
                // 锁定水平滚动，忽略垂直惯性
                yVelocity = 0;
                mFlingDirection = 1; // 水平方向为主
            } else if (mLockedScrollDirection == 2) {
                // 锁定垂直滚动，忽略水平惯性
                xVelocity = 0;
                mFlingDirection = 2; // 垂直方向为主
            }
        }

        int scrollX = getCurrentScrollX(); int scrollY = getCurrentScrollY();
        int maxX = getMaxScrollX(); int maxY = getMaxScrollY();
        if ((Math.abs(xVelocity) > mMinimumVelocity && scrollX != 0 && scrollX != maxX)
                || (Math.abs(yVelocity) > mMinimumVelocity && scrollY != 0 && scrollY != maxY)) {

            finishAllEdgeEffect();

            mScroller.fling(scrollX, scrollY, (int) xVelocity, (int) yVelocity, 0, maxX, 0, maxY);
            postInvalidate();
        }
    }

    /** 终止滚动 */
    private void abortScroll() {
        if (mScroller != null && !mScroller.isFinished()) {
            mScroller.forceFinished(true);
        }
    }

    /** 显示光标手柄 */
    private void showCursorHandle() {
        if (!hasSelection()) {
            mCursorHandleVisible = true;
            removeCallbacks(mHideCursorHandleRunnable);
            postDelayed(mHideCursorHandleRunnable, CURSOR_HANDLE_HIDE_DELAY);
            invalidate();
        }
    }

    /** 拖动手柄/拓展选择时更新位置状态 */
    private void updateStateForDrag(float eventX, float eventY, int scrollX, int scrollY) {
        int index = 0; float extraOffsetX = 0; float extraOffsetY = 0; boolean addMagnifierOffsetY = true;
        if (mDraggingCursorHandle) {
            // 将视图坐标转换为布局坐标（考虑当前滚动和文本起始偏移）
            float x = eventX + scrollX - getTextBeginOffset();
            float y = eventY + scrollY - mHandleSize * 1.1f;
            int line = getLineForVertical((int) y);
            index = getOffsetForHorizontal(line, x);
            mCursor.updatePosition(index, line);
        } else if (mDraggingStartHandle || mDraggingEndHandle) {
            int handleSize = mHandleSize;
            int symbol = mDraggingEndHandle ? -1 : 1;
            float handleOffsetX = handleSize * 0.6f * symbol;
            int x = (int) (eventX + scrollX - getTextBeginOffset() + handleOffsetX);
            int y = (int) (eventY + scrollY - handleSize);
            int line = getLineForVertical(y);
            index = getOffsetForHorizontal(line, x);
            if (mDraggingStartHandle) setSelection(index, getRealSelectionEnd());
            else if (mDraggingEndHandle) setSelection(getRealSelectionStart(), index);
            extraOffsetX = -handleOffsetX;
            extraOffsetY = handleSize / 2f;
        } else if (mLongPressTriggered) {
            int x = (int) (eventX + scrollX - getTextBeginOffset());
            int y = (int) (eventY + scrollY);
            int line = getLineForVertical(y);
            index = getOffsetForHorizontal(line, x);
            setSelection(getRealSelectionStart(), index);
            addMagnifierOffsetY = false;
        }
        makeIndexVisible(scrollX, scrollY, index,  extraOffsetX, extraOffsetY, false);
        showMagnifier(eventX, eventY, addMagnifierOffsetY);
        invalidate();
    }

    /** 处理光标手柄拖动事件 */
    private void handleCursorHandleDrag(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_MOVE:
                float eventX = event.getX(); float eventY = event.getY();
                if (!mEdgeScrollHelper.onTouchMove(eventX, eventY, getHeight())) {
                    // 离开垂直边缘区域：停止动画
                    mEdgeScrollHelper.onTouchUpOrCancel();
                    updateStateForDrag(eventX, eventY, getCurrentScrollX(), getCurrentScrollY());
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mDraggingCursorHandle = false;
                mEdgeScrollHelper.onTouchUpOrCancel();
                dismissMagnifier();
                startCursorBlink();
                showCursorHandle();
                showFunctionMenu();
                break;
        }
    }

    /** 处理开始/结束选择手柄拖动事件 */
    private void handleHandleDrag(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_MOVE:
                float eventX = event.getX(); float eventY = event.getY();
                if (!mEdgeScrollHelper.onTouchMove(eventX, eventY, getHeight())) {
                    // 离开垂直边缘区域：停止动画
                    mEdgeScrollHelper.onTouchUpOrCancel();
                    updateStateForDrag(eventX, eventY, getCurrentScrollX(), getCurrentScrollY());
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean draggingStartHandle = mDraggingStartHandle;
                boolean draggingEndHandle = mDraggingEndHandle;
                mDraggingStartHandle = false;
                mDraggingEndHandle = false;
                mEdgeScrollHelper.onTouchUpOrCancel();
                dismissMagnifier();
                showFunctionMenu(draggingStartHandle, draggingEndHandle);
                adjustSelectionPosition();
                break;
        }
    }

    /** 处理滚动条拖动事件 */
    private void handleScrollBarDrag(MotionEvent event) {
        switch (event.getAction()) {
            case MotionEvent.ACTION_MOVE:
                boolean draggingVertical = mDraggingVerticalScroll;
                boolean draggingHorizontal = mDraggingHorizontalScroll;

                // 移除现有的隐藏任务
                removeCallbacks(getHideScrollbarsRunnable(draggingVertical, draggingHorizontal));
                if (draggingVertical) {
                    int viewHeight = getHeight();
                    // 计算垂直滚动位置
                    float y = event.getY();
                    float thumbHeight = mVerticalScrollThumbRect.height();
                    float availableHeight = (float) viewHeight - thumbHeight;

                    if (availableHeight > 0) {
                        float thumbPosition = Math.max(0, Math.min(y - thumbHeight / 2, viewHeight - thumbHeight));
                        float scrollRatio = thumbPosition / availableHeight;
                        mScrollTo(getCurrentScrollX(), (int) (scrollRatio * getMaxScrollY()));
                    }
                } else if (draggingHorizontal) {
                    float x = event.getX();   // 手指 x
                    float thumbWidth = mHorizontalScrollThumbRect.width();

                    /* 使用与绘制时相同的坐标范围：从 0 到 viewWidth */
                    float minCenter = thumbWidth / 2f;  // 从 0 开始
                    float maxCenter = getWidth() - thumbWidth / 2f;

                    /* 把手中心 = 手指 x 钳制到 [minCenter, maxCenter] */
                    float center = Math.max(minCenter, Math.min(x, maxCenter));

                    /* 比例 & 滚动 */
                    float ratio = (center - minCenter) / (maxCenter - minCenter);
                    mScrollTo((int) (ratio * getMaxScrollX()), getCurrentScrollY());
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // 拖动结束后重新设置隐藏延迟
                Runnable runnable = getHideScrollbarsRunnable(mDraggingVerticalScroll, mDraggingHorizontalScroll);
                if (runnable != null) postDelayed(runnable, SCROLL_BAR_HIDE_DELAY);
                mDraggingVerticalScroll = false;
                mDraggingHorizontalScroll = false;
                break;
        }
    }

    /** 查找单词起始位置 */
    private int findWordStart(int index) {
        int length = mTextLines.length();
        if (length == 0 || index < 0) return 0;
        if (index >= length) return length;

        // 如果当前位置是分隔符，则向前查找直到找到单词开始
        if (isWordSeparator(mTextLines.charAt(index))) return index;

        // 向前查找单词边界
        for (int i = index; i >= 0; i--) {
            if (i == 0) return 0;
            if (isWordSeparator(mTextLines.charAt(i - 1))) {
                return i;
            }
        }

        return 0;
    }

    /** 查找单词结束位置 */
    private int findWordEnd(int index) {
        int length = mTextLines.length();
        if (length == 0 || index < 0) return 0;
        if (index >= length) return length;

        // 如果当前位置是分隔符，则向后查找直到找到单词结束
        if (isWordSeparator(mTextLines.charAt(index))) return index;

        // 向后查找单词边界
        for (int i = index; i < length; i++) {
            if (i == length - 1) return length;
            if (isWordSeparator(mTextLines.charAt(i + 1))) {
                return i + 1;
            }
        }

        return length;
    }

    /** 判断字符是否为单词分隔符 */
    private boolean isWordSeparator(char c) {
        return Character.isWhitespace(c) ||
                c == ',' || c == '.' || c == '!' || c == '?' ||
                c == ';' || c == ':' || c == '"' || c == '\'' ||
                c == '(' || c == ')' || c == '[' || c == ']' ||
                c == '{' || c == '}' || c == '<' || c == '>' ||
                c == '@' || c == '#' || c == '$' || c == '%' ||
                c == '^' || c == '&' || c == '*' || c == '+' ||
                c == '-' || c == '=' || c == '\\' || c == '/' ||
                c == '|' || c == '~' || c == '`' ||
                // 中文标点
                c == '，' || c == '。' || c == '？' || c == '！' ||
                c == '；' || c == '：' || c == '“' || c == '”' ||
                c == '‘' || c == '’' || c == '（' || c == '）' ||
                c == '【' || c == '】' || c == '《' || c == '》' ||
                c == '〈' || c == '〉' || c == '「' || c == '」' ||
                c == '『' || c == '』' || c == '～' || c == '…' ||
                c == '—' || c == '・';
    }

    /** 处理长按事件 - 选中单词或连续文本 */
    private void handleLongPress(float x, float y) {
        mLongPressTriggered = true;
        int layoutX = (int) (x + getCurrentScrollX() - getTextBeginOffset());
        int layoutY = (int) (y + getCurrentScrollY());
        int line = getLineForVertical(layoutY);
        if (line >= 0 && line < getLineCount()) {
            int index = getOffsetForHorizontal(line, layoutX);
            handleExtendSelection(line, index);
        }
    }

    /** 处理拓展选择 - 选中单词或连续文本 */
    private void handleExtendSelection(int line, int index) {
        int length = mTextLines.length();
        if (length > 0 && index <= length && line >= 0 && line < getLineCount()) {

            index = Math.max(0, index - 1);

            // 找到单词的起始和结束位置
            int wordStart; int wordEnd;
            if ((mTextLines.charAt(index) == '\n')) {
                wordStart = index;
                wordEnd = index + 1;
            } else {
                wordStart = findWordStart(index);
                wordEnd = findWordEnd(index);
            }

            // 如果选中的是分隔符\n，只选中前一个非\n字符
            if (wordStart == wordEnd) {
                wordEnd = Math.min(wordEnd + 1, length);

                if ("\n".equals(mTextLines.substring(wordStart, wordEnd)) || wordStart == wordEnd) {
                    int preStart = Math.max(0, wordStart - 1);
                    int preEnd = Math.max(0, wordStart == wordEnd ? wordEnd : wordEnd - 1);
                    if ("\n".equals(mTextLines.substring(preStart, preEnd))){
                        wordEnd = wordStart;
                    } else {
                        wordStart = findWordStart(preStart);
                        wordEnd = findWordEnd(preEnd);
                    }
                }
            }

            // 设置选中区域
            setSelection(wordStart, wordEnd);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // 先让缩放手势检测器处理触摸事件
        if (event.getPointerCount() == 2 && scaleListener != null && scaleListener.onTouchEvent(event)) {
            removeCallbacks(mLongPressRunnable);
            mLongPressTriggered = false;
            dismissMagnifier();
            return true;
        }

        // 防抖检查：如果在缩放结束后的防抖期内，忽略单指触摸事件
        if (mIsScaleEndDebouncing && event.getPointerCount() == 1) {
            if (System.currentTimeMillis() - mLastScaleEndTime > SCALE_END_DEBOUNCE_DELAY) {
                mIsScaleEndDebouncing = false;
            } else {
                // 在防抖期内，消费掉单指事件但不处理
                if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    // 当手指抬起时，结束防抖
                    mIsScaleEndDebouncing = false;
                }
                return true; // 消费事件但不处理
            }
        }

        // 首先检查是否在光标手柄拖动状态
        if (mDraggingCursorHandle) {
            handleCursorHandleDrag(event);
            return true;
        }

        // 首先检查是否在手柄拖动状态
        if (mDraggingStartHandle || mDraggingEndHandle) {
            handleHandleDrag(event);
            return true;
        }

        // 检查是否在滚动条拖动状态
        if (mDraggingVerticalScroll || mDraggingHorizontalScroll) {
            handleScrollBarDrag(event);
            return true;
        }

        // 初始化速度跟踪器
        if (mVelocityTracker == null) mVelocityTracker = VelocityTracker.obtain();
        mVelocityTracker.addMovement(event);

        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                abortScroll();
                mLastX = mStartX = mEdgeEffectStartX = event.getX();
                mLastY = mStartY = mEdgeEffectStartY = event.getY();
                mLongPressTriggered = false;
                mIsClick = true;
                mIsBeingDragged = false;

                // 重置方向锁定状态
                mScrollDirectionLocked = false;
                mLockedScrollDirection = 0;
                // 重置 fling 方向记录
                mFlingDirection = 0;

                if (!isFocused()) requestFocus();

                // 检查是否在扩展后的垂直滚动条区域内
                if (mDrawVerticalScrollBar && mVerticalScrollBarVisible &&
                        mVerticalScrollThumbRect.contains(event.getX(), event.getY())) {
                    mDraggingVerticalScroll = true;
                    mVerticalScrollBarPressed = true;
                    removeCallbacks(mLongPressRunnable);
                    invalidate(); // 重绘以显示高亮
                    return true;
                }

                // 检查是否在扩展后的水平滚动条区域内
                if (mDrawHorizontalScrollBar && mHorizontalScrollBarVisible
                        && mHorizontalScrollThumbRect.contains(event.getX(), event.getY())) {
                    mDraggingHorizontalScroll = true;
                    mHorizontalScrollBarPressed = true;
                    removeCallbacks(mLongPressRunnable);
                    invalidate(); // 重绘以显示高亮
                    return true;
                }

                // 检查是否点击了光标手柄
                if (!hasSelection() && mCursorHandleRect.contains(event.getX(), event.getY()) && mCursorHandleVisible) {
                    mDraggingCursorHandle = true;
                    removeCallbacks(mLongPressRunnable);
                    removeCallbacks(mHideCursorHandleRunnable); // 阻止自动隐藏
                    // 停止光标闪烁并保持可见
                    if (mCursorAnimator != null) mCursorAnimator.cancel();
                    mCursorVisible = true;
                    invalidate();
                    return true;
                }

                // 检查是否在选中区域内
                if (hasSelection()) {
                    float x = event.getX() + getCurrentScrollX();
                    float y = event.getY() + getCurrentScrollY();
                    mInSelectionArea = isInSelectionArea(x, y);

                    // 检查是否点击了起始手柄或结束手柄
                    if (mStartHandleRect.contains(x, y)) {
                        mDraggingStartHandle = true;
                        removeCallbacks(mLongPressRunnable);
                        return true;
                    } else if (mEndHandleRect.contains(x, y)) {
                        mDraggingEndHandle = true;
                        removeCallbacks(mLongPressRunnable);
                        return true;
                    }
                } else {
                    mInSelectionArea = false;
                }

                // 在设置长按检测之前检查是否在缩放
                if (scaleListener == null || (!scaleListener.isInProgress())) {
                    // 设置长按检测
                    if (mLongPressRunnable == null) {
                        mLongPressRunnable = () -> handleLongPress(mStartX, mStartY);
                    }

                    // 如果不在选中区域内，才设置长按检测
                    if (!mInSelectionArea) {
                        postDelayed(mLongPressRunnable, mLimitedLongPressTime);
                    }
                }

                return true;

            case MotionEvent.ACTION_MOVE:
                // 如果在缩放过程中，取消长按检测
                if (scaleListener != null && scaleListener.isInProgress()) {
                    removeCallbacks(mLongPressRunnable);
                    mLongPressTriggered = false;
                    return true;
                }

                // 如果已经触发了长按选择，则处理选择扩展
                if (mLongPressTriggered) {
                    mDrawSelectionHandle = false;

                    float eventX = event.getX();
                    float eventY = event.getY();

                    // 计算移动距离
                    float dx = Math.abs(eventX - mStartX);
                    float dy = Math.abs(eventY - mStartY);

                    // 只有移动距离超过阈值，才处理选择扩展
                    if ((dx > mTouchSlop || dy > mTouchSlop) && event.getPointerCount() != 2) {
                        if (!mEdgeScrollHelper.onTouchMove(eventX, eventY, getHeight())) {
                            // 离开垂直边缘区域：停止动画
                            mEdgeScrollHelper.onTouchUpOrCancel();
                            updateStateForDrag(eventX, eventY, getCurrentScrollX(), getCurrentScrollY());
                        }
                    }
                    return true;
                }

                // 检查移动距离，如果移动过大则取消点击和长按检测
                float dx = Math.abs(event.getX() - mStartX);
                float dy = Math.abs(event.getY() - mStartY);
                if (dx > mTouchSlop || dy > mTouchSlop) {
                    mIsClick = false;
                    removeCallbacks(mLongPressRunnable);

                    // 如果在选中区域内，开始滚动而不是清除选中状态
                    if (mInSelectionArea) {
                        mIsBeingDragged = true;
                    }
                }

                // 检查是否开始拖动
                final float dxMove = event.getX() - mLastX;
                final float dyMove = event.getY() - mLastY;

                if (!mIsBeingDragged && (Math.abs(dxMove) > mTouchSlop || Math.abs(dyMove) > mTouchSlop)) {
                    mIsBeingDragged = true;
                }

                // 处理拖动
                if (mIsBeingDragged) {
                    closeFunctionMenu();
                    float lastX = mLastX; float lastY = mLastY;
                    float eventX = event.getX(); float eventY = event.getY();
                    float deltaX = eventX - lastX; float deltaY = eventY - lastY;
                    mLastX = eventX; mLastY = eventY;

                    // 新的方向锁定逻辑：允许在拖动过程中切换方向，但一次只在一个方向上滚动
                    boolean mainX = Math.abs(deltaX) > Math.abs(deltaY);
                    boolean mainY = Math.abs(deltaY) > Math.abs(deltaX);

                    if (!mScrollDirectionLocked) {
                        // 如果还没有锁定方向，根据当前移动确定方向
                        if (mainX) {
                            mLockedScrollDirection = 1; // 水平
                            mScrollDirectionLocked = true;
                        } else if (mainY) {
                            mLockedScrollDirection = 2; // 垂直
                            mScrollDirectionLocked = true;
                        }
                    } else {
                        // 如果已经锁定方向，检查是否需要切换
                        if (mLockedScrollDirection == 1 && mainY) {
                            // 从水平切换到垂直：当前垂直移动明显大于水平移动
                            mLockedScrollDirection = 2;
                        } else if (mLockedScrollDirection == 2 && mainX) {
                            // 从垂直切换到水平：当前水平移动明显大于垂直移动
                            mLockedScrollDirection = 1;
                        }
                    }

                    // 应用方向锁定
                    if (mScrollDirectionLocked) {
                        if (mLockedScrollDirection == 1) {
                            // 锁定水平滚动，忽略垂直滚动
                            deltaY = 0;
                        } else if (mLockedScrollDirection == 2) {
                            // 锁定垂直滚动，忽略水平滚动
                            deltaX = 0;
                        }
                    }

                    mOverScrollByOnDrag((int) -deltaX, (int) -deltaY, eventX, eventY);
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // 取消长按检测
                removeCallbacks(mLongPressRunnable);

                mDrawSelectionHandle = true;
                dismissMagnifier();

                // 清除滚动条按下状态
                if (mVerticalScrollBarPressed) {
                    mVerticalScrollBarPressed = false;
                }
                if (mHorizontalScrollBarPressed) {
                    mHorizontalScrollBarPressed = false;
                }

                if (mLongPressTriggered) {
                    mLongPressTriggered = false;
                    showFunctionMenu();
                    adjustSelectionPosition();
                    return true;
                }

                if (!mInSelectionArea) {
                    // 如果不是在选中区域内且是点击，则移动光标并呼出键盘
                    if (mIsClick) {
                        boolean hasSelectionBefore = hasSelection();
                        clearSelection();
                        openKeyboard();

                        int x2 = (int) (event.getX() + getCurrentScrollX() - getTextBeginOffset());
                        int y2 = (int) (event.getY() + getCurrentScrollY());
                        int line = getLineForVertical(y2);
                        if (line >= 0 && line < getLineCount()) {
                            long current = System.currentTimeMillis();
                            int index = getOffsetForHorizontal(line, x2);
                            int lastIndex = mCursor.currentPosition();
                            int lastLine = mCursor.currentLine();
                            mCursor.updatePosition(index, line);  // 强制设置行索引，在自动换行时控制光标所在行
                            makeCursorVisible(); // 确保光标可见
                            showCursorHandle();
                            // 延迟一段时间后重新开始闪烁
                            startCursorBlinkDelay();
                            boolean quickDoubleClick = current - mLastClickTime < (CURSOR_VISIBLE_MS / 2) && !hasSelectionBefore
                                    && mLastClickArea.contains(x2, y2);
                            boolean show = false;
                            if (quickDoubleClick) {
                                handleExtendSelection(lastLine, lastIndex);
                                show = true;
                                mShowFunctionMenu = true;
                            } else if (index == lastIndex && line == lastLine && !hasSelectionBefore) {
                                show = mShowFunctionMenu;
                                mShowFunctionMenu = !show;
                            } else {
                                mShowFunctionMenu = true;
                                closeFunctionMenu();
                            }
                            if (show) {
                                if (mScroller.isFinished()) {
                                    showFunctionMenu();
                                } else {
                                    postDelayed(this::showFunctionMenu, defaultScrollDuration);
                                }
                            }
                            float radius = mDoubleClickAreaRadius;
                            mLastClickArea.set(x2 - radius, y2 - radius, x2 + radius, y2 + radius);
                            mLastClickTime = current;
                        }
                    } else {
                        showCursorHandle();
                    }
                } else if (mIsClick) {
                    // 如果在选中区域内且是点击，则显示菜单，并呼出键盘
                    openKeyboard();
//                    makeCursorVisible();
                    postDelayed(this::showFunctionMenu, 100);
                    return true;
                }

                // 处理惯性滚动
                if (mIsBeingDragged) {
                    mVelocityTracker.computeCurrentVelocity(1000, mMaximumVelocity);
                    final float xVelocity = -mVelocityTracker.getXVelocity();
                    final float yVelocity = -mVelocityTracker.getYVelocity();

                    fling(xVelocity, yVelocity);

                    mIsBeingDragged = false;
                    // 重置方向锁定状态
                    mScrollDirectionLocked = false;
                    mLockedScrollDirection = 0;
                    if (mVelocityTracker != null) {
                        mVelocityTracker.recycle();
                        mVelocityTracker = null;
                    }
                }

                // 释放 EdgeEffect
                releaseAllEdgeEffect();

                // 重置状态
                mInSelectionArea = false;
                break;
        }

        return super.onTouchEvent(event);
    }

    /** ==================== 缩放 ==================== */
    private long mLastScaleEndTime = 0;
    private static final long SCALE_END_DEBOUNCE_DELAY = 200; // 200毫秒防抖时间
    private boolean mIsScaleEndDebouncing = false;
    private final ScaleListener scaleListener;
    private class ScaleListener implements ScaleGestureDetector.OnScaleGestureListener {
        private final ScaleGestureDetector gestureDetector;
        private float mLastScaleFactor = 1.0f;
        private static final float minScale = 0.6f;
        private static final float maxScale = 2.0f;
        private float focusX, focusY; // 缩放焦点在视图中的坐标
        private static final float SCALE_THRESHOLD = 0.001f; // 缩放阈值
        private int[] mFocusLineOnAutoLineBreak; // 记录自动换行时缩放焦点中心行索引，行起始字符索引

        public ScaleListener(Context context) {
            gestureDetector = new ScaleGestureDetector(context, this);
        }

        @Override
        public boolean onScaleBegin(ScaleGestureDetector detector) {
            // 记录缩放焦点
            focusX = detector.getFocusX();
            focusY = detector.getFocusY();

            if (isAutoLineBreak()) {
                int line = getLineForVertical(focusY + getCurrentScrollY());
                mFocusLineOnAutoLineBreak = new int[]{line, getIndexLineInfo(line).start};
            } else {
                mFocusLineOnAutoLineBreak = new int[2];
            }

            return true;
        }

        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            // 获取缩放因子
            float scale = detector.getScaleFactor();
            float newScaleFactor = mLastScaleFactor * scale;

            // 只有当缩放变化超过阈值时才重建布局
            if (Math.abs(newScaleFactor - mLastScaleFactor) > SCALE_THRESHOLD) {
                // 应用缩放因子
                mLastScaleFactor = newScaleFactor;

                // 限制缩放范围
                mLastScaleFactor = Math.max(minScale, Math.min(mLastScaleFactor, maxScale));

                // 应用缩放变换到文本大小
                float newTextSize = mTextSize * mLastScaleFactor;
                mTextPaint.setTextSize(newTextSize);
                mLineNumberPaint.setTextSize(mLineNumberTextSize * mLastScaleFactor);

                // 保存重建前的布局信息
                int oldLayoutHeight = (int) getTotalTextHeight();
                int oldLayoutWidth = (int) mMaxLineWidth;

                // 重建布局
                rebuildLayoutOnScale();

                int viewHeight = getHeight();

                // 调整滚动位置以保持内容相对稳定
                if (oldLayoutHeight > 0 && oldLayoutWidth > 0) {
                    if (isAutoLineBreak()) {
                        makeFocusLineCenterOnAutoLineBreak(true);
                    } else {
                        // 将焦点坐标转换为相对于布局的坐标
                        float layoutFocusX = focusX + getCurrentScrollX();
                        float layoutFocusY = focusY + getCurrentScrollY();

                        // 计算焦点在布局中的相对位置（0-1）
                        float relativeX = layoutFocusX / oldLayoutWidth;
                        float relativeY = layoutFocusY / oldLayoutHeight;

                        int newLayoutHeight = (int) getTotalTextHeight();
                        int newLayoutWidth = (int) mMaxLineWidth;

                        // 计算缩放后焦点应该在的新位置
                        float newFocusX = relativeX * newLayoutWidth;
                        float newFocusY = relativeY * newLayoutHeight;

                        // 计算新的滚动位置，使焦点位置保持不变
                        int targetScrollX = (int) (newFocusX - focusX);
                        int targetScrollY = (int) (newFocusY - focusY);

                        int maxScrollX = Math.max(0, newLayoutWidth - getViewWidthOnAutoLineBreak());
                        int maxScrollY = Math.max(0, newLayoutHeight - (viewHeight - mHandleSize * 3));

                        mScrollTo(Math.max(0, Math.min(targetScrollX, maxScrollX)), Math.max(0, Math.min(targetScrollY, maxScrollY)));
                    }
                }

                int scrollY = getCurrentScrollY();
                recalculateLineWidthForScale(getLineForVertical(scrollY), getLineForVertical(scrollY + viewHeight));

                // 立即重绘
                invalidate();
            }

            return true;
        }

        @Override
        public void onScaleEnd(@NonNull ScaleGestureDetector detector) {
            // 设置防抖标志
            mIsScaleEndDebouncing = true;
            mLastScaleEndTime = System.currentTimeMillis();

            // 重建完整布局
            if (isAutoLineBreak()) {
                rebuildLayout();
                makeFocusLineCenterOnAutoLineBreak(false);
                updateSearchResultLines();
            } else {
                recalculateLineWidthForScale(0, Math.max(0, getLineCount() - 1));
            }
            mCursor.updatePosition();

            // 延迟清除防抖标志（双重保障）
            postDelayed(() -> mIsScaleEndDebouncing = false, SCALE_END_DEBOUNCE_DELAY);
        }

        private void makeFocusLineCenterOnAutoLineBreak(boolean isLineIndex) {
            int lineIndex = isLineIndex ? mFocusLineOnAutoLineBreak[0] : getLineForOffset(mFocusLineOnAutoLineBreak[0], mFocusLineOnAutoLineBreak[1]);
            mScrollTo(getCurrentScrollX(), (int) Math.max(0, getIndexLineInfo(lineIndex).bottom - focusY));
        }

        public void resetScaleFactor() {
            mLastScaleFactor = 1.0f;
        }

        public float getLastScaleFactor() { return mLastScaleFactor; }

        public boolean onTouchEvent(MotionEvent event) {
            return gestureDetector.onTouchEvent(event);
        }

        public boolean isInProgress() {
            return gestureDetector.isInProgress();
        }
    }

    private void rebuildLayoutOnScale() {
        List<LineInfo> mLines = getLinesData();
        if (mLines.isEmpty()) return;
        float height = getLineHeight();

        for (int lineIndex = 0; lineIndex < mLines.size(); lineIndex++) {
            LineInfo lineInfo = mLines.get(lineIndex);

            float top = lineIndex * height;

            lineInfo.top = top;
            lineInfo.bottom = top + height;
        }

        recalculateLayoutWidth();
        updateLineNumberAreaWidth();
        updateScrollBarVisibility();
    }

    private void recalculateLineWidthForScale(int startLineIndex, int endLineIndex) {
        if (mTextLines.length() == 0) return;

        List<LineInfo> mLines = getLinesData();
        int max = mLines.size();

        for (int lineIndex = startLineIndex; lineIndex <= endLineIndex && endLineIndex < max; lineIndex++) {
            LineInfo lineInfo = mLines.get(lineIndex);
            lineInfo.width = mTextPaint.measureTextVerbatim(getLineText(lineInfo));
        }
    }

    /** ==================== 生命周期 ==================== */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateScrollBarVisibility();
        closeFunctionMenu(); // 防止功能菜单位置遮挡键盘
        boolean narrow = h < oldh || w < oldw;
        if (!hasSelection() && narrow) {
            makeCursorVisible();
        } else if (!narrow && getCurrentScrollY() > getMaxScrollY()) {
            mScrollTo(getCurrentScrollX(), getMaxScrollY(), true);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mCursorAnimator != null) {
            mCursorAnimator.cancel();
            mCursorAnimator = null;
        }

        if (mScroller != null && !mScroller.isFinished()) {
            mScroller.abortAnimation();
        }

        if (mVelocityTracker != null) {
            mVelocityTracker.recycle();
            mVelocityTracker = null;
        }

        // 回收位图资源
        if (mCursorHandleBitmap != null && !mCursorHandleBitmap.isRecycled()) {
            mCursorHandleBitmap.recycle();
            mCursorHandleBitmap = null;
        }

        // 回收位图资源
        if (mStartHandleBitmap != null && !mStartHandleBitmap.isRecycled()) {
            mStartHandleBitmap.recycle();
            mStartHandleBitmap = null;
        }

        if (mEndHandleBitmap != null && !mEndHandleBitmap.isRecycled()) {
            mEndHandleBitmap.recycle();
            mEndHandleBitmap = null;
        }

        // 移除滚动条隐藏任务
        removeCallbacks(mHideScrollBarsRunnable);
        removeCallbacks(mHideVerticalBarRunnable);
        removeCallbacks(mHideHorizontalBarRunnable);

        // 取消滚动条动画
        if (mVerticalScrollBarAnimator != null) {
            mVerticalScrollBarAnimator.cancel();
        }
        if (mHorizontalScrollBarAnimator != null) {
            mHorizontalScrollBarAnimator.cancel();
        }
        if (mScrollAnimator != null) {
            mScrollAnimator.cancel();
            mScrollAnimator = null;
        }
    }

    /** ==================== 工具 ==================== */
    private int dp2px(float dp) {
        return (int) (getResources().getDisplayMetrics().density * dp + 0.5f);
    }

    private int sp2px(float sp) {
        return (int) (getResources().getDisplayMetrics().scaledDensity * sp + 0.5f);
    }

    /** ==================== 对外 API ==================== */
    public void restoreInstanceState(CustomEditView editor) {
        if (editor == null) return;
        mSelectionStart = editor.mSelectionStart;
        mSelectionEnd = editor.mSelectionEnd;
        mBracketStartIndex = editor.mBracketStartIndex;
        mBracketEndIndex = editor.mBracketEndIndex;
        mDraggingStartHandle = editor.mDraggingStartHandle;
        mDraggingEndHandle = editor.mDraggingEndHandle;
        mScrollTo(editor.getCurrentScrollX(), editor.getCurrentScrollY());
        mUndoStack.addAll(editor.mUndoStack);
        mRedoStack.addAll(editor.mRedoStack);

        mAutoLineBreak = editor.mAutoLineBreak;
        CharSequence text = editor.mTextLines.getFullText();
        mTextLines.replace(0, text.length(), text.toString());

        scaleListener.mLastScaleFactor = editor.scaleListener.mLastScaleFactor;

        mTextPaint.setTextSize(editor.mTextPaint.getTextSize());
        mLineNumberPaint.setTextSize(editor.mTextPaint.getTextSize());

        rebuildLayout();
        mCursor.set(editor.mCursor);
        updateSyntaxHighlight();
        invalidate();
    }

    public boolean isTextChanged(String comparedStr) {
        return mTextLines.isTextChanged(comparedStr);
    }

    public String getText() {
        return mTextLines.getFullText();
    }

    public void setText(String str) {
        setText(str, this.mLanguage);
    }

    public void setText(String str, String language) {
        mSelectionStart = -1; mSelectionEnd = -1;
        mBracketStartIndex = -1; mBracketEndIndex = -1;
        mDraggingStartHandle = false; mDraggingEndHandle = false;
        mCursor.reset();
        abortScroll();
        mScrollTo(0, 0);

        mTextLines.replace(0, mTextLines.length(), str == null ? "" : str);
        mTextPaint.setTextSize(mTextSize);
        mLineNumberPaint.setTextSize(mTextSize);
        scaleListener.resetScaleFactor();
        mSearchUtil.clearSearch();

        // 清空撤销/重做栈
        clearHistory();
        rebuildLayout();
        mCursor.updatePosition();
        this.mLanguage = language;
        mSyntaxHighlighter.clearCache();
        mCodeCompletion.clearCache();
        mSearchUtil.clearSearch();
        updateSyntaxHighlight();
        invalidate();
        notifyTextChangeInterface();
    }

    public void setFormattedText(String text) {
        if (text == null) return;
        int start = 0; int end = Math.max(0, mTextLines.length());
        mSelectionStart = start; mSelectionEnd = end;
        replaceTextInternal(start, end, text, text.length(), false);
    }

    /**
     * 插入文本，光标默认移动到文本末尾
     * @param text 要插入的文本
     */
    public void insertText(String text) {
        insertTextInternal(text);
    }

    /**
     * 插入文本并设置光标偏移量
     * @param text 要插入的文本
     * @param cursorOffset 光标相对于插入位置的偏移量
     */
    public void insertText(String text, int cursorOffset) {
        insertTextInternal(text, cursorOffset);
    }

    /** 删除文本内容 */
    public void deleteText(int start, int end) {
        if (start > end) return;
        String insertedText = "";
        replaceTextInternal(start, end, insertedText, start + insertedText.length(), true);
    }

    /** 替换文本内容 */
    public void replaceText(int start, int end, String insertedText) {
        if (insertedText == null) return;
        replaceTextInternal(start, end, insertedText, start + insertedText.length(), true);
    }

    /**
     * 设置是否启用自动换行
     * @param autoLineBreak true启用自动换行，false禁用自动换行
     */
    public void setAutoLineBreak(boolean autoLineBreak) {
        if (isAutoLineBreak() != autoLineBreak) {
            mAutoLineBreak = autoLineBreak;
            rebuildLayout();
            mCursor.updatePosition();
            makeIndexVisible(mCursor.currentPosition());
            updateSearchResultLines();
            invalidate();
        }
    }

    /**
     * 获取是否启用自动换行
     * @return true启用自动换行，false禁用自动换行
     */
    public boolean isAutoLineBreak() {
        return mAutoLineBreak;
    }

    /**
     * 获取行号区域是否绘制
     */
    public boolean isLineNumberAreaEnabled() {
        return mDrawLineNumberArea;
    }

    /**
     * 设置行号区域是否绘制
     */
    public void setLineNumberAreaEnabled(boolean enabled) {
        this.mDrawLineNumberArea = enabled;
        invalidate();
    }

    /** 获取制表符宽度 */
    public int getTabWidth() {
        return CustomPaint.tabWidth;
    }

    /** 设置制表符宽度 */
    public void setTabWidth(int width) {
        if (CustomPaint.tabWidth != width) {
            CustomPaint.tabWidth = width;
            // TODO: onDraw、isInSelectionArea
            invalidate();
        }
    }

    /**
     * 获取垂直滚动条是否可用
     */
    @Override
    public boolean isVerticalScrollBarEnabled() {
        return mVerticalScrollBarEnabled;
    }

    /**
     * 设置垂直滚动条是否可用
     */
    @Override
    public void setVerticalScrollBarEnabled(boolean enabled) {
        this.mVerticalScrollBarEnabled = enabled;
        updateScrollBarVisibility();
        invalidate();
    }

    /**
     * 获取水平滚动条是否可用
     */
    @Override
    public boolean isHorizontalScrollBarEnabled() {
        return mHorizontalScrollBarEnabled;
    }

    /**
     * 设置水平滚动条是否可用
     */
    @Override
    public void setHorizontalScrollBarEnabled(boolean enabled) {
        this.mHorizontalScrollBarEnabled = enabled;
        updateScrollBarVisibility();
        invalidate();
    }

    /**
     * 获取是否可编辑
     */
    public boolean isEditable() {
        return mEditable;
    }

    /**
     * 设置是否可编辑
     */
    public void setEditable(boolean editable) {
        this.mEditable = editable;
        if (!editable) {
            closeKeyboard();
            invalidate();
            notifyTextChangeInterface();
        }
    }

    /**
     * 设置当前语言
     */
    public void setLanguage(String language) {
        if (language != null && !language.equals(mLanguage)) {
            mLanguage = language;
            updateSyntaxHighlight(); // 更新高亮
            mCodeCompletion.clearCache();
        }
    }

    /**
     * 获取当前语言
     */
    public String getLanguage() {
        return mLanguage;
    }

    /**
     * 获取语法高亮
     */
    public boolean getSyntaxHighlightEnable() {
        return mSyntaxHighlightEnable;
    }

    /**
     * 设置语法高亮
     */
    public void setSyntaxHighlightEnable(boolean enable) {
        this.mSyntaxHighlightEnable = enable;
    }

    /**
     * 获取当前行高亮
     */
    public boolean isHighlightCurrentLine() {
        return mHighlightCurrentLine;
    }

    /**
     * 设置当前行高亮
     */
    public void setHighlightCurrentLine(boolean highlightCurrentLine) {
        this.mHighlightCurrentLine = highlightCurrentLine;
    }

    /**
     * 获取自动缩进
     */
    public boolean isAutoIndent() {
        return mAutoIndent;
    }

    /**
     * 设置自动缩进
     */
    public void setAutoIndent(boolean mAutoIndent) {
        this.mAutoIndent = mAutoIndent;
    }

    /**
     * 获取代码补全
     */
    public boolean isEnableCodeCompletion() {
        return mEnableCodeCompletion;
    }

    /**
     * 设置代码补全
     */
    public void setEnableCodeCompletion(boolean enabled) {
        this.mEnableCodeCompletion = enabled;
        if (!enabled) {
            mCodeCompletion.clearCache();
        }
    }

}