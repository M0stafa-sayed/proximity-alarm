// Versions are pinned to a combination known to work together (AGP 8.7 + Kotlin 2.0 + KSP for Room).
// Android Studio's upgrade assistant can move them forward later; Phase 5 bumps targetSdk for Play.
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
}
