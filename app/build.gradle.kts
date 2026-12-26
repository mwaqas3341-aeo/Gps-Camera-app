plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "pk.waqas.gpscamera"
    compileSdk = 36
    defaultConfig { applicationId = "pk.waqas.gpscamera"; minSdk = 21; targetSdk = 36; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.10.1")
    val cx = "1.4.2"
    for (m in listOf("core", "camera2", "lifecycle", "video", "view", "effects"))
        implementation("androidx.camera:camera-$m:$cx")
}
