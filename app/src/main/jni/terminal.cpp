#include <jni.h>
#include <unistd.h>
#include <fcntl.h>
#include <termios.h>
#include <sys/ioctl.h>
#include <pty.h>
#include <cstring>
#include <pthread.h>
#include <android/log.h>
#include <string>
#include <array>

#define LOG_TAG "TerminalNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

extern "C" {

// 全局变量存储主设备文件描述符
static int g_pty_master = -1;
static pid_t g_shell_pid = -1;

static std::string getPackageName() {
    // 1. 直接使用低级文件API避免标准库开销
    constexpr const char* cmdline_path = "/proc/self/cmdline";
    int fd = open(cmdline_path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return "";

    // 2. 使用RAII确保文件描述符关闭
    auto close_fd = [](const int* f) { if (*f >= 0) close(*f); };
    std::unique_ptr<int, decltype(close_fd)> fd_guard(&fd, close_fd);

    // 3. 使用固定大小缓冲区避免动态分配
    std::array<char, 128> buffer{};

    // 4. 精确读取包名（通常不超过128字节）
    ssize_t bytes_read = read(fd, buffer.data(), buffer.size() - 1);
    if (bytes_read <= 0) return "";

    // 5. 确保字符串正确终止
    buffer[bytes_read] = '\0';

    // 去掉冒号后面的进程后缀
    char* colon = strchr(buffer.data(), ':');
    if (colon) *colon = '\0';

    // 6. 提取第一个参数（包名）
    return {buffer.data()};
}

JNIEXPORT jint JNICALL
Java_com_app_terminalemulator_TerminalSession_createPty(JNIEnv *env,jobject thiz,jint rows,jint cols,jstring shellPath) {
    const char *shell_path = env->GetStringUTFChars(shellPath, nullptr);

    // 创建伪终端
    int master_fd;
    struct winsize win = {
            .ws_row = (unsigned short) rows,
            .ws_col = (unsigned short) cols,
            .ws_xpixel = 0,
            .ws_ypixel = 0
    };

    // 使用 forkpty 创建 PTY 并 fork 子进程
    g_shell_pid = forkpty(&master_fd, nullptr, nullptr, &win);

    if (g_shell_pid < 0) {
        LOGE("forkpty failed: %s", strerror(errno));
        env->ReleaseStringUTFChars(shellPath, shell_path);
        return -1;
    }

    if (g_shell_pid == 0) {
        // 子进程：启动shell
        const char *argv[] = {shell_path, nullptr};
        std::string home = "HOME=/data/data/" + getPackageName();
        const char *envp[] = {"TERM=xterm-256color", home.c_str(), nullptr};

        // 设置信号处理
        signal(SIGCHLD, SIG_DFL);
        signal(SIGHUP, SIG_DFL);
        signal(SIGINT, SIG_DFL);
        signal(SIGQUIT, SIG_DFL);
        signal(SIGTERM, SIG_DFL);
        signal(SIGALRM, SIG_DFL);

        // 执行shell
        execve(shell_path, (char **)argv, (char **)envp);

        // 如果execve失败
        LOGE("execve failed: %s", strerror(errno));
        exit(EXIT_FAILURE);
    }

    // 父进程：设置非阻塞模式
    int flags = fcntl(master_fd, F_GETFL, 0);
    fcntl(master_fd, F_SETFL, flags | O_NONBLOCK);

    g_pty_master = master_fd;

    // ---------- 新增：等待 Shell 启动后写入 PS1 ----------
    usleep(50000); // 等待 50ms，确保 Shell 已运行

    // 如果 Shell 不支持 ${#var}，改用 wc -c（通用）
    const char* ps1_cmd_compat =
            "export PS1='$(len=${#PWD}; if [ $len -gt 30 ]; then echo \".../${PWD##*/}\"; else echo \"$PWD\"; fi) \\$ ' && cd && clear\n";

    ssize_t written = write(master_fd, ps1_cmd_compat, strlen(ps1_cmd_compat));
    if (written < 0) {
        LOGE("写入 PS1 命令失败: %s", strerror(errno));
    } else {
        LOGI("PS1 设置命令已发送 (%zd 字节)", written);
    }

    env->ReleaseStringUTFChars(shellPath, shell_path);

    LOGI("PTY created successfully, master_fd=%d", master_fd);
    return master_fd;
}

JNIEXPORT void JNICALL
Java_com_app_terminalemulator_TerminalSession_setPtyWindowSize(JNIEnv *env,jobject thiz,jint fd,jint rows,jint cols) {
    struct winsize win = {
            .ws_row = (unsigned short) rows,
            .ws_col = (unsigned short) cols,
            .ws_xpixel = 0,
            .ws_ypixel = 0
    };

    if (ioctl(fd, TIOCSWINSZ, &win) < 0) {
        LOGE("ioctl TIOCSWINSZ failed: %s", strerror(errno));
    }
}

JNIEXPORT jintArray JNICALL
Java_com_app_terminalemulator_TerminalSession_getPtyWindowSize(JNIEnv *env,jobject thiz,jint fd) {
    struct winsize win;

    if (ioctl(fd, TIOCGWINSZ, &win) < 0) {
        LOGE("ioctl TIOCGWINSZ failed: %s", strerror(errno));
        return nullptr;
    }

    // 创建Java int数组
    jintArray result = env->NewIntArray(2);
    if (result == nullptr) {
        return nullptr;
    }

    jint size[2] = {(jint)win.ws_row, (jint)win.ws_col};
    env->SetIntArrayRegion(result, 0, 2, size);

    return result;
}

JNIEXPORT void JNICALL
Java_com_app_terminalemulator_TerminalSession_closePty(JNIEnv *env,jobject thiz,jint fd) {
    if (fd >= 0) {
        // 向shell发送SIGHUP
        if (g_shell_pid > 0) {
            kill(g_shell_pid, SIGHUP);
        }

        // 关闭文件描述符
        close(fd);
        g_pty_master = -1;
        g_shell_pid = -1;

        LOGI("PTY closed");
    }
}

JNIEXPORT jint JNICALL
Java_com_app_terminalemulator_TerminalSession_getPtyMasterFd(JNIEnv *env,jobject thiz) {
    return g_pty_master;
}

} // extern "C"