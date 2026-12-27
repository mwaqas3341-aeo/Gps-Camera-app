plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "pk.waqas.gpscamera"
    compileSdk = 36
    defaultConfig { applicationId = "pk.waqas.gpscamera"; minSdk = 21; targetSdk = 36; versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1; versionName = "1.0" }
    signingConfigs {
        create("release") {
            System.getenv("KEYSTORE_FILE")?.let {
                storeFile = file(it); storeType = "pkcs12"; keyAlias = "geoproof"
                storePassword = System.getenv("KEYSTORE_PASS"); keyPassword = System.getenv("KEYSTORE_PASS")
            }
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("release") } }
    lint { checkReleaseBuilds = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
configurations.all { exclude(group = "net.sf.kxml", module = "kxml2") }
dependencies {
    implementation("org.mapsforge:mapsforge-map-android:0.20.0")
    implementation("org.mapsforge:mapsforge-map:0.20.0")
    implementation("org.mapsforge:mapsforge-map-reader:0.20.0")
    implementation("org.mapsforge:mapsforge-themes:0.20.0")
    implementation("com.caverock:androidsvg:1.4")
    implementation("androidx.activity:activity-ktx:1.10.1")
    val cx = "1.4.2"
    for (m in listOf("core", "camera2", "lifecycle", "video", "view", "effects"))
        implementation("androidx.camera:camera-$m:$cx")
}
