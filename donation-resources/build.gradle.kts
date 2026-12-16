plugins {
    id("com.android.library")
}

// Keep donation resources and their translations out of the Play app.
android {
    namespace = "org.synapseworks.pageharbor.donations"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
}
