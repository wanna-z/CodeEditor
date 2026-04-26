package com.app.codeeditor;

import static com.app.codeeditor.Constant.run_mode_c;
import static com.app.codeeditor.Constant.run_mode_html;
import static com.app.codeeditor.Constant.run_mode_java;
import static com.app.codeeditor.Constant.run_mode_python;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import io.beautifier.css.CSSBeautifier;
import io.beautifier.html.HTMLBeautifier;
import io.beautifier.javascript.JavaScriptBeautifier;

public class CodeEditorActivity extends AppCompatActivity {

    private static class CacheInstanceState {
        CustomEditView codeEditText;
        String tvFileName;
        String tvFileEncoding;
        String saveEncoding;
        String originalContent;

        public CacheInstanceState(CustomEditView codeEditText, String[] strings) {
            this.codeEditText = codeEditText;
            this.originalContent = strings[0];
            this.tvFileName = strings[1];
            this.tvFileEncoding = strings[2];
            this.saveEncoding = strings[3];
        }

    }
    private static CacheInstanceState cacheInstanceState;
    private CustomEditView codeEditText;

    private SharedPreferences sp;
    private static final String pref_name = "CodeEditor";
    private static final String key_run_mode = "code_run_mode";
    private File codeEditorDir;
    private String cacheJavaCodeDir;
    private String cachePythonCodeDir;
    private String cacheHtmlCodeDir;
    private String cacheCCodeDir;

    private ActionBarDrawerToggle toggle;
    private TextView tvFileName;
    private TextView tvCursorPosition;
    private TextView tvFileEncoding;
    private PopupMenu popupMenu;

    private MenuItem undoItem;
    private MenuItem redoItem;

    Map<String, String> languageSuffixMap = Map.ofEntries(
            Map.entry(".txt", "无"),
            Map.entry(".mk", "无"),
            Map.entry(".java", "Java"),
            Map.entry(".py", "Python"),
            Map.entry(".htm", "HTML"),
            Map.entry(".html", "HTML"),
            Map.entry(".js", "Javascript"),
            Map.entry(".css", "CSS"),
            Map.entry(".c", "C"),
            Map.entry(".h", "C"),
            Map.entry(".cpp", "C++"),
            Map.entry(".hpp", "C++"),
            Map.entry(".json", "JSON"),
            Map.entry(".smali", "Smali"),
            Map.entry(".xml", "XML")
    );

    private String originalContent = "";
    private boolean skipSaving = false;

    private String saveEncoding = "UTF-8"; // 保存编码
    private final List<String> encodingList = Arrays.asList(
            "UTF-8", "GBK", "GB2312", "GB18030",
            "ISO-8859-1", "UTF-16", "UTF-16LE", "UTF-16BE",
            "BIG5", "Shift_JIS", "EUC-JP", "Windows-1252"
    );
    // 编码选择监听接口
    private interface EncodingSelectedListener {
        void onEncodingSelected(String encoding);
    }

    // 打开文档的回调
    private final ActivityResultLauncher<String[]> openDocumentLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                skipSaving = false;
                if (uri != null) {
                    loadFileContent(uri, tvFileEncoding.getText().toString());
                }
            });

    // 保存文档的回调（创建新文档）
    private final ActivityResultLauncher<String> createDocumentLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/octet-stream"), uri -> {
                skipSaving = false;
                if (uri != null) {
                    saveContentToFile(uri);
                }
            });

    private static final long MAX_FILE_SIZE = 20 * 1024 * 1024; // 20MB
    private Uri currentFileUri;

    private static String systemAbi = null;

    // 快捷工具栏
    private ShortcutToolbarView shortcutToolbarView;
    private LinearLayout functionPanelContainer;
    private TextInputEditText etSearchInput;
    private TextView tvSearchCount;
    private TextView tvSearchPrev;
    private TextView tvSearchNext;
    private boolean caseSensitive;
    private boolean wholeWord;

    public static class FileHelper {

        private static final String TAG = com.app.codeeditor.CodeEditorActivity.FileHelper.class.getName();

        public static void deleteSub(String dirPath) {
            if (dirPath == null || dirPath.trim().isEmpty()) {
                Log.e(TAG, "Invalid path: Path is null or empty.");
                return;
            }

            File root = new File(dirPath);          // 记住最外层目录
            deleteSub(root, root);                  // 用两个参数的私有方法递归
        }

        private static void deleteSub(File current, File root) {
            if (current == null || !current.exists()) return;

            if (current.isDirectory()) {
                File[] children = current.listFiles();
                if (children != null) {
                    for (File child : children) {
                        deleteSub(child, root);     // 递归
                    }
                }
            }

            // 只要不是最外层根目录，就删除
            if (!current.equals(root)) {
                if (!current.delete()) {
                    Log.e(TAG, "Failed to delete: " + current.getAbsolutePath());
                } else {
                    Log.d(TAG, "Deleted: " + current.getAbsolutePath());
                }
            }
        }

        public static void writeInputStreamToFile(InputStream inputStream, String targetDirPath, String fileName) throws IOException {
            // 检查目标目录是否存在，如果不存在则创建
            File targetDirectory = new File(targetDirPath);
            if (!targetDirectory.exists()) {
                targetDirectory.mkdirs();
            }

            // 构造目标文件路径
            File targetFile = new File(targetDirectory, fileName);

            // 使用文件输出流将输入流写入目标文件
            try (FileOutputStream fileOutputStream = new FileOutputStream(targetFile)) {
                byte[] buffer = new byte[16 * 1024];
                int length;
                while ((length = inputStream.read(buffer)) != -1) {
                    fileOutputStream.write(buffer, 0, length);
                }
            } finally {
                // 关闭输入流
                if (inputStream != null) {
                    inputStream.close();
                }
            }
        }

    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_code_editor);

        initViews();

        codeEditorDir = new File(getCacheDir().getAbsolutePath(), "CodeEditor");
        cacheJavaCodeDir = createCodeDir("java");
        cachePythonCodeDir = createCodeDir("python");
        cacheHtmlCodeDir = createCodeDir("html");
        cacheCCodeDir= createCodeDir("c");

        sp = getSharedPreferences(pref_name, MODE_PRIVATE);

        // 添加快捷键按钮
        setupShortcutButtons();

        String language = sp.getString(key_run_mode, "无");
        codeEditText.setLanguage(language);

        codeEditText.setTextChangeInterface(this::updateActionBarButtonState);

        codeEditText.setCursorPositionChangeInterface((lineIndex, cursorPositionInLine, hasSelection, selectionCount) -> {
            String text = lineIndex + ":" + cursorPositionInLine + (hasSelection ? " (" + selectionCount + ")" : "");
            if (!text.equals(tvCursorPosition.getText().toString())) tvCursorPosition.setText(text);
        }, true);

        // 键盘呼出时调整布局高度
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        if (cacheInstanceState != null) {
            codeEditText.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
                @Override
                public void onGlobalLayout() {
                    // 确保只执行一次，移除监听器
                    codeEditText.getViewTreeObserver().removeOnGlobalLayoutListener(this);

                    codeEditText.restoreInstanceState(cacheInstanceState.codeEditText);

                    tvFileName.setText(cacheInstanceState.tvFileName);
                    tvFileEncoding.setText(cacheInstanceState.tvFileEncoding);
                    originalContent = cacheInstanceState.originalContent;
                    saveEncoding = cacheInstanceState.saveEncoding;

                    updateActionBarButtonState();

                    cacheInstanceState = null;
                }
            });
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
            }
        });
    }

    private void initViews() {
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle("");
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setBackgroundDrawable(new ColorDrawable(ContextCompat.getColor(this, R.color.actionbar_color)));
        }
        DrawerLayout drawerLayout = findViewById(R.id.code_editor_layout);
        // 创建 ActionBarDrawerToggle，将抽屉与 ActionBar 图标关联
        toggle = new ActionBarDrawerToggle(this, drawerLayout, R.string.drawer_open, R.string.drawer_close);
        drawerLayout.addDrawerListener(toggle);
        toggle.syncState(); // 同步状态，显示汉堡图标
        // 修改汉堡菜单图标颜色
        toggle.getDrawerArrowDrawable().setColor(ContextCompat.getColor(this, R.color.tool_icon_color));

        // 初始化文件信息栏
        tvFileName = findViewById(R.id.tv_file_name);
        tvCursorPosition = findViewById(R.id.tv_cursor_position);
        tvFileEncoding = findViewById(R.id.tv_file_encoding);

        // 代码编辑区域
        codeEditText = findViewById(R.id.code_edit_text);

        // 工具栏
        shortcutToolbarView = findViewById(R.id.shortcut_toolbar_view);
        functionPanelContainer = findViewById(R.id.function_panel_container);

        // 设置功能面板
        setupSearchFunctionality();
    }

    private void setupSearchFunctionality() {
        // 获取搜索相关的视图
        etSearchInput = findViewById(R.id.et_search_input);
        tvSearchCount = findViewById(R.id.tv_search_count);
        tvSearchPrev = findViewById(R.id.search_prev);
        tvSearchNext = findViewById(R.id.search_next);
        TextView tvCaseSensitive = findViewById(R.id.case_sensitive);
        TextView tvWholeWord = findViewById(R.id.whole_word);
        TextView tvClose = findViewById(R.id.tv_close);

        // 初始化 UI 状态
        clearSearchUI();

        // 设置 codeEditText 的搜索回调
        if (codeEditText != null) {
            codeEditText.setTextSearchInterface(new CustomEditView.textSearchInterface() {
                @Override
                public void onSearchActive(String searchText) {
                    // 切换到搜索面板
                    openTargetViewPage();

                    // 直接更新输入框内容
                    if (etSearchInput != null && !searchText.equals(getTextFromEditText(etSearchInput))) {
                        etSearchInput.setText(searchText);
                        etSearchInput.setSelection(searchText.length());
                    }

                    // 执行搜索（延迟确保 UI 就绪）
                    functionPanelContainer.postDelayed(() -> performSearch(), 250);
                }

                @Override
                public void onUpdateSearchCount() {
                    // 搜索状态变化时刷新 UI
                    updateSearchUI();
                }
            });
        }

        // 搜索输入框的文本变化实时搜索
        etSearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String query = s.toString();
                if (!query.isEmpty()) {
                    performSearch();   // 直接执行搜索
                } else {
                    clearSearch();     // 清空搜索
                }
            }
        });

        // 输入法搜索键监听
        etSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });

        // 上一个按钮点击
        tvSearchPrev.setOnClickListener(v -> findPrevious());

        // 下一个按钮点击
        tvSearchNext.setOnClickListener(v -> findNext());

        int enabledColor = Color.parseColor(isDarkModeEnabled(this) ? "#1565C0" : "#BBDEFB");

        // 区分大小写变化
        tvCaseSensitive.setOnClickListener((view) -> {
            boolean newState = !caseSensitive;
            caseSensitive = newState;
            if (!getTextFromEditText(etSearchInput).isEmpty()) performSearch();   // 重新搜索
            tvCaseSensitive.setBackgroundColor(newState ? enabledColor : Color.TRANSPARENT);
        });
        TooltipCompat.setTooltipText(tvCaseSensitive, "区分大小写");

        // 全词匹配变化
        tvWholeWord.setOnClickListener((view) -> {
            boolean newState = !wholeWord;
            wholeWord = newState;
            if (!getTextFromEditText(etSearchInput).isEmpty()) performSearch();
            tvWholeWord.setBackgroundColor(newState ? enabledColor : Color.TRANSPARENT);
        });
        TooltipCompat.setTooltipText(tvWholeWord, "全词匹配");

        tvClose.setOnClickListener((view -> {
            clearSearch();
            functionPanelContainer.setVisibility(View.GONE);

        }));
        TooltipCompat.setTooltipText(tvClose, "关闭");
    }

    private String getTextFromEditText(TextInputEditText view) {
        if (view == null) return "";
        Editable editable = view.getText();
        return editable != null ? editable.toString() : "";
    }

    private static boolean isDarkModeEnabled(Context context) {
        if (context == null) return false;
        int nightModeFlags = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightModeFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    private void performSearch() {
        if (codeEditText == null) return;
        String query = getTextFromEditText(etSearchInput);
        if (query.isEmpty()) {
            clearSearch();
            return;
        }

        codeEditText.setSearchQuery(query, caseSensitive, wholeWord);
        updateSearchUI();  // 更新计数和按钮状态
    }

    private void findNext() {
        if (codeEditText != null && codeEditText.isSearchActive()) {
            codeEditText.findNext();
            updateSearchUI();
        }
    }

    private void findPrevious() {
        if (codeEditText != null && codeEditText.isSearchActive()) {
            codeEditText.findPrevious();
            updateSearchUI();
        }
    }

    private void clearSearch() {
        if (codeEditText != null) {
            codeEditText.clearSearch();
        }
        clearSearchUI();  // 重置 UI 显示
    }

    private void updateSearchUI() {
        if (codeEditText == null) return;
        String status = codeEditText.getSearchStatus();          // 例如 "1/5"
        int count = codeEditText.getSearchResultCount();
        tvSearchCount.setText(status != null ? status : "无搜索结果");
        boolean hasResults = (count > 0);
        int color = ContextCompat.getColor(this, hasResults ? android.R.color.holo_blue_dark : android.R.color.darker_gray);
        tvSearchPrev.setEnabled(hasResults);
        tvSearchPrev.setTextColor(color);
        tvSearchNext.setEnabled(hasResults);
        tvSearchNext.setTextColor(color);
    }

    private void clearSearchUI() {
        tvSearchCount.setText("无搜索结果");
        int defaultColor = ContextCompat.getColor(this, android.R.color.darker_gray);
        tvSearchPrev.setEnabled(false);
        tvSearchPrev.setTextColor(defaultColor);
        tvSearchNext.setEnabled(false);
        tvSearchNext.setTextColor(defaultColor);
    }

    private void setupShortcutButtons() {
        // 定义快捷键列表
        String[] shortcuts = {
                "→", "/", ";", "\"", "'", "{}", "[]", "()", "<", ">",
                "-", "+", "#", "=", "!", "\\", "/* */", "<!-- -->",
        };

        shortcutToolbarView.setShortcuts(shortcuts);

        // 设置按钮点击监听
        shortcutToolbarView.setOnShortcutClickListener(shortcut -> {
            CustomEditView editText = codeEditText;
            if (!editText.hasFocus()) return;
            // 根据不同的快捷键执行不同的插入逻辑
            switch (shortcut) {
                case "→":
                    editText.insertText("    ", 4); // 4个空格
                    break;
                case "{}":
                    editText.insertText("{}", 1);
                    break;
                case "[]":
                    editText.insertText("[]", 1);
                    break;
                case "()":
                    editText.insertText("()", 1);
                    break;
                case "/* */":
                    editText.insertText("/* */", 2);
                    break;
                case "<!-- -->":
                    editText.insertText("<!-- -->", 4);
                    break;
                default:
                    editText.insertText(shortcut);
                    break;
            }
        });
    }

    private void openTargetViewPage() {
        int visibility = functionPanelContainer.getVisibility();
        if (visibility == View.GONE) {
            functionPanelContainer.setVisibility(View.VISIBLE);
        }
    }

    private String createCodeDir(String dirName) {
        File file = new File(codeEditorDir, dirName);
        file.mkdirs();
        return file.getAbsolutePath();
    }

    // 保存值（系统即将重建 Activity 时）
    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (skipSaving) return;
        cacheInstanceState = new CacheInstanceState(codeEditText, new String[]{originalContent,
                tvFileName.getText().toString(), tvFileEncoding.getText().toString(), saveEncoding});
    }

    private static String getFileNameFromUri(Activity activity, Uri uri) {
        String fileName = null;
        String scheme = uri.getScheme();
        if (scheme != null && scheme.equals("content")) {
            try (Cursor cursor = activity.getContentResolver().query(uri, null, null,
                    null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (nameIndex != -1) {
                        fileName = cursor.getString(nameIndex);
                    }
                }
            } catch (Exception e) {
//                e.printStackTrace();
            }
        }
        if (fileName == null) {
            // 降级处理：使用路径最后一段
            fileName = uri.getLastPathSegment();
        }
        return fileName != null ? fileName : getDefaultFileName();
    }

    private long getFileSizeFromUri(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (sizeIndex != -1) {
                    long size = cursor.getLong(sizeIndex);
                    // 某些文档提供程序可能在大小未知时返回 -1
                    if (size >= 0) {
                        return size;
                    }
                }
            }
        } catch (Exception e) {
//            e.printStackTrace();
        }
        return -1; // 获取失败，可根据策略处理（例如允许继续或拒绝）
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = {"B", "KB", "MB", "GB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format(Locale.getDefault(), "%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    private void loadFileContent(Uri uri, String encoding) {
        // 创建MD3风格对话框
        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);

        // 创建进度指示器 - 使用传统的ProgressBar
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setGravity(Gravity.CENTER_VERTICAL);

        int padding = dp2px(24);
        container.setPadding(padding, padding, padding, padding);

        // 创建ProgressBar
        ProgressBar progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);

        // 设置ProgressBar大小
        int progressBarSize = dp2px(32);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(progressBarSize, progressBarSize);
        progressBar.setLayoutParams(params);

        // 创建文本
        TextView messageText = new TextView(this);
        messageText.setText("正在读取文件…");
        messageText.setTextSize(16);
        messageText.setTextColor(ContextCompat.getColor(this, R.color.text_color));
        messageText.setPadding(dp2px(16), 0, 0, 0);

        // 添加视图到容器
        container.addView(progressBar);
        container.addView(messageText);

        dialogBuilder.setView(container);
        dialogBuilder.setCancelable(false);

        AlertDialog dialog = dialogBuilder.create();
        dialog.show();

        new Thread(() -> {
            long fileSize = getFileSizeFromUri(uri);
            if (fileSize > MAX_FILE_SIZE) {
                runOnUiThread(()-> {
                    Toast.makeText(this, "文件过大，请选择小于" + formatFileSize(MAX_FILE_SIZE) + "的文件",
                            Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                });
                return;
            }

            StringBuilder content = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), encoding))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    content.append(line).append("\n");
                }
                reader.close();

                String text = content.length() > 0 ? content.substring(0, content.length() - 1) : content.toString();

                String fileName = getFileNameFromUri(this, uri);

                runOnUiThread(() -> {
                    originalContent = text;
                    currentFileUri = uri;

                    int index = fileName.lastIndexOf(".");
                    String fileType = (index != -1 ? fileName.substring(index).toLowerCase() : "");
                    String language = languageSuffixMap.getOrDefault(fileType, "无");
                    codeEditText.setText(text, "无".equals(language) ? "" : language);
                    saveRunMode(language);

                    tvFileName.setText(fileName);
                    tvFileEncoding.setText(encoding);

                    dialog.dismiss();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(this, "读取文件失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.code_editor_menu, menu);

        // 获取撤销和重做菜单项
        undoItem = menu.findItem(R.id.action_undo);
        redoItem = menu.findItem(R.id.action_redo);

        // 初始状态设置
        updateActionBarButtonState();

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (toggle.onOptionsItemSelected(item)) {
            return true;
        }
        int id = item.getItemId();
        if (id == R.id.action_open) {
            skipSaving = true;
            openDocumentLauncher.launch(new String[]{"*/*"});
            return true;
        } else if (id == R.id.action_run) {
            closeKeyboard();
            startRunCode();
            return true;
        } else if (id == R.id.action_undo) {
            if (codeEditText.canUndo()) codeEditText.undo();
            return true;
        } else if (id == R.id.action_redo) {
            if (codeEditText.canRedo()) codeEditText.redo();
            return true;
        } else if (id == R.id.action_save) {
            closeKeyboard();
            skipSaving = true;
            createDocumentLauncher.launch(getCurrentFileName());
            return true;
        } else if (id == R.id.action_menu) {
            openMenu();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void closeKeyboard() {
        View view = getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        FileHelper.deleteSub(codeEditorDir.getAbsolutePath());
    }

    @NonNull
    private String getCurrentFileName() {
        String currentFileName = tvFileName.getText().toString();
        if (currentFileName.startsWith("*")) currentFileName = currentFileName.substring(1);
        return currentFileName;
    }

    private static String getDefaultFileName() {
        return "untitled";
    }

    private boolean isFileNotLoaded() {
        return isFileNotLoaded(getCurrentFileName());
    }

    private boolean isFileNotLoaded(String fileName) {
        return  fileName == null || fileName.isEmpty() || fileName.equals(getDefaultFileName());
    }

    public void updateActionBarButtonState() {
        boolean needRefreshMenu = false;

        // 更新撤销按钮
        if (undoItem != null) {
            boolean canUndo = codeEditText.canUndo();
            if (undoItem.isEnabled() != canUndo) {
                undoItem.setEnabled(canUndo);
                updateMenuItemIconColor(undoItem, R.color.menu_unredo_tint);
                needRefreshMenu = true;
            }
        }

        // 更新重做按钮
        if (redoItem != null) {
            boolean canRedo = codeEditText.canRedo();
            if (redoItem.isEnabled() != canRedo) {
                redoItem.setEnabled(canRedo);
                updateMenuItemIconColor(redoItem, R.color.menu_unredo_tint);
                needRefreshMenu = true;
            }
        }

        // 更新保存按钮
        if (tvFileName != null) {
            String currentFileName = getCurrentFileName();
            boolean isFileValid = !currentFileName.isEmpty() && !currentFileName.equals(getDefaultFileName());
            boolean hasChanges = isFileValid && codeEditText.isTextChanged(originalContent);

            // 更新文件名显示
            String displayName = (hasChanges ? "*" : "") + currentFileName;
            if (!displayName.equals(tvFileName.getText().toString())) {
                tvFileName.setText(displayName);
            }
        }

        // 只在状态有变化时刷新菜单
        if (needRefreshMenu) {
            invalidateOptionsMenu();
        }
    }

    private void updateMenuItemIconColor(MenuItem menuItem, @ColorRes int colorResId) {
        Drawable icon = menuItem.getIcon();
        if (icon != null) {
            icon = icon.mutate();
            ColorStateList colorStateList = AppCompatResources.getColorStateList(this, colorResId);
            icon.setTintList(colorStateList);
            menuItem.setIcon(icon);
        }
    }

    private void saveContentToFile(Uri uri) {
        try {
            String content = codeEditText.getText();
            OutputStreamWriter writer = new OutputStreamWriter(getContentResolver().openOutputStream(uri));
            writer.write(content);
            writer.close();

            // 更新原始内容
            originalContent = content;

            // 更新保存按钮状态
            updateActionBarButtonState();

        } catch (IOException e) {
            Toast.makeText(this, "文件保存失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openMenu() {
        if (popupMenu != null) popupMenu.dismiss();

        // 找到菜单按钮对应的视图
        View menuAnchor = findViewById(R.id.action_menu);
        if (menuAnchor == null) {
            // 如果找不到特定视图，使用根布局
            menuAnchor = findViewById(android.R.id.content);
        }

        // 创建弹出菜单
        popupMenu = new PopupMenu(new ContextThemeWrapper(this, R.style.MyPopupMenuStyle), menuAnchor, Gravity.END);
        popupMenu.inflate(R.menu.code_editor_popup_menu);
        popupMenu.setForceShowIcon(true);

        // 在显示前设置自动换行菜单项的选中状态
        Menu menu = popupMenu.getMenu();
        MenuItem autoBreakItem = menu.findItem(R.id.menu_auto_break);
        if (autoBreakItem != null) {
            autoBreakItem.setChecked(codeEditText.isAutoLineBreak());
        }
        MenuItem codeCompletionItem = menu.findItem(R.id.menu_code_completion);
        if (codeCompletionItem != null) {
            codeCompletionItem.setChecked(codeEditText.isEnableCodeCompletion());
        }

        /* 根据业务条件控制显示/隐藏 */
        String language = codeEditText.getLanguage().toLowerCase();
        List<String> list = Arrays.asList("html", "javascript", "css", "json", "xml");
        if (list.contains(language)) {
            menu.findItem(R.id.menu_code_format).setVisible(true);
        }

        // 设置菜单项点击监听
        popupMenu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_file_encoding){
                showEncodingPopupMenu();
                return true;
            } else if (id == R.id.menu_settings) {
                showRunSettingsBottomSheet();
                return true;
            } else if (id == R.id.menu_code_syntax) {
                showSyntaxChooserDialog();
                return true;
            } else if (id == R.id.menu_code_example) {
                showExampleChooserDialog();
                return true;
            } else if (id == R.id.menu_auto_break) {
                boolean newState = !codeEditText.isAutoLineBreak();
                codeEditText.setAutoLineBreak(newState);
                item.setChecked(newState); // 更新复选框状态
                return true;
            } else if (id == R.id.menu_search) {
                openTargetViewPage();
                functionPanelContainer.postDelayed(this::performSearch, 250);
                return true;
            } else if (id == R.id.menu_code_format) {
                formatCode();
                return true;
            } else if (id == R.id.menu_code_completion) {
                boolean newState = !codeEditText.isEnableCodeCompletion();
                codeEditText.setEnableCodeCompletion(newState);
                item.setChecked(newState);
                return true;
            }
            return false;
        });

        popupMenu.show();
    }

    private void showEncodingPopupMenu() {
        // 创建编码选择菜单
        View menuAnchor = findViewById(R.id.action_menu);
        if (menuAnchor == null) {
            menuAnchor = findViewById(android.R.id.content);
        }

        PopupMenu encodingPopupMenu = new PopupMenu(new ContextThemeWrapper(this, R.style.MyPopupMenuStyle),
                menuAnchor, Gravity.END);
        encodingPopupMenu.setForceShowIcon(true);

        // 添加菜单项（改为普通的MenuItem，不再使用SubMenu）
        MenuItem reloadMenuItem = encodingPopupMenu.getMenu().add("以指定编码重新加载");
        reloadMenuItem.setIcon(R.drawable.ic_reload); // 添加图标（可选）

        MenuItem saveMenuItem = encodingPopupMenu.getMenu().add("指定保存的编码");
        Drawable icon = ContextCompat.getDrawable(this, R.drawable.ic_save);
        if (icon != null) {
            icon = DrawableCompat.wrap(icon);
            // 设置颜色，例如白色
            DrawableCompat.setTint(icon, ContextCompat.getColor(this, R.color.menu_tool_icon_color));
            saveMenuItem.setIcon(icon);
        }

        // 设置菜单项点击监听
        encodingPopupMenu.setOnMenuItemClickListener(item -> {
            if (item == reloadMenuItem) {
                if (isFileNotLoaded()) {
                    Toast.makeText(this, "请先加载文件！", Toast.LENGTH_SHORT).show();
                    return true;
                } else {
                    showEncodingSelectionDialog("重新加载", encodingList, tvFileEncoding.getText().toString(),
                            this::reloadFileWithEncoding);
                }
            } else if (item == saveMenuItem) {
                showEncodingSelectionDialog("保存", encodingList, saveEncoding,
                        selectedEncoding -> saveEncoding = selectedEncoding);
            }

            encodingPopupMenu.dismiss();
            return true;
        });

        encodingPopupMenu.show();
    }

    private void showEncodingSelectionDialog(String title, List<String> encodings, String currentEncoding,
                                             EncodingSelectedListener listener) {
        // 创建单选按钮列表
        String[] encodingArray = encodings.toArray(new String[0]);
        int checkedItem = encodings.indexOf(currentEncoding);

        // 创建对话框
        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);
        dialogBuilder.setTitle("选择" + title + "编码");

        // 设置单选列表
        dialogBuilder.setSingleChoiceItems(encodingArray, checkedItem, (dialog, which) -> {
            String selectedEncoding = encodingArray[which];
            listener.onEncodingSelected(selectedEncoding);
            dialog.dismiss();
        });

        dialogBuilder.setNegativeButton("取消", null);
        dialogBuilder.show();
    }

    private void reloadFileWithEncoding(String fileEncoding) {
        String currentFileName = getCurrentFileName();
        if (isFileNotLoaded(currentFileName)) {
            Toast.makeText(this, "没有打开的文件！", Toast.LENGTH_SHORT).show();
            return;
        }

        // 检查文件是否被修改
        if (codeEditText.isTextChanged(originalContent)) {
            new AlertDialog.Builder(this)
                    .setTitle("重新加载确认")
                    .setMessage("当前文件已修改，重新加载将丢失所有修改。是否继续？")
                    .setPositiveButton("继续", (dialog, which) -> {
                        dialog.dismiss();
                        loadFileContent(currentFileUri, fileEncoding);
                    })
                    .setNegativeButton("取消", null)
                    .show();
        } else {
            loadFileContent(currentFileUri, fileEncoding);
        }
    }

    private void formatCode() {
        final String ugly = codeEditText.getText();
        if (ugly == null || ugly.isEmpty()) return;

        // 创建MD3风格对话框
        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);

        // 创建进度指示器 - 使用传统的ProgressBar
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setGravity(Gravity.CENTER_VERTICAL);

        int padding = dp2px(24);
        container.setPadding(padding, padding, padding, padding);

        // 创建ProgressBar
        ProgressBar progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);

        // 设置ProgressBar大小
        int progressBarSize = dp2px(32);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(progressBarSize, progressBarSize);
        progressBar.setLayoutParams(params);

        // 创建文本
        TextView messageText = new TextView(this);
        messageText.setText("格式化中…");
        messageText.setTextSize(16);
        messageText.setTextColor(ContextCompat.getColor(this, R.color.text_color));
        messageText.setPadding(dp2px(16), 0, 0, 0);

        // 添加视图到容器
        container.addView(progressBar);
        container.addView(messageText);

        dialogBuilder.setView(container);
        dialogBuilder.setCancelable(false);

        AlertDialog dialog = dialogBuilder.create();
        dialog.show();

        /* 2. 后台执行 */
        AsyncTask.execute(() -> {
            String pretty = "";
            String error = "格式化失败！";
            try {
                String lang = codeEditText.getLanguage().toLowerCase();
                switch (lang) {
                    case "html":
                        pretty = HTMLBeautifier.beautify(ugly, HTMLBeautifier.options().build());
                        break;
                    case "javascript":
                        pretty = JavaScriptBeautifier.beautify(ugly, JavaScriptBeautifier.options().build());
                        break;
                    case "css":
                        pretty = CSSBeautifier.beautify(ugly, CSSBeautifier.options().build());
                        break;
                    case "json":
                        pretty = formatJson(ugly);
                        break;
                    case "xml":
                        pretty = formatXml(ugly);
                        break;
                    // TODO 其他语言
                    default:
                        pretty = ugly; // 默认不格式化
                        break;
                }
            } catch (Exception e) {
                Log.e("Format", "beautify error", e);
                error = error + ", " + e.getMessage();
            }

            /* 3. 切回主线程更新 UI */
            String finalPretty = pretty;
            String finalError = error;
            runOnUiThread(() -> {
                dialog.dismiss();

                if (!finalPretty.isEmpty() && !finalPretty.equals(ugly)) {
                    codeEditText.setFormattedText(finalPretty);
                } else {
                    Toast.makeText(this, finalError, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private static String formatJson(String rawJson) throws JSONException {
        rawJson = rawJson.trim();
        if (rawJson.isEmpty()) {
            throw new JSONException("Empty string");
        }

        char first = rawJson.charAt(0);
        if (first == '{') {
            return new JSONObject(rawJson).toString(4);   // 4 空格缩进
        } else if (first == '[') {
            return new JSONArray(rawJson).toString(4);
        } else {
            throw new JSONException("JSON must start with '{' or '['");
        }
    }

    private String formatXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        DocumentBuilder builder = factory.newDocumentBuilder();
        InputSource is = new InputSource(new StringReader(xml));
        Document doc = builder.parse(is);

        TransformerFactory tf = TransformerFactory.newInstance();
        Transformer transformer = tf.newTransformer();
        transformer.setOutputProperty(OutputKeys.INDENT, "yes");
        transformer.setOutputProperty(OutputKeys.ENCODING, tvFileEncoding.getText().toString());
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        transformer.setOutputProperty(OutputKeys.STANDALONE, "yes");

        StringWriter writer = new StringWriter();
        StreamResult result = new StreamResult(writer);
        transformer.transform(new DOMSource(doc), result);
        return writer.toString();
    }

    private void showRunSettingsBottomSheet() {
        // 1. 弹窗壳
        BottomSheetDialog dialog = new BottomSheetDialog(this);

        // 2. 根布局
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = dp2px(24);
        container.setPadding(pad, pad, pad, pad);

        // 3. 标题
        TextView title = new TextView(this, null, com.google.android.material.R.attr.textAppearanceTitleMedium);
        title.setText("选择运行模式");
        title.setPadding(0, 0, 0, dp2px(16));
        container.addView(title);

        // 4. RadioGroup + 两个 RadioButton
        RadioGroup rg = new RadioGroup(this);
        rg.setOrientation(RadioGroup.VERTICAL);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);

        MaterialRadioButton rbA = new MaterialRadioButton(this);
        rbA.setId(View.generateViewId());
        rbA.setText("java 模式");
        rbA.setLayoutParams(lp);

        MaterialRadioButton rbC = new MaterialRadioButton(this);
        rbC.setId(View.generateViewId());
        rbC.setText("python 模式");
        rbC.setLayoutParams(lp);

        MaterialRadioButton rbD = new MaterialRadioButton(this);
        rbD.setId(View.generateViewId());
        rbD.setText("html 模式");
        rbD.setLayoutParams(lp);

        MaterialRadioButton rbE = new MaterialRadioButton(this);
        rbE.setId(View.generateViewId());
        rbE.setText("c/c++ 模式");
        rbE.setLayoutParams(lp);

        rg.addView(rbA);
        rg.addView(rbC);
        rg.addView(rbD);
        rg.addView(rbE);

        // 回显上次选择
        String run_mode = sp.getString(key_run_mode, "无").toLowerCase();
        switch (run_mode) {
            case "java":
                rg.check(rbA.getId());
                break;
            case "python":
                rg.check(rbC.getId());
                break;
            case "html":
                rg.check(rbD.getId());
                break;
            case "c":
            case "c++":
            case "c/c++":
                rg.check(rbE.getId());
                break;
        }
        container.addView(rg);

        // 5. 保存按钮
        MaterialButton btnSave = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnSave.setText("保存");
        lp.topMargin = dp2px(16);
        btnSave.setLayoutParams(lp);
        container.addView(btnSave);
        container.setBackgroundColor(ContextCompat.getColor(this, R.color.code_editor_background_color));

        // 6. 点击保存
        btnSave.setOnClickListener(v -> {
            int checkedId = rg.getCheckedRadioButtonId();
            String runMode;

            if (checkedId == rbA.getId()) {
                runMode = "java";
            } else if (checkedId == rbC.getId()) {
                runMode = "python";
            } else if (checkedId == rbD.getId()) {
                runMode = "html";
            } else if (checkedId == rbE.getId()) {
                runMode = "c/c++";
            } else {
                runMode = "无";   // 默认兜底
            }

            sp.edit().putString(key_run_mode, runMode).apply();
            dialog.dismiss();
            Toast.makeText(this, "配置已保存", Toast.LENGTH_SHORT).show();
        });

        // 7. 显示
        dialog.setContentView(container);
        dialog.show();
    }

    private void showSyntaxChooserDialog() {
        Stream<String> stream = languageSuffixMap.values().stream().distinct().sorted();
        List<String> list = stream.filter(v -> !v.equals("无")).collect(Collectors.toList());
        list.add(0, "无");
        final String[] syntaxArray = list.toArray(new String[0]);
        String nowLanguage = codeEditText.getLanguage();   // 可能返回 "java" / "python" / "html" / null / ""

        // 计算默认选中位置
        int checkedItem = 0;                       // 0 代表“无”
        if (nowLanguage != null) {
            for (int i = 0; i < syntaxArray.length; i++) {
                if (syntaxArray[i].equalsIgnoreCase(nowLanguage)) {
                    checkedItem = i;
                    break;
                }
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("选择语法类型")
                .setSingleChoiceItems(syntaxArray, checkedItem, (dialog, which) -> {
                    String selected = syntaxArray[which];
                    codeEditText.setLanguage("无".equals(selected) ? "" : selected);
                    saveRunMode(selected);
                    dialog.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showExampleChooserDialog() {
        final String[] finalLangArray = new String[]{"C/C++", "Java", "Python", "HTML"};
        final Map<String, String> template = getCodeTemplate();

        new AlertDialog.Builder(this)
                .setTitle("选择示例语言")
                .setSingleChoiceItems(finalLangArray, -1, (dialog, which) -> {
                    String selected = finalLangArray[which];
                    String t = template.get(selected);
                    if (t == null) t = "";
                    originalContent = t;
                    selected = selected.equals("C/C++") ? "C" : selected;
                    saveRunMode(selected);
                    codeEditText.setText(t, selected);
                    codeEditText.clearHistory();
                    tvFileName.setText(getDefaultFileName());
                    dialog.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    @NonNull
    private static Map<String, String> getCodeTemplate() {
        final Map<String, String> template = new HashMap<>();
        template.put("C/C++", "#include <stdio.h>\n" +
                        "\n" +
                        "int main(void) {\n" +
                        "    printf(\"Hello, world!\\n\");\n" +
                        "    return 0;\n" +
                        "}");
        template.put("Java", "public class HelloWorld {\n" +
                        "    public static void main(String[] args) {\n" +
                        "        System.out.println(\"Hello, world!\");\n" +
                        "    }\n" +
                        "}");
        template.put("Python", "def main():\n" +
                        "    print(\"Hello, world!\")\n" +
                        "\n" +
                        "if __name__ == \"__main__\":\n" +
                        "    main()");
        template.put("HTML", "<!DOCTYPE html>\n" +
                        "<html>\n<head>\n    <title>title</title>\n" +
                        "</head>\n<body>\n    <h1>Hello, world!</h1>\n" +
                        "</body>\n</html>");
        return template;
    }

    private void saveRunMode(String language) {
        sp.edit().putString(key_run_mode, language).apply();
    }

    // 工具：dp 转 px
    private int dp2px(float dp) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }

    private void startRunCode() {
        String run_mode = sp.getString(key_run_mode, "无");
        switch (run_mode.toLowerCase()) {
            case "java":
                runDirectJavaCode();
                break;
            case "python":
                runPythonCode();
                break;
            case "html":
                runHtmlCode();
                break;
            case "c":
            case "c++":
                runCAndCPPCode(run_mode.equalsIgnoreCase("c++") ? "cpp" : run_mode.toLowerCase());
                break;
            default:
                Toast.makeText(this, "当前语言：" + run_mode + " 暂不支持运行!", Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint("DiscouragedPrivateApi")
    private static String getArch() {
        Map<String, String> archToLib = new HashMap<>(4);
        archToLib.put("arm", "armeabi-v7a");
        archToLib.put("arm64", "arm64-v8a");
        archToLib.put("x86", "x86");
        archToLib.put("x86_64", "x86_64");

        try {
            Class<?> VMRuntime = Class.forName("dalvik.system.VMRuntime");
            Method getRuntime = VMRuntime.getDeclaredMethod("getRuntime");
            getRuntime.setAccessible(true);
            Method vmInstructionSet = VMRuntime.getDeclaredMethod("vmInstructionSet");
            vmInstructionSet.setAccessible(true);
            String arch = (String) vmInstructionSet.invoke(getRuntime.invoke(null));
            systemAbi =  archToLib.get(arch);
            return systemAbi;
        } catch (ClassNotFoundException | InvocationTargetException | NoSuchMethodException | IllegalAccessException ignored) {}
        return "arm64-v8a";
    }

    private String saveNDKBuildConfigToFile(String cBuildScriptDir, String arch) {
        String AndroidMk = "LOCAL_PATH := $(call my-dir)\n" + "\n" +
                "include $(CLEAR_VARS)\n" + "\n" +
                "LOCAL_MODULE := mShell\n" + "\n" +
                "define rwildcard\n" + "\n" +
                "$(wildcard $1/*.c $1/*.cpp) $(foreach d,$(wildcard $1/*),$(call rwildcard,$d))\n" + "\n" +
                "endef\n" + "\n" +
                "MY_SRC_FILES := $(call rwildcard,$(LOCAL_PATH))\n" + "\n" +
                "LOCAL_SRC_FILES := $(MY_SRC_FILES:$(LOCAL_PATH)/%=%)\n" + "\n" +
                "LOCAL_CFLAGS   += -std=c11 -pie -fPIE\n" + "\n" +
                "LOCAL_CPPFLAGS += -std=c++17 -pie -fPIE\n" + "\n" +
                "LOCAL_LDFLAGS  += -pie -fPIE\n" + "\n" +
                "include $(BUILD_EXECUTABLE)";
        String ApplicationMk = "APP_ABI := " + arch + "\n" + "\n" +
                "APP_PLATFORM := android-21\n" + "\n" +
                "APP_STL := c++_static";

        try {
            String Amk = "Android.mk";
            String AppMk = "Application.mk";
            if (new File(cBuildScriptDir, Amk).exists() && new File(cBuildScriptDir, AppMk).exists()) return cBuildScriptDir + "/" + Amk;
            FileHelper.writeInputStreamToFile(new ByteArrayInputStream(AndroidMk.getBytes()), cBuildScriptDir, Amk);
            FileHelper.writeInputStreamToFile(new ByteArrayInputStream(ApplicationMk.getBytes()), cBuildScriptDir, AppMk);
            return cBuildScriptDir + "/" + Amk;
        } catch (IOException e) {
            Toast.makeText(this, "保存构建配置失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            return "";
        }

    }

    private void runCAndCPPCode(String type) {
        String cFileName = getCurrentFileName();
        if (isFileNotLoaded(cFileName)) cFileName = getDefaultFileName() + "." + type;

        String cCodeDir = cacheCCodeDir;

        FileHelper.deleteSub(cCodeDir);

        saveCodeToFile(cCodeDir, cFileName);

        String arch;
        if (systemAbi == null) {
            arch = getArch();
        } else {
            arch = systemAbi;
        }

        String cNdkOutPath = cacheCCodeDir + "/obj";
        String cNdkLibsOutPath = cacheCCodeDir + "/libs";
        String cBuildScriptPath = saveNDKBuildConfigToFile(cCodeDir, arch);
        if (cBuildScriptPath.isEmpty()) return;

        Intent intent = new Intent(this, CodeOutputActivity.class);
        intent.putExtra("run_mode", run_mode_c);
        intent.putExtra("cCodeDir", cCodeDir);
        intent.putExtra("cFileName", cFileName);
        intent.putExtra("cBuildScriptPath", cBuildScriptPath);
        intent.putExtra("cNdkOutPath", cNdkOutPath);
        intent.putExtra("cNdkLibsOutPath", cNdkLibsOutPath);
        intent.putExtra("cApplicationMkPath", cCodeDir + "/Application.mk");
        intent.putExtra("cAPP_ABI", arch);

        startActivity(intent);
    }

    private void runHtmlCode() {
        String htmlFileName = getCurrentFileName();
        if (isFileNotLoaded(htmlFileName)) htmlFileName = getDefaultFileName() + ".html";
        String htmlCodeDir = cacheHtmlCodeDir;
        saveCodeToFile(htmlCodeDir, htmlFileName);

        Intent intent = new Intent(this, CodeOutputActivity.class);
        intent.putExtra("run_mode", run_mode_html);
        intent.putExtra("htmlCodeDir", htmlCodeDir);
        intent.putExtra("htmlFileName", htmlFileName);

        startActivity(intent);
    }

    private void runPythonCode() {
        String pyFileName = getCurrentFileName();
        if (isFileNotLoaded(pyFileName)) pyFileName = getDefaultFileName() + ".py";

        String pythonCodeDir = cachePythonCodeDir;
        saveCodeToFile(pythonCodeDir, pyFileName);

        Intent intent = new Intent(this, CodeOutputActivity.class);
        intent.putExtra("run_mode", run_mode_python);
        intent.putExtra("pythonCodeDir", pythonCodeDir);
        intent.putExtra("pyFileName", pyFileName);

        startActivity(intent);
    }

    private void runDirectJavaCode() {
        String javaFileName = getCurrentFileName();
        if (isFileNotLoaded(javaFileName)) javaFileName = getDefaultFileName() + ".java";
        String javaCodeDir = cacheJavaCodeDir;
        saveCodeToFile(javaCodeDir, javaFileName);

        Intent intent = new Intent(this, CodeOutputActivity.class);
        intent.putExtra("run_mode", run_mode_java);

        intent.putExtra("javaCodeDir", javaCodeDir);
        intent.putExtra("javaFileName", javaFileName);

        startActivity(intent);
    }

    private void saveCodeToFile(String dirPath, String codeFileName) {
        try {
            String newCodes = codeEditText.getText();
            new Handler().postDelayed(() -> {
                originalContent = newCodes;
                updateActionBarButtonState();
            } , 200);
            FileHelper.writeInputStreamToFile(new ByteArrayInputStream(newCodes.getBytes(saveEncoding)), dirPath, codeFileName);
        } catch (Exception e) {
            Toast.makeText(this, "保存代码失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }

    }

}