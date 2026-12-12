package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.content.DialogInterface;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.R;

import org.jetbrains.annotations.NotNull;

public class TipDialog extends BaseDialog {

    public TipDialog(@NonNull @NotNull Context context, String tip, String left, String right, OnListener listener) {
        super(context);
        setContentView(R.layout.dialog_tip);
        setCanceledOnTouchOutside(false);
        TextView tipInfo = findViewById(R.id.tipInfo);
        TextView leftBtn = findViewById(R.id.leftBtn);
        TextView rightBtn = findViewById(R.id.rightBtn);
        tipInfo.setText(tip);
        leftBtn.setText(left);
        rightBtn.setText(right);
        ScrollView scroll = findViewById(R.id.tipScroll);
        // The confirmation row is always reachable without scrolling through the notes.
        rightBtn.requestFocus();
        scroll.addOnLayoutChangeListener((view, leftEdge, top, rightEdge, bottom,
                                          oldLeft, oldTop, oldRight, oldBottom) -> {
            boolean overflow = scroll.canScrollVertically(1) || scroll.canScrollVertically(-1);
            if (!overflow && scroll.hasFocus()) rightBtn.requestFocus();
            scroll.setFocusable(overflow);
        });
        scroll.setOnKeyListener((view, code, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN
                    || (code != KeyEvent.KEYCODE_DPAD_UP && code != KeyEvent.KEYCODE_DPAD_DOWN)) return false;
            int direction = code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
            if (scroll.canScrollVertically(direction)) {
                int step = Math.max(1, scroll.getHeight() / 3);
                scroll.scrollBy(0, step * direction);
            } else if (direction > 0) {
                leftBtn.requestFocus();
            }
            return true;
        });
        leftBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 确认对话框的标准行为：点按钮先关掉自己，再执行回调。
                // 否则对话框会一直盖在界面上（FinderActivity「使用」、
                // ConfigManageActivity「删除」都依赖它自动关闭）。
                // 先 dismiss 再回调：即使回调里导航到别的页面，本框也已消失。
                // HomeActivity 另有一次显式 dismiss，受 isShowing() 守卫，重复调用安全。
                dismiss();
                listener.left();
            }
        });
        rightBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
                listener.right();
            }
        });
        setOnCancelListener(new OnCancelListener() {
            @Override
            public void onCancel(DialogInterface dialog) {
                listener.cancel();
            }
        });
    }

    public interface OnListener {
        void left();

        void right();

        void cancel();
    }
}
