// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.style.layers;

import androidx.annotation.NonNull;

public abstract class Layer {
  public void setProperties(@NonNull PropertyValue<?>... properties) {}
  @NonNull public String getId() { return ""; }
}
