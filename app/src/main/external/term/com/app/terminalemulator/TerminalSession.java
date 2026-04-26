package com.app.terminalemulator;

import android.os.ParcelFileDescriptor;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

public class TerminalSession {

    // JNI 本地方法
    static {
        System.loadLibrary("terminal");
    }
    
    // 创建PTY并启动Shell
    public native int createPty(int rows, int cols, String shellPath);
    public native void setPtyWindowSize(int fd, int rows, int cols);
    public native void closePty(int fd);
    public native int getPtyMasterFd();
    // 获取当前PTY窗口大小
    public native int[] getPtyWindowSize(int fd);

    private int mPtyMasterFd = -1;
    private FileInputStream mTermIn;
    private FileOutputStream mTermOut;
    private ParcelFileDescriptor mTermFd;
    private Thread mReadThread;
    private boolean mRunning = false;
    
    public interface OutputCallback {
        void onOutput(byte[] data, int length);
        void onSessionClosed();
    }
    
    private OutputCallback mCallback;

    public void startSession(String shellPath, int rows, int cols, OutputCallback callback) {
        mCallback = callback;

        // 创建PTY
        mPtyMasterFd = createPty(rows, cols, shellPath);

        if (mPtyMasterFd < 0) {
            return;
        }

        try {
            // 使用 ParcelFileDescriptor.fromFd() 创建 ParcelFileDescriptor
            mTermFd = ParcelFileDescriptor.fromFd(mPtyMasterFd);

            // 从 ParcelFileDescriptor 获取 FileDescriptor
            FileDescriptor fd = mTermFd.getFileDescriptor();

            mTermIn = new FileInputStream(fd);
            mTermOut = new FileOutputStream(fd);
        } catch (Exception e) {
//            e.printStackTrace();
            return;
        }

        // 启动读取线程
        mRunning = true;
        mReadThread = new Thread(this::readTerminalOutput);
        mReadThread.start();
    }
    
    private void readTerminalOutput() {
        byte[] buffer = new byte[4096];
        try {
            while (mRunning) {
                int read = mTermIn.read(buffer);
                if (read > 0 && mCallback != null) {
                    final byte[] data = new byte[read];
                    System.arraycopy(buffer, 0, data, 0, read);
                    mCallback.onOutput(data, read);
                } else if (read == -1) {
                    // EOF
                    break;
                }
            }
        } catch (IOException e) {
//            e.printStackTrace();
        } finally {
            if (mCallback != null) {
                mCallback.onSessionClosed();
            }
            close();
        }
    }
    
    public void write(byte[] data) {
        if (mTermOut != null && mRunning) {
            try {
                mTermOut.write(data);
                mTermOut.flush();
            } catch (IOException e) {
//                e.printStackTrace();
            }
        }
    }
    
    public void resize(int rows, int cols) {
        if (mPtyMasterFd >= 0) {
            setPtyWindowSize(mPtyMasterFd, rows, cols);
        }
    }
    
    public void close() {
        mRunning = false;
        if (mReadThread != null) {
            mReadThread.interrupt();
        }
        if (mPtyMasterFd >= 0) {
            closePty(mPtyMasterFd);
            mPtyMasterFd = -1;
        }
        try {
            if (mTermIn != null) mTermIn.close();
            if (mTermOut != null) mTermOut.close();
            if (mTermFd != null) mTermFd.close();
        } catch (IOException e) {
//            e.printStackTrace();
        }
    }

}