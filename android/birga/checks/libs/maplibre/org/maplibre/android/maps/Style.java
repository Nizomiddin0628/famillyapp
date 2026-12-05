// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.maps;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.List;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.sources.Source;

public class Style {
  public void addSource(@NonNull Source source) {}
  public void addLayer(@NonNull Layer layer) {}
  @Nullable public Layer getLayer(@NonNull String id) { return null; }
  @NonNull public List<Layer> getLayers() { return null; }
  @Nullable public <T extends Source> T getSourceAs(@NonNull String sourceId) { return null; }

  public static class Builder {
    public Builder fromUri(@NonNull String uri) { return this; }
  }

  public interface OnStyleLoaded {
    void onStyleLoaded(@NonNull Style style);
  }
}
