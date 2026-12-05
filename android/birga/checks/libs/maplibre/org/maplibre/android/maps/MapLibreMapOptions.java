// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.maps;

import android.content.Context;
import androidx.annotation.NonNull;

public class MapLibreMapOptions {
  public static MapLibreMapOptions createFromAttributes(@NonNull Context context) { return null; }
  public MapLibreMapOptions textureMode(boolean textureMode) { return this; }
  public MapLibreMapOptions foregroundLoadColor(int loadColor) { return this; }
  public MapLibreMapOptions logoEnabled(boolean enabled) { return this; }
  public MapLibreMapOptions attributionEnabled(boolean enabled) { return this; }
  public MapLibreMapOptions compassEnabled(boolean enabled) { return this; }
  public MapLibreMapOptions rotateGesturesEnabled(boolean enabled) { return this; }
  public MapLibreMapOptions tiltGesturesEnabled(boolean enabled) { return this; }
}
