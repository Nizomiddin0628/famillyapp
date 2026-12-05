// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.style.layers;

import androidx.annotation.NonNull;
import org.maplibre.android.style.types.Formatted;

public class SymbolLayer extends Layer {
  @NonNull public PropertyValue<Formatted> getTextField() { return null; }
}
