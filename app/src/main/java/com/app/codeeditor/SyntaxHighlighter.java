package com.app.codeeditor;

import static com.app.codeeditor.Constant.Syntax.Java.*;
import static com.app.codeeditor.Constant.Syntax.JavaScript.*;
import static com.app.codeeditor.Constant.Syntax.Python.*;
import static com.app.codeeditor.Constant.Syntax.Css.*;
import static com.app.codeeditor.Constant.Syntax.C.*;
import static com.app.codeeditor.Constant.Syntax.Smali.*;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Pair;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class SyntaxHighlighter {

    private final HighlighterListener listener;
    private SyntaxAnalyzer currentAnalyzer;
    private final Context context;
    private final Map<String, SyntaxAnalyzer> syntaxAnalyzerMap = new HashMap<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Future<?> highlightFuture;

    public interface HighlighterListener {
        void onHighlightUpdated();
    }

    // 高亮类型枚举
    public enum HighlightType {
        NORMAL,
        KEYWORD,
        COMMENT,
        STRING,
        CHARACTER,
        NUMBER,
        ANNOTATION,
        TYPE,
        KEY,            // JSON键
        REGEX,          // 正则表达式
        UNIT,           // CSS单位
        PROPERTY,       // CSS属性
        TAG,            // HTML标签
        OBJECT_TYPE,    // 对象类型
        KEYWORD_TYPE,   // 关键字类型
        LABEL,          // smali标签类型（如:array_3a）
        NAMESPACE       // XML命名空间前缀（如android）
    }

    // 高亮片段
    public static class HighlightSpan {
        public int start;      // 行内起始位置
        public int end;        // 行内结束位置
        public HighlightType type;
        public int color;      // 颜色值

        public HighlightSpan(int start, int end, HighlightType type, int color) {
            this.start = start;
            this.end = end;
            this.type = type;
            this.color = color;
        }
    }

    // 行高亮信息
    public static class LineHighlightInfo {
        public List<HighlightSpan> spans; // 高亮片段

        public LineHighlightInfo() {
            this.spans = new ArrayList<>();
        }
    }

    public static class ColorMap extends HashMap<HighlightType, Integer> {

        private int defaultColor = Color.BLACK;

        public void setDefaultColor(int defaultColor) {
            this.defaultColor = defaultColor;
        }

        public Integer get(HighlightType key) {
            Integer r = super.get(key);
            return r != null ? r : defaultColor;
        }
    }

    /**
     * 语法分析器抽象类
     */
    public abstract static class SyntaxAnalyzer {

        // 分析器内部管理的字段
        protected final List<LineHighlightInfo> lineHighlights = new ArrayList<>();
        protected final List<State> lineStates = new ArrayList<>();
        protected final ColorMap colorMap = new ColorMap();

        private boolean analyzeIncrementally(List<String> partialTextLines, int startLine, int newPosition, int compareLine,
                                             int sortStart, int sortEnd) {
            // 临时存储重新分析的结果（不包含可能命中的那一行）
            List<LineHighlightInfo> analyzedHighlights = new ArrayList<>();
            List<State> analyzedStates = new ArrayList<>();
            State currentState = startLine == 0 ? new State() : lineStates.get(startLine - 1);
            for (int i = startLine; i < lineStates.size() && i - startLine < partialTextLines.size(); i++) {
                String line = partialTextLines.get(i - startLine);
                Pair<LineHighlightInfo, State> result = analyzeLine(line, i, currentState);

                // 将当前行结果加入临时列表
                analyzedHighlights.add(result.first);
                analyzedStates.add(result.second);
                currentState = result.second.copy();

                // 检查是否命中缓存（注意：命中时从compareLine下一行复用）
                if (i == newPosition && compareLine < lineStates.size() && result.second.equals(lineStates.get(compareLine))) {
                    // 命中缓存，开始构建最终列表
                    List<LineHighlightInfo> newHighlights = new ArrayList<>();
                    List<State> newStates = new ArrayList<>();

                    // 1. 复制 startLine 之前的行
                    for (int j = 0; j < startLine && j < lineHighlights.size(); j++) {
                        newHighlights.add(lineHighlights.get(j));
                        newStates.add(lineStates.get(j));
                    }

                    // 2. 添加重新分析的行（analyzedHighlights 中已包含从 startLine 到 compareLine 的行）
                    newHighlights.addAll(analyzedHighlights);
                    newStates.addAll(analyzedStates);

                    // 3. 对指定范围排序（重新分析的部分）
                    sortSpans(newHighlights, sortStart, sortEnd);

                    // 4. 添加复用部分（从 compareLine + 1 开始）
                    for (int j = compareLine + 1; j < lineHighlights.size() && j < lineStates.size(); j++) {
                        newHighlights.add(lineHighlights.get(j));
                        newStates.add(lineStates.get(j));
                    }

                    // 5. 更新缓存
                    lineHighlights.clear();
                    lineHighlights.addAll(newHighlights);
                    lineStates.clear();
                    lineStates.addAll(newStates);

                    return true;
                }
            }

            // 循环结束未命中缓存
            return false;
        }

        /**
         * 在指定行的指定位置插入文本，并触发增量语法分析
         * @param insertText        要插入的文本（可能包含换行符）
         * @param insertIndex       全局插入位置
         * @param insertStartLine   插入的行号
         * @param textAfterInsert   插入字符串后的新文本
         * @return 是否成功执行
         */
        public boolean insertText(String insertText, int insertIndex, int insertStartLine, String textAfterInsert, boolean analyze) {
            int totalLength = textAfterInsert == null ? -1 : textAfterInsert.length();

            // 边界检查
            if (insertText == null || insertIndex < 0 || insertIndex > totalLength || !analyze) return false;

            // 1. 向左查找最近的 '\n'（在原始文本的前半部分）
            int leftBound = 0; // 左边最近的 '\n' 在 textAfterInsert 中的索引
            for (int i = insertIndex - 1; i >= 0; i--) {
                if (textAfterInsert.charAt(i) == '\n') {
                    leftBound = i + 1;
                    break;
                }
            }

            // 2. 向右查找最近的 '\n'（在原始文本的后半部分，跳过 insertText）
            int rightBound = totalLength; // 右边最近的 '\n' 的索引
            int startRight = insertIndex + insertText.length();
            for (int i = startRight; i < totalLength; i++) {
                if (textAfterInsert.charAt(i) == '\n') {
                    rightBound = i;
                    break;
                }
            }

            String before = textAfterInsert.substring(leftBound, insertIndex);
            String after = textAfterInsert.substring(startRight, rightBound);

            // 将插入文本按行分割（保留空行）
            String[] insertLines = insertText.split("\n", -1);
            int insertLineCount = insertLines.length;

            List<String> newLines = new ArrayList<>();
            // 构建新行列表
            if (insertLineCount == 1) {
                // 单行插入：直接拼接
                newLines.add(before + insertLines[0] + after);
            } else {
                // 多行插入
                newLines.add(before + insertLines[0]);               // 第一行
                for (int i = 1; i < insertLineCount - 1; i++) {      // 中间行（如果有）
                    newLines.add(insertLines[i]);
                }
                newLines.add(insertLines[insertLineCount - 1] + after); // 最后一行
            }

            int newPosition = insertStartLine + insertLineCount - 1;

            return analyzeIncrementally(newLines, insertStartLine, newPosition, insertStartLine, insertStartLine, newPosition - 1);
        }

        /**
         * 删除指定范围的文本，并触发增量语法分析
         * @param start            全局删除起始位置
         * @param end              全局删除结束位置
         * @param startLine        删除起始行号
         * @param endLine          删除结束行号
         * @param textAfterDelete  删除字符串后的文本内容
         * @return 是否成功执行
         */
        public boolean deleteText(int start, int end, int startLine, int endLine, String textAfterDelete, boolean analyze) {
            int totalLength = textAfterDelete == null ? -1 : textAfterDelete.length();

            // 边界检查
            if (start < 0 || start > end || startLine < endLine || start > totalLength || !analyze) {
                return false;
            }

            // 1. 向左查找最近的 '\n'（在原始文本的前半部分）
            int leftBound = 0; // 左边最近的 '\n' 在 textAfterDelete 中的索引
            for (int i = start - 1; i >= 0; i--) {
                if (textAfterDelete.charAt(i) == '\n') {
                    leftBound = i + 1;
                    break;
                }
            }

            // 2. 向右查找最近的 '\n'（在原始文本的后半部分）
            int rightBound = totalLength; // 右边最近的 '\n' 的索引
            for (int i = start; i < totalLength; i++) {
                if (textAfterDelete.charAt(i) == '\n') {
                    rightBound = i;
                    break;
                }
            }

            String before = textAfterDelete.substring(leftBound, start);
            String after = textAfterDelete.substring(start, rightBound);

            String mergedLine = before + after;

            // 构建删除后的新文本行列表
            List<String> newTextLines = new ArrayList<>(List.of(mergedLine));

            // 处理删除范围
            if (startLine == endLine) {
                // 单行删除
                newTextLines.add(mergedLine);
            } else {
                // 跨行删除
                newTextLines.add(mergedLine);
                // 中间行全部丢弃
            }

            return analyzeIncrementally(newTextLines, startLine, startLine, endLine, startLine, startLine);
        }

        /**
         * 替换指定范围的文本，并触发增量语法分析
         * @param newText               要替换的新文本（可能包含换行符）
         * @param start            全局替换起始位置
         * @param end              全局替换结束位置
         * @param startLine             起始行号
         * @param endLine               结束行号
         * @param textAfterReplace      替换字符串后的文本内容
         * @return 是否成功执行
         */
        public boolean replaceText(String newText, int start, int end, int startLine, int endLine, String textAfterReplace, boolean analyze) {
            int totalLength = textAfterReplace == null ? -1 : textAfterReplace.length();

            // 边界检查
            if (newText == null || start < 0 || start > end || startLine < endLine || start > totalLength || !analyze) {
                return false;
            }

            // 1. 向左查找最近的 '\n'（在原始文本的前半部分）
            int leftBound = 0; // 左边最近的 '\n' 在 textAfterReplace 中的索引
            for (int i = start - 1; i >= 0; i--) {
                if (textAfterReplace.charAt(i) == '\n') {
                    leftBound = i + 1;
                    break;
                }
            }

            // 2. 向右查找最近的 '\n'（在原始文本的后半部分）
            int rightBound = totalLength; // 右边最近的 '\n' 的索引
            int startRight = start + newText.length();
            for (int i = startRight; i < totalLength; i++) {
                if (textAfterReplace.charAt(i) == '\n') {
                    rightBound = i;
                    break;
                }
            }

            String before = textAfterReplace.substring(leftBound, start);
            String after = textAfterReplace.substring(startRight, rightBound);

            // 分割新文本
            String[] insertLines = newText.split("\n", -1);
            int insertLineCount = insertLines.length;

            // 构建替换后的新文本行列表
            List<String> newTextLines = new ArrayList<>();

            // 处理替换范围
            if (insertLineCount == 1) {
                // 单行插入（可能为空字符串）
                newTextLines.add(before + insertLines[0] + after);
            } else {
                // 多行插入
                newTextLines.add(before + insertLines[0]);               // 第一行
                for (int i = 1; i < insertLineCount - 1; i++) {          // 中间行
                    newTextLines.add(insertLines[i]);
                }
                newTextLines.add(insertLines[insertLineCount - 1] + after); // 最后一行
            }

            // 计算复用点
            int newPosition = startLine + insertLineCount - 1;          // 原 endLine 行在新文本中的行号

            return analyzeIncrementally(newTextLines, startLine, newPosition, endLine, startLine, newPosition - 1);
        }

        // 分析状态
        public static class State {
            public int state = 0;           // 解析状态
            public int bracketDepth = 0;    // 括号深度
            public boolean inString = false; // 是否在字符串中
            public boolean inChar = false;  // 是否在字符字面量中

            @Override
            public boolean equals(Object o) {
                if (this == o) return true;
                if (o == null || getClass() != o.getClass()) return false;
                State state1 = (State) o;
                return state == state1.state && bracketDepth == state1.bracketDepth && inString == state1.inString && inChar == state1.inChar;
            }

            @Override
            public int hashCode() {
                int result = state;
                result = 31 * result + bracketDepth;
                result = 31 * result + (inString ? 1 : 0);
                result = 31 * result + (inChar ? 1 : 0);
                return result;
            }

            public State copy() {
                State newState = new State();
                newState.state = this.state;
                newState.bracketDepth = this.bracketDepth;
                newState.inString = this.inString;
                newState.inChar = this.inChar;
                return newState;
            }
        }

        /**
         * 获取指定行的高亮信息
         */
        public LineHighlightInfo getLineHighlight(int line) {
            if (line >= 0 && line < lineHighlights.size()) {
                return lineHighlights.get(line);
            }
            return null;
        }

        /**
         * 获取所有行的高亮信息
         */
        public List<LineHighlightInfo> getAllHighlights() {
            return new ArrayList<>(lineHighlights);
        }

        /**
         * 清空所有行的缓存信息
         */
        public void clearCache() {
            lineHighlights.clear();
            lineStates.clear();
        }

        /**
         * 对指定范围内的行高亮片段进行排序（按起始位置升序）
         * @param lineHighlights 行高亮信息列表
         * @param startLine      起始行索引（包含）
         * @param endLine        结束行索引（包含）
         */
        protected void sortSpans(List<LineHighlightInfo> lineHighlights, int startLine, int endLine) {
            if (lineHighlights == null || lineHighlights.isEmpty()) return;
            int start = Math.max(0, startLine);
            int end = Math.min(lineHighlights.size() - 1, endLine);
            for (int i = start; i <= end; i++) {
                LineHighlightInfo info = lineHighlights.get(i);
                if (info != null && info.spans != null && info.spans.size() > 1) {
                    List<HighlightSpan> spans = info.spans;
                    spans.sort(Comparator.comparingInt(span -> span.start));
                }
            }
        }

        /**
         * 对高亮片段列表进行排序
         */
        protected void sortSpans(List<LineHighlightInfo> lineHighlights) {
            if (lineHighlights == null || lineHighlights.isEmpty()) return;
            for (LineHighlightInfo lineHighlightInfo : lineHighlights) {
                List<HighlightSpan> spans = lineHighlightInfo.spans;
                if (spans == null || spans.size() <= 1) continue;
                // 使用Java 8的Lambda表达式（需要API 24+）
                spans.sort(Comparator.comparingInt(span -> span.start));
            }
        }

        /**
         * 分析全部文本
         */
        protected void analyzeAll(String text) {
            if (text == null) return;
            List<LineHighlightInfo> newHighlights = new ArrayList<>();
            List<State> newStates = new ArrayList<>();

            // 构建文本行
            String[] lines = text.split("\n", -1);
            List<String> textLines = new ArrayList<>(Arrays.asList(lines));

            State currentState = new State();

            for (int i = 0; i < textLines.size(); i++) {
                String line = textLines.get(i);
                Pair<LineHighlightInfo, State> result = analyzeLine(line, i, currentState);

                newHighlights.add(result.first);
                newStates.add(result.second);

                currentState = result.second.copy();
            }

            lineHighlights.clear();
            lineHighlights.addAll(newHighlights);
            lineStates.clear();
            lineStates.addAll(newStates);
            sortSpans(lineHighlights);
        }

        /**
         * 分析单行文本（抽象方法，子类必须实现）
         * @param line 行文本
         * @param lineIndex 行号
         * @param startState 起始状态
         * @return 高亮信息和结束状态
         */
        public abstract Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState);

        /**
         * 获取分析器名称（抽象方法，子类必须实现）
         * @return 分析器名称
         */
        public abstract String getName();
    }

    /**
     * Java语法分析器
     */
    public static class JavaSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> keywords = new HashMap<>();
        private static final String operators = "+-*/%=&|^~!<>?:.";

        public JavaSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.CHARACTER, ContextCompat.getColor(context, R.color.character_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.ANNOTATION, ContextCompat.getColor(context, R.color.annotation_color));
            colorMap.put(HighlightType.TYPE, ContextCompat.getColor(context, R.color.type_color));

            // 初始化关键字
            initKeywords();
        }

        private void initKeywords() {
            // Java 关键字
            for (String keyword : JAVA_KEYWORDS) {
                keywords.put(keyword, HighlightType.KEYWORD);
            }

            // 类型关键字
            for (String type : JAVA_TYPE_KEYWORDS) {
                keywords.put(type, HighlightType.TYPE);
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                if (endState.state == 1) {
                    // 在多行注释中
                    int commentEnd = findMultiLineCommentEnd(line, i, true);
                    if (commentEnd > i) {
                        info.spans.add(new HighlightSpan(i, commentEnd,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = commentEnd;
                        endState.state = 0;
                    } else {
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                    }
                } else if (endState.inString) {
                    // 在字符串中
                    int stringEnd = findStringEnd(line, i);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    endState.inString = i <= 0 || i > n || line.charAt(i - 1) != '"';
                } else if (endState.inChar) {
                    // 在字符字面量中
                    int charEnd = findCharEnd(line, i);
                    info.spans.add(new HighlightSpan(i, charEnd, HighlightType.CHARACTER, colorMap.get(HighlightType.CHARACTER)));
                    i = charEnd;

                    endState.inChar = i <= 0 || i > n || line.charAt(i - 1) != '\'';
                } else {
                    // 正常模式
                    if (ch == '/' && i + 1 < n) {
                        char next = line.charAt(i + 1);
                        if (next == '/') {
                            info.spans.add(new HighlightSpan(i, n,
                                    HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = n;
                        } else if (next == '*') {
                            int commentEnd = findMultiLineCommentEnd(line, i, false);
                            if (commentEnd > i) {
                                info.spans.add(new HighlightSpan(i, commentEnd,
                                        HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                                i = commentEnd;
                                if (commentEnd >= n || (commentEnd > 0 && line.charAt(commentEnd - 1) == '/'
                                        && line.charAt(commentEnd - 2) == '*')) {
                                    endState.state = 0;
                                } else {
                                    endState.state = 1;
                                }
                            } else {
                                info.spans.add(new HighlightSpan(i, n,
                                        HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                                i = n;
                                endState.state = 1;
                            }
                        } else {
                            info.spans.add(new HighlightSpan(i, i + 1,
                                    HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i++;
                        }
                    } else if (ch == '"') {
                        int stringEnd = findStringEnd(line, i);
                        info.spans.add(new HighlightSpan(i, stringEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = stringEnd;

                        endState.inString = i <= 0 || i > n || line.charAt(i - 1) != '"';
                    } else if (ch == '\'') {
                        int charEnd = findCharEnd(line, i);
                        info.spans.add(new HighlightSpan(i, charEnd, HighlightType.CHARACTER, colorMap.get(HighlightType.CHARACTER)));
                        i = charEnd;

                        endState.inChar = i <= 0 || i > n || line.charAt(i - 1) != '\'';
                    } else if (Character.isDigit(ch) || (ch == '.' && i + 1 < n
                            && Character.isDigit(line.charAt(i + 1)))) {
                        int numEnd = findNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, numEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = numEnd;
                    } else if (isHexStart(line, i, n)) {
                        int hexEnd = findHexNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, hexEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = hexEnd;
                    } else if (ch == '@' && i + 1 < n && Character.isJavaIdentifierStart(line.charAt(i + 1))) {
                        int annoEnd = findIdentifierEnd(line, i + 1);
                        info.spans.add(new HighlightSpan(i, annoEnd,
                                HighlightType.ANNOTATION, colorMap.get(HighlightType.ANNOTATION)));
                        i = annoEnd;
                    } else if (Character.isJavaIdentifierStart(ch)) {
                        int idEnd = findIdentifierEnd(line, i);
                        String word = line.substring(i, idEnd);

                        HighlightType type = keywords.get(word);
                        if (type != null) {
                            info.spans.add(new HighlightSpan(i, idEnd, type, colorMap.get(type)));
                        } else {
                            info.spans.add(new HighlightSpan(i, idEnd,
                                    HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        }
                        i = idEnd;
                    } else if (operators.indexOf(ch) >= 0) {
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    } else if (ch == '(' || ch == ')' || ch == '{' || ch == '}' ||
                            ch == '[' || ch == ']') {
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));

                        if (ch == '(' || ch == '{' || ch == '[') {
                            endState.bracketDepth++;
                        } else {
                            endState.bracketDepth = Math.max(0, endState.bracketDepth - 1);
                        }
                        i++;
                    } else {
                        i++;
                    }
                }
            }

            return new Pair<>(info, endState);
        }

        @Override
        public String getName() {
            return "Java";
        }

        // 辅助方法
        private int findStringEnd(String line, int start) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '"') {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        private int findCharEnd(String line, int start) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '\'') {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        private boolean isHexStart(String line, int start, int lineLength) {
            if (start + 1 >= lineLength) return false;
            char ch1 = line.charAt(start);
            char ch2 = line.charAt(start + 1);
            return ch1 == '0' && (ch2 == 'x' || ch2 == 'X');
        }

        private int findHexNumberEnd(String line, int start) {
            int i = start + 2;
            int n = line.length();
            String hexChars = "0123456789abcdefABCDEF";
            boolean hasDigit = false;

            while (i < n) {
                char ch = line.charAt(i);
                if (hexChars.indexOf(ch) >= 0) {
                    hasDigit = true;
                    i++;
                } else {
                    break;
                }
            }

            if (i < n) {
                char suffix = line.charAt(i);
                if (suffix == 'l' || suffix == 'L') {
                    i++;
                }
            }

            if (!hasDigit) {
                return start + 2;
            }

            return i;
        }

        private int findNumberEnd(String line, int start) {
            if (isHexStart(line, start, line.length())) {
                return findHexNumberEnd(line, start);
            }

            int i = start;
            int n = line.length();
            boolean hasDot = false;
            boolean hasExponent = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (Character.isDigit(ch)) {
                    i++;
                } else if (ch == '.' && !hasDot && i + 1 < n && Character.isDigit(line.charAt(i + 1))) {
                    hasDot = true;
                    i++;
                } else if ((ch == 'e' || ch == 'E') && !hasExponent && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (Character.isDigit(next) || ((next == '+' || next == '-')
                            && i + 2 < n && Character.isDigit(line.charAt(i + 2)))) {
                        hasExponent = true;
                        i += (next == '+' || next == '-') ? 3 : 2;
                    } else {
                        break;
                    }
                } else if ((ch == 'f' || ch == 'F' || ch == 'd' || ch == 'D' ||
                        ch == 'l' || ch == 'L') && i + 1 == n) {
                    i++;
                    break;
                } else {
                    break;
                }
            }

            return i;
        }

        private int findIdentifierEnd(String line, int start) {
            int i = start;
            while (i < line.length() && Character.isJavaIdentifierPart(line.charAt(i))) {
                i++;
            }
            return i;
        }

        private int findMultiLineCommentEnd(String line, int start, boolean inMultiLineState) {
            int i = start;
            int n = line.length();

            if (!inMultiLineState) {
                i += 2;
            }

            while (i < n) {
                if (i + 1 < n && line.charAt(i) == '*' && line.charAt(i + 1) == '/') {
                    return i + 2;
                }
                i++;
            }

            return -1;
        }
    }

    /**
     * Python语法分析器
     */
    public static class PythonSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> keywords = new HashMap<>();
        private static final String operators = "+-*/%=&|^~!<>?:.";
        private static final String punctuation = "(){}[],.:;@";

        public PythonSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.TYPE, ContextCompat.getColor(context, R.color.type_color));

            // 初始化Python关键字
            initKeywords();
        }

        private void initKeywords() {
            // Python关键字
            for (String keyword : PYTHON_KEYWORDS) {
                keywords.put(keyword, HighlightType.KEYWORD);
            }
            for (String builtin : PYTHON_BUILTIN_FUNCTIONS) {
                keywords.put(builtin, HighlightType.TYPE);
            }
            for (String builtin : PYTHON_TYPE_KEYWORDS) {
                keywords.put(builtin, HighlightType.TYPE);
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // 跳过空格
                if (Character.isWhitespace(ch)) {
                    i++;
                    continue;
                }

                // 检查是否在三引号字符串中
                if (endState.state == 1) {
                    // 在三引号字符串中
                    int tripleQuoteEnd = findTripleQuoteEndInString(line, i, endState.bracketDepth);
                    if (tripleQuoteEnd > i) {
                        // 找到结束的三引号
                        info.spans.add(new HighlightSpan(i, tripleQuoteEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = tripleQuoteEnd;
                        endState.state = 0; // 退出三引号状态
                        endState.bracketDepth = 0;
                    } else {
                        // 未找到结束的三引号，整行都是字符串
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = n;
                    }
                    continue;
                }

                // 检查是否在普通字符串中
                if (endState.inString) {
                    int stringEnd = findStringEnd(line, i, endState.bracketDepth);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    // 检查字符串是否结束
                    if (i > 0 && i <= n) {
                        if ((endState.bracketDepth == 1 && line.charAt(i - 1) == '\'') ||
                                (endState.bracketDepth == 2 && line.charAt(i - 1) == '"')) {
                            endState.inString = false;
                            endState.bracketDepth = 0;
                        }
                    }
                    continue;
                }

                // 正常模式
                if (ch == '#') {
                    // 单行注释
                    info.spans.add(new HighlightSpan(i, n,
                            HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                    i = n;
                } else if (ch == '\'' && i + 2 < n && line.charAt(i + 1) == '\'' && line.charAt(i + 2) == '\'') {
                    // 三单引号字符串开始
                    int tripleQuoteEnd = findTripleQuoteEnd(line, i, 3);
                    if (tripleQuoteEnd > i) {
                        // 在同一行内找到了结束的三引号
                        info.spans.add(new HighlightSpan(i, tripleQuoteEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = tripleQuoteEnd;
                    } else {
                        // 未找到结束的三引号，进入三引号字符串状态
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = n;
                        endState.state = 1; // 标记为在三引号字符串中
                        endState.bracketDepth = 3; // 三单引号
                    }
                } else if (ch == '"' && i + 2 < n && line.charAt(i + 1) == '"' && line.charAt(i + 2) == '"') {
                    // 三双引号字符串开始
                    int tripleQuoteEnd = findTripleQuoteEnd(line, i, 4);
                    if (tripleQuoteEnd > i) {
                        // 在同一行内找到了结束的三引号
                        info.spans.add(new HighlightSpan(i, tripleQuoteEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = tripleQuoteEnd;
                    } else {
                        // 未找到结束的三引号，进入三引号字符串状态
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = n;
                        endState.state = 1; // 标记为在三引号字符串中
                        endState.bracketDepth = 4; // 三双引号
                    }
                } else if (ch == '\'') {
                    // 单引号字符串
                    int stringEnd = findStringEnd(line, i, 1);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i <= 0 || i > n || line.charAt(i - 1) != '\'') {
                        endState.inString = true;
                        endState.bracketDepth = 1; // 单引号
                    }
                } else if (ch == '"') {
                    // 双引号字符串
                    int stringEnd = findStringEnd(line, i, 2);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i <= 0 || i > n || line.charAt(i - 1) != '"') {
                        endState.inString = true;
                        endState.bracketDepth = 2; // 双引号
                    }
                } else if (Character.isDigit(ch) || (ch == '.' && i + 1 < n
                        && Character.isDigit(line.charAt(i + 1)))) {
                    // 数字
                    int numEnd = findNumberEnd(line, i);
                    info.spans.add(new HighlightSpan(i, numEnd,
                            HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                    i = numEnd;
                } else if (ch == '0' && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (next == 'x' || next == 'X' || next == 'o' || next == 'O' || next == 'b' || next == 'B') {
                        // 十六进制、八进制、二进制数字
                        int numEnd = findNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, numEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = numEnd;
                    } else {
                        // 普通数字
                        int numEnd = findNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, numEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = numEnd;
                    }
                } else if (Character.isJavaIdentifierStart(ch)) {
                    // 标识符
                    int idEnd = findIdentifierEnd(line, i);
                    String word = line.substring(i, idEnd);

                    HighlightType type = keywords.get(word);
                    if (type != null) {
                        info.spans.add(new HighlightSpan(i, idEnd, type, colorMap.get(type)));
                    } else {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    i = idEnd;
                } else if (operators.indexOf(ch) >= 0) {
                    // 运算符
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                } else if (punctuation.indexOf(ch) >= 0) {
                    // 标点符号
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));

                    // 更新括号深度
                    if (ch == '(' || ch == '[' || ch == '{') {
                        endState.bracketDepth++;
                    } else if (ch == ')' || ch == ']' || ch == '}') {
                        endState.bracketDepth = Math.max(0, endState.bracketDepth - 1);
                    }
                    i++;
                } else {
                    // 其他字符
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }
            }

            return new Pair<>(info, endState);
        }

        // 查找三引号字符串结束位置（从三引号开始位置查找）
        private int findTripleQuoteEnd(String line, int start, int quoteType) {
            int i = start + 3; // 跳过开头的三个引号
            int n = line.length();
            char quoteChar = (quoteType == 3) ? '\'' : '"';

            while (i + 2 < n) {
                // 检查是否出现三个连续的引号
                if (line.charAt(i) == quoteChar && line.charAt(i + 1) == quoteChar && line.charAt(i + 2) == quoteChar) {
                    return i + 3; // 返回结束位置
                }
                i++;
            }

            return -1; // 未找到结束的三引号
        }

        // 在三引号字符串中查找结束位置
        private int findTripleQuoteEndInString(String line, int start, int quoteType) {
            int i = start;
            int n = line.length();
            char quoteChar = (quoteType == 3) ? '\'' : '"';

            while (i + 2 < n) {
                // 检查是否出现三个连续的引号
                if (line.charAt(i) == quoteChar && line.charAt(i + 1) == quoteChar && line.charAt(i + 2) == quoteChar) {
                    return i + 3; // 返回结束位置
                }
                i++;
            }

            return -1; // 未找到结束的三引号
        }

        // 查找普通字符串结束位置
        private int findStringEnd(String line, int start, int quoteType) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;
            char quoteChar = (quoteType == 1) ? '\'' : '"';

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == quoteChar) {
                    return i + 1; // 返回结束位置（包括引号）
                } else {
                    i++;
                }
            }

            return n; // 未找到结束引号
        }

        private int findNumberEnd(String line, int start) {
            int i = start;
            int n = line.length();
            boolean hasDot = false;
            boolean hasExponent = false;

            // 检查前缀
            if (i + 1 < n) {
                char ch1 = line.charAt(i);
                char ch2 = line.charAt(i + 1);

                if (ch1 == '0' && (ch2 == 'x' || ch2 == 'X')) {
                    // 十六进制
                    i += 2;
                    while (i < n) {
                        char ch = line.charAt(i);
                        if (Character.isDigit(ch) || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F')) {
                            i++;
                        } else {
                            break;
                        }
                    }
                    return i;
                } else if (ch1 == '0' && (ch2 == 'o' || ch2 == 'O')) {
                    // 八进制
                    i += 2;
                    while (i < n && line.charAt(i) >= '0' && line.charAt(i) <= '7') {
                        i++;
                    }
                    return i;
                } else if (ch1 == '0' && (ch2 == 'b' || ch2 == 'B')) {
                    // 二进制
                    i += 2;
                    while (i < n && (line.charAt(i) == '0' || line.charAt(i) == '1')) {
                        i++;
                    }
                    return i;
                }
            }

            // 十进制数字
            while (i < n) {
                char ch = line.charAt(i);

                if (Character.isDigit(ch)) {
                    i++;
                } else if (ch == '.' && !hasDot && i + 1 < n && Character.isDigit(line.charAt(i + 1))) {
                    hasDot = true;
                    i++;
                } else if ((ch == 'e' || ch == 'E') && !hasExponent && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (Character.isDigit(next) || ((next == '+' || next == '-')
                            && i + 2 < n && Character.isDigit(line.charAt(i + 2)))) {
                        hasExponent = true;
                        i += (next == '+' || next == '-') ? 3 : 2;
                    } else {
                        break;
                    }
                } else if (ch == 'j' || ch == 'J') {
                    // 复数
                    i++;
                    break;
                } else {
                    break;
                }
            }

            return i;
        }

        private int findIdentifierEnd(String line, int start) {
            int i = start;
            while (i < line.length() && (Character.isJavaIdentifierPart(line.charAt(i)) || line.charAt(i) == '_')) {
                i++;
            }
            return i;
        }

        @Override
        public String getName() {
            return "Python";
        }
    }

    /**
     * JSON语法分析器
     */
    public static class JsonSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> constants = new HashMap<>();

        // 上一个 token 类型编码（用于 state 高16位）
        private static final int TOKEN_NONE = 0;
        private static final int TOKEN_LEFT_BRACE = 1;      // {
        private static final int TOKEN_LEFT_BRACKET = 2;    // [
        private static final int TOKEN_COLON = 3;           // :
        private static final int TOKEN_COMMA = 4;           // ,
        private static final int TOKEN_VALUE = 5;           // 值结束（字符串/数字/关键字）

        public JsonSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.KEY, ContextCompat.getColor(context, R.color.key_color));
            initConstants();
        }

        private void initConstants() {
            constants.put("true", HighlightType.KEYWORD);
            constants.put("false", HighlightType.KEYWORD);
            constants.put("null", HighlightType.KEYWORD);
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            // 从 startState 解析出栈、上一个 token、深度
            int stack = endState.state & 0xFFFF;          // 低16位：括号栈（每1位：0=对象，1=数组）
            int prevToken = (endState.state >> 16) & 0xFFFF; // 高16位：上一个 token
            int depth = endState.bracketDepth;            // 栈深度
            boolean inString = endState.inString;
            // inChar 在 JSON 中未使用

            int i = 0;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // 跳过空白字符（但空白本身也会作为普通文本加入高亮？我们保留原逻辑：空白不生成高亮片段，但为了简单，我们将其作为普通字符处理）
                if (Character.isWhitespace(ch)) {
                    i++;
                    continue;
                }

                if (inString) {
                    // 处理字符串内容
                    int stringEnd = findStringEnd(line, i);
                    info.spans.add(new HighlightSpan(i, stringEnd, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;
                    // 检查字符串是否在本行结束
                    if (i > 0 && i <= n && line.charAt(i - 1) == '"') {
                        inString = false;
                        prevToken = TOKEN_VALUE; // 字符串结束，标记为值
                    }
                    continue;
                }

                // 正常模式
                switch (ch) {
                    case '"': {
                        // 字符串开始
                        int stringEnd = findStringEnd(line, i);
                        // 判断是键还是值
                        HighlightType type = HighlightType.STRING;
                        if (depth > 0) {
                            int topType = (stack >> (depth - 1)) & 1; // 0=对象, 1=数组
                            if (topType == 0 && (prevToken == TOKEN_LEFT_BRACE || prevToken == TOKEN_COMMA)) {
                                type = HighlightType.KEY; // 对象内且前一个是 { 或 , 则为键
                            }
                        }
                        info.spans.add(new HighlightSpan(i, stringEnd, type, colorMap.get(type)));
                        i = stringEnd;
                        if (i > 0 && i <= n && line.charAt(i - 1) == '"') {
                            // 字符串正常结束
                            if (type == HighlightType.KEY) {
                                prevToken = TOKEN_VALUE; // 键结束，期望冒号
                            } else {
                                prevToken = TOKEN_VALUE; // 值结束
                            }
                        } else {
                            inString = true; // 跨行字符串
                        }
                        break;
                    }
                    case ':': {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        prevToken = TOKEN_COLON;
                        break;
                    }
                    case ',': {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        prevToken = TOKEN_COMMA;
                        break;
                    }
                    case '{': {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        // 入栈：类型0（对象）
                        stack |= (0); // 将新类型放在当前最高位
                        depth++;
                        prevToken = TOKEN_LEFT_BRACE;
                        break;
                    }
                    case '}': {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        // 出栈：确保栈顶是对象
                        if (depth > 0) {
                            int topType = (stack >> (depth - 1)) & 1;
                            if (topType == 0) {
                                depth--;
                                stack &= (1 << depth) - 1; // 保留低 depth 位
                            }
                        }
                        prevToken = TOKEN_VALUE; // 对象结束视为一个值结束
                        break;
                    }
                    case '[': {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        // 入栈：类型1（数组）
                        stack |= (1 << depth);
                        depth++;
                        prevToken = TOKEN_LEFT_BRACKET;
                        break;
                    }
                    case ']': {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        // 出栈：确保栈顶是数组
                        if (depth > 0) {
                            int topType = (stack >> (depth - 1)) & 1;
                            if (topType == 1) {
                                depth--;
                                stack &= (1 << depth) - 1;
                            }
                        }
                        prevToken = TOKEN_VALUE; // 数组结束视为一个值结束
                        break;
                    }
                    default:
                        // 处理数字、关键字等
                        if (Character.isDigit(ch) || ch == '-' || (ch == '.' && i + 1 < n && Character.isDigit(line.charAt(i + 1)))) {
                            int numEnd = findNumberEnd(line, i);
                            info.spans.add(new HighlightSpan(i, numEnd, HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                            i = numEnd;
                            prevToken = TOKEN_VALUE;
                        } else if (Character.isLetter(ch)) {
                            int wordEnd = findWordEnd(line, i);
                            String word = line.substring(i, wordEnd);
                            HighlightType type = constants.get(word.toLowerCase());
                            if (type != null) {
                                info.spans.add(new HighlightSpan(i, wordEnd, type, colorMap.get(type)));
                            } else {
                                info.spans.add(new HighlightSpan(i, wordEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            }
                            i = wordEnd;
                            prevToken = TOKEN_VALUE;
                        } else {
                            // 其他字符（如运算符、标点）当作普通文本
                            info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i++;
                        }
                        break;
                }
            }

            // 将更新后的栈、prevToken、深度编码回 endState
            endState.state = (prevToken << 16) | (stack & 0xFFFF);
            endState.bracketDepth = depth;
            endState.inString = inString;
            // inChar 保持原样（未使用）
            return new Pair<>(info, endState);
        }

        private int findStringEnd(String line, int start) {
            int i = start + 1; // 跳过开头的引号
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '"') {
                    return i + 1; // 包括结束引号
                } else {
                    i++;
                }
            }
            return n; // 未找到结束引号
        }

        private int findNumberEnd(String line, int start) {
            int i = start;
            int n = line.length();

            if (i < n && line.charAt(i) == '-') i++;
            while (i < n && Character.isDigit(line.charAt(i))) i++;
            if (i < n && line.charAt(i) == '.') {
                i++;
                while (i < n && Character.isDigit(line.charAt(i))) i++;
            }
            if (i < n && (line.charAt(i) == 'e' || line.charAt(i) == 'E')) {
                i++;
                if (i < n && (line.charAt(i) == '+' || line.charAt(i) == '-')) i++;
                while (i < n && Character.isDigit(line.charAt(i))) i++;
            }
            return i;
        }

        private int findWordEnd(String line, int start) {
            int i = start;
            while (i < line.length() && Character.isLetter(line.charAt(i))) i++;
            return i;
        }

        @Override
        public String getName() {
            return "JSON";
        }
    }

    /**
     * Javascript语法分析器
     */
    public static class JavascriptSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> keywords = new HashMap<>();
        private static final String operators = "+-*/%=&|^~!<>?:.";
        private static final String punctuation = "(){}[],.:;@";

        public JavascriptSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.CHARACTER, ContextCompat.getColor(context, R.color.character_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.TYPE, ContextCompat.getColor(context, R.color.type_color));
            colorMap.put(HighlightType.REGEX, ContextCompat.getColor(context, R.color.regex_color));

            // 初始化JavaScript关键字
            initKeywords();
        }

        private void initKeywords() {
            // JavaScript关键字
            for (String keyword : JAVASCRIPT_KEYWORDS) {
                keywords.put(keyword, HighlightType.KEYWORD);
            }

            // JavaScript内置对象和类型
            for (String type : JAVASCRIPT_BUILTIN_OBJECTS) {
                keywords.put(type, HighlightType.TYPE);
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // 跳过空格
                if (Character.isWhitespace(ch)) {
                    i++;
                    continue;
                }

                // 检查是否在字符串中
                if (endState.inString) {
                    if (endState.state == 1) {
                        // 在模板字符串中，寻找结束反引号
                        int templateEnd = findTemplateStringEndFromState(line, i);
                        if (templateEnd > i) {
                            // 找到结束反引号，标记到结束位置
                            info.spans.add(new HighlightSpan(i, templateEnd,
                                    HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                            i = templateEnd;
                            // 退出模板字符串状态
                            endState.inString = false;
                            endState.state = 0;
                            // 继续处理后续内容，不要return或break
                        } else {
                            // 未找到结束反引号，整行都是模板字符串
                            info.spans.add(new HighlightSpan(i, n,
                                    HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                            i = n;
                            // 保持模板字符串状态
                        }
                        continue;
                    } else {
                        // 在普通字符串中
                        int stringEnd = findStringEnd(line, i, endState.bracketDepth);
                        info.spans.add(new HighlightSpan(i, stringEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = stringEnd;

                        if (i > 0 && i <= n) {
                            if (endState.bracketDepth == 1 && line.charAt(i - 1) == '\'') {
                                endState.inString = false;
                                endState.bracketDepth = 0;
                            } else if (endState.bracketDepth == 2 && line.charAt(i - 1) == '"') {
                                endState.inString = false;
                                endState.bracketDepth = 0;
                            }
                        }
                        continue;
                    }
                }

                // 检查是否在多行注释中
                if (endState.state == 2) {
                    int commentEnd = findMultiLineCommentEnd(line, i);
                    if (commentEnd > i) {
                        info.spans.add(new HighlightSpan(i, commentEnd,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = commentEnd;
                        endState.state = 0;
                    } else {
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                    }
                    continue;
                }

                // 检查是否在正则表达式中
                if (endState.state == 3) {
                    int regexEnd = findRegexEnd(line, i);
                    info.spans.add(new HighlightSpan(i, regexEnd,
                            HighlightType.REGEX, colorMap.get(HighlightType.REGEX)));
                    i = regexEnd;
                    endState.state = 0;
                    continue;
                }

                // 正常模式
                if (ch == '/' && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (next == '/') {
                        // 单行注释
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                    } else if (next == '*') {
                        // 多行注释开始
                        int commentEnd = findMultiLineCommentEnd(line, i);
                        if (commentEnd > i) {
                            info.spans.add(new HighlightSpan(i, commentEnd,
                                    HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = commentEnd;
                        } else {
                            info.spans.add(new HighlightSpan(i, n,
                                    HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = n;
                            endState.state = 2; // 在多行注释中
                        }
                    } else if (isRegexStart(line, i)) {
                        // 正则表达式开始
                        int regexEnd = findRegexEnd(line, i);
                        info.spans.add(new HighlightSpan(i, regexEnd,
                                HighlightType.REGEX, colorMap.get(HighlightType.REGEX)));
                        i = regexEnd;
                    } else {
                        // 除法运算符
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                } else if (ch == '\'') {
                    // 单引号字符串
                    int stringEnd = findStringEnd(line, i, 1);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i <= 0 || i > n || line.charAt(i - 1) != '\'') {
                        endState.inString = true;
                        endState.bracketDepth = 1;
                    }
                } else if (ch == '"') {
                    // 双引号字符串
                    int stringEnd = findStringEnd(line, i, 2);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i <= 0 || i > n || line.charAt(i - 1) != '"') {
                        endState.inString = true;
                        endState.bracketDepth = 2;
                    }
                } else if (ch == '`') {
                    // 模板字符串开始
                    int templateEnd = findTemplateStringEnd(line, i);
                    if (templateEnd > i) {
                        // 在同一行内找到了结束的反引号
                        info.spans.add(new HighlightSpan(i, templateEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = templateEnd;
                        // 不设置inString，因为字符串已结束
                    } else {
                        // 未找到结束的反引号，进入模板字符串状态
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = n;
                        endState.inString = true;
                        endState.state = 1; // 标记为在模板字符串中
                    }
                } else if (Character.isDigit(ch) || (ch == '.' && i + 1 < n && Character.isDigit(line.charAt(i + 1)))) {
                    // 数字
                    int numEnd = findNumberEnd(line, i);
                    info.spans.add(new HighlightSpan(i, numEnd, HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                    i = numEnd;
                } else if (ch == '0' && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (next == 'x' || next == 'X' || next == 'o' || next == 'O'
                            || next == 'b' || next == 'B') {
                        // 十六进制、八进制、二进制数字
                        int numEnd = findNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, numEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = numEnd;
                    } else {
                        // 普通数字
                        int numEnd = findNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, numEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = numEnd;
                    }
                } else if (Character.isJavaIdentifierStart(ch)) {
                    // 标识符
                    int idEnd = findIdentifierEnd(line, i);
                    String word = line.substring(i, idEnd);

                    HighlightType type = keywords.get(word);
                    if (type != null) {
                        info.spans.add(new HighlightSpan(i, idEnd, type, colorMap.get(type)));
                    } else {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    i = idEnd;
                } else if (operators.indexOf(ch) >= 0) {
                    // 运算符
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                } else if (punctuation.indexOf(ch) >= 0) {
                    // 标点符号
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));

                    // 更新括号深度
                    if (ch == '(' || ch == '[' || ch == '{') {
                        endState.bracketDepth++;
                    } else if (ch == ')' || ch == ']' || ch == '}') {
                        endState.bracketDepth = Math.max(0, endState.bracketDepth - 1);
                    }
                    i++;
                } else {
                    // 其他字符
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }
            }

            return new Pair<>(info, endState);
        }

        // 辅助方法
        private int findStringEnd(String line, int start, int quoteType) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;
            char quoteChar = (quoteType == 1) ? '\'' : '"';

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == quoteChar) {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        // 从模板字符串状态中查找结束反引号
        private int findTemplateStringEndFromState(String line, int start) {
            int i = start;
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '`') {
                    return i + 1; // 返回结束位置
                } else if (ch == '$' && i + 1 < n && line.charAt(i + 1) == '{') {
                    // 模板字符串中的表达式，跳过
                    i += 2;
                    // 查找匹配的 }
                    int braceCount = 1;
                    while (i < n && braceCount > 0) {
                        char c = line.charAt(i);
                        if (c == '{') {
                            braceCount++;
                        } else if (c == '}') {
                            braceCount--;
                        } else if (c == '\\') {
                            i++; // 跳过转义字符
                        }
                        i++;
                    }
                } else {
                    i++;
                }
            }

            return -1; // 未找到结束反引号
        }

        // 正常的模板字符串结束查找方法（从开始位置）
        private int findTemplateStringEnd(String line, int start) {
            int i = start + 1; // 跳过开头的反引号
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '`') {
                    return i + 1; // 返回结束位置
                } else if (ch == '$' && i + 1 < n && line.charAt(i + 1) == '{') {
                    // 模板字符串中的表达式，跳过
                    i += 2;
                    // 查找匹配的 }
                    int braceCount = 1;
                    while (i < n && braceCount > 0) {
                        char c = line.charAt(i);
                        if (c == '{') {
                            braceCount++;
                        } else if (c == '}') {
                            braceCount--;
                        } else if (c == '\\') {
                            i++; // 跳过转义字符
                        }
                        i++;
                    }
                } else {
                    i++;
                }
            }

            return -1; // 未找到结束反引号
        }

        private int findMultiLineCommentEnd(String line, int start) {
            int i = start;
            int n = line.length();

            // 如果是多行注释开始
            if (i + 1 < n && line.charAt(i) == '/' && line.charAt(i + 1) == '*') {
                i += 2;
            }

            while (i + 1 < n) {
                if (line.charAt(i) == '*' && line.charAt(i + 1) == '/') {
                    return i + 2;
                }
                i++;
            }

            return -1;
        }

        private boolean isRegexStart(String text, int position) {
            if (position <= 0) {
                // 文本开头的 '/' 可能是正则表达式
                return true;
            }

            // 向前查找前一个非空白字符
            int prevIndex = position - 1;
            while (prevIndex >= 0 && Character.isWhitespace(text.charAt(prevIndex))) {
                prevIndex--;
            }

            if (prevIndex < 0) {
                // 如果前面只有空白，可能是正则表达式
                return true;
            }

            char prevChar = text.charAt(prevIndex);

            // 正则表达式不能出现在这些字符之后：
            // 1. 标识符字符（字母、数字、下划线、$）
            // 2. 右括号、右方括号、右花括号
            // 3. 字符串、数字等字面量的结束
            if (Character.isLetterOrDigit(prevChar) ||
                    prevChar == '_' || prevChar == '$' ||
                    prevChar == ')' || prevChar == ']' || prevChar == '}' ||
                    prevChar == '"' || prevChar == '\'' || prevChar == '`') {
                return false;
            }

            // 检查是否是关键字后的正则表达式
            if (Character.isLetter(prevChar)) {
                // 向前查找整个单词
                int wordStart = prevIndex;
                while (wordStart > 0 &&
                        (Character.isLetterOrDigit(text.charAt(wordStart - 1)) ||
                                text.charAt(wordStart - 1) == '_' ||
                                text.charAt(wordStart - 1) == '$')) {
                    wordStart--;
                }

                String word = text.substring(wordStart, prevIndex + 1);
                String[] regexKeywords = {"return", "case", "typeof", "instanceof", "void", "delete", "throw", "in", "of", "yield", "await", "new"};

                for (String keyword : regexKeywords) {
                    if (word.equals(keyword)) {
                        return true;
                    }
                }

                return false;
            }

            // 这些字符后可能跟正则表达式：
            // ( [ { = , : ? ! > < & | ^ ~ % * + - ;
            return prevChar == '(' || prevChar == '[' || prevChar == '{' ||
                    prevChar == '=' || prevChar == ',' || prevChar == ':' ||
                    prevChar == '?' || prevChar == '!' || prevChar == '>' ||
                    prevChar == '<' || prevChar == '&' || prevChar == '|' ||
                    prevChar == '^' || prevChar == '~' || prevChar == '%' ||
                    prevChar == '*' || prevChar == '+' || prevChar == '-' ||
                    prevChar == ';';
        }

        private int findRegexEnd(String line, int start) {
            int i = start + 1; // 跳过开头的/
            int n = line.length();
            boolean escaped = false;
            boolean inCharClass = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '[') {
                    inCharClass = true;
                    i++;
                } else if (ch == ']') {
                    inCharClass = false;
                    i++;
                } else if (ch == '/' && !inCharClass) {
                    // 正则表达式结束
                    i++; // 跳过结束的/

                    // 处理正则表达式标志
                    while (i < n) {
                        char flag = line.charAt(i);
                        if (Character.isLetter(flag)) {
                            i++;
                        } else {
                            break;
                        }
                    }
                    return i;
                } else {
                    i++;
                }
            }

            return n;
        }

        private int findNumberEnd(String line, int start) {
            int i = start;
            int n = line.length();

            // 检查前缀
            if (i + 1 < n) {
                char ch1 = line.charAt(i);
                char ch2 = line.charAt(i + 1);

                if (ch1 == '0' && (ch2 == 'x' || ch2 == 'X')) {
                    // 十六进制
                    i += 2;
                    while (i < n) {
                        char ch = line.charAt(i);
                        if (Character.isDigit(ch) || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F')) {
                            i++;
                        } else {
                            break;
                        }
                    }
                    return i;
                } else if (ch1 == '0' && (ch2 == 'o' || ch2 == 'O')) {
                    // 八进制
                    i += 2;
                    while (i < n && line.charAt(i) >= '0' && line.charAt(i) <= '7') {
                        i++;
                    }
                    return i;
                } else if (ch1 == '0' && (ch2 == 'b' || ch2 == 'B')) {
                    // 二进制
                    i += 2;
                    while (i < n && (line.charAt(i) == '0' || line.charAt(i) == '1')) {
                        i++;
                    }
                    return i;
                }
            }

            // 十进制数字
            boolean hasDot = false;
            boolean hasExponent = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (Character.isDigit(ch)) {
                    i++;
                } else if (ch == '.' && !hasDot && i + 1 < n &&
                        (Character.isDigit(line.charAt(i + 1)) || line.charAt(i + 1) == '.')) {
                    hasDot = true;
                    i++;
                } else if ((ch == 'e' || ch == 'E') && !hasExponent && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (Character.isDigit(next) || ((next == '+' || next == '-')
                            && i + 2 < n && Character.isDigit(line.charAt(i + 2)))) {
                        hasExponent = true;
                        i += (next == '+' || next == '-') ? 3 : 2;
                    } else {
                        break;
                    }
                } else {
                    break;
                }
            }

            return i;
        }

        private int findIdentifierEnd(String line, int start) {
            int i = start;
            while (i < line.length() && (Character.isJavaIdentifierPart(line.charAt(i)) || line.charAt(i) == '$')) {
                i++;
            }
            return i;
        }

        @Override
        public String getName() {
            return "JavaScript";
        }
    }

    /**
     * CSS语法分析器
     */
    public static class CssSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> keywords = new HashMap<>();
        private final Set<String> pseudoClasses = new HashSet<>();
        private final Set<String> pseudoElements = new HashSet<>();
        private static final String operators = "+-*/%=";
        private static final String punctuation = "{}[],:;()>~+^$|.#@";

        public CssSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color)); // 属性名颜色
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.TYPE, ContextCompat.getColor(context, R.color.type_color)); // 类型颜色
            colorMap.put(HighlightType.UNIT, ContextCompat.getColor(context, R.color.unit_color)); // 单位颜色
            colorMap.put(HighlightType.PROPERTY, ContextCompat.getColor(context, R.color.property_color)); // 属性值颜色

            // 初始化CSS关键字和属性
            initKeywords();
            initPseudoClassesAndElements();
        }

        private void initKeywords() {
            // CSS属性值关键字 - 使用PROPERTY类型
            for (String keyword : CSS_KEYWORDS) {
                keywords.put(keyword.toLowerCase(), HighlightType.PROPERTY); // 属性值使用PROPERTY类型
            }

            // CSS单位 - 使用UNIT类型
            for (String unit : CSS_UNITS) {
                keywords.put(unit.toLowerCase(), HighlightType.UNIT);
            }
        }

        private void initPseudoClassesAndElements() {
            // 伪类
            String[] pseudoClassesArray = {
                    "active", "checked", "default", "disabled", "empty", "enabled",
                    "first-child", "first-of-type", "focus", "focus-within", "hover",
                    "in-range", "indeterminate", "invalid", "last-child", "last-of-type",
                    "link", "only-child", "only-of-type", "optional", "out-of-range",
                    "read-only", "read-write", "required", "root", "scope", "target",
                    "valid", "visited",
                    // 结构伪类
                    "nth-child", "nth-last-child", "nth-of-type", "nth-last-of-type",
                    // 语言伪类
                    "lang", "dir",
                    // 用户操作伪类
                    "any-link", "local-link", "target-within", "user-invalid"
            };

            for (String pseudo : pseudoClassesArray) {
                pseudoClasses.add(pseudo.toLowerCase());
            }

            // 伪元素
            String[] pseudoElementsArray = {
                    "after", "before", "first-letter", "first-line", "selection",
                    "backdrop", "placeholder", "marker", "spelling-error", "grammar-error"
            };

            for (String pseudo : pseudoElementsArray) {
                pseudoElements.add(pseudo.toLowerCase());
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // 跳过空格
                if (Character.isWhitespace(ch)) {
                    i++;
                    continue;
                }

                // 检查是否在字符串中
                if (endState.inString) {
                    int stringEnd = findStringEnd(line, i, endState.bracketDepth);
                    info.spans.add(new HighlightSpan(i, stringEnd, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i > 0 && i <= n) {
                        if ((endState.bracketDepth == 1 && line.charAt(i - 1) == '\'') ||
                                (endState.bracketDepth == 2 && line.charAt(i - 1) == '"')) {
                            endState.inString = false;
                            endState.bracketDepth = 0;
                        }
                    }
                    continue;
                }

                // 检查是否在多行注释中
                if (endState.state == 1) {
                    int commentEnd = findMultiLineCommentEnd(line, i, false);
                    if (commentEnd > i) {
                        info.spans.add(new HighlightSpan(i, commentEnd, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = commentEnd;
                        endState.state = 0;
                    } else {
                        info.spans.add(new HighlightSpan(i, n, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                    }
                    continue;
                }

                // 检查是否在URL或函数中
                if (endState.state == 2) {
                    int funcEnd = findFunctionEnd(line, i);
                    info.spans.add(new HighlightSpan(i, funcEnd, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = funcEnd + 1;
                    endState.state = 0;
                    continue;
                }

                // 正常模式
                if (ch == '/' && i + 1 < n && line.charAt(i + 1) == '*') {
                    // 多行注释开始
                    int commentEnd = findMultiLineCommentEnd(line, i, true);
                    if (commentEnd > i) {
                        info.spans.add(new HighlightSpan(i, commentEnd, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = commentEnd;
                    } else {
                        info.spans.add(new HighlightSpan(i, n, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                        endState.state = 1; // 在多行注释中
                    }
                } else if (ch == '\'' || ch == '"') {
                    // 字符串
                    int quoteType = (ch == '\'') ? 1 : 2;
                    int stringEnd = findStringEnd(line, i, quoteType);
                    info.spans.add(new HighlightSpan(i, stringEnd, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i > 0 && i <= n) {
                        if ((quoteType != 1 || line.charAt(i - 1) != '\'') && (quoteType != 2 || line.charAt(i - 1) != '"')) {
                            endState.inString = true;
                            endState.bracketDepth = quoteType;
                        }
                    }
                } else if (ch == '{') {
                    // 规则块开始
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                    endState.bracketDepth++; // 进入规则块
                } else if (ch == '}') {
                    // 规则块结束
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                    endState.bracketDepth = Math.max(0, endState.bracketDepth - 1); // 退出规则块
                } else if (Character.isDigit(ch) || (ch == '.' && i + 1 < n
                        && Character.isDigit(line.charAt(i + 1))) ||
                        (ch == '-' && i + 1 < n && Character.isDigit(line.charAt(i + 1)))) {
                    // 数字（包括负数和小数）
                    int numEnd = findCssNumberEnd(line, i);

                    // 检查是否有单位
                    int unitEnd = numEnd;
                    while (unitEnd < n && Character.isLetterOrDigit(line.charAt(unitEnd))) {
                        unitEnd++;
                    }

                    info.spans.add(new HighlightSpan(i, numEnd, HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));

                    // 如果有单位，检查是否是已知单位
                    if (unitEnd > numEnd) {
                        String unit = line.substring(numEnd, unitEnd).toLowerCase();
                        if (keywords.containsKey(unit) && endState.bracketDepth > 0) {
                            // 使用UNIT类型
                            info.spans.add(new HighlightSpan(numEnd, unitEnd, HighlightType.UNIT, colorMap.get(HighlightType.UNIT)));
                        } else {
                            info.spans.add(new HighlightSpan(numEnd, unitEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        }
                        i = unitEnd;
                    } else {
                        i = numEnd;
                    }
                } else if (ch == 'u' && i + 3 < n && line.charAt(i + 1) == 'r' &&
                        line.charAt(i + 2) == 'l' && line.charAt(i + 3) == '(') {
                    // URL函数
                    info.spans.add(new HighlightSpan(i, i + 3, HighlightType.TYPE, colorMap.get(HighlightType.TYPE)));
                    info.spans.add(new HighlightSpan(i + 3, i + 4, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i += 4;

                    // 进入URL函数状态
                    endState.state = 2;
                } else if (ch == '#' && i + 1 < n) {
                    // 十六进制颜色或ID选择器
                    if (isHexColor(line, i, n)) {
                        int colorEnd = findHexColorEnd(line, i);
                        info.spans.add(new HighlightSpan(i, colorEnd, HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = colorEnd;
                    } else {
                        // ID选择器
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;

                        // ID名称
                        int idEnd = findIdentifierEnd(line, i);
                        info.spans.add(new HighlightSpan(i, idEnd, HighlightType.TYPE, colorMap.get(HighlightType.TYPE)));
                        i = idEnd;
                    }
                } else if (ch == '.' && i + 1 < n && Character.isJavaIdentifierStart(line.charAt(i + 1))) {
                    // 类选择器
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;

                    int classEnd = findIdentifierEnd(line, i);
                    info.spans.add(new HighlightSpan(i, classEnd, HighlightType.TYPE, colorMap.get(HighlightType.TYPE)));
                    i = classEnd;
                } else if (ch == ':' && i + 1 < n) {
                    // 伪类或伪元素
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;

                    // 检查是否是双冒号伪元素
                    if (i < n && line.charAt(i) == ':') {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }

                    int pseudoEnd = findIdentifierEnd(line, i);
                    if (pseudoEnd > i) {
                        String pseudo = line.substring(i, pseudoEnd).toLowerCase();

                        // 检查是否是伪类或伪元素
                        if (pseudoClasses.contains(pseudo) || pseudoElements.contains(pseudo)) {
                            info.spans.add(new HighlightSpan(i, pseudoEnd, HighlightType.TYPE, colorMap.get(HighlightType.TYPE)));
                        } else {
                            info.spans.add(new HighlightSpan(i, pseudoEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        }
                        i = pseudoEnd;
                    }
                } else if (ch == '@' && i + 1 < n && Character.isJavaIdentifierStart(line.charAt(i + 1))) {
                    // @规则
                    int atEnd = findIdentifierEnd(line, i + 1);
                    String atRule = line.substring(i + 1, atEnd).toLowerCase();

                    if (isAtRule(atRule)) {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        info.spans.add(new HighlightSpan(i + 1, atEnd, HighlightType.KEYWORD, colorMap.get(HighlightType.KEYWORD)));
                    } else {
                        info.spans.add(new HighlightSpan(i, atEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    i = atEnd;
                } else if (Character.isJavaIdentifierStart(ch) || ch == '-') {
                    // 标识符（可能是属性名、属性值、选择器等）
                    int idEnd = findIdentifierEnd(line, i);

                    // 关键优化：检查是否在规则块内，并且这个标识符后面是冒号（跳过空白）
                    if (endState.bracketDepth > 0) {
                        // 跳过标识符后面的空白
                        int tempIndex = idEnd;
                        while (tempIndex < n && Character.isWhitespace(line.charAt(tempIndex))) {
                            tempIndex++;
                        }

                        // 如果后面是冒号，说明这是一个属性名
                        if (tempIndex < n && line.charAt(tempIndex) == ':') {
                            // 这是一个属性名（无论是否在预定义列表中）
                            info.spans.add(new HighlightSpan(i, idEnd, HighlightType.KEYWORD, colorMap.get(HighlightType.KEYWORD)));
                            i = tempIndex + 1; // 与 else if (ch == ':' && i + 1 < n)块冲突，直接跳过:从下一个位置继续解析
                            continue;
                        }
                    }

                    String word = line.substring(i, idEnd).toLowerCase();

                    // 检查是否是CSS属性名
                    if (keywords.containsKey(word) && endState.bracketDepth > 0) {
                        // 检查是否是CSS属性值或单位
                        HighlightType keywordType = keywords.get(word);
                        info.spans.add(new HighlightSpan(i, idEnd, keywordType, colorMap.get(keywordType)));
                    } else {
                        // 普通标识符
                        info.spans.add(new HighlightSpan(i, idEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    i = idEnd;
                } else if (operators.indexOf(ch) >= 0) {
                    // 运算符
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                } else if (punctuation.indexOf(ch) >= 0) {
                    // 标点符号
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));

                    // 处理冒号的情况
                    if (ch == ':') {
                        // 冒号在属性名后面，已经处理过了
                    } else if (ch == '(' || ch == '[') {
                        endState.bracketDepth++;
                    } else if (ch == ')' || ch == ']') {
                        endState.bracketDepth = Math.max(0, endState.bracketDepth - 1);
                    }
                    i++;
                } else {
                    // 其他字符
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }
            }

            return new Pair<>(info, endState);
        }

        private int findStringEnd(String line, int start, int quoteType) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;
            char quoteChar = (quoteType == 1) ? '\'' : '"';

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == quoteChar) {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        private int findMultiLineCommentEnd(String line, int start, boolean skip) {
            int i = skip ? start + 2 : start; // 跳过 /*
            int n = line.length();

            while (i + 1 < n) {
                if (line.charAt(i) == '*' && line.charAt(i + 1) == '/') {
                    return i + 2;
                }
                i++;
            }

            return -1;
        }

        private int findFunctionEnd(String line, int start) {
            int i = start;
            int n = line.length();
            int parenDepth = 1; // 初始深度为1，因为已有一个左括号
            boolean inString = false;
            char stringChar = 0;
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (inString) {
                    if (ch == '\\') {
                        escaped = true;
                    } else if (ch == stringChar) {
                        inString = false;
                    }
                    i++;
                } else {
                    if (ch == '\'' || ch == '"') {
                        inString = true;
                        stringChar = ch;
                    } else if (ch == '(') {
                        parenDepth++;
                    } else if (ch == ')') {
                        parenDepth--;
                        if (parenDepth == 0) {
                            return i; // 返回右括号的索引
                        }
                    }
                    i++;
                }
            }

            return n; // 未找到匹配右括号，返回行尾
        }

        private int findCssNumberEnd(String line, int start) {
            int i = start;
            int n = line.length();

            // 处理符号
            if (i < n && (line.charAt(i) == '+' || line.charAt(i) == '-')) {
                i++;
            }

            // 处理整数部分
            while (i < n && Character.isDigit(line.charAt(i))) {
                i++;
            }

            // 处理小数部分
            if (i < n && line.charAt(i) == '.' && i + 1 < n && Character.isDigit(line.charAt(i + 1))) {
                i++;
                while (i < n && Character.isDigit(line.charAt(i))) {
                    i++;
                }
            }

            // 处理科学计数法
            if (i < n && (line.charAt(i) == 'e' || line.charAt(i) == 'E')) {
                i++;
                if (i < n && (line.charAt(i) == '+' || line.charAt(i) == '-')) {
                    i++;
                }
                while (i < n && Character.isDigit(line.charAt(i))) {
                    i++;
                }
            }

            return i;
        }

        private boolean isHexColor(String line, int start, int lineLength) {
            // 检查格式：#[0-9a-fA-F]{3,6} 或 #[0-9a-fA-F]{8}（带透明度）
            if (start + 3 >= lineLength) return false;

            for (int j = start + 1; j < Math.min(start + 9, lineLength); j++) {
                char ch = line.charAt(j);
                if (!Character.isDigit(ch) && !(ch >= 'a' && ch <= 'f') && !(ch >= 'A' && ch <= 'F')) {
                    // 检查是否到达颜色结束位置（空格、分号、逗号等）
                    // 有效的颜色长度：3, 4, 6, 8
                    return j == start + 4 || j == start + 7 || j == start + 9;
                }
            }

            return true;
        }

        private int findHexColorEnd(String line, int start) {
            int i = start + 1;
            int n = line.length();

            // 收集十六进制字符
            while (i < n) {
                char ch = line.charAt(i);
                if (Character.isDigit(ch) || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F')) {
                    i++;
                } else {
                    break;
                }
            }

            // 确保颜色长度有效
            int length = i - start - 1;
            if (length == 3 || length == 4 || length == 6 || length == 8) {
                return i;
            } else if (length > 8) {
                // 太长了，可能是其他东西
                return start + 1;
            } else {
                // 不是有效的颜色
                return start + 1;
            }
        }

        private int findIdentifierEnd(String line, int start) {
            int i = start;
            while (i < line.length() && (Character.isJavaIdentifierPart(line.charAt(i)) || line.charAt(i) == '-')) {
                i++;
            }
            return i;
        }

        private boolean isAtRule(String rule) {
            String[] atRules = {
                    "media", "keyframes", "import", "charset", "namespace",
                    "supports", "document", "page", "font-face", "viewport",
                    "counter-style", "font-feature-values", "property", "layer"
            };

            for (String atRule : atRules) {
                if (atRule.equals(rule)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public String getName() {
            return "CSS";
        }
    }

    /**
     * HTML语法分析器
     */
    public static class HtmlSyntaxAnalyzer extends SyntaxAnalyzer {

        private final Set<String> scriptStyleTags = new HashSet<>();
        // 子分析器
        private final JavascriptSyntaxAnalyzer jsAnalyzer;
        private final CssSyntaxAnalyzer cssAnalyzer;

        public HtmlSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.TYPE, ContextCompat.getColor(context, R.color.type_color));
            colorMap.put(HighlightType.TAG, ContextCompat.getColor(context, R.color.tag_color));
            colorMap.put(HighlightType.PROPERTY, ContextCompat.getColor(context, R.color.property_color));

            // 初始化子分析器
            jsAnalyzer = new JavascriptSyntaxAnalyzer(context);
            cssAnalyzer = new CssSyntaxAnalyzer(context);

            // 初始化特殊标签
            scriptStyleTags.add("script");
            scriptStyleTags.add("style");
        }

        // HTML特定的状态
        public static class HtmlState extends State {
            public int subState = 0;          // 子分析器状态：0=无，1=script，2=style
            public boolean inScriptStyle = false; // 是否在script/style标签中
            public String currentTag = "";    // 当前标签名
            public boolean inComment = false; // 是否在HTML注释中
            public int tagState = 0;          // 标签解析状态
            public int tagDepth = 0;          // 标签嵌套深度

            // 新增：子分析器状态
            public SyntaxAnalyzer.State jsState = null;   // JavaScript分析器状态
            public SyntaxAnalyzer.State cssState = null;  // CSS分析器状态

            @Override
            public boolean equals(Object o) {
                if (this == o) return true;
                if (o == null || getClass() != o.getClass()) return false;
                if (!super.equals(o)) return false;
                HtmlState htmlState = (HtmlState) o;
                return subState == htmlState.subState &&
                        inScriptStyle == htmlState.inScriptStyle &&
                        inComment == htmlState.inComment &&
                        tagState == htmlState.tagState &&
                        tagDepth == htmlState.tagDepth &&
                        currentTag.equals(htmlState.currentTag) &&
                        Objects.equals(jsState, htmlState.jsState) &&
                        Objects.equals(cssState, htmlState.cssState);
            }

            @Override
            public int hashCode() {
                int result = super.hashCode();
                result = 31 * result + subState;
                result = 31 * result + (inScriptStyle ? 1 : 0);
                result = 31 * result + (inComment ? 1 : 0);
                result = 31 * result + tagState;
                result = 31 * result + tagDepth;
                result = 31 * result + currentTag.hashCode();
                result = 31 * result + (jsState != null ? jsState.hashCode() : 0);
                result = 31 * result + (cssState != null ? cssState.hashCode() : 0);
                return result;
            }

            @Override
            public HtmlState copy() {
                HtmlState newState = new HtmlState();
                newState.state = this.state;
                newState.bracketDepth = this.bracketDepth;
                newState.inString = this.inString;
                newState.inChar = this.inChar;
                newState.subState = this.subState;
                newState.inScriptStyle = this.inScriptStyle;
                newState.currentTag = this.currentTag;
                newState.inComment = this.inComment;
                newState.tagState = this.tagState;
                newState.tagDepth = this.tagDepth;
                // 复制子分析器状态
                newState.jsState = this.jsState != null ? this.jsState.copy() : null;
                newState.cssState = this.cssState != null ? this.cssState.copy() : null;
                return newState;
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            HtmlState endState = startState instanceof HtmlState ? (HtmlState) startState.copy() : new HtmlState();

            // 如果上一行处于注释状态，需要恢复
            if (endState.inComment) {
                endState.state = 3; // 设置状态码以匹配注释处理逻辑
            }

            int i = 0;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // 检查是否在HTML注释中
                if (endState.state == 3 || endState.inComment) {
                    endState.inComment = true; // 确保inComment标志被设置
                    int commentEnd = findHtmlCommentEnd(line, i);
                    if (commentEnd > i) {
                        // 找到注释结束标记
                        info.spans.add(new HighlightSpan(i, commentEnd,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = commentEnd;
                        endState.state = 0; // 退出注释状态
                        endState.inComment = false; // 清除注释标志
                    } else {
                        // 整行都是注释，但没有结束标记
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                        // 保持注释状态
                        endState.state = 3;
                        endState.inComment = true;
                    }
                    continue;
                }

                // 检查是否在script/style标签内容中
                if (endState.inScriptStyle && endState.subState > 0) {
                    // 首先检查是否有结束标签
                    int endTagIndex = findEndTag(line, i, endState.currentTag);

                    if (endTagIndex >= i) {
                        // 有结束标签，处理内容到结束标签之前
                        if (endTagIndex > i) {
                            // 有内容，使用子分析器分析
                            String content = line.substring(i, endTagIndex);
                            SyntaxAnalyzer subAnalyzer = (endState.subState == 1) ? jsAnalyzer : cssAnalyzer;

                            // 使用保存的状态或创建新状态
                            SyntaxAnalyzer.State subStartState;
                            if (endState.subState == 1) {
                                subStartState = endState.jsState != null ? endState.jsState.copy() : new SyntaxAnalyzer.State();
                            } else {
                                subStartState = endState.cssState != null ? endState.cssState.copy() : new SyntaxAnalyzer.State();
                            }

                            // 分析内容
                            Pair<LineHighlightInfo, SyntaxAnalyzer.State> subResult =
                                    subAnalyzer.analyzeLine(content, 0, subStartState);

                            // 更新子分析器状态
                            if (endState.subState == 1) {
                                endState.jsState = subResult.second;
                            } else {
                                endState.cssState = subResult.second;
                            }

                            // 添加高亮信息
                            for (HighlightSpan span : subResult.first.spans) {
                                info.spans.add(new HighlightSpan(span.start + i, span.end + i, span.type, span.color));
                            }
                        }

                        // 跳转到结束标签开始位置
                        i = endTagIndex;
                        // 退出script/style模式，重置子分析器状态
                        endState.inScriptStyle = false;
                        endState.subState = 0;
                        endState.currentTag = "";
                        endState.jsState = null;   // 重置状态
                        endState.cssState = null;  // 重置状态
                        continue;
                    } else {
                        // 没有结束标签，整行都是script/style内容
                        String content = line.substring(i);
                        SyntaxAnalyzer subAnalyzer = (endState.subState == 1) ? jsAnalyzer : cssAnalyzer;

                        // 使用保存的状态或创建新状态
                        SyntaxAnalyzer.State subStartState;
                        if (endState.subState == 1) {
                            subStartState = endState.jsState != null ? endState.jsState.copy() : new SyntaxAnalyzer.State();
                        } else {
                            subStartState = endState.cssState != null ? endState.cssState.copy() : new SyntaxAnalyzer.State();
                        }

                        // 分析内容
                        Pair<LineHighlightInfo, SyntaxAnalyzer.State> subResult =
                                subAnalyzer.analyzeLine(content, 0, subStartState);

                        // 更新子分析器状态
                        if (endState.subState == 1) {
                            endState.jsState = subResult.second;
                        } else {
                            endState.cssState = subResult.second;
                        }

                        // 添加高亮信息
                        for (HighlightSpan span : subResult.first.spans) {
                            info.spans.add(new HighlightSpan(span.start + i, span.end + i, span.type, span.color));
                        }

                        i = n;
                        continue;
                    }
                }

                // 检查是否在doctype声明内
                if (endState.tagState == 3) {
                    i = continueDoctype(line, i, info, endState);
                    continue;
                }

                // 检查是否在标签内（跨行标签）
                if (endState.tagState > 0) {
                    // 继续解析标签（可能是开始标签或结束标签）
                    if (endState.tagState == 1) {
                        i = continueStartTag(line, i, info, endState);
                    } else if (endState.tagState == 2) {
                        i = continueEndTag(line, i, info, endState);
                    }
                    continue;
                }

                if (ch == '<' && i + 1 < n) {
                    char nextChar = line.charAt(i + 1);

                    // 检查是否为注释开始
                    if (nextChar == '!' && i + 3 < n && line.charAt(i + 2) == '-' && line.charAt(i + 3) == '-') {
                        // HTML注释开始 <!--
                        int commentEnd = findHtmlCommentEnd(line, i);
                        if (commentEnd > i) {
                            info.spans.add(new HighlightSpan(i, commentEnd, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = commentEnd;
                        } else {
                            // 注释没有结束，整行都是注释的一部分
                            info.spans.add(new HighlightSpan(i, n, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = n;
                            endState.state = 3; // 设置注释状态
                            endState.inComment = true; // 设置注释标志
                        }
                    }
                    // 检查是否为doctype声明
                    else if (nextChar == '!' && i + 9 < n) {
                        // 检查是否为DOCTYPE（不区分大小写）
                        String possibleDoctype = line.substring(i + 2, Math.min(i + 9, n)).toUpperCase();
                        if (possibleDoctype.startsWith("DOCTYPE")) {
                            // 进入doctype解析状态
                            endState.tagState = 3; // doctype状态
                            endState.tagDepth = 0; // 重置深度
                            // 高亮'<'
                            info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i++;
                        } else {
                            // 长度不足，无法确定是否是DOCTYPE，按普通文本处理
                            info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i++;
                        }
                    }
                    // 检查是否为结束标签
                    else if (nextChar == '/') {
                        endState.tagState = 2; // 进入结束标签状态
                        endState.tagDepth = 0;
                        // 高亮'<'
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                    // 起始标签
                    else {
                        endState.tagState = 1; // 进入开始标签状态
                        endState.tagDepth = 0;
                        // 高亮'<'
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                } else {
                    // 普通文本
                    int textEnd = i;
                    while (textEnd < n && line.charAt(textEnd) != '<') {
                        textEnd++;
                    }
                    if (textEnd > i) {
                        info.spans.add(new HighlightSpan(i, textEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i = textEnd;
                    } else {
                        // 如果当前位置就是'<'，但不是有效的标签开始
                        // 这可能是格式错误或文档末尾，处理为普通字符
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                }
            }

            return new Pair<>(info, endState);
        }

        /**
         * 继续解析DOCTYPE声明（跨行）
         */
        private int continueDoctype(String line, int start, LineHighlightInfo info, HtmlState state) {
            int i = start;
            int n = line.length();

            // 如果这是DOCTYPE的开始（刚遇到'<'和'!'），需要解析DOCTYPE关键字
            if (state.tagDepth == 0) {
                // 检查是否为DOCTYPE关键字
                if (i + 1 < n && line.charAt(i) == '!') {
                    // 高亮'!'
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }

                // 跳过空白
                while (i < n && Character.isWhitespace(line.charAt(i))) {
                    i++;
                }

                // 解析DOCTYPE关键字
                int doctypeStart = i;
                while (i < n && Character.isLetterOrDigit(line.charAt(i))) {
                    i++;
                }

                if (doctypeStart < i) {
                    // 高亮DOCTYPE关键字为NORMAL类型
                    info.spans.add(new HighlightSpan(doctypeStart, i, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                }

                state.tagDepth = 1; // 进入DOCTYPE内容解析
            }

            // 解析DOCTYPE内容
            while (i < n) {
                char ch = line.charAt(i);

                // 如果在字符串内，处理字符串内容
                if (state.inString) {
                    int stringEnd = findStringEnd(line, i, state.bracketDepth);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i > 0 && i <= n) {
                        if ((state.bracketDepth == 1 && line.charAt(i - 1) == '\'') || (state.bracketDepth == 2 && line.charAt(i - 1) == '"')) {
                            state.inString = false;
                            state.bracketDepth = 0;
                        }
                    }
                    continue;
                }

                // 跳过空白
                if (Character.isWhitespace(ch)) {
                    i++;
                    continue;
                }

                // 检查是否遇到结束标记
                if (ch == '>') {
                    // 高亮结束的'>'
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                    state.tagState = 0; // 退出DOCTYPE状态
                    state.tagDepth = 0;
                    break;
                }

                // 检查是否遇到引号
                if (ch == '\'' || ch == '"') {
                    state.inString = true;
                    state.bracketDepth = (ch == '\'') ? 1 : 2;

                    int stringStart = i;
                    i++;

                    // 查找结束引号
                    boolean foundEnd = false;
                    while (i < n) {
                        char currentChar = line.charAt(i);
                        if (currentChar == '\\') {
                            i++; // 跳过转义字符
                            if (i < n) i++;
                        } else if (currentChar == ch) {
                            foundEnd = true;
                            i++;
                            break;
                        } else {
                            i++;
                        }
                    }

                    // 高亮引号内容为STRING类型
                    info.spans.add(new HighlightSpan(stringStart, i, HighlightType.STRING, colorMap.get(HighlightType.STRING)));

                    if (foundEnd) {
                        state.inString = false;
                        state.bracketDepth = 0;
                    }
                    continue;
                }

                // 解析DOCTYPE内的标识符（如html、public、system等）
                if (Character.isLetterOrDigit(ch)) {
                    int wordStart = i;
                    while (i < n && Character.isLetterOrDigit(line.charAt(i))) {
                        i++;
                    }

                    String word = line.substring(wordStart, i).toLowerCase();
                    // 高亮html为TAG类型
                    if (word.equals("html")) {
                        info.spans.add(new HighlightSpan(wordStart, i, HighlightType.TAG, colorMap.get(HighlightType.TAG)));
                    } else {
                        // 其他标识符按普通文本处理
                        info.spans.add(new HighlightSpan(wordStart, i, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    continue;
                }

                // 其他字符（如方括号、减号等）按普通文本处理
                info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                i++;
            }

            // 如果行结束了但DOCTYPE还没结束，保持DOCTYPE状态
            if (i >= n && state.tagState == 3) {
                return n;
            }

            return i;
        }

        /**
         * 继续解析开始标签（跨行）
         */
        private int continueStartTag(String line, int start, LineHighlightInfo info, HtmlState state) {
            int i = start;
            int n = line.length();

            // 如果这是标签的开始（刚遇到'<'），需要解析标签名
            if (state.tagDepth == 0) {
                // 跳过标签开始的空白
                while (i < n && Character.isWhitespace(line.charAt(i))) {
                    i++;
                }

                if (i >= n) {
                    // 行结束，保持标签状态
                    return n;
                }

                // 解析标签名
                int tagStart = i;
                while (i < n && !Character.isWhitespace(line.charAt(i)) &&
                        line.charAt(i) != '>' && line.charAt(i) != '/' && line.charAt(i) != '=') {
                    i++;
                }

                if (tagStart < i) {
                    String tagName = line.substring(tagStart, i).toLowerCase();
                    // 高亮标签名
                    info.spans.add(new HighlightSpan(tagStart, i, HighlightType.TAG, colorMap.get(HighlightType.TAG)));
                    state.currentTag = tagName;
                }

                state.tagDepth = 1; // 已进入标签内部
            }

            // 解析属性和标签结束
            while (i < n) {
                char ch = line.charAt(i);

                // 如果在字符串内，跳过字符串内容
                if (state.inString) {
                    int stringEnd = findStringEnd(line, i, state.bracketDepth);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i > 0 && i <= n) {
                        if ((state.bracketDepth == 1 && line.charAt(i - 1) == '\'') ||
                                (state.bracketDepth == 2 && line.charAt(i - 1) == '"')) {
                            state.inString = false;
                            state.bracketDepth = 0;
                        }
                    }
                    continue;
                }

                // 跳过空白
                if (Character.isWhitespace(ch)) {
                    i++;
                    continue;
                }

                // 检查是否为自闭合标签
                if (ch == '/') {
                    if (i + 1 < n && line.charAt(i + 1) == '>') {
                        // 自闭合标签
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        info.spans.add(new HighlightSpan(i + 1, i + 2,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i += 2;
                        state.tagState = 0; // 退出标签状态
                        break;
                    } else {
                        // 单独的/，可能后面有空白
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                        continue;
                    }
                }

                if (ch == '>') {
                    // 高亮结束的'>'
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                    state.tagState = 0; // 退出标签状态

                    // 检查是否是script/style标签，并且不是自闭合标签
                    if (scriptStyleTags.contains(state.currentTag)) {
                        state.inScriptStyle = true;

                        if (state.currentTag.equals("script")) {
                            state.subState = 1; // JavaScript
                        } else if (state.currentTag.equals("style")) {
                            state.subState = 2; // CSS
                        }
                    }
                    break;
                }

                // 解析属性
                int attrStart = i;
                while (i < n && !Character.isWhitespace(line.charAt(i)) &&
                        line.charAt(i) != '=' && line.charAt(i) != '>' && line.charAt(i) != '/') {
                    i++;
                }

                // 高亮属性名
                if (attrStart < i) {
                    info.spans.add(new HighlightSpan(attrStart, i,
                            HighlightType.PROPERTY, colorMap.get(HighlightType.PROPERTY)));
                }

                if (i < n && line.charAt(i) == '=') {
                    // 高亮等号
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;

                    // 跳过空白
                    while (i < n && Character.isWhitespace(line.charAt(i))) {
                        i++;
                    }

                    if (i < n) {
                        char quoteChar = line.charAt(i);
                        if (quoteChar == '\'' || quoteChar == '"') {
                            // 带引号的属性值
                            int stringStart = i;
                            i++;
                            state.inString = true;
                            state.bracketDepth = (quoteChar == '\'') ? 1 : 2;

                            // 查找结束引号
                            boolean foundEnd = false;
                            while (i < n) {
                                char currentChar = line.charAt(i);
                                if (currentChar == '\\') {
                                    i++; // 跳过转义字符
                                    if (i < n) i++;
                                } else if (currentChar == quoteChar) {
                                    foundEnd = true;
                                    i++;
                                    break;
                                } else {
                                    i++;
                                }
                            }

                            // 高亮字符串值
                            if (stringStart < i) {
                                info.spans.add(new HighlightSpan(stringStart, i,
                                        HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                            }

                            if (foundEnd) {
                                state.inString = false;
                                state.bracketDepth = 0;
                            }
                        } else {
                            // 无引号的属性值
                            int valueStart = i;
                            while (i < n && !Character.isWhitespace(line.charAt(i)) &&
                                    line.charAt(i) != '>' && line.charAt(i) != '/') {
                                i++;
                            }

                            // 高亮属性值
                            if (valueStart < i) {
                                info.spans.add(new HighlightSpan(valueStart, i,
                                        HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                            }
                        }
                    }
                }
            }

            // 如果行结束了但标签还没结束，保持标签状态
            if (i >= n && state.tagState > 0) {
                return n;
            }

            return i;
        }

        /**
         * 继续解析结束标签（跨行）
         */
        private int continueEndTag(String line, int start, LineHighlightInfo info, HtmlState state) {
            int i = start;
            int n = line.length();

            // 如果这是结束标签的开始（刚遇到'<'和'/'），需要解析'/'和标签名
            if (state.tagDepth == 0) {
                // 高亮'/'
                if (i < n && line.charAt(i) == '/') {
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }

                // 跳过空白
                while (i < n && Character.isWhitespace(line.charAt(i))) {
                    i++;
                }

                state.tagDepth = 1; // 已进入结束标签内部
            }

            // 解析标签名
            int tagStart = i;
            while (i < n && !Character.isWhitespace(line.charAt(i)) && line.charAt(i) != '>') {
                i++;
            }

            String tagName = "";
            if (tagStart < i) {
                tagName = line.substring(tagStart, i).toLowerCase();
                // 高亮标签名
                info.spans.add(new HighlightSpan(tagStart, i,
                        HighlightType.TAG, colorMap.get(HighlightType.TAG)));
            }

            // 跳过空白
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }

            // 高亮结束的'>'
            if (i < n && line.charAt(i) == '>') {
                info.spans.add(new HighlightSpan(i, i + 1,
                        HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                i++;
                state.tagState = 0; // 退出标签状态

                // 如果是script/style结束标签，退出相应模式
                if (state.inScriptStyle && state.currentTag.equals(tagName)) {
                    state.inScriptStyle = false;
                    state.subState = 0;
                    state.currentTag = "";
                }
            } else if (i >= n) {
                // 行结束，保持结束标签状态
                return n;
            }

            return i;
        }

        /**
         * 查找字符串结束位置（支持HTML属性值中的字符串）
         */
        private int findStringEnd(String line, int start, int quoteType) {
            int i = start;
            int n = line.length();

            // 如果当前位置已经是引号，跳过它
            if (i < n && (line.charAt(i) == '\'' || line.charAt(i) == '"')) {
                i++;
            }

            boolean escaped = false;
            char quoteChar = (quoteType == 1) ? '\'' : '"';

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == quoteChar) {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        /**
         * 查找HTML注释结束位置
         */
        private int findHtmlCommentEnd(String line, int start) {
            int i = Math.max(start, 0); // 确保start不小于0
            int n = line.length();

            // 如果是从注释中间开始（跨行），跳过"<!--"检查
            if (i + 3 < n) {
                if (line.charAt(i) == '<' && line.charAt(i + 1) == '!' && line.charAt(i + 2) == '-' && line.charAt(i + 3) == '-') {
                    // 这是注释开始标记，跳过它
                    i += 4;
                }
            }

            // 搜索注释结束标记
            while (i + 2 < n) {
                if (line.charAt(i) == '-' && line.charAt(i + 1) == '-' && line.charAt(i + 2) == '>') {
                    return i + 3; // 返回结束标记后的位置
                }
                i++;
            }

            return -1; // 未找到结束标记
        }

        /**
         * 查找结束标签
         */
        private int findEndTag(String line, int start, String tagName) {
            int i = start;
            int n = line.length();

            while (i < n) {
                // 查找可能的结束标签开始
                if (line.charAt(i) == '<' && i + 1 < n && line.charAt(i + 1) == '/') {
                    // 检查标签名是否匹配
                    int j = i + 2;

                    // 跳过空白
                    while (j < n && Character.isWhitespace(line.charAt(j))) {
                        j++;
                    }

                    int tagStart = j;
                    while (j < n && !Character.isWhitespace(line.charAt(j)) && line.charAt(j) != '>') {
                        j++;
                    }

                    if (tagStart < j) {
                        String foundTag = line.substring(tagStart, j).toLowerCase();
                        if (foundTag.equals(tagName)) {
                            // 跳过到'>'
                            while (j < n && line.charAt(j) != '>') {
                                j++;
                            }
                            if (j < n && line.charAt(j) == '>') {
                                return i; // 返回结束标签的开始位置
                            }
                        }
                    }
                }
                i++;
            }

            return -1; // 未找到结束标签
        }

        @Override
        public String getName() {
            return "HTML";
        }
    }

    /**
     * C/C++语法分析器
     */
    public static class CppSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> keywords = new HashMap<>();
        private final Set<String> preprocessorKeywords = new HashSet<>();
        private static final String operators = "+-*/%=&|^~!<>?:.";
        private static final String punctuation = "(){}[],.:;@";

        public CppSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.CHARACTER, ContextCompat.getColor(context, R.color.character_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.TYPE, ContextCompat.getColor(context, R.color.type_color));
            colorMap.put(HighlightType.ANNOTATION, ContextCompat.getColor(context, R.color.annotation_color));

            // 初始化C/C++关键字
            for (String keyword : C_KEYWORDS) {
                keywords.put(keyword, HighlightType.KEYWORD);
            }
            // 预处理指令
            for (String directive : C_PREPROCESSOR_DIRECTIVES) {
                preprocessorKeywords.add(directive.toLowerCase());
            }
            // 初始化C/C++类型关键字
            for (String type : C_TYPE_KEYWORDS) {
                keywords.put(type, HighlightType.TYPE);
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            // 跳过行首空白
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }

            // 检查是否是预处理指令（以#开头）
            if (i < n && line.charAt(i) == '#' && !endState.inString && !endState.inChar) {
                return analyzePreprocessorDirective(line, startState);
            }

            // 正常C/C++代码解析
            while (i < n) {
                char ch = line.charAt(i);

                if (endState.state == 1) {
                    // 在多行注释中
                    int commentEnd = findMultiLineCommentEnd(line, i, true);
                    if (commentEnd > i) {
                        info.spans.add(new HighlightSpan(i, commentEnd,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = commentEnd;
                        endState.state = 0;
                    } else {
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                    }
                } else if (endState.inString) {
                    // 在字符串中
                    int stringEnd = findStringEnd(line, i, endState.bracketDepth);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;

                    if (i > 0 && i <= n && line.charAt(i - 1) == '"') {
                        endState.inString = false;
                        endState.bracketDepth = 0;
                    }
                } else if (endState.inChar) {
                    // 在字符字面量中
                    int charEnd = findCharEnd(line, i);
                    info.spans.add(new HighlightSpan(i, charEnd,
                            HighlightType.CHARACTER, colorMap.get(HighlightType.CHARACTER)));
                    i = charEnd;

                    if (i > 0 && i <= n && line.charAt(i - 1) == '\'') {
                        endState.inChar = false;
                    }
                } else {
                    // 正常模式
                    if (ch == '/' && i + 1 < n) {
                        char next = line.charAt(i + 1);
                        if (next == '/') {
                            // 单行注释
                            info.spans.add(new HighlightSpan(i, n,
                                    HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = n;
                        } else if (next == '*') {
                            // 多行注释开始
                            int commentEnd = findMultiLineCommentEnd(line, i, false);
                            if (commentEnd > i) {
                                info.spans.add(new HighlightSpan(i, commentEnd,
                                        HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                                i = commentEnd;
                                if (commentEnd >= n || (commentEnd > 0 && line.charAt(commentEnd - 1) == '/'
                                        && line.charAt(commentEnd - 2) == '*')) {
                                    endState.state = 0;
                                } else {
                                    endState.state = 1;
                                }
                            } else {
                                info.spans.add(new HighlightSpan(i, n,
                                        HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                                i = n;
                                endState.state = 1;
                            }
                        } else {
                            info.spans.add(new HighlightSpan(i, i + 1,
                                    HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i++;
                        }
                    } else if (ch == '"') {
                        // 字符串开始
                        int stringEnd = findStringEnd(line, i, 2);
                        info.spans.add(new HighlightSpan(i, stringEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = stringEnd;

                        if (i > 0 && i <= n && line.charAt(i - 1) == '"') {
                            endState.inString = false;
                        } else {
                            endState.inString = true;
                            endState.bracketDepth = 2;
                        }
                    } else if (ch == '\'') {
                        // 字符字面量开始
                        int charEnd = findCharEnd(line, i);
                        info.spans.add(new HighlightSpan(i, charEnd, HighlightType.CHARACTER, colorMap.get(HighlightType.CHARACTER)));
                        i = charEnd;

                        endState.inChar = i <= 0 || i > n || line.charAt(i - 1) != '\'';
                    } else if (ch == 'R' && i + 1 < n && line.charAt(i + 1) == '"') {
                        // C++11原始字符串字面量开始
                        int rawStringEnd = findRawStringEnd(line, i);
                        info.spans.add(new HighlightSpan(i, rawStringEnd, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = rawStringEnd;

                        endState.inString = i <= 0 || i > n || line.charAt(i - 1) != '"';
                    } else if (Character.isDigit(ch) || (ch == '.' && i + 1 < n
                            && Character.isDigit(line.charAt(i + 1)))) {
                        // 数字
                        int numEnd = findNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, numEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = numEnd;
                    } else if (isHexStart(line, i, n)) {
                        // 十六进制数字
                        int hexEnd = findHexNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, hexEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = hexEnd;
                    } else if (isBinaryStart(line, i, n)) {
                        // 二进制数字（C++14）
                        int binaryEnd = findBinaryNumberEnd(line, i);
                        info.spans.add(new HighlightSpan(i, binaryEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                        i = binaryEnd;
                    } else if (ch == 'L' && i + 1 < n && line.charAt(i + 1) == '"') {
                        // 宽字符串字面量
                        int stringEnd = findStringEnd(line, i + 1, 2);
                        info.spans.add(new HighlightSpan(i, stringEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = stringEnd;

                        if (i > 0 && i <= n && line.charAt(i - 1) == '"') {
                            endState.inString = false;
                        } else {
                            endState.inString = true;
                            endState.bracketDepth = 2;
                        }
                    } else if (ch == 'u' && i + 1 < n && line.charAt(i + 1) == '8' && i + 2 < n && line.charAt(i + 2) == '"') {
                        // UTF-8字符串字面量（C++11）
                        int stringEnd = findStringEnd(line, i + 2, 2);
                        info.spans.add(new HighlightSpan(i, stringEnd,
                                HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        i = stringEnd;

                        if (i > 0 && i <= n && line.charAt(i - 1) == '"') {
                            endState.inString = false;
                        } else {
                            endState.inString = true;
                            endState.bracketDepth = 2;
                        }
                    } else if ((ch == 'u' || ch == 'U' || ch == 'L') && i + 1 < n && line.charAt(i + 1) == '\'') {
                        // 宽字符或Unicode字符字面量
                        int charEnd = findCharEnd(line, i + 1);
                        info.spans.add(new HighlightSpan(i, charEnd, HighlightType.CHARACTER, colorMap.get(HighlightType.CHARACTER)));
                        i = charEnd;

                        endState.inChar = i <= 0 || i > n || line.charAt(i - 1) != '\'';
                    } else if (Character.isJavaIdentifierStart(ch) || ch == '_') {
                        // 标识符
                        int idEnd = findIdentifierEnd(line, i);
                        String word = line.substring(i, idEnd);

                        HighlightType type = keywords.get(word);
                        if (type != null) {
                            info.spans.add(new HighlightSpan(i, idEnd, type, colorMap.get(type)));
                        } else {
                            // 检查是否是类型名（大写字母开头）
                            if (Character.isUpperCase(word.charAt(0)) || word.startsWith("_") || word.startsWith("__")) {
                                // 可能是用户定义的类型或宏
                                info.spans.add(new HighlightSpan(i, idEnd,
                                        HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            } else {
                                info.spans.add(new HighlightSpan(i, idEnd,
                                        HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            }
                        }
                        i = idEnd;
                    } else if (operators.indexOf(ch) >= 0) {
                        // 运算符
                        // 检查是否是模板运算符 << 或 >>
                        if ((ch == '<' || ch == '>') && endState.bracketDepth > 0) {
                            // 在模板参数中，可能是模板运算符
                            int operatorEnd = i + 1;
                            if (operatorEnd < n && line.charAt(operatorEnd) == ch) {
                                operatorEnd++;
                            }
                            info.spans.add(new HighlightSpan(i, operatorEnd,
                                    HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i = operatorEnd;
                        } else {
                            info.spans.add(new HighlightSpan(i, i + 1,
                                    HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                            i++;
                        }
                    } else if (punctuation.indexOf(ch) >= 0) {
                        // 标点符号
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));

                        // 更新括号深度
                        if (ch == '(' || ch == '[' || ch == '{' || ch == '<') {
                            endState.bracketDepth++;
                        } else if (ch == ')' || ch == ']' || ch == '}' || ch == '>') {
                            endState.bracketDepth = Math.max(0, endState.bracketDepth - 1);
                        }
                        i++;
                    } else if (ch == '#') {
                        // 预处理指令（可能在一行中间）
                        int directiveEnd = findPreprocessorEnd(line, i);
                        info.spans.add(new HighlightSpan(i, directiveEnd,
                                HighlightType.ANNOTATION, colorMap.get(HighlightType.ANNOTATION)));
                        i = directiveEnd;
                    } else {
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                }
            }

            return new Pair<>(info, endState);
        }

        /**
         * 分析预处理指令
         */
        private Pair<LineHighlightInfo, State> analyzePreprocessorDirective(String line, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            // 跳过行首空白
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }

            // 处理#和指令名
            int directiveStart = i;
            while (i < n && !Character.isWhitespace(line.charAt(i)) && line.charAt(i) != '(') {
                i++;
            }

            if (i > directiveStart) {
                // 高亮预处理指令
                String directive = line.substring(directiveStart, i).toLowerCase();
                if (preprocessorKeywords.contains(directive)) {
                    info.spans.add(new HighlightSpan(directiveStart, i,
                            HighlightType.ANNOTATION, colorMap.get(HighlightType.ANNOTATION)));
                } else {
                    info.spans.add(new HighlightSpan(directiveStart, i,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                }
            }

            // 处理指令参数
            while (i < n) {
                char ch = line.charAt(i);

                if (Character.isWhitespace(ch)) {
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                } else if (ch == '"') {
                    // 字符串
                    int stringEnd = findStringEnd(line, i, 2);
                    info.spans.add(new HighlightSpan(i, stringEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;
                } else if (ch == '<' && i + 1 < n && line.charAt(i + 1) != '<') {
                    // 包含文件尖括号
                    int angleEnd = findAngleBracketEnd(line, i);
                    info.spans.add(new HighlightSpan(i, angleEnd,
                            HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = angleEnd;
                } else if (ch == '/') {
                    // 注释
                    if (i + 1 < n && line.charAt(i + 1) == '/') {
                        // 单行注释
                        info.spans.add(new HighlightSpan(i, n,
                                HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        i = n;
                    } else if (i + 1 < n && line.charAt(i + 1) == '*') {
                        // 多行注释开始
                        int commentEnd = findMultiLineCommentEnd(line, i, false);
                        if (commentEnd > i) {
                            info.spans.add(new HighlightSpan(i, commentEnd,
                                    HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = commentEnd;
                        } else {
                            info.spans.add(new HighlightSpan(i, n,
                                    HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                            i = n;
                            endState.state = 1;
                        }
                    } else {
                        info.spans.add(new HighlightSpan(i, i + 1,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                } else if (Character.isJavaIdentifierStart(ch)) {
                    // 标识符
                    int idEnd = findIdentifierEnd(line, i);
                    String word = line.substring(i, idEnd);

                    // 检查是否是宏或关键字
                    HighlightType type = keywords.get(word);
                    if (type != null) {
                        info.spans.add(new HighlightSpan(i, idEnd, type, colorMap.get(type)));
                    } else {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    i = idEnd;
                } else {
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }
            }

            return new Pair<>(info, endState);
        }

        // 辅助方法
        private int findStringEnd(String line, int start, int quoteType) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;
            char quoteChar = (quoteType == 1) ? '\'' : '"';

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == quoteChar) {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        private int findCharEnd(String line, int start) {
            int i = start + 1;
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '\'') {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        private int findRawStringEnd(String line, int start) {
            int i = start + 2; // 跳过R"
            int n = line.length();

            // 查找分隔符
            int delimiterStart = i;
            while (i < n && line.charAt(i) != '(') {
                i++;
            }

            if (i >= n || line.charAt(i) != '(') {
                return n;
            }

            String delimiter = line.substring(delimiterStart, i);
            i++; // 跳过'('

            // 查找结束模式：")" + delimiter + "
            String endPattern = ")" + delimiter + "\"";

            while (i + endPattern.length() <= n) {
                if (line.startsWith(endPattern, i)) {
                    return i + endPattern.length();
                }
                i++;
            }

            return n;
        }

        private int findAngleBracketEnd(String line, int start) {
            int i = start + 1; // 跳过'<'
            int n = line.length();
            boolean escaped = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (escaped) {
                    escaped = false;
                    i++;
                    continue;
                }

                if (ch == '\\') {
                    escaped = true;
                    i++;
                } else if (ch == '>') {
                    return i + 1;
                } else {
                    i++;
                }
            }

            return n;
        }

        private int findPreprocessorEnd(String line, int start) {
            int i = start + 1; // 跳过'#'
            int n = line.length();

            // 跳过空白
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }

            // 查找指令名
            while (i < n && Character.isLetter(line.charAt(i))) {
                i++;
            }

            return i;
        }

        private boolean isHexStart(String line, int start, int lineLength) {
            if (start + 1 >= lineLength) return false;
            char ch1 = line.charAt(start);
            char ch2 = line.charAt(start + 1);
            return ch1 == '0' && (ch2 == 'x' || ch2 == 'X');
        }

        private boolean isBinaryStart(String line, int start, int lineLength) {
            if (start + 1 >= lineLength) return false;
            char ch1 = line.charAt(start);
            char ch2 = line.charAt(start + 1);
            return ch1 == '0' && (ch2 == 'b' || ch2 == 'B');
        }

        private int findHexNumberEnd(String line, int start) {
            int i = start + 2; // 跳过0x
            int n = line.length();
            String hexChars = "0123456789abcdefABCDEF";
            boolean hasDigit = false;

            while (i < n) {
                char ch = line.charAt(i);
                if (hexChars.indexOf(ch) >= 0) {
                    hasDigit = true;
                    i++;
                } else {
                    break;
                }
            }

            // 处理后缀
            if (i < n) {
                char suffix = line.charAt(i);
                if (suffix == 'u' || suffix == 'U') {
                    i++;
                    if (i < n) {
                        suffix = line.charAt(i);
                        if (suffix == 'l' || suffix == 'L') {
                            i++;
                            if (i < n && (line.charAt(i) == 'l' || line.charAt(i) == 'L')) {
                                i++;
                            }
                        }
                    }
                } else if (suffix == 'l' || suffix == 'L') {
                    i++;
                    if (i < n && (line.charAt(i) == 'l' || line.charAt(i) == 'L')) {
                        i++;
                    }
                    if (i < n) {
                        suffix = line.charAt(i);
                        if (suffix == 'u' || suffix == 'U') {
                            i++;
                        }
                    }
                }
            }

            if (!hasDigit) {
                return start + 2;
            }

            return i;
        }

        private int findBinaryNumberEnd(String line, int start) {
            int i = start + 2; // 跳过0b
            int n = line.length();
            boolean hasDigit = false;

            while (i < n) {
                char ch = line.charAt(i);
                if (ch == '0' || ch == '1') {
                    hasDigit = true;
                    i++;
                } else {
                    break;
                }
            }

            // 处理后缀
            if (i < n) {
                char suffix = line.charAt(i);
                if (suffix == 'u' || suffix == 'U') {
                    i++;
                    if (i < n) {
                        suffix = line.charAt(i);
                        if (suffix == 'l' || suffix == 'L') {
                            i++;
                            if (i < n && (line.charAt(i) == 'l' || line.charAt(i) == 'L')) {
                                i++;
                            }
                        }
                    }
                } else if (suffix == 'l' || suffix == 'L') {
                    i++;
                    if (i < n && (line.charAt(i) == 'l' || line.charAt(i) == 'L')) {
                        i++;
                    }
                    if (i < n) {
                        suffix = line.charAt(i);
                        if (suffix == 'u' || suffix == 'U') {
                            i++;
                        }
                    }
                }
            }

            if (!hasDigit) {
                return start + 2;
            }

            return i;
        }

        private int findNumberEnd(String line, int start) {
            if (isHexStart(line, start, line.length())) {
                return findHexNumberEnd(line, start);
            }

            if (isBinaryStart(line, start, line.length())) {
                return findBinaryNumberEnd(line, start);
            }

            int i = start;
            int n = line.length();
            boolean hasDot = false;
            boolean hasExponent = false;
            boolean isFloat = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (Character.isDigit(ch)) {
                    i++;
                } else if (ch == '.' && !hasDot && i + 1 < n && Character.isDigit(line.charAt(i + 1))) {
                    hasDot = true;
                    isFloat = true;
                    i++;
                } else if ((ch == 'e' || ch == 'E') && !hasExponent && i + 1 < n) {
                    char next = line.charAt(i + 1);
                    if (Character.isDigit(next) || ((next == '+' || next == '-')
                            && i + 2 < n && Character.isDigit(line.charAt(i + 2)))) {
                        hasExponent = true;
                        isFloat = true;
                        i += (next == '+' || next == '-') ? 3 : 2;
                    } else {
                        break;
                    }
                } else if (ch == 'f' || ch == 'F') {
                    // 浮点数后缀
                    i++;
                    break;
                } else if ((ch == 'u' || ch == 'U') && !isFloat) {
                    // 无符号整数后缀
                    i++;
                    if (i < n) {
                        char suffix = line.charAt(i);
                        if (suffix == 'l' || suffix == 'L') {
                            i++;
                            if (i < n && (line.charAt(i) == 'l' || line.charAt(i) == 'L')) {
                                i++;
                            }
                        }
                    }
                    break;
                } else if (ch == 'l' || ch == 'L') {
                    // 长整数后缀
                    i++;
                    if (i < n && (line.charAt(i) == 'l' || line.charAt(i) == 'L')) {
                        i++; // ll 或 LL
                    }
                    if (i < n) {
                        char suffix = line.charAt(i);
                        if (suffix == 'u' || suffix == 'U') {
                            i++;
                        }
                    }
                    break;
                } else {
                    break;
                }
            }

            return i;
        }

        private int findIdentifierEnd(String line, int start) {
            int i = start;
            while (i < line.length() &&
                    (Character.isJavaIdentifierPart(line.charAt(i)) || line.charAt(i) == '_')) {
                i++;
            }
            return i;
        }

        private int findMultiLineCommentEnd(String line, int start, boolean inMultiLineState) {
            int i = start;
            int n = line.length();

            if (!inMultiLineState) {
                i += 2; // 跳过/*
            }

            while (i + 1 < n) {
                if (line.charAt(i) == '*' && line.charAt(i + 1) == '/') {
                    return i + 2;
                }
                i++;
            }

            return -1;
        }

        @Override
        public String getName() {
            return "C/C++";
        }
    }

    /**
     * Smali语法分析器
     */
    public static class SmaliSyntaxAnalyzer extends SyntaxAnalyzer {
        private final Map<String, HighlightType> directives = new HashMap<>();
        private final Map<String, HighlightType> opcodes = new HashMap<>();
        private final Set<Character> operators = new HashSet<>(List.of('+','-','*', '/','=','&','|','^','~','!','<','>','?',':','.'));
        private final Set<Character> punctuation = new HashSet<>(List.of('(', ')', '{', '}', '[', ']', ',', ':', ';'));

        public SmaliSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));
            colorMap.put(HighlightType.NUMBER, ContextCompat.getColor(context, R.color.number_color));
            colorMap.put(HighlightType.KEYWORD_TYPE, ContextCompat.getColor(context, R.color.keyword_type_color));
            colorMap.put(HighlightType.OBJECT_TYPE, ContextCompat.getColor(context, R.color.object_type_color));
            colorMap.put(HighlightType.LABEL, ContextCompat.getColor(context, R.color.label_color));

            // 初始化关键字
            initKeywords();
            initOpcodes();
        }

        private void initKeywords() {
            for (String directive : SMALI_KEYWORDS) {
                directives.put(directive, HighlightType.KEYWORD);
            }
        }

        private void initOpcodes() {
            // 完整 Dalvik 指令集（含内部/优化/新版）
            for (String opcode : SMALI_OPCODES) {
                opcodes.put(opcode, HighlightType.KEYWORD);
            }
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            // 跳过行首空白
            i = skipWhitespace(line, i, n);

            // 检查是否为.field指令
            boolean isFieldDirective = i + 6 <= n && line.startsWith(".field", i);

            // 重置i到行首
            i = skipWhitespace(line, 0, n);

            while (i < n) {
                char ch = line.charAt(i);

                // 处理注释
                if (ch == '#') {
                    // 行注释，直到行尾
                    info.spans.add(new HighlightSpan(i, n, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                    break;
                }

                // 处理字符串
                else if (ch == '"') {
                    int stringEnd = findStringEnd(line, i);
                    info.spans.add(new HighlightSpan(i, stringEnd, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    i = stringEnd;
                }

                // 处理十六进制数（包含负号的情况）
                else if (isHexStart(line, i, n)) {
                    int hexEnd = findHexNumberEnd(line, i);
                    info.spans.add(new HighlightSpan(i, hexEnd, HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                    i = hexEnd;
                }

                // 处理数字（包括负数和十进制）
                else if (Character.isDigit(ch) || (ch == '-' && i + 1 < n && Character.isDigit(line.charAt(i + 1)))) {
                    // 检查是否是负十六进制数（如果是，上面已经处理了）
                    // 这里只处理十进制数
                    int numEnd = findNumberEnd(line, i);
                    info.spans.add(new HighlightSpan(i, numEnd, HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                    i = numEnd;
                }

                // 处理对象类型（以L开头，包含完整路径）
                else if (ch == 'L') {
                    // 尝试找到对象类型的完整范围
                    int typeEnd = findObjectTypeEnd(line, i);
                    if (typeEnd > i) {
                        info.spans.add(new HighlightSpan(i, typeEnd, HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                        i = typeEnd;
                    } else {
                        // 如果不是完整的对象类型，按普通标识符处理
                        int idEnd = findIdentifierEnd(line, i);
                        info.spans.add(new HighlightSpan(i, idEnd, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i = idEnd;
                    }
                }

                // 处理数组类型（以[开头）
                else if (ch == '[') {
                    int arrayEnd = findArrayTypeEnd(line, i);
                    if (arrayEnd > i) {
                        info.spans.add(new HighlightSpan(i, arrayEnd, HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                        i = arrayEnd;
                    } else {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                }

                // 处理方法参数类型
                else if (ch == '(') {
                    int paramEnd = findMethodParamsEnd(line, i);
                    if (paramEnd > i) {
                        // 高亮参数类型
                        highlightMethodParams(line, i, paramEnd, info);
                        i = paramEnd;
                    } else {
                        info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                        i++;
                    }
                }

                // 处理标识符（可能是指令、寄存器、类型等）
                else if (Character.isLetter(ch) || ch == '.' || ch == '/' || ch == ';' || ch == '_' || ch == '$') {
                    int idEnd = findIdentifierEnd(line, i);
                    String word = line.substring(i, idEnd);

                    // 检查是否为以.开头的指令（新规则：高亮.及之后的整个单词）
                    if (ch == '.') {
                        // 高亮整个以.开头的单词
                        info.spans.add(new HighlightSpan(i, idEnd, HighlightType.KEYWORD_TYPE, colorMap.get(HighlightType.KEYWORD_TYPE)));

                        // 检查是否是.end指令，如果是则额外高亮下一个出现的词
                        if (word.equals(".end")) {
                            // 查找.end后面的下一个词
                            int nextWordStart = findNextWordAfterEnd(line, idEnd, n);
                            if (nextWordStart < n) {
                                int nextWordEnd = findIdentifierEnd(line, nextWordStart);
                                if (nextWordEnd > nextWordStart) {
                                    // 高亮下一个词
                                    info.spans.add(new HighlightSpan(nextWordStart, nextWordEnd,
                                            HighlightType.KEYWORD_TYPE, colorMap.get(HighlightType.KEYWORD_TYPE)));
                                }
                            }
                        }
                        // 如果是.field指令，设置isFieldDirective标志
                        else if (word.equals(".field")) {
                            isFieldDirective = true;
                        }

                        i = idEnd;
                        continue;
                    }
                    // 检查是否为指令
                    else if (opcodes.containsKey(word)) {
                        info.spans.add(new HighlightSpan(i, idEnd, HighlightType.KEYWORD, colorMap.get(HighlightType.KEYWORD)));
                    }
                    // 检查是否为修饰符
                    else if (directives.containsKey(word)) {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.KEYWORD, colorMap.get(HighlightType.KEYWORD)));
                    }
                    // 检查是否为基本类型（只有在特定上下文中才识别为类型）
                    else if (isPrimitiveTypeInContext(word, line, i)) {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                    }
                    // 检查是否为字段名（在.field指令中） - 优先于寄存器检测
                    else if (isFieldDirective && isFieldName(word, line, idEnd)) {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    // 新增：检查是否为字段引用（在->之后）
                    else if (isFieldReferencePart(word, line, i)) {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    // 检查是否为寄存器（以v或p开头，后跟数字） - 使用数字颜色
                    else if (isRegisterWord(word)) {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NUMBER, colorMap.get(HighlightType.NUMBER)));
                    }
                    // 检查是否为字段名或方法名（在特定上下文中）
                    else if (isFieldOrMethodName(word, line, i)) {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    // 处理 -> 字段引用
                    else if (word.contains("->")) {
                        // 将整个字段引用作为普通文本
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    else {
                        info.spans.add(new HighlightSpan(i, idEnd,
                                HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    }
                    i = idEnd;
                }

                // 处理冒号后的标签
                else if (ch == ':') {
                    // 检查冒号后面是否是标签（不是类型）
                    if (i + 1 < n && isLabelAfterColon(line, i)) {
                        int labelEnd = findLabelAfterColon(line, i);
                        if (labelEnd > i) {
                            info.spans.add(new HighlightSpan(i, labelEnd, HighlightType.LABEL, colorMap.get(HighlightType.LABEL)));
                            i = labelEnd;
                            continue;
                        }
                    }
                    // 否则按普通字符处理
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }

                // 处理标点符号
                else if (punctuation.contains(ch)) {
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }

                // 处理操作符
                else if (operators.contains(ch)) {
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }

                // 处理字段引用符号 ->
                else if (ch == '-' && i + 1 < n && line.charAt(i + 1) == '>') {
                    info.spans.add(new HighlightSpan(i, i + 2, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i += 2;
                }

                // 其他字符
                else {
                    info.spans.add(new HighlightSpan(i, i + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    i++;
                }

                // 跳过空白
                i = skipWhitespace(line, i, n);
            }

            return new Pair<>(info, endState);
        }

        /**
         * 检查是否为字段引用的一部分（在->符号之后）
         */
        private boolean isFieldReferencePart(String word, String line, int start) {
            if (word == null || word.isEmpty()) {
                return false;
            }

            // 检查当前位置前面是否有 "->"
            int n = line.length();

            // 向前查找 "->"
            for (int j = Math.max(0, start - 10); j < start; j++) {
                if (j + 2 <= n && line.charAt(j) == '-' && line.charAt(j + 1) == '>') {
                    // 找到了 "->"

                    // 检查 "->" 后面是否有冒号（表示类型）
                    for (int k = start + word.length(); k < Math.min(n, start + word.length() + 10); k++) {
                        if (line.charAt(k) == ':') {
                            // 如果单词后面有冒号，那么它是字段名
                            return true;
                        }
                    }

                    break;
                }
            }

            return false;
        }

        /**
         * 判断冒号后是否是标签而不是类型
         * 排除以下情况：
         * 1. :Z, :I, :V 等基本类型
         * 2. :Ljava/lang/String; 等对象类型
         * 3. :[I, :[Ljava/lang/String; 等数组类型
         */
        private boolean isLabelAfterColon(String line, int colonIndex) {
            int n = line.length();
            int i = colonIndex + 1;

            // 跳过空格
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }

            if (i >= n) {
                return false;
            }

            char firstChar = line.charAt(i);

            // 检查是否是有效类型字符
            if (isPrimitiveChar(firstChar)) {
                return false; // 基本类型
            }

            // 检查是否是对象类型（以L开头）
            if (firstChar == 'L') {
                // 查找对象类型结尾（分号）
                int j = i;
                while (j < n) {
                    if (line.charAt(j) == ';') {
                        return false; // 是对象类型
                    }
                    if (line.charAt(j) == ' ' || line.charAt(j) == '\t' || line.charAt(j) == ',') {
                        break;
                    }
                    j++;
                }
            }

            // 检查是否是数组类型（以[开头）
            if (firstChar == '[') {
                return false; // 数组类型
            }

            // 检查是否是寄存器（以v或p开头）
            if (firstChar == 'v' || firstChar == 'p') {
                int j = i + 1;
                while (j < n && Character.isDigit(line.charAt(j))) {
                    j++;
                }
                if (j > i + 1) {
                    // 检查后面是否有非标识符字符
                    if (j >= n || !Character.isJavaIdentifierPart(line.charAt(j))) {
                        return false; // 是寄存器
                    }
                }
            }

            // 排除特定上下文中可能被误判为标签的情况
            // 向前检查是否是字段声明或字段引用
            for (int j = Math.max(0, colonIndex - 20); j < colonIndex; j++) {
                // 检查是否是字段声明
                if (j + 6 <= colonIndex && line.startsWith(".field", j)) {
                    return false; // 字段声明中的冒号
                }
                // 检查是否是iput/iget等指令
                if (line.substring(Math.max(0, j - 4), Math.min(colonIndex, j + 4)).contains("iput") ||
                        line.substring(Math.max(0, j - 4), Math.min(colonIndex, j + 4)).contains("iget") ||
                        line.substring(Math.max(0, j - 4), Math.min(colonIndex, j + 4)).contains("sput") ||
                        line.substring(Math.max(0, j - 4), Math.min(colonIndex, j + 4)).contains("sget")) {
                    return false; // 字段引用中的冒号
                }
            }

            // 检查冒号前是否有字段引用符号 ->
            for (int j = Math.max(0, colonIndex - 10); j < colonIndex; j++) {
                if (j + 2 <= colonIndex && line.charAt(j) == '-' && line.charAt(j + 1) == '>') {
                    return false; // 字段引用中的冒号
                }
            }

            return true; // 可能是标签
        }

        /**
         * 查找冒号后的标签结束位置
         */
        private int findLabelAfterColon(String line, int colonIndex) {
            int i = colonIndex + 1;
            int n = line.length();

            // 跳过空格
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }

            // 标签可以包含字母、数字、下划线、点
            while (i < n) {
                char ch = line.charAt(i);
                if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == '$') {
                    i++;
                } else {
                    break;
                }
            }

            return i;
        }

        /**
         * 查找.end指令后面的下一个词
         * @param line 当前行
         * @param endIndex .end指令结束位置
         * @param n 行长度
         * @return 下一个词的开始位置，如果没有找到则返回n
         */
        private int findNextWordAfterEnd(String line, int endIndex, int n) {
            int i = endIndex;

            // 跳过空白
            i = skipWhitespace(line, i, n);

            // 如果当前位置已经是行尾或注释，返回n
            if (i >= n || line.charAt(i) == '#') {
                return n;
            }

            return i;
        }

        // 新增方法：检查是否为字段名（在.field指令中）
        private boolean isFieldName(String word, String line, int end) {
            if (word == null || word.isEmpty()) {
                return false;
            }

            // 在.field指令中，字段名后面通常有冒号和类型
            // 查找当前单词后面的字符
            int n = line.length();
            int j = end;

            // 跳过空白
            while (j < n && Character.isWhitespace(line.charAt(j))) {
                j++;
            }

            // 如果下一个字符是冒号，那么这很可能是字段名
            return j < n && line.charAt(j) == ':';
        }

        // 修改原有的 isFieldOrMethodName 方法
        private boolean isFieldOrMethodName(String word, String line, int start) {
            if (word == null || word.isEmpty()) {
                return false;
            }

            // 检查是否为单个大写字母的字段名（如 Z）
            if (word.length() == 1 && Character.isUpperCase(word.charAt(0))) {
                // 检查上下文：如果在.field指令中，且后面有冒号，则是字段名
                int n = line.length();

                // 向前查找是否有.field指令
                for (int i = Math.max(0, start - 20); i < start; i++) {
                    if (i + 6 <= n && line.startsWith(".field", i)) {
                        // 向后查找是否有冒号
                        for (int j = start + 1; j < Math.min(n, start + 10); j++) {
                            if (line.charAt(j) == ':') {
                                return true;
                            }
                        }
                    }
                }
            }

            return false;
        }

        @Override
        public String getName() {
            return "Smali";
        }

        // ==================== 辅助方法 ====================

        private int skipWhitespace(String line, int start, int n) {
            int i = start;
            while (i < n && Character.isWhitespace(line.charAt(i))) {
                i++;
            }
            return i;
        }

        private int findStringEnd(String line, int start) {
            int i = start + 1;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // 处理转义字符
                if (ch == '\\' && i + 1 < n) {
                    i += 2;
                    continue;
                }

                if (ch == '"') {
                    return i + 1;
                }

                i++;
            }

            return n;
        }

        private boolean isHexStart(String line, int start, int n) {
            if (start >= n) return false;

            int i = start;

            // 检查是否有负号
            if (line.charAt(i) == '-') {
                i++;
            }

            // 检查剩余长度是否足够
            if (i + 2 > n) return false;

            char first = line.charAt(i);
            char second = line.charAt(i + 1);

            return (first == '0' && (second == 'x' || second == 'X'));
        }

        private int findHexNumberEnd(String line, int start) {
            int i = start;
            int n = line.length();

            // 处理负号
            if (i < n && line.charAt(i) == '-') {
                i++;
            }

            // 检查是否有 "0x" 或 "0X"
            if (i + 2 > n) return start;
            if (!(line.charAt(i) == '0' && (line.charAt(i + 1) == 'x' || line.charAt(i + 1) == 'X'))) {
                return start;
            }

            i += 2; // 跳过 "0x" 或 "0X"

            while (i < n) {
                char ch = Character.toLowerCase(line.charAt(i));
                if ((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f')) {
                    i++;
                } else {
                    break;
                }
            }

            // 可能的后缀（如L表示long）
            if (i < n) {
                char suffix = Character.toLowerCase(line.charAt(i));
                // 根据.array-data指令的宽度确定允许的后缀
                // 1字节: t(boolean), b(byte)
                // 2字节: s(short)
                // 4字节: f(float), 无后缀或i(int)
                // 8字节: d(double), l(long)
                if (suffix == 't' || suffix == 'b' || suffix == 's' ||
                        suffix == 'f' || suffix == 'i' || suffix == 'd' || suffix == 'l') {
                    i++;
                }
            }

            return i;
        }

        private int findNumberEnd(String line, int start) {
            int i = start;
            int n = line.length();

            // 处理负号
            if (i < n && line.charAt(i) == '-') {
                i++;
            }

            boolean hasDigit = false;

            while (i < n && Character.isDigit(line.charAt(i))) {
                hasDigit = true;
                i++;
            }

            // 如果没有数字，则不是有效的数字
            if (!hasDigit) {
                return start;
            }

            // 可能的后缀
            if (i < n) {
                char suffix = Character.toLowerCase(line.charAt(i));
                // 十进制数的后缀规则
                // t(boolean), b(byte), s(short), l(long), f(float), d(double)
                if (suffix == 't' || suffix == 'b' || suffix == 's' || suffix == 'l' || suffix == 'f' || suffix == 'd') {
                    i++;
                }
            }

            return i;
        }

        private int findIdentifierEnd(String line, int start) {
            int i = start;
            int n = line.length();

            while (i < n) {
                char ch = line.charAt(i);

                // Smali标识符可以包含的字符：字母、数字、下划线、斜杠、分号、点、方括号、L、$、-、>
                if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '/' ||
                        ch == ';' || ch == '.' || ch == '[' || ch == ']' || ch == '$' ||
                        ch == '-' || ch == '>' || ch == '<') {
                    i++;
                } else {
                    break;
                }
            }

            return i;
        }

        private int findObjectTypeEnd(String line, int start) {
            int i = start;
            int n = line.length();
            boolean foundSemicolon = false;

            while (i < n) {
                char ch = line.charAt(i);

                if (ch == ';') {
                    foundSemicolon = true;
                    i++;
                    break;
                }

                // 对象类型可能包含: ->
                if (i + 2 < n && line.charAt(i) == '-' && line.charAt(i + 1) == '>') {
                    // 遇到->说明是字段引用，只高亮到分号
                    // 回退到分号位置
                    int j = i;
                    while (j > start && line.charAt(j) != ';') {
                        j--;
                    }
                    if (j > start && line.charAt(j) == ';') {
                        i = j + 1;
                        foundSemicolon = true;
                    }
                    break;
                }

                i++;
            }

            // 如果没有找到分号，则不是有效的对象类型
            if (!foundSemicolon) {
                return start;
            }

            return i;
        }

        private int findArrayTypeEnd(String line, int start) {
            int i = start;
            int n = line.length();

            // 跳过所有[
            while (i < n && line.charAt(i) == '[') {
                i++;
            }

            if (i >= n) {
                return start;
            }

            char ch = line.charAt(i);

            // 如果是对象类型
            if (ch == 'L') {
                int objEnd = findObjectTypeEnd(line, i);
                if (objEnd > i) {
                    return objEnd;
                }
            }
            // 如果是基本类型
            else if (isPrimitiveChar(ch)) {
                return i + 1;
            }

            return start;
        }

        private int findMethodParamsEnd(String line, int start) {
            int i = start;
            int n = line.length();
            int parenDepth = 0;

            while (i < n) {
                char ch = line.charAt(i);

                if (ch == '(') {
                    parenDepth++;
                } else if (ch == ')') {
                    parenDepth--;
                    if (parenDepth == 0) {
                        // 找到匹配的右括号
                        // 还需要找到返回类型
                        i++; // 跳过)

                        // 跳过可能的空格
                        while (i < n && Character.isWhitespace(line.charAt(i))) {
                            i++;
                        }

                        // 读取返回类型
                        if (i < n) {
                            if (line.charAt(i) == 'L') {
                                int objEnd = findObjectTypeEnd(line, i);
                                if (objEnd > i) {
                                    return objEnd;
                                }
                            } else if (line.charAt(i) == '[') {
                                int arrayEnd = findArrayTypeEnd(line, i);
                                if (arrayEnd > i) {
                                    return arrayEnd;
                                }
                            } else if (isPrimitiveChar(line.charAt(i))) {
                                return i + 1;
                            }
                        }

                        return i;
                    }
                }

                i++;
            }

            return start;
        }

        private void highlightMethodParams(String line, int start, int end, LineHighlightInfo info) {
            int i = start;
            int n = Math.min(end, line.length());

            // 首先高亮左括号
            info.spans.add(new HighlightSpan(i, i + 1,
                    HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
            i++;

            // 高亮参数类型
            while (i < n && line.charAt(i) != ')') {
                char ch = line.charAt(i);

                if (ch == 'L') {
                    int objEnd = findObjectTypeEnd(line, i);
                    if (objEnd > i && objEnd <= n) {
                        info.spans.add(new HighlightSpan(i, objEnd,
                                HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                        i = objEnd;
                    } else {
                        i++;
                    }
                } else if (ch == '[') {
                    int arrayEnd = findArrayTypeEnd(line, i);
                    if (arrayEnd > i && arrayEnd <= n) {
                        info.spans.add(new HighlightSpan(i, arrayEnd,
                                HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                        i = arrayEnd;
                    } else {
                        i++;
                    }
                } else if (isPrimitiveChar(ch)) {
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                    i++;
                } else {
                    // 其他字符（如空格）按普通文本处理
                    i++;
                }
            }

            // 高亮右括号
            if (i < n && line.charAt(i) == ')') {
                info.spans.add(new HighlightSpan(i, i + 1,
                        HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                i++;
            }

            // 高亮返回类型
            if (i < n) {
                char ch = line.charAt(i);

                if (ch == 'L') {
                    int objEnd = findObjectTypeEnd(line, i);
                    if (objEnd > i && objEnd <= n) {
                        info.spans.add(new HighlightSpan(i, objEnd,
                                HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                    }
                } else if (ch == '[') {
                    int arrayEnd = findArrayTypeEnd(line, i);
                    if (arrayEnd > i && arrayEnd <= n) {
                        info.spans.add(new HighlightSpan(i, arrayEnd,
                                HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                    }
                } else if (isPrimitiveChar(ch)) {
                    info.spans.add(new HighlightSpan(i, i + 1,
                            HighlightType.OBJECT_TYPE, colorMap.get(HighlightType.OBJECT_TYPE)));
                }
            }
        }

        /**
         * 检查单词是否为基本类型，但只有在特定上下文中才识别为类型
         */
        private boolean isPrimitiveTypeInContext(String word, String line, int start) {
            if (word == null || word.isEmpty()) {
                return false;
            }

            // 检查是否为基本类型字符
            if (!isPrimitiveChar(word.charAt(0))) {
                return false;
            }

            // 检查前面是否有冒号（如 :Z）
            if (start > 0 && line.charAt(start - 1) == ':') {
                return true;
            }

            // 检查前面是否有左方括号（如 [I）
            if (start > 0 && line.charAt(start - 1) == '[') {
                return true;
            }

            // 检查前面是否有分号（对象类型后面跟着的基本类型）
            if (start > 0 && line.charAt(start - 1) == ';') {
                return true;
            }

            // 检查是否在对象类型内部（如 Ljava/lang/Object;）
            // 寻找前面的L和后面的;
            for (int i = Math.max(0, start - 20); i < start; i++) {
                if (line.charAt(i) == 'L') {
                    // 检查从L到当前位置是否有分号
                    for (int j = i + 1; j < start; j++) {
                        if (line.charAt(j) == ';') {
                            // 如果在L和;之间，那么就是对象类型的一部分
                            return true;
                        }
                    }
                }
            }

            return false;
        }

        private boolean isPrimitiveChar(char ch) {
            return ch == 'V' || ch == 'Z' || ch == 'B' || ch == 'S' ||
                    ch == 'C' || ch == 'I' || ch == 'J' || ch == 'F' || ch == 'D';
        }

        private boolean isRegisterWord(String word) {
            if (word == null || word.isEmpty()) {
                return false;
            }

            // 寄存器通常以v或p开头，后跟数字
            if ((word.startsWith("v") || word.startsWith("p")) && word.length() > 1) {
                // 检查后面的字符是否为数字
                for (int i = 1; i < word.length(); i++) {
                    if (!Character.isDigit(word.charAt(i))) {
                        return false;
                    }
                }
                return true;
            }

            // 参数寄存器可能以param开头
            return word.startsWith("param");
        }
    }

    /**
     * XML语法分析器
     */
    public static class XmlSyntaxAnalyzer extends SyntaxAnalyzer {

        public XmlSyntaxAnalyzer(Context context) {
            colorMap.setDefaultColor(ContextCompat.getColor(context, R.color.text_color));
            // 初始化颜色映射（请确保 colors.xml 中定义了以下颜色资源）
            colorMap.put(HighlightType.NORMAL, ContextCompat.getColor(context, R.color.text_color));
            colorMap.put(HighlightType.TAG, ContextCompat.getColor(context, R.color.xml_tag_color));          // 标签名
            colorMap.put(HighlightType.PROPERTY, ContextCompat.getColor(context, R.color.xml_property_color));// 属性名
            colorMap.put(HighlightType.STRING, ContextCompat.getColor(context, R.color.string_color));    // 属性值
            colorMap.put(HighlightType.COMMENT, ContextCompat.getColor(context, R.color.comment_color));  // 注释
            colorMap.put(HighlightType.ANNOTATION, ContextCompat.getColor(context, R.color.comment_color)); // 处理指令
            colorMap.put(HighlightType.KEYWORD, ContextCompat.getColor(context, R.color.keyword_color));  // 实体引用
            colorMap.put(HighlightType.NAMESPACE, ContextCompat.getColor(context, R.color.xml_namespace_color));

            // 如果没有定义某些颜色，可以回退到 NORMAL
            colorMap.putIfAbsent(HighlightType.TAG, colorMap.get(HighlightType.NORMAL));
            colorMap.putIfAbsent(HighlightType.PROPERTY, colorMap.get(HighlightType.NORMAL));
            colorMap.putIfAbsent(HighlightType.ANNOTATION, colorMap.get(HighlightType.NORMAL));
            colorMap.putIfAbsent(HighlightType.KEYWORD, colorMap.get(HighlightType.NORMAL));
        }

        @Override
        public String getName() {
            return "XML";
        }

        @Override
        public Pair<LineHighlightInfo, State> analyzeLine(String line, int lineIndex, State startState) {
            LineHighlightInfo info = new LineHighlightInfo();
            State endState = startState.copy();

            int i = 0;
            int n = line.length();

            while (i < n) {
                // 根据当前状态处理
                switch (endState.state) {
                    case 0: // 普通文本
                        i = handleTextState(line, i, n, info, endState);
                        break;
                    case 1: // 在标签内（未进入属性值）
                        i = handleTagState(line, i, n, info, endState);
                        break;
                    case 2: // 在注释内 <!-- ... -->
                        i = handleCommentState(line, i, n, info, endState);
                        break;
                    case 3: // 在 CDATA 内 <![CDATA[ ... ]]>
                        i = handleCDataState(line, i, n, info, endState);
                        break;
                    case 4: // 在处理指令内 <? ... ?>
                        i = handlePIState(line, i, n, info, endState);
                        break;
                    case 5: // 在双引号属性值内 "
                        i = handleStringState(line, i, n, info, endState, '"', 5);
                        break;
                    case 6: // 在单引号属性值内 '
                        i = handleStringState(line, i, n, info, endState, '\'', 6);
                        break;
                    default:
                        // 未知状态，回退到普通文本
                        endState.state = 0;
                        break;
                }
            }

            return new Pair<>(info, endState);
        }

        // ---------- 状态处理辅助方法 ----------

        /** 处理普通文本状态（state=0） */
        private int handleTextState(String line, int pos, int len, LineHighlightInfo info, State state) {
            char ch = line.charAt(pos);

            if (ch == '<') {
                // 尝试识别注释 / CDATA / 处理指令 / 开始标签
                if (pos + 3 < len && line.startsWith("<!--", pos)) {
                    // 注释开始
                    int end = findCommentEnd(line, pos + 4);
                    if (end > pos) {
                        info.spans.add(new HighlightSpan(pos, end, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        state.state = 0;
                        return end;
                    } else {
                        // 本行未结束
                        info.spans.add(new HighlightSpan(pos, len, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                        state.state = 2; // 进入注释状态
                        return len;
                    }
                } else if (pos + 8 < len && line.startsWith("<![CDATA[", pos)) {
                    // CDATA 开始
                    int end = findCDataEnd(line, pos + 9);
                    if (end > pos) {
                        info.spans.add(new HighlightSpan(pos, end, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        state.state = 0;
                        return end;
                    } else {
                        info.spans.add(new HighlightSpan(pos, len, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                        state.state = 3; // 进入 CDATA 状态
                        return len;
                    }
                } else if (pos + 1 < len && line.charAt(pos + 1) == '?') {
                    // 处理指令开始：将 "<?" 高亮为 NORMAL
                    info.spans.add(new HighlightSpan(pos, pos + 2, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    // 进入 PI 内部状态 (state=4)
                    state.state = 4;
                    state.bracketDepth = 0; // 0 表示尚未读取目标名称（第一个标识符）
                    return pos + 2;
                } else {
                    // 普通开始标签
                    info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    state.state = 1;      // 进入标签内
                    state.bracketDepth = 0; // 0表示还未读取标签名
                    return pos + 1;
                }
            } else if (ch == '&') {
                // 实体引用
                int end = findEntityEnd(line, pos);
                if (end > pos) {
                    info.spans.add(new HighlightSpan(pos, end, HighlightType.KEYWORD, colorMap.get(HighlightType.KEYWORD)));
                    return end;
                } else {
                    // 非完整实体，当作普通文本
                    info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    return pos + 1;
                }
            } else {
                // 普通文本（连续合并以提高效率）
                int start = pos;
                while (pos < len && line.charAt(pos) != '<' && line.charAt(pos) != '&') {
                    pos++;
                }
                info.spans.add(new HighlightSpan(start, pos, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos;
            }
        }

        /** 处理标签内状态（state=1） */
        private int handleTagState(String line, int pos, int len, LineHighlightInfo info, State state) {
            char ch = line.charAt(pos);

            if (ch == '>') {
                // 标签结束
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                state.state = 0; // 回到普通文本
                return pos + 1;
            } else if (ch == '/') {
                // 自闭合标签的 /
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos + 1;
            } else if (Character.isWhitespace(ch)) {
                // 空白
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos + 1;
            } else if (ch == '=') {
                // 等号
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos + 1;
            } else if (ch == '"' || ch == '\'') {
                // 直接进入字符串状态处理整个属性值（包括引号）
                return handleStringState(line, pos, len, info, state, ch, (ch == '"') ? 5 : 6);
            } else if (isNameStartChar(ch)) {
                int start = pos;
                // 找到完整的标识符（可能包含冒号）
                while (pos < len && isNameChar(line.charAt(pos))) {
                    pos++;
                }
                String fullName = line.substring(start, pos);

                // 检查是否包含命名空间前缀（冒号）
                int colonIndex = fullName.indexOf(':');
                if (colonIndex > 0) {

                    // 高亮前缀（NAMESPACE）
                    info.spans.add(new HighlightSpan(start, start + colonIndex,
                            HighlightType.NAMESPACE, colorMap.get(HighlightType.NAMESPACE)));
                    // 高亮冒号（可以单独作为一个普通字符，或者随前缀/本地名，这里随本地名前的冒号）
                    // 我们将冒号作为普通文本，但通常为了视觉统一，可以将其归为 NAMESPACE 或 PROPERTY
                    // 简单做法：将冒号与本地名一起着色为对应的类型
                    // 更精细：将冒号单独着色为 NORMAL。我们选择将冒号与本地名合并，但为了准确，最好将冒号单独高亮为普通文本。
                    // 这里采用精细方式：冒号单独作为普通文本
                    info.spans.add(new HighlightSpan(start + colonIndex, start + colonIndex + 1,
                            HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                    // 本地部分根据当前状态着色
                    HighlightType localType = (state.bracketDepth == 0) ? HighlightType.TAG : HighlightType.PROPERTY;
                    info.spans.add(new HighlightSpan(start + colonIndex + 1, pos,
                            localType, colorMap.get(localType)));
                } else {
                    // 无前缀，直接按原逻辑着色
                    HighlightType type = (state.bracketDepth == 0) ? HighlightType.TAG : HighlightType.PROPERTY;
                    info.spans.add(new HighlightSpan(start, pos, type, colorMap.get(type)));
                }

                // 更新标签名标记（如果是标签名）
                if (state.bracketDepth == 0) {
                    state.bracketDepth = 1; // 已读取标签名
                }
                return pos;
            } else {
                // 其他字符（如数字、符号等）作为普通文本
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos + 1;
            }
        }

        /** 处理注释内状态（state=2） */
        private int handleCommentState(String line, int pos, int len, LineHighlightInfo info, State state) {
            int end = findCommentEnd(line, pos);
            if (end > pos) {
                info.spans.add(new HighlightSpan(pos, end, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                state.state = 0;
                return end;
            } else {
                // 整行都是注释
                info.spans.add(new HighlightSpan(pos, len, HighlightType.COMMENT, colorMap.get(HighlightType.COMMENT)));
                return len;
            }
        }

        /** 处理 CDATA 内状态（state=3） */
        private int handleCDataState(String line, int pos, int len, LineHighlightInfo info, State state) {
            int end = findCDataEnd(line, pos);
            if (end > pos) {
                info.spans.add(new HighlightSpan(pos, end, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                state.state = 0;
                return end;
            } else {
                info.spans.add(new HighlightSpan(pos, len, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                return len;
            }
        }

        /** 处理 PI 内部状态 (state=4) */
        private int handlePIState(String line, int pos, int len, LineHighlightInfo info, State state) {
            char ch = line.charAt(pos);

            // 检测是否到达 PI 结束符 "?>"
            if (ch == '?' && pos + 1 < len && line.charAt(pos + 1) == '>') {
                info.spans.add(new HighlightSpan(pos, pos + 2, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                state.state = 0; // 回到普通文本
                return pos + 2;
            }

            // 空白字符
            if (Character.isWhitespace(ch)) {
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos + 1;
            }

            // 等号
            if (ch == '=') {
                info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
                return pos + 1;
            }

            // 引号 -> 进入属性值字符串
            if (ch == '"' || ch == '\'') {
                return handleStringState(line, pos, len, info, state, ch, 7); // 字符串结束后回到 PI 内部 (7)
            }

            // 标识符（属性名或目标名称）
            if (isNameStartChar(ch)) {
                int start = pos;
                while (pos < len && isNameChar(line.charAt(pos))) {
                    pos++;
                }
                String fullName = line.substring(start, pos);

                // 检查命名空间前缀（如 android:）
                int colonIndex = fullName.indexOf(':');
                if (colonIndex > 0) {
                    // 前缀 + 冒号 作为 NAMESPACE（可选，根据项目配置）
                    info.spans.add(new HighlightSpan(start, start + colonIndex + 1,
                            HighlightType.NAMESPACE, colorMap.get(HighlightType.NAMESPACE)));
                    // 本地部分作为 PROPERTY
                    info.spans.add(new HighlightSpan(start + colonIndex + 1, pos,
                            HighlightType.PROPERTY, colorMap.get(HighlightType.PROPERTY)));
                } else {
                    // 无前缀，直接作为 PROPERTY 高亮（包括目标名称如 "xml"）
                    info.spans.add(new HighlightSpan(start, pos, HighlightType.PROPERTY, colorMap.get(HighlightType.PROPERTY)));
                }

                // 标记已读取目标名称（如果尚未读取）
                if (state.bracketDepth == 0) {
                    state.bracketDepth = 1;
                }
                return pos;
            }

            // 其他字符（如数字、符号）作为普通文本
            info.spans.add(new HighlightSpan(pos, pos + 1, HighlightType.NORMAL, colorMap.get(HighlightType.NORMAL)));
            return pos + 1;
        }

        /** 处理属性值内状态（state=5 双引号，state=6 单引号） */
        private int handleStringState(String line, int pos, int len, LineHighlightInfo info, State state, char quote, int nextState) {
            int start = pos;  // 起始位置包含引号
            // 跳过起始引号（如果有），以便后续查找内容
            if (pos < len && line.charAt(pos) == quote) {
                pos++;
            }

            while (pos < len) {
                char ch = line.charAt(pos);

                if (ch == quote) {
                    // 找到结束引号，将整个区间 [start, pos+1] 作为字符串高亮
                    info.spans.add(new HighlightSpan(start, pos + 1, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    state.state = 1; // 回到标签内
                    return pos + 1;
                } else if (ch == '&') {
                    // 先添加当前位置之前的字符串段（如果存在）
                    if (pos > start) {
                        info.spans.add(new HighlightSpan(start, pos, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
                    }
                    int entityEnd = findEntityEnd(line, pos);
                    if (entityEnd > pos) {
                        // 完整实体，作为 KEYWORD 高亮
                        info.spans.add(new HighlightSpan(pos, entityEnd, HighlightType.KEYWORD, colorMap.get(HighlightType.KEYWORD)));
                        start = entityEnd;
                        pos = entityEnd;
                    } else {
                        // 不完整实体，将 '&' 视为普通字符，继续累积到字符串中
                        // 跳过 '&'，但保持 start 不变，以便后续字符继续累积
                        pos++;
                    }
                } else {
                    pos++;
                }
            }

            // 行结束未找到结束引号，剩余部分全部作为字符串（包括起始引号）
            info.spans.add(new HighlightSpan(start, len, HighlightType.STRING, colorMap.get(HighlightType.STRING)));
            state.state = nextState; // 保持当前字符串状态
            return len;
        }

        // ---------- 辅助方法：查找各种块的结束位置 ----------

        /** 查找注释结束位置（返回结束索引，即 "--> 之后的位置"） */
        private int findCommentEnd(String line, int start) {
            int i = line.indexOf("-->", start);
            return i >= 0 ? i + 3 : -1;
        }

        /** 查找 CDATA 结束位置 */
        private int findCDataEnd(String line, int start) {
            int i = line.indexOf("]]>", start);
            return i >= 0 ? i + 3 : -1;
        }

        /** 查找实体引用结束位置（从 '&' 开始，到 ';' 结束） */
        private int findEntityEnd(String line, int start) {
            if (line.charAt(start) != '&') return start;
            int i = start + 1;
            int n = line.length();
            while (i < n) {
                char ch = line.charAt(i);
                if (ch == ';') {
                    return i + 1; // 包含分号
                }
                if (!Character.isLetterOrDigit(ch) && ch != '#') {
                    break; // 非法字符，不是有效实体
                }
                i++;
            }
            return start; // 未找到完整实体
        }

        /** 判断是否为 XML 名称起始字符（字母、下划线、冒号） */
        private boolean isNameStartChar(char ch) {
            return Character.isLetter(ch) || ch == '_' || ch == ':';
        }

        /** 判断是否为 XML 名称字符（字母、数字、下划线、冒号、连字符、点） */
        private boolean isNameChar(char ch) {
            return Character.isLetterOrDigit(ch) || ch == '_' || ch == ':' || ch == '-' || ch == '.';
        }
    }

    /**
     * 构造函数，默认使用Java语法分析器
     */
    public SyntaxHighlighter(Context context, HighlighterListener listener) {
        this.context = context;
        this.listener = listener;
    }

    private SyntaxAnalyzer createSyntaxAnalyzer(String language, Context context) {
        language = language == null ? "" : language.toLowerCase();
        SyntaxAnalyzer syntaxAnalyzer = syntaxAnalyzerMap.get(language);
        if (syntaxAnalyzer != null) {
            clearCache();
            syntaxAnalyzerMap.put(language, syntaxAnalyzer);
            return syntaxAnalyzer;
        }
        switch (language) {
            case "java":
                return new JavaSyntaxAnalyzer(context);
            case "python":
                return new PythonSyntaxAnalyzer(context);
            case "json":
                return new JsonSyntaxAnalyzer(context);
            case "js":
            case "javascript":
                return new JavascriptSyntaxAnalyzer(context);
            case "css":
                return new CssSyntaxAnalyzer(context);
            case "html":
            case "htm":
            case "xhtml":
                return new HtmlSyntaxAnalyzer(context);
            case "c":
            case "c++":
            case "cpp":
                return new CppSyntaxAnalyzer(context);
            case "smali":
                return new SmaliSyntaxAnalyzer(context);
            case "xml":
            case "xaml":
            case "xsd":
            case "xslt":
                return new XmlSyntaxAnalyzer(context);
            default:
                return null;
        }
    }

    /**
     * 设置文本内容
     * @param text 新文本
     * @param language 语言
     */
    public void setText(String text, String language) {
        if (text == null || text.isEmpty()) {
            clearCache();
            return;
        }
        setTextInternal(text, language);
    }

    /**
     * 设置文本内容
     */
    public void setTextInternal(String text, String language) {
        /* 创建/切换分析器 */
        if (currentAnalyzer == null || !currentAnalyzer.getName().equalsIgnoreCase(language)) {
            currentAnalyzer = createSyntaxAnalyzer(language, context);
        }
        if (currentAnalyzer == null) return;

        if (highlightFuture != null && !highlightFuture.isDone()) {
            highlightFuture.cancel(true);
        }

        highlightFuture = executor.submit(() -> {
            /* 线程被中断立即退出 */
            if (Thread.currentThread().isInterrupted()) return;

            // 分析文本
            currentAnalyzer.analyzeAll(text);

            listener.onHighlightUpdated();
        });
    }

    public void insertText(String insertText, int insertIndex, int insertStartLine, String fullText) {
        if (currentAnalyzer == null) return;

        boolean analyze = true;

        // 如果有正在执行的分析任务，取消并直接全量分析
        if (highlightFuture != null && !highlightFuture.isDone()) {
            highlightFuture.cancel(true);
            analyze = false;
        }

        // 尝试增量更新
        if (currentAnalyzer.insertText(insertText, insertIndex, insertStartLine, fullText, analyze)) {
            listener.onHighlightUpdated();
        } else {
            // 增量失败，全量分析
            setTextInternal(fullText, currentAnalyzer.getName());
        }
    }

    public void deleteText(int start, int end, int startLine, int endLine, String fullText) {
        if (currentAnalyzer == null) return;

        boolean analyze = true;

        // 如果有正在执行的分析任务，取消并直接全量分析
        if (highlightFuture != null && !highlightFuture.isDone()) {
            highlightFuture.cancel(true);
            analyze = false;
        }

        if (currentAnalyzer.deleteText(start, end, startLine, endLine, fullText, analyze)) {
            listener.onHighlightUpdated();
        } else {
            setTextInternal(fullText, currentAnalyzer.getName());
        }
    }

    public void replaceText(String newText, int start, int end, int startLine, int endLine, String fullText) {
        if (currentAnalyzer == null) return;

        boolean analyze = true;

        // 如果有正在执行的分析任务，取消并直接全量分析
        if (highlightFuture != null && !highlightFuture.isDone()) {
            highlightFuture.cancel(true);
            analyze = false;
        }

        if (currentAnalyzer.replaceText(newText, start, end, startLine, endLine, fullText, analyze)) {
            listener.onHighlightUpdated();
        } else {
            setTextInternal(fullText, currentAnalyzer.getName());
        }
    }

    /**
     * 获取指定行的高亮信息
     */
    public LineHighlightInfo getLineHighlight(int line) {
        return currentAnalyzer != null ? currentAnalyzer.getLineHighlight(line) : null;
    }

    /**
     * 获取在可见范围内的高亮片段
     */
    public List<HighlightSpan> getVisibleSpansForLine(int lineIndex, int visibleStart, int visibleEnd) {
        LineHighlightInfo lineHighlight = getLineHighlight(lineIndex);
        if (lineHighlight == null || lineHighlight.spans == null || lineHighlight.spans.isEmpty()) {
            return null;
        }

        List<HighlightSpan> spans = lineHighlight.spans;
        List<HighlightSpan> visibleSpans = new ArrayList<>();

        // 使用二分查找找到第一个起始位置 >= visibleStart 的span
        int left = 0;
        int right = spans.size() - 1;
        int startIndex = -1;

        while (left <= right) {
            int mid = left + (right - left) / 2;
            HighlightSpan span = spans.get(mid);

            if (span.start >= visibleStart) {
                startIndex = mid;
                right = mid - 1; // 继续向左查找更早的匹配
            } else if (span.end <= visibleStart) {
                // span在可见区域左侧，检查下一个
                left = mid + 1;
            } else {
                // span跨越visibleStart，记录下来
                startIndex = mid;
                right = mid - 1; // 继续向左查找更早的匹配
            }
        }

        // 如果没有找到合适的起始位置，检查最后一个span是否可能跨越visibleStart
        if (startIndex == -1) {
            HighlightSpan lastSpan = spans.get(spans.size() - 1);
            if (lastSpan.end > visibleStart) {
                startIndex = spans.size() - 1;
            } else {
                return visibleSpans; // 没有可见的span
            }
        }

        // 从startIndex开始遍历，直到span起始位置 >= visibleEnd
        for (int i = startIndex; i < spans.size(); i++) {
            HighlightSpan span = spans.get(i);

            // 如果span起始位置已经超过可见区域，停止遍历
            if (span.start >= visibleEnd) {
                break;
            }

            // 如果span结束位置在可见区域之前，跳过
            if (span.end <= visibleStart) {
                continue;
            }

            // 计算span在可见区域内的部分
            int spanStart = Math.max(span.start, visibleStart);
            int spanEnd = Math.min(span.end, visibleEnd);

            if (spanStart < spanEnd && span.type != HighlightType.NORMAL) {
                // 创建新的片段，限制在可见范围内
                HighlightSpan visibleSpan = new HighlightSpan(spanStart, spanEnd, span.type, span.color);
                visibleSpans.add(visibleSpan);
            }
        }

        // 注意：这里不需要再次排序，因为spans已经是排序的，且我们按顺序添加
        return visibleSpans;
    }

    /**
     * 获取显示行（自动换行模式）的高亮片段
     */
    public List<SyntaxHighlighter.HighlightSpan> getHighlightSpansForDisplayLine(int originalLineNumber, int visibleStart, int visibleEnd,
                                                                                 int originalLineStart, int displayLineStart,
                                                                                 int displayLineEnd) {

        // 获取当前显示行的原始行号
        if (originalLineNumber < 0) return null;

        // 获取原始行的高亮信息（原始行号从1开始，但getLineHighlight期望0-based索引）
        SyntaxHighlighter.LineHighlightInfo originalLineHighlight = getLineHighlight(originalLineNumber - 1);
        if (originalLineHighlight == null || originalLineHighlight.spans == null || originalLineHighlight.spans.isEmpty()) {
            return null;
        }

        List<SyntaxHighlighter.HighlightSpan> displaySpans = new ArrayList<>();
        List<SyntaxHighlighter.HighlightSpan> originalSpans = originalLineHighlight.spans;

        // 使用二分查找优化：找到第一个可能与显示行相交的span
        int startIndex = findFirstIntersectingSpanIndex(originalSpans, originalLineStart, displayLineStart, displayLineEnd);

        if (startIndex < 0) {
            return displaySpans; // 没有相交的span
        }

        // 从第一个可能相交的span开始遍历
        for (int i = startIndex; i < originalSpans.size(); i++) {
            SyntaxHighlighter.HighlightSpan span = originalSpans.get(i);

            // 计算span的绝对位置
            int absoluteSpanStart = originalLineStart + span.start;
            int absoluteSpanEnd = originalLineStart + span.end;

            // 如果span的绝对起始位置已经超过显示行的绝对结束位置，停止遍历
            if (absoluteSpanStart >= displayLineEnd) {
                break;
            }

            // 如果span的绝对结束位置在显示行绝对起始位置之前，跳过
            if (absoluteSpanEnd <= displayLineStart) {
                continue;
            }

            // 计算与当前显示行的交集
            int intersectStart = Math.max(absoluteSpanStart, displayLineStart);
            int intersectEnd = Math.min(absoluteSpanEnd, displayLineEnd);

            if (intersectStart < intersectEnd) {
                // 转换为当前显示行的相对位置
                int relativeStart = intersectStart - displayLineStart;
                int relativeEnd = intersectEnd - displayLineStart;

                // 进一步限制在可见范围内
                int visibleSpanStart = Math.max(relativeStart, visibleStart);
                int visibleSpanEnd = Math.min(relativeEnd, visibleEnd);

                if (visibleSpanStart < visibleSpanEnd) {
                    // 创建适用于当前显示行的高亮片段
                    SyntaxHighlighter.HighlightSpan displaySpan = new SyntaxHighlighter.HighlightSpan(
                            visibleSpanStart, visibleSpanEnd, span.type, span.color
                    );
                    displaySpans.add(displaySpan);
                }
            }
        }

        // 按起始位置排序
        if (!displaySpans.isEmpty()) {
            displaySpans.sort(Comparator.comparingInt(s -> s.start));
        }

        return displaySpans;
    }

    /**
     * 使用二分查找找到第一个可能与显示行相交的span索引
     */
    private int findFirstIntersectingSpanIndex(List<SyntaxHighlighter.HighlightSpan> spans, int originalLineStart, int displayAbsoluteStart,
                                               int displayAbsoluteEnd) {
        if (spans == null || spans.isEmpty()) {
            return -1;
        }

        int left = 0;
        int right = spans.size() - 1;
        int firstIntersectingIndex = -1;

        while (left <= right) {
            int mid = left + (right - left) / 2;
            SyntaxHighlighter.HighlightSpan span = spans.get(mid);

            // 计算当前span的绝对位置
            int absoluteSpanStart = originalLineStart + span.start;
            int absoluteSpanEnd = originalLineStart + span.end;

            // 检查当前span是否与显示行相交
            boolean intersects = (absoluteSpanEnd > displayAbsoluteStart && absoluteSpanStart < displayAbsoluteEnd);

            if (intersects) {
                // 找到相交的span，记录索引，并继续向左查找更早的可能相交的span
                firstIntersectingIndex = mid;
                right = mid - 1;
            } else if (absoluteSpanEnd <= displayAbsoluteStart) {
                // span在显示行左侧，向右查找
                left = mid + 1;
            } else {
                // span在显示行右侧，向左查找
                right = mid - 1;
            }
        }

        return firstIntersectingIndex;
    }

    /**
     * 所有的高亮信息是否为空
     */
    public boolean isEmpty() {
        return currentAnalyzer == null || currentAnalyzer.getAllHighlights().isEmpty();
    }

    /**
     * 清空高亮信息为空
     */
    public void clearCache() {
        if (currentAnalyzer != null) currentAnalyzer.clearCache();
    }

}