package com.wanqiu.watchshot;

import android.accessibilityservice.AccessibilityService;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorSpace;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ShotAccessibilityService extends AccessibilityService {

    private static final String TAG = "WatchShot";
    private static final long CAPTURE_DELAY_MS = 200L;
    private static final long DEBOUNCE_MS = 800L;

    private static volatile ShotAccessibilityService instance;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final Runnable captureRunnable = this::takeShot;
    private final Runnable removeOverlayRunnable = this::removeOverlay;

    private WindowManager windowManager;
    private View overlayView;
    private long lastCaptureAt;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        windowManager = getSystemService(WindowManager.class);
    }

    @Override
    public void onDestroy() {
        instance = null;
        removeOverlay();
        ioExecutor.shutdown();
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    public static void captureNow(Context context) {
        ShotAccessibilityService service = instance;
        if (service == null) {
            Toast.makeText(context.getApplicationContext(), R.string.toast_not_enabled,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        service.scheduleCapture();
    }

    private void scheduleCapture() {
        long now = System.currentTimeMillis();
        if (now - lastCaptureAt < DEBOUNCE_MS) {
            return;
        }
        lastCaptureAt = now;
        removeOverlay();
        mainHandler.removeCallbacks(captureRunnable);
        mainHandler.postDelayed(captureRunnable, CAPTURE_DELAY_MS);
    }

    private void takeShot() {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult screenshot) {
                    ioExecutor.execute(() -> saveScreenshot(
                            screenshot.getHardwareBuffer(), screenshot.getColorSpace()));
                }

                @Override
                public void onFailure(int errorCode) {
                    Log.w(TAG, "takeScreenshot failed: " + errorCode);
                    if (errorCode == ERROR_TAKE_SCREENSHOT_SECURE_WINDOW) {
                        showToast(R.string.toast_protected);
                    } else {
                        showToast(R.string.toast_failed);
                    }
                }
            });
        } catch (Exception e) {
            showToast(R.string.toast_failed);
        }
    }

    private void saveScreenshot(HardwareBuffer buffer, ColorSpace colorSpace) {
        Bitmap bitmap = null;
        try {
            Bitmap hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, colorSpace);
            if (hardwareBitmap == null) {
                showToast(R.string.toast_failed);
                return;
            }
            bitmap = hardwareBitmap.copy(Bitmap.Config.ARGB_8888, false);
            hardwareBitmap.recycle();
            if (bitmap == null) {
                showToast(R.string.toast_failed);
                return;
            }
            if (isAllBlack(bitmap)) {
                Log.w(TAG, "all-black screenshot, treated as protected content");
                showToast(R.string.toast_protected);
                return;
            }
            saveToMediaStore(bitmap);
            showToast(R.string.toast_saved);
        } catch (Exception e) {
            showToast(R.string.toast_failed);
        } finally {
            if (bitmap != null) {
                bitmap.recycle();
            }
            buffer.close();
        }
    }

    private static boolean isAllBlack(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int step = Math.max(1, Math.min(width, height) / 64);
        for (int y = 0; y < height; y += step) {
            for (int x = 0; x < width; x += step) {
                if ((bitmap.getPixel(x, y) & 0x00FFFFFF) != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private void saveToMediaStore(Bitmap bitmap) throws Exception {
        String fileName = "Screenshot_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date())
                + ".png";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/Screenshots");
        values.put(MediaStore.Images.Media.IS_PENDING, 1);

        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IllegalStateException("MediaStore insert failed");
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IllegalStateException("Failed to write screenshot");
            }
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Images.Media.IS_PENDING, 0);
        getContentResolver().update(uri, done, null, null);
    }

    private void showToast(int resId) {
        mainHandler.post(() -> {
            Log.d(TAG, "toast: " + getString(resId));
            showOverlayToast(getString(resId));
        });
    }

    private void showOverlayToast(String text) {
        if (windowManager == null) {
            return;
        }
        removeOverlay();

        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setGravity(Gravity.CENTER);
        int padH = dp(20);
        int padV = dp(10);
        view.setPadding(padH, padV, padH, padV);

        GradientDrawable background = new GradientDrawable();
        background.setColor(0xCC202020);
        background.setCornerRadius(dp(24));
        view.setBackground(background);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        try {
            windowManager.addView(view, params);
            overlayView = view;
            mainHandler.postDelayed(removeOverlayRunnable, 1500);
        } catch (Exception ignored) {
        }
    }

    private void removeOverlay() {
        mainHandler.removeCallbacks(removeOverlayRunnable);
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (Exception ignored) {
            }
        }
        overlayView = null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
