// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.maps;

import androidx.annotation.NonNull;

public interface OnMapReadyCallback {
  void onMapReady(@NonNull MapLibreMap maplibreMap);
}
