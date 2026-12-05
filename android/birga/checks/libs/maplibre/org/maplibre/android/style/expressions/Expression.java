// Stand-in for org.maplibre.gl:android-sdk-opengl 13.0.2 (see checks/libs/README.md). Not part of the app.
package org.maplibre.android.style.expressions;

import androidx.annotation.NonNull;

public class Expression {
  public static Expression coalesce(@NonNull Expression... input) { return null; }
  public static Expression get(@NonNull String input) { return null; }
  @Override public String toString() { return ""; }
}
