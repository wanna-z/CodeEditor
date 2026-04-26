package com.app.codeeditor;

import static android.content.Context.DOWNLOAD_SERVICE;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.MimeTypeMap;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;


import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CustomWebView {

    private final Activity activity;
    private WebView webView;
    private static boolean downloadConfirm = true;

    public CustomWebView(Activity activity) {
        this.activity = activity;
    }

    public void init(String mUrl) {
        WebView webView = new WebView(activity);
        activity.setContentView(webView);

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setDomStorageEnabled(true);   // 部分页面需要 localStorage
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        ws.setMediaPlaybackRequiresUserGesture(false);

        // 启用跨域访问
        ws.setAllowUniversalAccessFromFileURLs(true);
        ws.setAllowFileAccessFromFileURLs(true);

        // 关键设置：允许缩放和适应屏幕
        ws.setUseWideViewPort(true); // 支持宽视口，让页面以完整大小加载

        webView.setWebChromeClient(new WebChromeClient() {
            private View customView;
            private CustomViewCallback customViewCallback;

            @Override public void onReceivedTitle(WebView view, String title) {
                activity.setTitle(title);
            }
            @Override public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(activity)
                        .setMessage(message)
                        .setPositiveButton("确定", (d, w) -> result.confirm())
                        .show();
                return true;
            }
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                Log.d("onConsoleMessage", "WebView Console: " + consoleMessage.message() + " -- From line " + consoleMessage.lineNumber());
                return true;
            }

            /* 进入全屏 */
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {          // 已经处于全屏，直接拒绝
                    callback.onCustomViewHidden();
                    return;
                }
                customView       = view;
                customViewCallback = callback;

                hideSystemUI();

                /* 把视频视图盖在最上层 */
                FrameLayout decor = (FrameLayout) activity.getWindow().getDecorView();
                decor.addView(customView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }

            /* 退出全屏 */
            @Override
            public void onHideCustomView() {
                if (customView == null) return;

                FrameLayout decor = (FrameLayout) activity.getWindow().getDecorView();
                decor.removeView(customView);
                customViewCallback.onCustomViewHidden();
                customView       = null;
                customViewCallback = null;

                showSystemUI();
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            /* 处理 mailto、tel、sms 等非 http 协议 */
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if ("mailto".equals(scheme)) {
                    Intent intent = new Intent(Intent.ACTION_SENDTO, uri);
                    if (intent.resolveActivity(activity.getPackageManager()) != null) {
                        activity.startActivity(intent);
                    } else {
                        Toast.makeText(view.getContext(), "未安装邮件客户端", Toast.LENGTH_SHORT).show();
                    }
                    return true;          // 告诉 WebView 我们自己处理了
                }
                return super.shouldOverrideUrlLoading(view, request);
            }
        });

        // 注入 Java 对象，接口名为 "android"
        webView.addJavascriptInterface(new BlobDownloader(), "BlobDownloader");

        webView.setDownloadListener((url, userAgent, contentDisposition, mimetype, contentLength) -> {
            Log.d("DownloadListener", "DownloadListener 捕获到下载 url=" + url + "  contentDisposition=" + contentDisposition + "  mimetype=" + mimetype);

            // 解析文件名（复用已有的 parseFileName 方法）
            String fileName = parseFileName(contentDisposition, url, mimetype);

            if (downloadConfirm) {
                // 格式化文件大小（如果已知）
                String sizeStr;
                if (contentLength > 0) {
                    sizeStr = Formatter.formatFileSize(activity, contentLength);
                } else {
                    sizeStr = "未知大小";
                }

                // 构建对话框消息
                String message = "文件名: " + fileName + "\n" +
                        "类型: " + mimetype + "\n" +
                        "大小: " + sizeStr + "\n\n" +
                        "确定要下载吗？";
                // 显示确认对话框
                new AlertDialog.Builder(activity)
                        .setTitle("下载文件")
                        .setMessage(message)
                        .setPositiveButton("下载", (dialog, which) -> {
                            // 用户确认后执行下载
                            downloadFile(webView, fileName, url);
                        })
                        .setNegativeButton("取消", null)
                        .show();
            } else {
                downloadFile(webView, fileName, url);
            }
        });

        webView.loadUrl(mUrl);

        this.webView = webView;
    }

    public boolean isDownloadConfirm() {
        return downloadConfirm;
    }

    public void setDownloadConfirm(boolean downloadConfirm) {
        CustomWebView.downloadConfirm = downloadConfirm;
    }

    public WebView getWebView() {
        return webView;
    }

    private class BlobDownloader {
        @JavascriptInterface
        public void onBlobDownloaded(final String fileName, final String base64Data) {
            // 此方法运行在 WebView 的非 UI 线程，需要切换到主线程处理 UI
            activity.runOnUiThread(() -> saveBase64AsFile(fileName, base64Data));
        }
        // 新增失败回调，接收错误原因
        @JavascriptInterface
        public void onBlobDownloadFailed(final String fileName, final String reason) {
            activity.runOnUiThread(() -> Toast.makeText(activity, "下载失败: " + reason, Toast.LENGTH_LONG).show());
        }
        private void saveBase64AsFile(String fileName, String base64Data) {
            if (base64Data == null || base64Data.isEmpty()) {
                Toast.makeText(activity, "下载失败", Toast.LENGTH_SHORT).show();
                return;
            }

            try {
                byte[] decodedBytes = Base64.decode(base64Data, Base64.DEFAULT);
                File publicDownloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                File targetFile = uniqueFile(new File(publicDownloadDir, fileName));

                FileOutputStream fos = new FileOutputStream(targetFile);
                fos.write(decodedBytes);
                fos.close();

                // 通知系统媒体扫描
                MediaScannerConnection.scanFile(activity, new String[]{targetFile.getAbsolutePath()}, null, null);

                Toast.makeText(activity, "下载完成: " + targetFile.getAbsolutePath(), Toast.LENGTH_SHORT).show();
            } catch (IOException e) {
//                e.printStackTrace();
                Toast.makeText(activity, "保存文件失败", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void downloadBlob(WebView webView, final String blobUrl, final String fileName) {
        String js = "javascript:(function() {" +
                "console.log('Blob download started for: " + blobUrl + "');" +
                "try {" +
                "  var xhr = new XMLHttpRequest();" +
                "  xhr.open('GET', '" + blobUrl + "', true);" +
                "  xhr.responseType = 'blob';" +
                "  xhr.onload = function(e) {" +
                "    console.log('XHR onload, status: ' + this.status);" +
                "    if (this.status == 200) {" +
                "      var blob = this.response;" +
                "      console.log('Blob received, size: ' + blob.size);" +
                "      var reader = new FileReader();" +
                "      reader.onloadend = function() {" +
                "        console.log('FileReader onloadend');" +
                "        var base64data = reader.result.split(',')[1];" +
                "        console.log('Base64 data length: ' + (base64data ? base64data.length : 0));" +
                "        BlobDownloader.onBlobDownloaded('" + fileName + "', base64data);" +
                "      };" +
                "      reader.onerror = function() {" +
                "        console.log('FileReader error: ' + reader.error);" +
                "        BlobDownloader.onBlobDownloadFailed('" + fileName + "', '文件读取错误: ' + (reader.error ? reader.error.message : '未知错误'));" +
                "      };" +
                "      reader.readAsDataURL(blob);" +
                "    } else {" +
                "      console.log('XHR status not 200: ' + this.status);" +
                "      BlobDownloader.onBlobDownloadFailed('" + fileName + "', 'HTTP 错误: ' + this.status);" +
                "    }" +
                "  };" +
                "  xhr.onerror = function(e) {" +
                "    const errorEventStr = JSON.stringify(e);" +
                "    console.log('XHR onerror: ' + errorEventStr);" +
                "    BlobDownloader.onBlobDownloadFailed('" + fileName + "', errorEventStr);" +
                "  };" +
                "  xhr.send();" +
                "} catch(err) {" +
                "  console.log('Caught exception: ' + err.message);" +
                "  BlobDownloader.onBlobDownloadFailed('" + fileName + "', '脚本异常: ' + err.message);" +
                "}" +
                "})()";

        webView.post(() -> webView.loadUrl(js));
    }

    private void downloadFile(WebView webView, String fileName, String rawUrl) {
        // 1. 如果是 blob URL，走特殊处理
        if (rawUrl != null && rawUrl.startsWith("blob:")) {
            downloadBlob(webView, rawUrl, fileName);
            return;
        }

        // 2. 如果 /Download 里已存在同名文件，自动加 “(1)、(2)…”
        File publicDownloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File targetFile = uniqueFile(new File(publicDownloadDir, fileName));

        // 3. 构建 DownloadManager 请求
        DownloadManager.Request request;
        try {
            request = new DownloadManager.Request(Uri.parse(rawUrl));
        } catch (Exception e) {
            Toast.makeText(activity, "下载失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            return;
        }
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setTitle(fileName);
        request.setDescription("正在下载…");
        request.setAllowedOverMetered(true);
        request.setAllowedOverRoaming(true);
        request.setDestinationUri(Uri.fromFile(targetFile));

        DownloadManager dm = (DownloadManager) activity.getSystemService(DOWNLOAD_SERVICE);
        dm.enqueue(request);
        Toast.makeText(activity, "已加入下载队列: " + targetFile.getAbsolutePath(), Toast.LENGTH_SHORT).show();
    }

    private String parseFileName(String contentDisposition, String rawUrl, String mimeType) {

        String fileName = null;

        // 1. 优先从 Content-Disposition 里取 filename*= 或 filename=
        if (!TextUtils.isEmpty(contentDisposition)) {
            fileName = parseContentDispositionFileName(contentDisposition);
        }

        // 2. 取 URL 路径的最后一截
        if (TextUtils.isEmpty(fileName)) {
            fileName = Uri.parse(rawUrl).getLastPathSegment();
        }

        // 3. 兜底时间戳
        if (TextUtils.isEmpty(fileName)) {
            fileName = "download_" + System.currentTimeMillis();
        }

        // 4. 补扩展名
        String ext = MimeTypeMap.getFileExtensionFromUrl(fileName.toLowerCase());
        if (TextUtils.isEmpty(ext) && !TextUtils.isEmpty(mimeType)) {
            ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
        }
        if (!TextUtils.isEmpty(ext) && !fileName.toLowerCase().endsWith("." + ext)) {
            fileName += "." + ext;
        }
        return fileName;
    }

    private String parseContentDispositionFileName(String contentDisposition) {
        try {
            // 先尝试 filename*=UTF-8''xxx
            Pattern p = Pattern.compile("filename\\*=UTF-8''([^;]+)", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(contentDisposition);
            if (m.find()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    return URLDecoder.decode(m.group(1), StandardCharsets.UTF_8);
                } else {
                    return "";
                }
            }
            // 再尝试 filename=xxx
            p = Pattern.compile("filename=\"?([^\";]+)\"?", Pattern.CASE_INSENSITIVE);
            m = p.matcher(contentDisposition);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Exception ignore) {}
        return null;
    }

    private File uniqueFile(File file) {
        if (!file.exists()) return file;

        String name = file.getName();
        String base, ext;
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            base = name.substring(0, dot);
            ext  = name.substring(dot);
        } else {
            base = name;
            ext  = "";
        }

        int counter = 1;
        File result;
        do {
            result = new File(file.getParent(), base + " (" + counter + ")" + ext);
            counter++;
        } while (result.exists());

        return result;
    }

    private void hideSystemUI() {
        activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void showSystemUI() {
        activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
    }
}
