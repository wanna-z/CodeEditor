package com.app.codeeditor;

import static com.app.codeeditor.Constant.*;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.app.terminalemulator.TerminalView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class CodeOutputActivity extends AppCompatActivity {

    private CustomWebView customWebView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        dealRunMode();
        // 注册返回回调（推荐在 onCreate 中注册）
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (customWebView != null) {
                    WebView webView = customWebView.getWebView();
                    if (webView != null && webView.canGoBack()) {
                        webView.goBack();          // 网页后退
                    } else {
                        // 没有更多历史记录，执行默认返回（退出 Activity）
                        finish();
                    }
                } else {
                    finish();
                }
            }
        });
    }

    private void hideActionBar() {
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) actionBar.hide();
    }

    private void dealRunMode() {
        // 获取传递的参数
        int runMode = getIntent().getIntExtra("run_mode", 1);
        switch (runMode) {
            case run_mode_java: // run java code
                runJavaCode();
                break;
            case run_mode_python: // run python code
                runPythonCode();
                break;
            case run_mode_html: // run html code
                runHtmlCode();
                break;
            case run_mode_c: // run c/c++ code
                runCCode();
                break;
        }
    }

    private void runHtmlCode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(ContextCompat.getColor(this, R.color.code_completion_window_type_background_color));
        }
        Intent intent = getIntent();
        String htmlCodeDir = intent.getStringExtra("htmlCodeDir"); // 站点根目录
        String htmlFileName = intent.getStringExtra("htmlFileName"); // 入口文件
        if (htmlFileName == null) return;
        customWebView = new CustomWebView(this);
        customWebView.init("file://" + new File(htmlCodeDir, htmlFileName).getAbsolutePath());
        setContentView(customWebView.getWebView());
    }

    private String getInitialCommand() {
        // TODO: 获取终端初始化命令
        return "";
    }

    private void runCodeWithTerminal(String command) {
        TerminalView terminalView = new TerminalView(this);
        setContentView(terminalView);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        String initCommand = getInitialCommand();
        if (!initCommand.isEmpty()) initCommand += " && clear\n";
        terminalView.writeCommandToTerminal(initCommand + command);
    }

    private void runPythonCode() {
        hideActionBar();
        Intent intent = getIntent();
        String pythonCodeDir = intent.getStringExtra("pythonCodeDir");
        String pyFileName = intent.getStringExtra("pyFileName");
        String command = String.format("cd %s\npython3 %s\n", pythonCodeDir, pyFileName);
        runCodeWithTerminal(command);
    }

    private void runJavaCode() {
        hideActionBar();
        Intent intent = getIntent();
        String javaCodeDir = intent.getStringExtra("javaCodeDir");
        String javaFileName = intent.getStringExtra("javaFileName");
        // 运行命令
        String command = "cd " + javaCodeDir + " && java " + javaFileName + "\n";
        runCodeWithTerminal(command);
    }

    private TerminalView initTerminal() {
        TerminalView terminalView = new TerminalView(this);
        setContentView(terminalView);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        return terminalView;
    }

    public static String extractLocalModule(String mkFilePath) {
        File mkFile = new File(mkFilePath);
        // 检查文件是否存在且是文件（不是目录）
        if (!mkFile.exists() || !mkFile.isFile()) {
            return null;
        }

        // 按行读取文件，指定 UTF-8 编码（适配大多数场景）
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(mkFile), StandardCharsets.UTF_8))) {

            String line;
            // 逐行读取
            while ((line = reader.readLine()) != null) {
                // 去除行首尾空格，方便匹配
                String trimmedLine = line.trim();
                // 匹配以 LOCAL_MODULE 开头，且包含 := 的行（兼容空格数量不一致的情况）
                if (trimmedLine.startsWith("LOCAL_MODULE") && trimmedLine.contains(":=")) {
                    // 按 := 分割（分割成两部分：键和值）
                    String[] parts = trimmedLine.split(":=", 2);
                    if (parts.length == 2) {
                        // 清洗值部分：去除首尾空格，得到最终的 LOCAL_MODULE 值
                        String moduleValue = parts[1].trim();
                        // 过滤空值（防止 := 后无内容的情况）
                        if (!moduleValue.isEmpty()) {
                            return moduleValue;
                        }
                    }
                }
            }
        } catch (IOException e) {
            //
        }
        return null;
    }

    private void runCCode() {
        hideActionBar();
        TerminalView terminalView = initTerminal();
        Intent intent = getIntent();
        String cCodeDir = intent.getStringExtra("cCodeDir");
        String cBuildScriptPath = intent.getStringExtra("cBuildScriptPath");
        String cNdkOutPath = intent.getStringExtra("cNdkOutPath");
        String cNdkLibsOutPath = intent.getStringExtra("cNdkLibsOutPath");
        String cApplicationMkPath = intent.getStringExtra("cApplicationMkPath");
        String cAPP_ABI = intent.getStringExtra("cAPP_ABI");

        String command = "cd " + cCodeDir + "\n"
                + "ndk-build NDK_PROJECT_PATH=" + cCodeDir
                + " APP_BUILD_SCRIPT=" + cBuildScriptPath
                + " NDK_APPLICATION_MK=" + cApplicationMkPath
                + " NDK_OUT=" + cNdkOutPath
                + " NDK_LIBS_OUT=" + cNdkLibsOutPath;

        String initCommand = getInitialCommand();
        if (!initCommand.isEmpty()) initCommand += " && clear\n";

        terminalView.writeCommandToTerminal(initCommand + command + "\n");

        String shellName = extractLocalModule(cBuildScriptPath);
        if (shellName == null) shellName = "mShell";
        String c = cNdkLibsOutPath + "/" + cAPP_ABI + "/" + shellName;
        terminalView.writeCommandToTerminal(c + "\n");
    }

    @Override
    protected void onDestroy() {
        if (customWebView != null) {
            WebView webView = customWebView.getWebView();
            webView.stopLoading();                // 停止加载
            webView.removeAllViews();             // 移除所有子视图
            webView.destroy();                    // 销毁 WebView
        }
        super.onDestroy();
    }

}