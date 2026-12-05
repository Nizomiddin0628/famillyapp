// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.style.layers;

import androidx.annotation.Nullable;
import org.maplibre.android.style.expressions.Expression;

public class PropertyValue<T> {
  public final String name = "";
  public final T value = null;
  public boolean isExpression() { return false; }
  @Nullable public Expression getExpression() { return null; }
}
