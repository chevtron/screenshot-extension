plugins {
    id("com.android.application") version "9.5.3" apply false
    // This also picks the Kotlin version for the whole project (the newest
    // AndroidX libraries need Kotlin 2.4).
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}
