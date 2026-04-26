package com.app.terminalemulator;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

public class TerminalActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TerminalView mTerminalView = new TerminalView(this);
        setContentView(mTerminalView);

        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

}