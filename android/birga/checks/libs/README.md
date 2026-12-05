# Stand-ins for the libraries (checks only)

The app uses four libraries: Firebase Cloud Messaging (push, `lib/Push.kt`), ML Kit pose detection
(camera counting, `lib/PoseKit.kt`), MapLibre (the map, `lib/Maps.kt`; in `maplibre/`, in Java where
the library is Java, so nullability and lambdas work as with the real one, 13.0.2) and
Google's location library (where the phone is during a walk or run, `lib/Gps.kt`). Where the code
is checked without Gradle and Maven, these files stand in for them: the same packages, classes and
methods those files call, with nothing inside. So the whole app, those four files too, compiles with
`-Werror` against `android-36.jar`.

They are not part of the app. When a file in `lib/` starts to call another method of a library, add
it here with the library's own name and types.
