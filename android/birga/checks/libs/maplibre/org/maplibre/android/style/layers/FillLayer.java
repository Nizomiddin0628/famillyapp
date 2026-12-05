// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.style.layers;

import androidx.annotation.NonNull;

public class FillLayer extends Layer {
  public FillLayer(String layerId, String sourceId) {}
  @NonNull public FillLayer withProperties(@NonNull PropertyValue<?>... properties) { return this; }
}
