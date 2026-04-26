package com.app.terminalemulator;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.OverScroller;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

import com.app.codeeditor.R;

import java.nio.charset.StandardCharsets;

public class TerminalView extends View {
    private TerminalEmulator mEmulator;
    private TerminalSession mSession;
    private TextPaint mTextPaint;
    private Paint mCursorPaint;
    private Paint mBackgroundPaint;

    private int mCharWidth = 0;
    private int mCharHeight = 0;

    // 滚动相关
    private OverScroller mScroller;
    private VelocityTracker mVelocityTracker;
    private int mTouchSlop;
    private int mScrollY = 0; // 仅垂直滚动
    private int mMaxScrollY = 0;
    private boolean mIsScrolling = false;
    private float mLastTouchY = 0;
    private float mStartX, mStartY;

    // 可见区域信息
    private int mVisibleRows = 0; // 可见行数
    private int mVisibleCols = 0; // 可见列数

    // 长按相关变量
    private boolean mIsLongPress = false;
    private Runnable mLongPressRunnable;
    private static final int LONG_PRESS_DELAY = 400; // 长按延迟400ms

    // 选择相关变量
    private int mSelectionStartRow = -1;
    private int mSelectionStartCol = -1;
    private int mSelectionEndRow = -1;
    private int mSelectionEndCol = -1;
    private Paint mSelectionPaint;
    private Bitmap mStartHandleBitmap; // 向左下角倾斜的手柄图标
    private Bitmap mEndHandleBitmap;   // 向右下角倾斜的手柄图标
    private final int mHandleSize = dpToPx(26); // 手柄图标大小

    private static final int HANDLE_NONE = 0;
    private static final int HANDLE_START = 1;
    private static final int HANDLE_END = 2;
    private int mDraggingHandle = HANDLE_NONE; // 当前拖拽的手柄类型
    private final Rect startRect = new Rect();
    private final Rect endRect = new Rect();

    // 长按菜单相关
    private PopupWindow mSelectionMenu;

    // 颜色表 (16色)
    private final int[] mColorTable = new int[] {
            Color.rgb(0, 0, 0),       // 0: Black
            Color.rgb(170, 0, 0),     // 1: Red
            Color.rgb(0, 170, 0),     // 2: Green
            Color.rgb(170, 85, 0),    // 3: Yellow
            Color.rgb(0, 0, 170),     // 4: Blue
            Color.rgb(170, 0, 170),   // 5: Magenta
            Color.rgb(0, 170, 170),   // 6: Cyan
            Color.rgb(170, 170, 170), // 7: White (light gray)
            Color.rgb(85, 85, 85),    // 8: Bright Black (dark gray)
            Color.rgb(255, 85, 85),   // 9: Bright Red
            Color.rgb(85, 255, 85),   // 10: Bright Green
            Color.rgb(255, 255, 85),  // 11: Bright Yellow
            Color.rgb(85, 85, 255),   // 12: Bright Blue
            Color.rgb(255, 85, 255),  // 13: Bright Magenta
            Color.rgb(85, 255, 255),  // 14: Bright Cyan
            Color.rgb(255, 255, 255)  // 15: Bright White
    };

    public TerminalView(Context context) {
        super(context);
        init();
    }

    public TerminalView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TerminalView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        // 设置焦点相关属性
        setFocusableInTouchMode(true);

        // 初始化终端模拟器
        int rows = 100; int cols = 120;
        mEmulator = new TerminalEmulator(rows, cols); // 增加行数以支持垂直滚动
        mSession = new TerminalSession();

        // 启动Shell会话
        mSession.startSession("/system/bin/sh", rows, cols, new TerminalSession.OutputCallback() {
            @Override
            public void onOutput(byte[] data, int length) {
                // 在UI线程更新显示
                post(() -> {
                    mEmulator.processInput(data, length);
                    calculateMaxScroll();
                    scrollToCursorLine();
                    invalidate();
                });
            }

            @Override
            public void onSessionClosed() {
                post(() -> {
                    String end = "\n[Process completed]";
                    mEmulator.processInput(end.getBytes(StandardCharsets.UTF_8), end.length());
                    calculateMaxScroll();
                    scrollToCursorLine();
                    invalidate();
                });
            }
        });

        // 初始化滚动器
        mScroller = new OverScroller(getContext());
        ViewConfiguration configuration = ViewConfiguration.get(getContext());
        mTouchSlop = configuration.getScaledTouchSlop();

        // 初始化文本画笔
        mTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        mTextPaint.setTypeface(Typeface.MONOSPACE);
        mTextPaint.setTextSize(sp2px(12)); // 初始字体大小

        // 初始化光标画笔
        mCursorPaint = new Paint();
        mCursorPaint.setColor(Color.WHITE);

        // 初始化背景画笔
        mBackgroundPaint = new Paint();
        mBackgroundPaint.setColor(Color.BLACK);

        // 计算字符宽度和高度
        calculateCharDimensions();

        // 初始化选择绘制
        mSelectionPaint = new Paint();
        mSelectionPaint.setColor(Color.argb(128, 100, 150, 255)); // 半透明蓝色
        mSelectionPaint.setStyle(Paint.Style.FILL);

        loadHandleBitmap();
    }

    /** 加载手柄图标 */
    private void loadHandleBitmap() {
        Context context = getContext();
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

    private void calculateCharDimensions() {
        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        mCharHeight = (int) Math.ceil(fm.descent - fm.ascent);
        mCharWidth = (int) mTextPaint.measureText("M");
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    public void setTextSize(float size) {
        mTextPaint.setTextSize(size);
        calculateCharDimensions();
        requestLayout();
        // 重新计算最大滚动范围
        calculateMaxScroll();
    }

    public void calculateMaxScroll() {
        if (mEmulator != null) {
            TerminalBuffer buffer = mEmulator.getBuffer();
            if (buffer != null) {
                // 使用实际内容行数计算最大滚动范围
                int contentRows = buffer.getContentRows();

                if (mEmulator.getCursorCol() == 0) contentRows++;

                // 如果内容行数小于可见行数，不需要滚动
                if (contentRows <= mVisibleRows) {
                    mMaxScrollY = 0;
                } else {
                    // 计算内容总高度和最大滚动范围
                    int contentHeight = contentRows * mCharHeight;
                    mMaxScrollY = Math.max(0, contentHeight - getHeight());
                }

                // 确保当前滚动位置在有效范围内
                mScrollY = Math.max(0, Math.min(mScrollY, mMaxScrollY));
            }
        }
    }

    /**
     * 获取触摸点命中的手柄类型
     * @param x 触摸X坐标（屏幕坐标）
     * @param y 触摸Y坐标（绝对坐标，已加滚动偏移）
     */
    private int getHandleAtPoint(float x, float y) {
        if (!hasSelection()) return HANDLE_NONE;

        if (startRect.contains((int)x, (int)y)) return HANDLE_START;
        if (endRect.contains((int)x, (int)y)) return HANDLE_END;
        return HANDLE_NONE;
    }

    /**
     * 根据手柄拖拽更新选择范围
     * @param x 当前触摸X（屏幕坐标）
     * @param y 当前触摸Y（绝对坐标）
     */
    private void updateSelectionFromHandle(float x, float y) {
        int[] rowCol = getRowColFromTouch(x, y);
        if (rowCol == null) return;

        int newRow = rowCol[0];
        int newCol = rowCol[1];

        if (mDraggingHandle == HANDLE_START) {
            // 更新起点，不能超过终点
            if (newRow > mSelectionEndRow || (newRow == mSelectionEndRow && newCol > mSelectionEndCol)) {
                newRow = mSelectionEndRow;
                newCol = mSelectionEndCol;
            }
            mSelectionStartRow = newRow;
            mSelectionStartCol = newCol;
        } else if (mDraggingHandle == HANDLE_END) {
            // 更新终点，不能小于起点
            if (newRow < mSelectionStartRow || (newRow == mSelectionStartRow && newCol < mSelectionStartCol)) {
                newRow = mSelectionStartRow;
                newCol = mSelectionStartCol;
            }
            mSelectionEndRow = newRow;
            mSelectionEndCol = newCol;
        }

        // 调整宽字符完整性并重绘
        adjustSelectionForWideChars();
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getAction();
        float x = event.getX();
        float y = event.getY();

        // 添加VelocityTracker来计算速度
        if (mVelocityTracker == null) mVelocityTracker = VelocityTracker.obtain();
        mVelocityTracker.addMovement(event);

        switch (action & MotionEvent.ACTION_MASK) {
            case MotionEvent.ACTION_DOWN:
                // 停止当前滚动
                if (!mScroller.isFinished()) mScroller.forceFinished(true);

                // 记录触摸位置用于滚动检测
                mLastTouchY = y;
                mIsScrolling = false;
                mIsLongPress = false;
                mStartX = x;
                mStartY = y;

                // 先检测是否点中手柄（使用绝对坐标）
                int handle = getHandleAtPoint(x, y + mScrollY);
                if (handle != HANDLE_NONE) {
                    mDraggingHandle = handle;
                    return true;
                }

                // 移除之前的长按检测
                if (mLongPressRunnable != null) {
                    removeCallbacks(mLongPressRunnable);
                    mLongPressRunnable = null;
                }

                // 先检查是否有选中内容，且触摸点是否在选择区域内
                if (!isTouchInSelection(x, y + mScrollY)) {
                    // 创建新的长按Runnable，捕获当前的坐标
                    final float currentX = x;
                    final float currentY = y + mScrollY; // 转换为绝对坐标

                    mLongPressRunnable = () -> startTextSelection(currentX, currentY);

                    // 启动长按检测
                    postDelayed(mLongPressRunnable, LONG_PRESS_DELAY);
                }

                return true;

            case MotionEvent.ACTION_MOVE:
                if (mDraggingHandle != HANDLE_NONE) {
                    updateSelectionFromHandle(mDraggingHandle == HANDLE_END ? x - mHandleSize : x + mHandleSize, y + mScrollY - mHandleSize);
                    return true;
                }
                if (!mIsLongPress)  {
                    // 检测是否滚动
                    float dy = mLastTouchY - y;
                    if (Math.abs(dy) > mTouchSlop) {
                        // 清除长按检测
                        if (mLongPressRunnable != null) {
                            removeCallbacks(mLongPressRunnable);
                            mLongPressRunnable = null;
                        }
                        mIsScrolling = true;
                        scrollBy(0, (int) dy);
                        mLastTouchY = y;
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // 移除长按检测
                removeCallbacks(mLongPressRunnable);

                // 处理点击事件
                if (hasSelection() && !mIsScrolling) {
                    if (mIsLongPress) {
                        showFunctionMenu((int) mStartX, (int) mStartY - mCharHeight * 2);
                    } else if (mDraggingHandle != HANDLE_NONE) {
                        showFunctionMenu((int) x, (int) y - mHandleSize - mCharHeight * 2);
                    } else {
                        // 触摸点在选择区域外，点击其他地方则清除选择
                        clearSelection();
                    }
                } else if (!mIsScrolling) {
                    // 没有选择，正常处理点击
                    requestFocus();
                    showSoftInput();
                }

                // 如果是滚动，添加惯性效果
                if (mIsScrolling) {
                    mVelocityTracker.computeCurrentVelocity(1000);
                    float velocityY = mVelocityTracker.getYVelocity();
                    fling((int) -velocityY);
                }

                // 重置状态
                mIsScrolling = false;
                mIsLongPress = false;
                mDraggingHandle = HANDLE_NONE;

                // 释放VelocityTracker
                if (mVelocityTracker != null) {
                    mVelocityTracker.recycle();
                    mVelocityTracker = null;
                }

                return true;
        }

        return super.onTouchEvent(event);
    }

    // 辅助方法：检查某个格子是否为宽字符的右半格（占位格）
    private boolean isPlaceholderCell(int row, int col) {
        if (mEmulator == null) return false;
        TerminalBuffer.Cell cell = mEmulator.getBuffer().getCell(row, col);
        return cell != null && cell.placeholder;
    }

    // 辅助方法：检查某个格子是否为宽字符的左半格（非空格且非占位）
    private boolean isWideCharLeftCell(int row, int col) {
        if (mEmulator == null) return false;
        TerminalBuffer.Cell cell = mEmulator.getBuffer().getCell(row, col);
        return cell != null && cell.character != ' ' && !cell.placeholder;
    }

    // 将可能落在占位格上的列坐标调整为宽字符左格
    private int adjustColToLeftCell(int row, int col) {
        if (col <= 0) return col;
        // 若当前格是占位格，则左移一格
        if (isPlaceholderCell(row, col)) {
            return col - 1;
        }
        return col;
    }

    // 从触摸位置获取行列坐标（自动将占位格映射到左格）
    private int[] getRowColFromTouch(float x, float y) {
        if (mEmulator == null) return null;

        int row = (int) (y / mCharHeight);
        if (row < 0 || row >= mEmulator.getBuffer().getRows()) {
            return null;
        }

        int col = (int) (x / mCharWidth);
        col = Math.min(col, mEmulator.getBuffer().getCols() - 1);
        col = Math.max(0, col);

        // 关键：若点击在占位格上，自动映射到左边的字符格
        col = adjustColToLeftCell(row, col);

        return new int[]{row, col};
    }

    // 开始选择（长按）
    private void startTextSelection(float x, float y) {
        if (mEmulator == null) return;

        mIsLongPress = true;

        int[] rowCol = getRowColFromTouch(x, y);
        if (rowCol != null) {
            mSelectionStartRow = rowCol[0];
            mSelectionStartCol = rowCol[1];
            mSelectionEndRow = mSelectionStartRow;
            mSelectionEndCol = mSelectionStartCol;

            // ★ 自动扩展：若起点是宽字符左格，则将终点扩展到右格（占位格）
            if (isWideCharLeftCell(mSelectionStartRow, mSelectionStartCol)) {
                int nextCol = mSelectionStartCol + 1;
                if (nextCol < mEmulator.getBuffer().getCols() &&
                        isPlaceholderCell(mSelectionStartRow, nextCol)) {
                    mSelectionEndCol = nextCol;
                }
            }

            // 保存起始位置作为拖动时的固定点（已调整后的列）

            invalidate();
        }
    }

    // 调整选择区域，确保宽字符完整选中（核心新增）
    private void adjustSelectionForWideChars() {
        int cols = mEmulator.getBuffer().getCols();

        // ① 保证起点和终点列都不是占位格（映射到左半格）
        mSelectionStartCol = adjustColToLeftCell(mSelectionStartRow, mSelectionStartCol);
        mSelectionEndCol   = adjustColToLeftCell(mSelectionEndRow,   mSelectionEndCol);

        if (mSelectionStartRow == mSelectionEndRow) {
            // ----- 同行选择：双向检查 -----
            // 终点可能是宽字符左半格 → 扩展到右半格
            mSelectionEndCol = expandToRightCellIfNeeded(mSelectionEndRow, mSelectionEndCol);

            // 起点是宽字符左半格，但终点仍未包含其右半格（用户只拖了左半格）→ 强制扩展终点
            if (isWideCharLeftCell(mSelectionStartRow, mSelectionStartCol)) {
                int requiredCol = mSelectionStartCol + 1;
                if (requiredCol < cols && isPlaceholderCell(mSelectionStartRow, requiredCol)
                        && mSelectionEndCol < requiredCol) {
                    mSelectionEndCol = requiredCol;
                }
            }
        } else {
            // ----- 跨行选择：重点修复结束行 -----
            // 结束行可能只拖到宽字符左半格，将其扩展到右半格
            mSelectionEndCol = expandToRightCellIfNeeded(mSelectionEndRow, mSelectionEndCol);
            // 开始行无需处理，因为开始行选择范围是从 startCol 到行末，右半格自动包含
        }
    }

    /**
     * 若指定单元格是宽字符左半格，且其右半格（占位格）存在，
     * 则返回右半格的列索引，否则返回原列。
     */
    private int expandToRightCellIfNeeded(int row, int col) {
        if (isWideCharLeftCell(row, col)) {
            int nextCol = col + 1;
            if (nextCol < mEmulator.getBuffer().getCols() && isPlaceholderCell(row, nextCol)) {
                return nextCol;
            }
        }
        return col;
    }

    /**
     * 检查是否有选中内容
     */
    private boolean hasSelection() {
        return mSelectionStartRow >= 0 && mSelectionStartCol >= 0 &&
                mSelectionEndRow >= 0 && mSelectionEndCol >= 0;
    }

    /**
     * 检查触摸点是否在选择区域内
     */
    private boolean isTouchInSelection(float x, float y) {
        if (!hasSelection()) return false;

        int[] rowCol = getRowColFromTouch(x, y);
        if (rowCol == null) return false;

        int row = rowCol[0];
        int col = rowCol[1];

        // 检查是否在选择区域内
        if (row > mSelectionStartRow && row < mSelectionEndRow) {
            return true;
        } else if (row == mSelectionStartRow && row == mSelectionEndRow) {
            return col >= mSelectionStartCol && col <= mSelectionEndCol;
        } else if (row == mSelectionStartRow) {
            return col >= mSelectionStartCol;
        } else if (row == mSelectionEndRow) {
            return col <= mSelectionEndCol;
        }

        return false;
    }

    /**
     * 清除选择
     */
    private void clearSelection() {
        mSelectionStartRow = -1;
        mSelectionStartCol = -1;
        mSelectionEndRow = -1;
        mSelectionEndCol = -1;

        // 重置拖动状态

        // 隐藏选择菜单
        if (mSelectionMenu != null && mSelectionMenu.isShowing()) {
            mSelectionMenu.dismiss();
        }

        // 重绘以清除选择区域
        invalidate();
    }

    /**
     * 获取选中的文本
     */
    private String getSelectedText() {
        if (!hasSelection() || mEmulator == null) return "";

        StringBuilder selectedText = new StringBuilder();

        if (mSelectionStartRow == mSelectionEndRow) {
            // 同一行选择
            String lineText = mEmulator.getBuffer().getRowText(mSelectionStartRow);
            if (lineText != null) {
                int start = Math.min(mSelectionStartCol, lineText.length() - 1);
                int end = Math.min(mSelectionEndCol + 1, lineText.length());
                if (start < end) {
                    selectedText.append(lineText.substring(start, end).trim());
                }
            }
        } else {
            // 多行选择
            for (int row = mSelectionStartRow; row <= mSelectionEndRow; row++) {
                String lineText = mEmulator.getBuffer().getRowText(row);
                if (lineText != null) {
                    if (row == mSelectionStartRow) {
                        // 第一行：从选择开始列到行尾
                        int start = Math.min(mSelectionStartCol, lineText.length() - 1);
                        selectedText.append(lineText.substring(start).trim());
                    } else if (row == mSelectionEndRow) {
                        // 最后一行：从行开始到选择结束列
                        int end = Math.min(mSelectionEndCol + 1, lineText.length());
                        selectedText.append("\n").append(lineText.substring(0, end).trim());
                    } else {
                        // 中间行：整行
                        selectedText.append("\n").append(lineText.trim());
                    }
                }
            }
        }

        return selectedText.toString();
    }

    /**
     * 复制选中的文本到剪贴板
     */
    private void copySelectedText() {
        String selectedText = getSelectedText();
        if (!selectedText.isEmpty()) {
            ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                ClipData clip = ClipData.newPlainText("Terminal Text", selectedText);
                clipboard.setPrimaryClip(clip);
            }
        }

        clearSelection();
    }

    /**
     * 从剪贴板粘贴文本到终端
     */
    private void pasteFromClipboard() {
        ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null && clipboard.hasPrimaryClip()) {
            ClipData clip = clipboard.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) {
                CharSequence text = clip.getItemAt(0).getText();
                if (text != null) {
                    String textStr = text.toString();
                    sendToTerminal(textStr.getBytes());
                }
            }
        }

        clearSelection();
    }

    private int sp2px(float sp) {
        return (int) (getResources().getDisplayMetrics().scaledDensity * sp + 0.5f);
    }

    /**
     * 将 dp 值转换为像素
     */
    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    /**
     * 创建单个菜单按钮，统一样式
     */
    private TextView createMenuItemText(String text, OnClickListener listener) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        // 设置触摸反馈效果（保持 Material 点击涟漪）
        TypedValue outValue = new TypedValue();
        getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        tv.setBackgroundResource(outValue.resourceId);
        tv.setClickable(true);
        tv.setFocusable(true);
        // 完全由你控制的触摸区域
        tv.setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8));
        tv.setOnClickListener(listener);
        return tv;
    }

    private void showFunctionMenu(int x, int y) {
        if (mSelectionMenu == null) {
            // 使用 CardView 作为菜单容器
            androidx.cardview.widget.CardView cardView = new androidx.cardview.widget.CardView(getContext());
            cardView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            // 设置卡片背景色和圆角（替代原来的 GradientDrawable）
            cardView.setCardBackgroundColor(Color.parseColor("#4D4D4D"));
            cardView.setRadius(dpToPx(20));

            // 内部水平 LinearLayout 放置按钮
            LinearLayout menuLayout = new LinearLayout(getContext());
            menuLayout.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            menuLayout.setOrientation(LinearLayout.HORIZONTAL);

            // 复制按钮
            TextView copyBtn = createMenuItemText("复制", v -> copySelectedText());
            // 粘贴按钮
            TextView pasteBtn = createMenuItemText("粘贴", v -> pasteFromClipboard());
            // 取消按钮
            TextView cancelBtn = createMenuItemText("取消", v -> clearSelection());

            menuLayout.addView(copyBtn);
            menuLayout.addView(pasteBtn);
            menuLayout.addView(cancelBtn);

            // 将 LinearLayout 添加到 CardView
            cardView.addView(menuLayout);

            // 创建 PopupWindow，内容为 CardView
            mSelectionMenu = new PopupWindow(cardView, LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    false);
            mSelectionMenu.setOutsideTouchable(true);
        }

        // 显示菜单的代码保持不变...
        if (!mSelectionMenu.isShowing()) {
            View menuContentView = mSelectionMenu.getContentView();
            menuContentView.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int popupWidth = menuContentView.getMeasuredWidth();
            int popupHeight = menuContentView.getMeasuredHeight();

            int screenX = x - popupWidth / 2;
            int screenY = y - popupHeight / 2;

            int[] location = new int[2];
            getLocationInWindow(location);
            screenX += location[0];
            screenY += location[1];

            screenX = Math.max(0, Math.min(screenX, getWidth() - popupWidth));
            screenY = Math.max(0, Math.min(screenY, getHeight() - popupHeight));

            mSelectionMenu.showAtLocation(this, Gravity.NO_GRAVITY, screenX, screenY);
        }
    }

    @Override
    public void computeScroll() {
        if (mScroller.computeScrollOffset()) {
            scrollTo(0, mScroller.getCurrY());
            postInvalidate();
        }
        super.computeScroll();
    }

    @Override
    public void scrollBy(int x, int y) {
        scrollTo(0, mScrollY + y);
    }

    @Override
    public void scrollTo(int x, int y) {
        y = Math.max(0, Math.min(y, mMaxScrollY));

        if (mScrollY != y) {
            mScrollY = y;
            invalidate();
        }
    }

    public void fling(int velocityY) {
        mScroller.fling(0, mScrollY, 0, velocityY, 0, 0, 0, mMaxScrollY);
        invalidate();
    }

    /**
     * 滚动到光标所在行，使光标位于屏幕中间区域
     */
    public void scrollToCursorLine() {
        if (mEmulator == null) {
            return;
        }

        // 获取光标行位置
        int cursorRow = mEmulator.getCursorRow();

        // 计算光标行应该显示的位置
        // 我们希望光标行显示在屏幕中间区域，或者至少可见
        int cursorScreenY = cursorRow * mCharHeight;

        // 目标滚动位置：让光标行显示在屏幕中间
        int targetScrollY = cursorScreenY - (getHeight() / 2);

        // 限制滚动范围
        targetScrollY = Math.max(0, Math.min(targetScrollY, mMaxScrollY));

        // 使用动画平滑滚动到目标位置
        mScroller.startScroll(0, mScrollY, 0, targetScrollY - mScrollY, 300);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);

        // 计算可见区域的行列数
        mVisibleCols = Math.max(1, width / mCharWidth);
        mVisibleRows = Math.max(1, height / mCharHeight);

        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // 重新计算可见行列数
        mVisibleCols = Math.max(1, w / mCharWidth);
        mVisibleRows = Math.max(1, h / mCharHeight);

        // 重新调整终端模拟器
        if (mEmulator != null) {
            mEmulator.resize(mVisibleRows * 10, mVisibleCols);
        }
        if (mSession != null) {
            mSession.resize(mVisibleRows * 10, mVisibleCols * mVisibleRows);
        }

        calculateMaxScroll();
        scrollToCursorLine();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        // 保存画布状态
        canvas.save();

        // 应用垂直滚动偏移
        canvas.translate(0, -mScrollY);

        // 绘制背景（考虑滚动后的区域）
        int startRow = mScrollY / mCharHeight;
        int endRow = Math.min(mEmulator.getBuffer().getContentRows(), startRow + mVisibleRows + 1);

        float top = startRow * mCharHeight;

        // 绘制背景
        canvas.drawRect(0, top, getWidth(), top + getHeight() + mCharHeight, mBackgroundPaint);

        // 绘制选择区域
        if (hasSelection()) {
            drawSelection(canvas);
        }

        // 绘制可见区域的背景和文本
        for (int row = startRow; row <= endRow; row++) {
            int currentCol = 0;
            int lineY = row * mCharHeight;

            // 绘制该行的所有字符（自动换行）
            for (int col = 0; col < mEmulator.getBuffer().getCols(); col++) {
                TerminalBuffer.Cell cell = mEmulator.getBuffer().getCell(row, col);
                if (cell != null && cell.character != ' ' && !cell.placeholder) {
                    // 计算字符应该绘制的位置
                    int x = currentCol * mCharWidth;

                    // 设置前景色
                    int fgColor = mColorTable[cell.foreground % mColorTable.length];

                    // 设置文本样式
                    mTextPaint.setColor(fgColor);
                    mTextPaint.setFakeBoldText(cell.bold);
                    mTextPaint.setUnderlineText(cell.underline);

                    // 绘制字符
                    String text = String.valueOf(cell.character);
                    float textY = lineY - mTextPaint.getFontMetrics().ascent;

                    canvas.drawText(text, (float) x, textY, mTextPaint);

                    // 更新列位置
                    currentCol++;
                } else if (cell != null) {
                    // 空格字符也需要占用位置
                    currentCol++;
                }
            }
        }

        // 绘制光标
        {
            int cursorRow = mEmulator.getCursorRow();
            int cursorCol = mEmulator.getCursorCol();

            // 计算光标在换行后的实际位置
            int actualRow = cursorRow;
            int actualCol = cursorCol;

            // 查找光标位置
            for (int row = 0; row <= cursorRow; row++) {
                int lineChars = 0;
                for (int col = 0; col < mEmulator.getBuffer().getCols(); col++) {
                    TerminalBuffer.Cell cell = mEmulator.getBuffer().getCell(row, col);
                    if (cell != null) {
                        lineChars++;

                        // 检查是否需要换行
                        if (lineChars > mVisibleCols) {
                            actualRow++;
                            lineChars = 1;
                        }

                        // 检查是否到达目标位置
                        if (row == cursorRow && col == cursorCol) {
                            // 绘制光标
                            int x = (lineChars - 1) * mCharWidth;
                            int y = actualRow * mCharHeight;

                            // 绘制块状光标
                            mCursorPaint.setStyle(Paint.Style.FILL);
                            mCursorPaint.setColor(Color.argb(128, 255, 255, 255));
                            canvas.drawRect(x, y, x + mCharWidth, y + mCharHeight, mCursorPaint);
                            break;
                        }
                    }
                }
            }
        }

        // 绘制选择手柄
        if (hasSelection() && mStartHandleBitmap != null && mEndHandleBitmap != null) {
                // 起点手柄位置（字符左下角）
                int startX = mSelectionStartCol * mCharWidth - mHandleSize;
                int startY = (mSelectionStartRow + 1) * mCharHeight;
                canvas.drawBitmap(mStartHandleBitmap, startX, startY, null);
                startRect.set(startX, startY, startX + mHandleSize, startY + mHandleSize);

                // 终点手柄位置（字符右下角）
                int endX = (mSelectionEndCol + 1) * mCharWidth;
                int endY = (mSelectionEndRow + 1) * mCharHeight;
                canvas.drawBitmap(mEndHandleBitmap, endX, endY, null);
                endRect.set(endX, endY, endX + mHandleSize, endY + mHandleSize);
            }

        // 恢复画布状态
        canvas.restore();
    }

    /**
     * 绘制选择区域
     */
    private void drawSelection(@NonNull Canvas canvas) {
        if (mSelectionStartRow == mSelectionEndRow) {
            // 单行选择
            drawSingleLineSelection(canvas, mSelectionStartRow, mSelectionStartCol, mSelectionEndCol);
        } else {
            // 多行选择
            // 第一行
            drawSingleLineSelection(canvas, mSelectionStartRow, mSelectionStartCol, mEmulator.getBuffer().getCols() - 1);

            // 中间行
            for (int row = mSelectionStartRow + 1; row < mSelectionEndRow; row++) {
                drawSingleLineSelection(canvas, row, 0, mEmulator.getBuffer().getCols() - 1);
            }

            // 最后一行
            drawSingleLineSelection(canvas, mSelectionEndRow, 0, mSelectionEndCol);
        }
    }

    /**
     * 绘制单行选择区域
     */
    private void drawSingleLineSelection(@NonNull Canvas canvas, int row, int startCol, int endCol) {
        if (row < 0 || row >= mEmulator.getBuffer().getRows()) return;

        // 计算行的Y坐标
        int y = row * mCharHeight;

        // 计算选择的X坐标范围
        int startX = startCol * mCharWidth;
        int endX = (endCol + 1) * mCharWidth; // +1 以包括最后一个字符

        // 绘制选择矩形
        canvas.drawRect(startX, y, endX, y + mCharHeight, mSelectionPaint);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // 处理特殊键
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
                sendToTerminal(new byte[]{0x0D}); // \r
                return true;

            case KeyEvent.KEYCODE_DEL:
                sendToTerminal(new byte[]{0x7F}); // ASCII DEL
                return true;

            case KeyEvent.KEYCODE_TAB:
                sendToTerminal(new byte[]{0x09});
                return true;

            case KeyEvent.KEYCODE_DPAD_UP:
                sendToTerminal(new byte[]{0x1B, 0x5B, 0x41}); // ESC [ A
                return true;

            case KeyEvent.KEYCODE_DPAD_DOWN:
                sendToTerminal(new byte[]{0x1B, 0x5B, 0x42}); // ESC [ B
                return true;

            case KeyEvent.KEYCODE_DPAD_LEFT:
                sendToTerminal(new byte[]{0x1B, 0x5B, 0x44}); // ESC [ D
                return true;

            case KeyEvent.KEYCODE_DPAD_RIGHT:
                sendToTerminal(new byte[]{0x1B, 0x5B, 0x43}); // ESC [ C
                return true;

            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                // 不处理音量键
                return false;
        }

        // 处理Ctrl组合键
        if (event.isCtrlPressed()) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_C:
                    sendToTerminal(new byte[]{0x03}); // Ctrl+C = ETX
                    return true;
                case KeyEvent.KEYCODE_D:
                    sendToTerminal(new byte[]{0x04}); // Ctrl+D = EOT
                    return true;
                case KeyEvent.KEYCODE_Z:
                    sendToTerminal(new byte[]{0x1A}); // Ctrl+Z = SUB
                    return true;
            }
        }

        // 处理字符键
        int unicodeChar = event.getUnicodeChar();
        if (unicodeChar > 0 && unicodeChar < 128) {
            sendToTerminal(new byte[]{(byte) unicodeChar});
            return true;
        }

        return super.onKeyDown(keyCode, event);
    }

    private void sendToTerminal(byte[] data) {
        clearSelection();
        // 将输入发送到终端会话
        if (mSession != null) {
            mSession.write(mEmulator.processInsertData(data));
            calculateMaxScroll();
            scrollToCursorLine();
        }
    }

    public void writeCommandToTerminal(String command) {
        sendToTerminal(command.getBytes(StandardCharsets.UTF_8));
    }

    public void showSoftInput() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    public void hideSoftInput() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
    }

    private class TerminalInputConnection extends BaseInputConnection {
        private final StringBuilder mComposingText = new StringBuilder();
        private int mComposingStart = 0;
        private int mComposingEnd = 0;

        public TerminalInputConnection(TerminalView view) {
            super(view, true); // 使用true表示fullEditor模式
        }

        @Override
        public Editable getEditable() {
            // 返回一个Editable对象，用于输入法编辑
            return new SpannableStringBuilder();
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            // 提交文本（用户点击输入法的确定或空格等）
            if (text != null && text.length() > 0) {
                sendTextToTerminal(text.toString());
                // 清除正在组装的文本
                mComposingText.setLength(0);
                mComposingStart = 0;
                mComposingEnd = 0;
                return true;
            }
            return super.commitText(text, newCursorPosition);
        }

        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {
            // 设置正在组装的文本（如拼音输入时的拼音字符串）
            if (text != null) {
                mComposingText.setLength(0);
                mComposingText.append(text);

                // 发送退格键删除之前的组装文本
                for (int i = 0; i < mComposingEnd - mComposingStart; i++) {
                    sendKeyToTerminal(KeyEvent.KEYCODE_DEL);
                }

                // 发送新的组装文本
                for (int i = 0; i < text.length(); i++) {
                    char c = text.charAt(i);
                    sendCharacterToTerminal(c);
                }

                mComposingStart = 0;
                mComposingEnd = text.length();

                return true;
            }
            return super.setComposingText(text, newCursorPosition);
        }

        @Override
        public boolean finishComposingText() {
            // 完成文本组装
            if (mComposingText.length() > 0) {
                sendTextToTerminal(mComposingText.toString());
                mComposingText.setLength(0);
                mComposingStart = 0;
                mComposingEnd = 0;
            }
            return super.finishComposingText();
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            // 删除周围文本
            for (int i = 0; i < beforeLength; i++) {
                sendKeyToTerminal(KeyEvent.KEYCODE_DEL);
            }
            return true;
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            // 处理特殊按键事件
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                int keyCode = event.getKeyCode();

                // 处理功能键
                switch (keyCode) {
                    case KeyEvent.KEYCODE_ENTER:
                        sendToTerminal(new byte[]{0x0D}); // \r
                        return true;

                    case KeyEvent.KEYCODE_DEL:
                        sendToTerminal(new byte[]{0x7F}); // ASCII DEL
                        return true;

                    case KeyEvent.KEYCODE_TAB:
                        sendToTerminal(new byte[]{0x09});
                        return true;

                    case KeyEvent.KEYCODE_DPAD_UP:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x41}); // ESC [ A
                        return true;

                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x42}); // ESC [ B
                        return true;

                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x44}); // ESC [ D
                        return true;

                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x43}); // ESC [ C
                        return true;

                    case KeyEvent.KEYCODE_MOVE_HOME:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x48}); // ESC [ H
                        return true;

                    case KeyEvent.KEYCODE_MOVE_END:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x46}); // ESC [ F
                        return true;

                    case KeyEvent.KEYCODE_FORWARD_DEL:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x33, 0x7E}); // ESC [ 3 ~
                        return true;

                    case KeyEvent.KEYCODE_PAGE_UP:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x35, 0x7E}); // ESC [ 5 ~
                        return true;

                    case KeyEvent.KEYCODE_PAGE_DOWN:
                        sendToTerminal(new byte[]{0x1B, 0x5B, 0x36, 0x7E}); // ESC [ 6 ~
                        return true;

                    case KeyEvent.KEYCODE_ESCAPE:
                        sendToTerminal(new byte[]{0x1B}); // ESC
                        return true;

                    case KeyEvent.KEYCODE_CTRL_LEFT:
                    case KeyEvent.KEYCODE_CTRL_RIGHT:
                        // Ctrl键按下，需要与后续字符键组合处理
                        return true;

                    case KeyEvent.KEYCODE_ALT_LEFT:
                    case KeyEvent.KEYCODE_ALT_RIGHT:
                        // Alt键按下
                        return true;

                    case KeyEvent.KEYCODE_BACK:
                        // 返回键处理
                        if (mComposingText.length() > 0) {
                            // 如果有正在组装的文本，先完成组装
                            finishComposingText();
                            return true;
                        }
                        break;
                }

                // 处理字符键（包括Ctrl/Alt组合）
                int unicodeChar = event.getUnicodeChar();
                if (unicodeChar != 0) {
                    if (event.isCtrlPressed()) {
                        // Ctrl+字符处理
                        char c = (char) unicodeChar;
                        byte ctrlChar = 0;

                        // 将字母转换为控制字符（Ctrl+A = 0x01等）
                        if (c >= 'a' && c <= 'z') {
                            ctrlChar = (byte) (c - 'a' + 1);
                        } else if (c >= 'A' && c <= 'Z') {
                            ctrlChar = (byte) (c - 'A' + 1);
                        } else if (c == '@') { // Ctrl+@ = NUL
                            ctrlChar = 0;
                        } else if (c == '[') { // Ctrl+[ = ESC
                            ctrlChar = 0x1B;
                        } else if (c == '\\') { // Ctrl+\ = FS
                            ctrlChar = 0x1C;
                        } else if (c == ']') { // Ctrl+] = GS
                            ctrlChar = 0x1D;
                        } else if (c == '^') { // Ctrl+^ = RS
                            ctrlChar = 0x1E;
                        } else if (c == '_') { // Ctrl+_ = US
                            ctrlChar = 0x1F;
                        } else if (c == '?') { // Ctrl+? = DEL
                            ctrlChar = 0x7F;
                        }

                        if (ctrlChar != 0) {
                            sendToTerminal(new byte[]{ctrlChar});
                            return true;
                        }
                    } else if (event.isAltPressed()) {
                        // Alt+字符处理：发送ESC + 字符
                        byte[] data = new byte[] {0x1B, (byte) unicodeChar};
                        sendToTerminal(data);
                        return true;
                    } else {
                        // 普通字符
                        if (keyCode != KeyEvent.KEYCODE_ENTER) { // Enter已在上面处理
                            sendCharacterToTerminal((char) unicodeChar);
                            return true;
                        }
                    }
                }
            }

            return super.sendKeyEvent(event);
        }

        private void sendTextToTerminal(String text) {
            if (text != null && text.length() > 0) {
                byte[] data = text.getBytes(StandardCharsets.UTF_8);
                sendToTerminal(data);
            }
        }

        private void sendCharacterToTerminal(char c) {
            // 单个字符发送
            byte[] data = new byte[]{(byte) c};
            sendToTerminal(data);
        }

        private void sendKeyToTerminal(int keyCode) {
            // 发送按键事件
            switch (keyCode) {
                case KeyEvent.KEYCODE_DEL:
                    sendToTerminal(new byte[]{0x7F});
                    break;
                case KeyEvent.KEYCODE_ENTER:
                    sendToTerminal(new byte[]{0x0D, 0x0A});
                    break;
                case KeyEvent.KEYCODE_TAB:
                    sendToTerminal(new byte[]{0x09});
                    break;
            }
        }

    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        // 配置输入法属性
        outAttrs.inputType = EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE | EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_NONE;

        // 设置初始光标位置
        outAttrs.initialSelStart = 0;
        outAttrs.initialSelEnd = 0;

        return new TerminalInputConnection(this);
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return false;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mSession != null) {
            mSession.close();
        }
    }

}