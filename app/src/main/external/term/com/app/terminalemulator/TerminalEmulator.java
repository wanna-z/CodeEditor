package com.app.terminalemulator;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class TerminalEmulator {
    public static final int DEFAULT_ROWS = 24;
    public static final int DEFAULT_COLS = 80;

    private final CharsetDecoder utf8Decoder;
    private ByteBuffer pendingBytes;

    private enum ParserState { NORMAL, ESCAPE, CSI, OSC }
    private ParserState mState = ParserState.NORMAL;
    private final StringBuilder mEscapeSequence = new StringBuilder();
    private final List<Integer> mCsiParams = new ArrayList<>();
    private int mCurrentParam = 0;

    private final TerminalBuffer mBuffer;
    private int mCursorRow = 0;
    private int mCursorCol = 0;

    public static class Color {
        public static final int BLACK = 0, RED = 1, GREEN = 2, YELLOW = 3,
                BLUE = 4, MAGENTA = 5, CYAN = 6, WHITE = 7;
    }

    private int mForegroundColor = Color.WHITE;
    private int mBackgroundColor = Color.BLACK;
    private boolean mBold = false;
    private boolean mUnderline = false;
    private boolean mReverse = false;

    public TerminalEmulator() { this(DEFAULT_ROWS, DEFAULT_COLS); }

    public TerminalEmulator(int rows, int cols) {
        mBuffer = new TerminalBuffer(rows, cols);
        utf8Decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE);
        pendingBytes = ByteBuffer.allocate(0);
    }

    public void resize(int rows, int cols) {
        mBuffer.resize(rows, cols);
        if (mCursorRow >= rows) mCursorRow = rows - 1;
        if (mCursorCol >= cols) mCursorCol = cols - 1;
    }

    public boolean needInsertSpaceChar(byte[] data) {
        // 仅在光标位于最后一列时才检查
        if (mCursorCol != mBuffer.getCols() - 1) {
            return false;
        }
        try {
            // 一次性解码整个字节数组为字符串
            String str = utf8Decoder.decode(ByteBuffer.wrap(data)).toString();
            // 按代码点遍历，正确识别所有 Unicode 字符
            for (int i = 0; i < str.length(); ) {
                int codePoint = str.codePointAt(i);
                if (isWideChar(codePoint)) {
                    return true;
                }
                i += Character.charCount(codePoint);
            }
        } catch (CharacterCodingException e) {
            // 可根据实际需求决定是否记录日志，此处忽略并返回 false
        }
        return false;
    }

    /**
     * 对即将从光标位置插入的数据进行预处理：
     * 模拟按列宽布局，保证任何一行的最后一列都不会出现宽字符。
     *
     * @param data 原始 UTF-8 字节数据（可能含换行符）
     * @return 处理后可直接插入缓冲区的字节数组
     */
    public byte[] processInsertData(byte[] data) {
        // 1. 边界处理
        if (data == null || data.length == 0) {
            return new byte[0];
        }
        int cols = mBuffer.getCols();
        if (cols <= 1) { // 列宽太小无法正确处理宽字符时，直接返回原数据
            return data.clone();
        }

        // 2. 解码为字符串
        String text;
        try {
            text = utf8Decoder.decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return data.clone();
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] spaceBytes = " ".getBytes(StandardCharsets.UTF_8);
        int curCol = mCursorCol; // 当前光标列位置（0‑based）

        // 3. 按代码点遍历，完整支持增补平面（如 Emoji）
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            int charCount = Character.charCount(codePoint);
            i += charCount; // 提前移动索引，后续使用子串提取

            // 处理换行符：强制重置列位置
            if (codePoint == '\n') {
                baos.write('\n');
                curCol = 0;
                continue;
            }

            int width = isWideChar(codePoint) ? 2 : 1;
            byte[] charBytes = text.substring(i - charCount, i)
                    .getBytes(StandardCharsets.UTF_8);

            // 核心场景：光标位于最后一列，即将插入宽字符
            if (curCol == cols - 1 && width == 2) {
                // 先插入空格，占满最后一列并换行
                baos.write(spaceBytes, 0, spaceBytes.length);
                curCol = 0;
                // 再插入宽字符（现在位于下一行开头）
                baos.write(charBytes, 0, charBytes.length);
                curCol += width;
            } else {
                // 普通插入：若当前行剩余空间不足，先换行
                if (curCol + width > cols) {
                    curCol = 0;
                }
                baos.write(charBytes, 0, charBytes.length);
                curCol += width;
            }

            // 如果插入后刚好填满一行，自动折行（列位置归零）
            if (curCol >= cols) {
                curCol = 0;
            }
        }

        return baos.toByteArray();
    }

    // 宽字符判断（常用范围，可根据需要扩展）
    private boolean isWideChar(int codePoint) {
        // CJK 统一表意字符
        if (codePoint >= 0x4E00 && codePoint <= 0x9FFF) return true;
        // CJK 扩展 A
        if (codePoint >= 0x3400 && codePoint <= 0x4DBF) return true;
        // 全角 ASCII、全角标点
        if (codePoint >= 0xFF00 && codePoint <= 0xFFEF) return true;
        // 常用 Emoji 范围（增补平面）
        if (codePoint >= 0x1F300 && codePoint <= 0x1F64F) return true;
        if (codePoint >= 0x1F680 && codePoint <= 0x1F6FF) return true;
        if (codePoint >= 0x2600 && codePoint <= 0x26FF) return true;  // 杂项符号
        if (codePoint >= 0x2700 && codePoint <= 0x27BF) return true;  // 装饰符号
        // 可继续添加其他宽字符范围
        return false;
    }

    // 字节流处理（转为 Unicode 码点）
    public void processInput(byte[] data, int length) {
        ByteBuffer newData = ByteBuffer.wrap(data, 0, length);
        ByteBuffer combined;
        if (pendingBytes.hasRemaining()) {
            combined = ByteBuffer.allocate(pendingBytes.remaining() + newData.remaining());
            combined.put(pendingBytes);
            combined.put(newData);
            combined.flip();
        } else {
            combined = newData;
        }

        while (combined.hasRemaining()) {
            int mark = combined.position();
            try {
                CharBuffer result = utf8Decoder.decode(combined);
                // 将字符序列转为 Unicode 码点流处理
                result.codePoints().forEach(this::processCodePoint);
            } catch (CharacterCodingException e) {
                combined.position(mark + 1);
                processCodePoint('\uFFFD'); // 替换字符
            }
        }

        if (combined.hasRemaining()) {
            pendingBytes = ByteBuffer.allocate(combined.remaining());
            pendingBytes.put(combined);
            pendingBytes.flip();
        } else {
            pendingBytes = ByteBuffer.allocate(0);
        }
    }

    public void flushInput() {
        if (pendingBytes.hasRemaining()) {
            try {
                pendingBytes.flip();
                CharBuffer result = utf8Decoder.decode(pendingBytes);
                result.codePoints().forEach(this::processCodePoint);
            } catch (CharacterCodingException ignored) {
            } finally {
                pendingBytes = ByteBuffer.allocate(0);
                utf8Decoder.reset();
            }
        }
    }

    // 码点处理器（替代原 processChar）
    private void processCodePoint(int codePoint) {
        switch (mState) {
            case NORMAL:  processNormalCodePoint(codePoint); break;
            case ESCAPE:  processEscapeChar((char) codePoint); break; // 转义序列均为 ASCII
            case CSI:     processCsiChar((char) codePoint); break;
            case OSC:     processOscChar((char) codePoint); break;
        }
    }

    private void processNormalCodePoint(int cp) {
        // 1. 控制字符（ASCII 范围）
        if (cp <= 0x7F) {
            char ch = (char) cp;
            if (ch == '\u001B') { // ESC
                mState = ParserState.ESCAPE;
                mEscapeSequence.setLength(0);
                return;
            } else if (ch == '\r') {
                mCursorCol = 0;
                return;
            } else if (ch == '\n') {
                mCursorRow++;
                if (mCursorRow >= mBuffer.getRows()) {
                    mBuffer.scrollUp();
                    mCursorRow = mBuffer.getRows() - 1;
                }
                return;
            } else if (ch == '\b') {
                handleBackspace();
                return;
            } else if (ch == '\t') {
                mCursorCol = (mCursorCol + 8) & ~7;
                if (mCursorCol >= mBuffer.getCols()) {
                    mCursorCol = mBuffer.getCols() - 1;
                }
                return;
            } else if (ch >= 0x20 && ch <= 0x7E) {
                // 可打印 ASCII，下方统一处理
            } else {
                // 其他 ASCII 控制字符忽略
                return;
            }
        }

        // 2. 处理可打印字符（包括非 ASCII）
        // 将码点转为 char，若非 BMP 则用 '�' 替代（存储限制）
        char c;
        if (cp <= 0xFFFF) {
            c = (char) cp;
        } else {
            c = '\uFFFD'; // 无法存储的增补字符用替换符
        }

        // 宽字符处理
        if (isWideChar(cp)) {
            // 极端情况：终端宽度不足两列，只能退化显示
            if (mBuffer.getCols() < 2) {
                putChar(c);
                mCursorCol += 1;
            } else {
                // 正常情况：检查是否位于最后一列（无法容纳两格）
                if (mCursorCol == mBuffer.getCols() - 1) {
                    // 在当前格子插入空格，以保持光标位置
                    putChar(' ');
                    // 光标移动到下一行行首
                    mCursorCol = 0;
                    mCursorRow++;
                    if (mCursorRow >= mBuffer.getRows()) {
                        mBuffer.scrollUp();
                        mCursorRow = mBuffer.getRows() - 1;
                    }
                }
                // 在新行首写入完整的宽字符
                putWideChar(c);
                mCursorCol += 2;
            }
        } else {
            // 普通字符（占一格）
            putChar(c);
            mCursorCol += 1;
        }

        // 自动换行
        if (mCursorCol >= mBuffer.getCols()) {
            mCursorCol = 0;
            mCursorRow++;
            if (mCursorRow >= mBuffer.getRows()) {
                mBuffer.scrollUp();
                mCursorRow = mBuffer.getRows() - 1;
            }
        }
    }

    // 字符输出到缓冲区
    private void putChar(char ch) {
        int fg = mForegroundColor;
        int bg = mBackgroundColor;
        if (mReverse) {
            int tmp = fg; fg = bg; bg = tmp;
        }
        mBuffer.setChar(mCursorRow, mCursorCol, ch, fg, bg, mBold, mUnderline);
    }

    private void putWideChar(char ch) {
        int fg = mForegroundColor;
        int bg = mBackgroundColor;
        if (mReverse) {
            int tmp = fg; fg = bg; bg = tmp;
        }
        mBuffer.setWideChar(mCursorRow, mCursorCol, ch, fg, bg, mBold, mUnderline);
    }

    // 退格键（支持宽字符）
    private void handleBackspace() {
        if (mCursorCol > 0) {
            int prevCol = mCursorCol - 1;
            TerminalBuffer.Cell prevCell = mBuffer.getCell(mCursorRow, prevCol);
            if (prevCell != null && prevCell.placeholder) {
                // [情况1] 前一格是占位符 → 只清除该占位格，光标左移一格
                mBuffer.setChar(mCursorRow, prevCol, ' ', mForegroundColor, mBackgroundColor, mBold, mUnderline);
                mCursorCol = prevCol;
            } else {
                // [情况2] 前一格是普通字符或空格 → 清除该格，光标左移
                mBuffer.setChar(mCursorRow, prevCol, ' ', mForegroundColor, mBackgroundColor, mBold, mUnderline);
                mCursorCol = prevCol;

                // 如果被清除的格子原本是宽字符的左格，则必须同时清除其右侧的占位格
                if (prevCell != null && prevCell.character != ' ' && !prevCell.placeholder) {
                    int nextCol = mCursorCol + 1; // 光标已左移，nextCol 即原 prevCol+1
                    if (nextCol < mBuffer.getCols()) {
                        TerminalBuffer.Cell nextCell = mBuffer.getCell(mCursorRow, nextCol);
                        if (nextCell != null && nextCell.placeholder) {
                            mBuffer.setChar(mCursorRow, nextCol, ' ', mForegroundColor, mBackgroundColor, mBold, mUnderline);
                        }
                    }
                }
            }
        } else if (mCursorRow > 0) {
            // 行首退格：移动到上一行行尾，并处理可能存在的宽字符
            mCursorRow--;
            mCursorCol = mBuffer.getCols() - 1;
            TerminalBuffer.Cell lastCell = mBuffer.getCell(mCursorRow, mCursorCol);
            // 始终清除行尾格子
            mBuffer.setChar(mCursorRow, mCursorCol, ' ', mForegroundColor, mBackgroundColor, mBold, mUnderline);
            // 如果行尾原本是占位符，则需同时清除左格，光标移到左格
            if (lastCell != null && lastCell.placeholder) {
                int leftCol = mCursorCol - 1;
                if (leftCol >= 0) {
                    mBuffer.setChar(mCursorRow, leftCol, ' ', mForegroundColor, mBackgroundColor, mBold, mUnderline);
                    mCursorCol = leftCol;
                } else {
                    mCursorCol = 0; // 异常保护
                }
            }
        }
        // 若光标已在(0,0)，退格无操作
    }

    // 转义序列处理
    private void processEscapeChar(char ch) {
        mEscapeSequence.append(ch);

        if (ch == '[') {
            mState = ParserState.CSI;
            mCsiParams.clear();
            mCurrentParam = 0;
        } else if (ch == ']') {
            mState = ParserState.OSC;
        } else {
            // 其他转义序列（如 ESC 7, ESC 8）暂不实现，直接退出
            mState = ParserState.NORMAL;
        }
    }

    private void processCsiChar(char ch) {
        if (ch >= '0' && ch <= '9') {
            mCurrentParam = mCurrentParam * 10 + (ch - '0');
        } else if (ch == ';') {
            mCsiParams.add(mCurrentParam);
            mCurrentParam = 0;
        } else {
            // 序列结束：只有 ASCII 字符才是合法命令
            mCsiParams.add(mCurrentParam);
            if (ch <= 0x7F) {
                handleCsiCommand(ch);
            }
            mState = ParserState.NORMAL;
        }
    }

    private void processOscChar(char ch) {
        // OSC 序列通常以 BEL 或 ESC \ 结束，这里简化处理
        if (ch == 0x07 || ch == '\u001B') {
            mState = ParserState.NORMAL;
        }
    }
    
    private void handleCsiCommand(int command) {
        int n;
        switch (command) {
            case 'A': n = getParam(0, 1); mCursorRow = Math.max(0, mCursorRow - n); break;
            case 'B': n = getParam(0, 1); mCursorRow = Math.min(mBuffer.getRows() - 1, mCursorRow + n); break;
            case 'C': // 右移
                n = getParam(0, 1);
                mCursorCol = Math.min(mBuffer.getCols() - 1, mCursorCol + n);
                // 跳过占位格，光标落在字符格右侧
                while (mCursorCol < mBuffer.getCols() - 1) {
                    TerminalBuffer.Cell cell = mBuffer.getCell(mCursorRow, mCursorCol);
                    if (cell != null && cell.placeholder) {
                        mCursorCol++;
                    } else {
                        break;
                    }
                }
                break;

            case 'D': // 左移
                n = getParam(0, 1);
                mCursorCol = Math.max(0, mCursorCol - n);
                // 跳过占位格，光标落在字符格左侧
                while (mCursorCol > 0) {
                    TerminalBuffer.Cell cell = mBuffer.getCell(mCursorRow, mCursorCol);
                    if (cell != null && cell.placeholder) {
                        mCursorCol--;
                    } else {
                        break;
                    }
                }
                break;

            case 'H': // 光标定位
                int row = getParam(0, 1) - 1;
                int col = getParam(1, 1) - 1;
                mCursorRow = Math.max(0, Math.min(row, mBuffer.getRows() - 1));
                mCursorCol = Math.max(0, Math.min(col, mBuffer.getCols() - 1));
                // 若定位到占位格，自动左移到字符格
                TerminalBuffer.Cell target = mBuffer.getCell(mCursorRow, mCursorCol);
                if (target != null && target.placeholder) {
                    mCursorCol = Math.max(0, mCursorCol - 1);
                }
                break;
            case 'J': clearScreen(getParam(0, 0)); break;
            case 'K': clearLine(getParam(0, 0)); break;
            case 'm': handleSgrCommand(); break;
            case '?': break; // 私有模式忽略
            default:  break;
        }
    }

    private int getParam(int index, int defaultValue) {
        if (index < mCsiParams.size()) {
            int value = mCsiParams.get(index);
            return value == 0 ? defaultValue : value;
        }
        return defaultValue;
    }

    private void handleSgrCommand() {
        if (mCsiParams.isEmpty()) {
            // 重置所有属性
            mForegroundColor = Color.WHITE;
            mBackgroundColor = Color.BLACK;
            mBold = false;
            mUnderline = false;
            mReverse = false;
            return;
        }

        for (int param : mCsiParams) {
            if (param == 0) {
                mForegroundColor = Color.WHITE;
                mBackgroundColor = Color.BLACK;
                mBold = false;
                mUnderline = false;
                mReverse = false;
            } else if (param == 1) {
                mBold = true;
            } else if (param == 4) {
                mUnderline = true;
            } else if (param == 7) {
                mReverse = true;
            } else if (param >= 30 && param <= 37) {
                mForegroundColor = param - 30;
            } else if (param == 39) {
                mForegroundColor = Color.WHITE;
            } else if (param >= 40 && param <= 47) {
                mBackgroundColor = param - 40;
            } else if (param == 49) {
                mBackgroundColor = Color.BLACK;
            }
        }
    }

    // 屏幕/行清除
    private void clearScreen(int mode) {
        switch (mode) {
            case 0: // 光标到屏幕末尾
                for (int r = mCursorRow; r < mBuffer.getRows(); r++) {
                    for (int c = (r == mCursorRow ? mCursorCol : 0);
                         c < mBuffer.getCols(); c++) {
                        mBuffer.setChar(r, c, ' ',
                                mForegroundColor, mBackgroundColor, mBold, mUnderline);
                    }
                }
                break;
            case 1: // 屏幕开始到光标
                for (int r = 0; r <= mCursorRow; r++) {
                    for (int c = 0; c < (r == mCursorRow ? mCursorCol + 1 : mBuffer.getCols()); c++) {
                        mBuffer.setChar(r, c, ' ',
                                mForegroundColor, mBackgroundColor, mBold, mUnderline);
                    }
                }
                break;
            case 2: // 整个屏幕
                mBuffer.clear();
                break;
        }
    }

    private void clearLine(int mode) {
        switch (mode) {
            case 0: // 光标到行尾
                for (int c = mCursorCol; c < mBuffer.getCols(); c++) {
                    mBuffer.setChar(mCursorRow, c, ' ',
                            mForegroundColor, mBackgroundColor, mBold, mUnderline);
                }
                break;
            case 1: // 行开始到光标
                for (int c = 0; c <= mCursorCol; c++) {
                    mBuffer.setChar(mCursorRow, c, ' ',
                            mForegroundColor, mBackgroundColor, mBold, mUnderline);
                }
                break;
            case 2: // 整行
                for (int c = 0; c < mBuffer.getCols(); c++) {
                    mBuffer.setChar(mCursorRow, c, ' ',
                            mForegroundColor, mBackgroundColor, mBold, mUnderline);
                }
                break;
        }
    }

    // 状态查询
    public TerminalBuffer getBuffer() {
        return mBuffer;
    }

    public int getCursorRow() {
        return mCursorRow;
    }

    public int getCursorCol() {
        return mCursorCol;
    }

    /**
     * 会话结束时调用，确保所有输入都被处理
     */
    public void onSessionClosed() {
        flushInput();
    }
}