plugins { id("com.android.application") version "9.4.1" }
android {
    namespace = "ru.geokras.lines"
    compileSdk = 37
    defaultConfig {
        applicationId = "ru.geokras.lines"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "1.9.2"
    }
    buildTypes.getByName("debug") { applicationIdSuffix = ".qa" }
    androidResources { ignoreAssetsPattern = "*.html:.nojekyll" }
    buildFeatures { buildConfig = true }
}

apply(from = "pack.gradle.kts")

android.sourceSets["main"].assets.srcDir("docs")
