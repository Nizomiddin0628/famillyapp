// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.maps;

import android.content.Context;
import android.os.Bundle;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class MapView extends FrameLayout {
  public MapView(@NonNull Context context, @Nullable MapLibreMapOptions options) { super(context); }
  public void onCreate(@Nullable Bundle savedInstanceState) {}
  public void onStart() {}
  public void onResume() {}
  public void onPause() {}
  public void onStop() {}
  public void onLowMemory() {}
  public void onDestroy() {}
  public void getMapAsync(final @NonNull OnMapReadyCallback callback) {}
  public void addOnDidFailLoadingMapListener(@NonNull OnDidFailLoadingMapListener listener) {}

  public interface OnDidFailLoadingMapListener {
    void onDidFailLoadingMap(String errorMessage);
  }
}
