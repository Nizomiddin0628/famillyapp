# Stand-ins for the two libraries (checks only)

The app uses three libraries: Firebase Cloud Messaging (push, `lib/Push.kt`), ML Kit pose detection
(camera counting, `lib/PoseKit.kt`) and Google's Maps SDK (a run's route, `lib/Maps.kt`). Where the code is checked without Gradle and Maven, these files
stand in for them: the same packages, classes and methods the two files call, with nothing inside.
So the whole app, those three files too, compiles with `-Werror` against `android-36.jar`.

They are not part of the app. When `lib/Push.kt`, `lib/PoseKit.kt` or `lib/Maps.kt` starts to call another method
of a library, add it here with the library's own name and types.
