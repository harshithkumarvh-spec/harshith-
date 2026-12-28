package com.example.oldphonecamera;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.widget.Button;
import android.widget.TextView;

import java.util.Collections;

public class MainActivity extends Activity {
    private static final int CAMERA_PERMISSION_REQUEST = 1;
    private static final long MAX_PREVIEW_PIXELS = 1280L * 720L;

    private TextureView previewView;
    private Button toggleButton;
    private TextView statusView;
    private CameraManager cameraManager;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private Surface previewSurface;
    private Size previewSize;
    private String selectedCameraId;
    private int sensorOrientation;
    private boolean frontCamera;
    private boolean wantsPreview;
    private boolean isResumed;
    private boolean openingCamera;
    private boolean cameraConfigurationReady;

    private final Handler cameraHandler = new Handler(Looper.getMainLooper());

    private final TextureView.SurfaceTextureListener surfaceTextureListener =
            new TextureView.SurfaceTextureListener() {
                @Override
                public void onSurfaceTextureAvailable(
                        SurfaceTexture surface, int width, int height) {
                    openPreviewIfReady();
                }

                @Override
                public void onSurfaceTextureSizeChanged(
                        SurfaceTexture surface, int width, int height) {
                    configurePreviewTransform(width, height);
                }

                @Override
                public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                    closeCamera();
                    return true;
                }

                @Override
                public void onSurfaceTextureUpdated(SurfaceTexture surface) {
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        previewView = findViewById(R.id.camera_preview);
        toggleButton = findViewById(R.id.toggle_preview);
        statusView = findViewById(R.id.preview_status);
        cameraManager = (CameraManager) getSystemService(CAMERA_SERVICE);

        previewView.setSurfaceTextureListener(surfaceTextureListener);
        toggleButton.setOnClickListener(view -> {
            if (wantsPreview) {
                stopPreview();
            } else {
                startPreview();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        openPreviewIfReady();
    }

    @Override
    protected void onPause() {
        isResumed = false;
        closeCamera();
        if (wantsPreview) {
            statusView.setText(R.string.preview_paused);
        }
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != CAMERA_PERMISSION_REQUEST) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            openPreviewIfReady();
        } else {
            wantsPreview = false;
            toggleButton.setText(R.string.start_viewing);
            statusView.setText(R.string.camera_permission_denied);
        }
    }

    private void startPreview() {
        wantsPreview = true;
        toggleButton.setText(R.string.stop_viewing);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_REQUEST);
            statusView.setText(R.string.camera_permission_requested);
            return;
        }
        statusView.setText(R.string.preview_starting);
        openPreviewIfReady();
    }

    private void stopPreview() {
        wantsPreview = false;
        closeCamera();
        toggleButton.setText(R.string.start_viewing);
        statusView.setText(R.string.preview_stopped);
    }

    private void openPreviewIfReady() {
        if (!wantsPreview || !isResumed || !previewView.isAvailable()) {
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (cameraDevice != null || openingCamera) {
            return;
        }

        try {
            if (!selectCamera()) {
                return;
            }
            openingCamera = true;
            cameraManager.openCamera(selectedCameraId, cameraStateCallback, cameraHandler);
        } catch (CameraAccessException | SecurityException exception) {
            openingCamera = false;
            cameraConfigurationReady = false;
            statusView.setText(R.string.camera_unavailable);
        }
    }

    private boolean selectCamera() throws CameraAccessException {
        if (cameraConfigurationReady) {
            return true;
        }

        String fallbackCameraId = null;
        String backCameraId = null;
        for (String id : cameraManager.getCameraIdList()) {
            CameraCharacteristics characteristics = cameraManager.getCameraCharacteristics(id);
            if (fallbackCameraId == null) {
                fallbackCameraId = id;
            }
            Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                backCameraId = id;
                break;
            }
        }

        selectedCameraId = backCameraId != null ? backCameraId : fallbackCameraId;
        if (selectedCameraId == null) {
            statusView.setText(R.string.no_camera_found);
            return false;
        }

        CameraCharacteristics characteristics =
                cameraManager.getCameraCharacteristics(selectedCameraId);
        StreamConfigurationMap configurations =
                characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size[] sizes = configurations == null
                ? null : configurations.getOutputSizes(SurfaceTexture.class);
        if (sizes == null || sizes.length == 0) {
            cameraConfigurationReady = false;
            statusView.setText(R.string.camera_unavailable);
            return false;
        }

        Size smallestSize = null;
        Size largestSuitableSize = null;
        for (Size size : sizes) {
            long pixels = (long) size.getWidth() * size.getHeight();
            if (smallestSize == null || pixels < pixelCount(smallestSize)) {
                smallestSize = size;
            }
            if (pixels <= MAX_PREVIEW_PIXELS
                    && (largestSuitableSize == null
                    || pixels > pixelCount(largestSuitableSize))) {
                largestSuitableSize = size;
            }
        }
        previewSize = largestSuitableSize != null ? largestSuitableSize : smallestSize;
        Integer orientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
        sensorOrientation = orientation == null ? 0 : orientation;
        Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
        frontCamera = facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;
        cameraConfigurationReady = true;
        return true;
    }

    private long pixelCount(Size size) {
        return (long) size.getWidth() * size.getHeight();
    }

    private final CameraDevice.StateCallback cameraStateCallback =
            new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    openingCamera = false;
                    if (!wantsPreview || !isResumed) {
                        camera.close();
                        return;
                    }
                    cameraDevice = camera;
                    createPreviewSession();
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    openingCamera = false;
                    cameraConfigurationReady = false;
                    if (cameraDevice == camera) {
                        cameraDevice = null;
                        closePreviewResources();
                    }
                    camera.close();
                    statusView.setText(R.string.camera_disconnected);
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    openingCamera = false;
                    cameraConfigurationReady = false;
                    if (cameraDevice == camera) {
                        cameraDevice = null;
                        closePreviewResources();
                    }
                    camera.close();
                    statusView.setText(R.string.camera_unavailable);
                }
            };

    private void createPreviewSession() {
        if (cameraDevice == null || !wantsPreview || !isResumed) {
            return;
        }
        try {
            SurfaceTexture surfaceTexture = previewView.getSurfaceTexture();
            if (surfaceTexture == null) {
                return;
            }
            surfaceTexture.setDefaultBufferSize(
                    previewSize.getWidth(), previewSize.getHeight());
            configurePreviewTransform(previewView.getWidth(), previewView.getHeight());
            previewSurface = new Surface(surfaceTexture);

            cameraDevice.createCaptureSession(
                    Collections.singletonList(previewSurface),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession session) {
                            if (cameraDevice == null || !wantsPreview || !isResumed) {
                                session.close();
                                return;
                            }
                            captureSession = session;
                            try {
                                CaptureRequest.Builder request =
                                        cameraDevice.createCaptureRequest(
                                                CameraDevice.TEMPLATE_PREVIEW);
                                request.addTarget(previewSurface);
                                captureSession.setRepeatingRequest(
                                        request.build(), null, cameraHandler);
                                statusView.setText(R.string.preview_live);
                            } catch (CameraAccessException exception) {
                                statusView.setText(R.string.camera_unavailable);
                                closeCamera();
                            }
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession session) {
                            session.close();
                            statusView.setText(R.string.camera_unavailable);
                            closeCamera();
                        }
                    },
                    cameraHandler);
        } catch (CameraAccessException | IllegalStateException exception) {
            statusView.setText(R.string.camera_unavailable);
            closeCamera();
        }
    }

    private void configurePreviewTransform(int width, int height) {
        if (previewSize == null || width == 0 || height == 0) {
            return;
        }

        int displayDegrees;
        switch (getWindowManager().getDefaultDisplay().getRotation()) {
            case Surface.ROTATION_90:
                displayDegrees = 90;
                break;
            case Surface.ROTATION_180:
                displayDegrees = 180;
                break;
            case Surface.ROTATION_270:
                displayDegrees = 270;
                break;
            default:
                displayDegrees = 0;
        }
        int rotationDegrees = frontCamera
                ? (sensorOrientation + displayDegrees) % 360
                : (sensorOrientation - displayDegrees + 360) % 360;

        float centerX = width / 2f;
        float centerY = height / 2f;
        RectF viewRect = new RectF(0, 0, width, height);
        RectF bufferRect;
        if (rotationDegrees == 90 || rotationDegrees == 270) {
            bufferRect = new RectF(
                    0, 0, previewSize.getHeight(), previewSize.getWidth());
        } else {
            bufferRect = new RectF(
                    0, 0, previewSize.getWidth(), previewSize.getHeight());
        }
        bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY());

        Matrix transform = new Matrix();
        transform.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL);
        float scale = Math.max(
                width / bufferRect.width(), height / bufferRect.height());
        transform.postScale(scale, scale, centerX, centerY);
        transform.postRotate(-rotationDegrees, centerX, centerY);
        previewView.setTransform(transform);
    }

    private void closeCamera() {
        openingCamera = false;
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
        closePreviewResources();
    }

    private void closePreviewResources() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        if (previewSurface != null) {
            previewSurface.release();
            previewSurface = null;
        }
    }
}
