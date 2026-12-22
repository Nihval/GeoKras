plugins { id("com.android.application") version "9.4.1" }
android {
    namespace = "ru.geokras.lines"
    compileSdk = 37
    defaultConfig {
        applicationId = "ru.geokras.lines"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "1.3.0"
    }
    buildFeatures { buildConfig = true }
}
