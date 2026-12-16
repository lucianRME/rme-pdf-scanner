plugins {
    id("com.android.library")
}

// This localized surface is shared by both distributions. Keep Android's
// translation coverage check scoped to its complete English and Romanian sets.
android {
    namespace = "org.synapseworks.pageharbor.privacy"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
}
