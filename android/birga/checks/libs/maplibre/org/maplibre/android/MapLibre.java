// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android;

import android.content.Context;
import androidx.annotation.NonNull;

public final class MapLibre {
  public static synchronized MapLibre getInstance(@NonNull Context context) { return null; }
}
