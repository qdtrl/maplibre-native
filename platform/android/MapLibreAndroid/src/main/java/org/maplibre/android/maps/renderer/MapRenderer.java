package org.maplibre.android.maps.renderer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.CallSuper;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import org.maplibre.android.LibraryLoader;
import org.maplibre.android.log.Logger;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;

/**
 * The {@link MapRenderer} encapsulates the render thread.
 * <p>
 * Performs actions on the render thread to manage the resources and
 * render on the one end and acts as a scheduler to request work to
 * be performed on the render thread on the other.
 */
@Keep
public abstract class MapRenderer implements MapRendererScheduler {

  static {
    LibraryLoader.load();
  }

  private static final String TAG = "Mbgl-MapRenderer";

  /**
   * Rendering presentation refresh mode.
   */
  public enum RenderingRefreshMode {
    /**
     * The map is rendered only in response to an event that affects the rendering of the map.
     * This mode is preferred to improve battery life and overall system performance
     */
    WHEN_DIRTY,

    /**
     * The map is repeatedly re-rendered at the refresh rate of the display.
     * This mode is preferred when benchmarking the rendering
     */
    CONTINUOUS,
  }

  // Holds the pointer to the native peer after initialization
  private long nativePtr = 0;
  private double expectedRenderTime = 0;
  private MapLibreMap.OnFpsChangedListener onFpsChangedListener;

  /**
   * Notified (once, on the main thread) when the render thread keeps failing on
   * consecutive frames — typically an unrecoverable Vulkan VK_ERROR_DEVICE_LOST.
   * The renderer cannot heal itself at that point: the only recovery is for the
   * application to destroy and recreate the {@link org.maplibre.android.maps.MapView}.
   */
  public interface RenderThreadErrorListener {
    void onRenderThreadError(String message);
  }

  private static final int RENDER_ERROR_NOTIFY_THRESHOLD = 3;
  private static volatile RenderThreadErrorListener renderThreadErrorListener;
  private int consecutiveRenderErrors = 0;

  public static void setRenderThreadErrorListener(RenderThreadErrorListener listener) {
    renderThreadErrorListener = listener;
  }

  public static MapRenderer create(MapLibreMapOptions options, @NonNull Context context, Runnable initCallback) {

    MapRenderer renderer = null;
    String localFontFamily = options.getLocalIdeographFontFamily();

    if (options.getTextureMode()) {
      TextureView textureView = new TextureView(context);
      boolean translucentSurface = options.getTranslucentTextureSurface();
      renderer = MapRendererFactory.newTextureViewMapRenderer(context, textureView, localFontFamily,
              translucentSurface, initCallback);
    } else {
      boolean renderSurfaceOnTop = options.getRenderSurfaceOnTop();
      renderer = MapRendererFactory.newSurfaceViewMapRenderer(context, localFontFamily,
              renderSurfaceOnTop, initCallback);
    }

    return renderer;
  }

  public MapRenderer(@NonNull Context context, String localIdeographFontFamily) {
    float pixelRatio = context.getResources().getDisplayMetrics().density;

    // Initialize native peer
    nativeInitialize(this, pixelRatio, localIdeographFontFamily);
  }

  public abstract View getView();

  public void onStart() {
    // Implement if needed
  }

  public void onPause() {
    // Implement if needed
  }

  public void onResume() {
    // Implement if needed
  }

  public void onStop() {
    // Implement if needed
  }

  public void onDestroy() {
    // Implement if needed
  }

  public abstract void setRenderingRefreshMode(RenderingRefreshMode mode);

  public abstract RenderingRefreshMode getRenderingRefreshMode();

  public void setOnFpsChangedListener(MapLibreMap.OnFpsChangedListener listener) {
    onFpsChangedListener = listener;
  }

  @CallSuper
  protected void onSurfaceCreated(Surface surface) {
    nativeOnSurfaceCreated(surface);
  }

  @CallSuper
  protected void onSurfaceChanged(int width, int height) {
    nativeOnSurfaceChanged(width, height);
  }

  @CallSuper
  protected void onSurfaceDestroyed() {
    nativeOnSurfaceDestroyed();
  }

  @CallSuper
  protected void onDrawFrame() {
    long startTime = System.nanoTime();
    try {
      nativeRender();
      consecutiveRenderErrors = 0;
    } catch (java.lang.Error error) {
      consecutiveRenderErrors++;
      // A wedged renderer (e.g. VK_ERROR_DEVICE_LOST) fails on every frame;
      // log the first occurrences, then throttle instead of spamming logcat.
      if (consecutiveRenderErrors <= 3 || consecutiveRenderErrors % 100 == 0) {
        Logger.e(TAG, error.getMessage() + " (consecutive render errors: " + consecutiveRenderErrors + ")");
      }
      if (consecutiveRenderErrors == RENDER_ERROR_NOTIFY_THRESHOLD) {
        final RenderThreadErrorListener listener = renderThreadErrorListener;
        if (listener != null) {
          final String message = error.getMessage();
          new Handler(Looper.getMainLooper()).post(() -> listener.onRenderThreadError(message));
        }
      }
    }
    long renderTime = System.nanoTime() - startTime;
    if (renderTime < expectedRenderTime) {
      try {
        Thread.sleep((long) ((expectedRenderTime - renderTime) / 1E6));
      } catch (InterruptedException ex) {
        Logger.e(TAG, ex.getMessage());
      }
    }
    if (onFpsChangedListener != null) {
      updateFps();
    }
  }

  public void setSwapBehaviorFlush(boolean flush) {
    nativeSetSwapBehaviorFlush(flush);
  }

  /**
   * May be called from any thread.
   * <p>
   * Called from the native peer to schedule work on the GL
   * thread. Explicit override for easier to read jni code.
   *
   * @param runnable the runnable to execute
   * @see MapRendererRunnable
   */
  @CallSuper
  void queueEvent(MapRendererRunnable runnable) {
    this.queueEvent((Runnable) runnable);
  }

  private native void nativeInitialize(MapRenderer self,
                                       float pixelRatio,
                                       String localIdeographFontFamily);

  @CallSuper
  @Override
  protected native void finalize() throws Throwable;

  private native void nativeOnSurfaceCreated(Surface surface);

  private native void nativeOnSurfaceChanged(int width, int height);

  private native void nativeOnSurfaceDestroyed();

  protected native void nativeReset();

  private native void nativeRender();

  private native void nativeSetSwapBehaviorFlush(boolean flush);

  private long timeElapsed;

  private void updateFps() {
    long currentTime = System.nanoTime();
    if (timeElapsed > 0) {
      double fps = 1E9 / ((currentTime - timeElapsed));
      onFpsChangedListener.onFpsChanged(fps);
    }
    timeElapsed = currentTime;
  }

  /**
   * The max frame rate at which this render is rendered,
   * but it can't excess the ability of device hardware.
   *
   * @param maximumFps Can be set to arbitrary integer values.
   */
  public void setMaximumFps(int maximumFps) {
    if (maximumFps <= 0) {
      // Not valid, just return
      return;
    }
    expectedRenderTime = 1E9 / maximumFps;
  }
}
