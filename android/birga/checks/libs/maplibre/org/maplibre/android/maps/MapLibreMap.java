// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.maps;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdate;

public final class MapLibreMap {
  @NonNull public UiSettings getUiSettings() { return null; }
  @Nullable public Style getStyle() { return null; }
  public void setStyle(Style.Builder builder, final Style.OnStyleLoaded callback) {}
  @NonNull public final CameraPosition getCameraPosition() { return null; }
  public final void moveCamera(@NonNull CameraUpdate update) {}
  public final void animateCamera(@NonNull CameraUpdate update, int durationMs) {}
}
